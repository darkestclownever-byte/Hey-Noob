/*
 * hn_validate.c
 * Level Lab solvability validator. See hn_validate.h.
 */
#include "hn_validate.h"
#include "hn_physics.h"
#include "hn_player.h"
#include "hn_log.h"

#include <string.h>
#include <math.h>

#define TAG "validate"

/* Validator grid ceiling. 256x128 (HN_LEVEL_MAX_*) = 32768 cells; a visited
 * byte-map + a ring queue of that size are cheap and bounded. */
#define VAL_MAX_CELLS (HN_LEVEL_MAX_W * HN_LEVEL_MAX_H)

const char *hn_validate_result_str(hn_validate_result r) {
    switch (r) {
        case HN_VALID_OK:               return "ok";
        case HN_VALID_NO_SPAWN:         return "no_spawn";
        case HN_VALID_NO_EXIT:          return "no_exit";
        case HN_VALID_SPAWN_BLOCKED:    return "spawn_blocked";
        case HN_VALID_EXIT_UNREACHABLE: return "exit_unreachable";
        case HN_VALID_TOO_BIG:          return "too_big";
        case HN_VALID_SHORTCUT_FOUND:   return "shortcut_found";
        default:                        return "unknown";
    }
}

/* Forced-impassable cell, used only by hn_validate_no_shortcuts() to test
 * "is the exit still reachable if this one gate cell didn't exist". -1,-1
 * (the default) means no cell is forced blocked -- ordinary validation.
 * Module-level like the visited/queue buffers below: this file is already
 * not reentrant/thread-safe by that same existing convention. */
static int g_block_tx = -1, g_block_ty = -1;

/* A cell is "standable" if it's open (non-solid) and has support directly
 * below it: a solid floor, a ladder, or the bottom of the map. Hazards are
 * open but never a safe foothold. */
static bool cell_open(const hn_level *l, int tx, int ty) {
    if (tx < 0 || ty < 0 || tx >= l->tile_w || ty >= l->tile_h) return false;
    if (tx == g_block_tx && ty == g_block_ty) return false; /* forced-blocked for the shortcut check */
    uint8_t t = hn_level_get_tile(l, tx, ty);
    if (t == HN_TILE_HAZARD) return false;          /* stepping here = death */
    return !hn_physics_tile_solid(l, tx, ty);
}

static bool cell_supported(const hn_level *l, int tx, int ty) {
    uint8_t here = hn_level_get_tile(l, tx, ty);
    if (here == HN_TILE_LADDER) return true;        /* can cling to a ladder */
    if (ty + 1 >= l->tile_h) return true;           /* floor of the world   */
    uint8_t below = hn_level_get_tile(l, tx, ty + 1);
    if (below == HN_TILE_LADDER) return true;
    return hn_physics_tile_solid(l, tx, ty + 1);
}

/* Jump reach from launch velocity: h = v^2 / (2*g), in tiles. Single jump ~2.7
 * tiles, so the reachable apex is generously rounded up. Horizontal reach at
 * run speed over the airtime gives the lateral gap the player can clear. */
static int max_jump_tiles(void) {
    float h = (HN_PLAYER_JUMP_VEL * HN_PLAYER_JUMP_VEL) / (2.0f * HN_GRAVITY);
    int tiles = (int)ceilf(h / HN_TILE_SIZE_PX);
    /* Double-jump stacks most of a second jump's height. */
    if (HN_PLAYER_MAX_JUMPS >= 2) tiles += tiles - 1;
    return tiles;
}

/* Finds the spawn and real-exit tile coordinates for a level (entity
 * markers take priority over l->spawn, matching the original lookup order).
 * Returns false if there's no real exit at all. */
static bool locate_spawn_exit(const hn_level *l, int *spawn_tx, int *spawn_ty,
                               int *exit_tx, int *exit_ty) {
    int sx = (int)(l->spawn.x / HN_TILE_SIZE_PX);
    int sy = (int)(l->spawn.y / HN_TILE_SIZE_PX);
    int ex = -1, ey = -1;
    for (int i = 0; i < l->entity_count; ++i) {
        const hn_entity_desc *e = &l->entities[i];
        if (e->kind == HN_ENT_EXIT_REAL) {
            ex = (int)(e->pos.x / HN_TILE_SIZE_PX);
            ey = (int)(e->pos.y / HN_TILE_SIZE_PX);
        } else if (e->kind == HN_ENT_PLAYER_SPAWN) {
            sx = (int)(e->pos.x / HN_TILE_SIZE_PX);
            sy = (int)(e->pos.y / HN_TILE_SIZE_PX);
        }
    }
    *spawn_tx = sx; *spawn_ty = sy; *exit_tx = ex; *exit_ty = ey;
    return ex >= 0;
}

/* Snaps (tx,ty) up to the nearest standable cell at or above it (markers
 * usually sit on the floor line) -- shared by hn_validate_level and
 * hn_validate_no_shortcuts so both snap spawn/exit identically. */
static void snap_to_standable(const hn_level *l, int *tx, int *ty) {
    int g = 0;
    while (g < 4 && !(cell_open(l, *tx, *ty) && cell_supported(l, *tx, *ty))) {
        (*ty)--;
        g++;
    }
}

/* Core reachability BFS with the jump/fall movement model. Returns whether
 * (exit_tx,exit_ty) is reachable from (spawn_tx,spawn_ty); out_reachable
 * (optional) receives the total number of cells visited. Honors
 * g_block_tx/g_block_ty via cell_open() above. */
static bool bfs_reach(const hn_level *l, int spawn_tx, int spawn_ty,
                       int exit_tx, int exit_ty, int *out_reachable) {
    const int W = l->tile_w, H = l->tile_h;
    const int jump = max_jump_tiles();
    static uint8_t visited[VAL_MAX_CELLS];
    static int32_t queue[VAL_MAX_CELLS];
    memset(visited, 0, (size_t)W * H);
    int qh = 0, qt = 0;

    #define IDX(tx, ty) ((ty) * W + (tx))
    #define PUSH(tx, ty) do { if (!visited[IDX(tx,ty)]) { visited[IDX(tx,ty)] = 1; queue[qt++] = IDX(tx,ty); } } while (0)

    PUSH(spawn_tx, spawn_ty);
    int reachable = 0;
    bool found = false;

    while (qh < qt) {
        int idx = queue[qh++];
        int tx = idx % W, ty = idx / W;
        reachable++;
        if (tx == exit_tx && ty == exit_ty) found = true;

        /* From a standable cell, enumerate moves a real player could make. */
        bool grounded = cell_supported(l, tx, ty);

        /* 1) Walk left/right onto adjacent standable ground. */
        for (int dx = -1; dx <= 1; dx += 2) {
            int nx = tx + dx;
            if (cell_open(l, nx, ty) && cell_supported(l, nx, ty)) PUSH(nx, ty);
        }

        /* 2) Fall: if the cell below is open, drop straight down until landing
         *    (or a hazard/out-of-bounds ends the column). */
        if (cell_open(l, tx, ty + 1)) {
            int fy = ty + 1;
            while (fy < H && cell_open(l, tx, fy)) {
                PUSH(tx, fy);
                if (cell_supported(l, tx, fy)) break;   /* landed */
                fy++;
            }
        }

        /* 3) Jump: only from the ground. Rise up to `jump` tiles; at each height
         *    sweep sideways (trading height for reach) through OPEN air until a
         *    wall stops the sweep. Every open air cell is pushed — the fall rule
         *    then settles it onto the foothold below. This models the real
         *    "jump up, drift over, land" arc (e.g. hopping a 1-tile spike onto a
         *    ledge at the same height), not just apex-supported landings. */
        if (grounded) {
            for (int dy = 1; dy <= jump; ++dy) {
                int uy = ty - dy;
                if (uy < 0) break;
                if (!cell_open(l, tx, uy)) break;       /* head hits a ceiling */
                PUSH(tx, uy);                            /* straight up          */
                int lateral = jump - dy + 1;
                /* sweep right until a wall, then left until a wall */
                for (int dx = 1; dx <= lateral; ++dx) {
                    int nx = tx + dx;
                    if (!cell_open(l, nx, uy)) break;
                    PUSH(nx, uy);
                }
                for (int dx = 1; dx <= lateral; ++dx) {
                    int nx = tx - dx;
                    if (!cell_open(l, nx, uy)) break;
                    PUSH(nx, uy);
                }
            }
        }
    }

    #undef IDX
    #undef PUSH

    if (out_reachable) *out_reachable = reachable;
    return found;
}

hn_validate_result hn_validate_level(const hn_level *l, hn_validate_report *report) {
    if (report) memset(report, 0, sizeof(*report));
    if (!l || l->tile_w <= 0 || l->tile_h <= 0) return HN_VALID_NO_SPAWN;
    if ((int64_t)l->tile_w * l->tile_h > VAL_MAX_CELLS) return HN_VALID_TOO_BIG;

    int spawn_tx, spawn_ty, exit_tx, exit_ty;
    bool has_exit = locate_spawn_exit(l, &spawn_tx, &spawn_ty, &exit_tx, &exit_ty);
    if (report) {
        report->spawn_tx = spawn_tx; report->spawn_ty = spawn_ty;
        report->exit_tx = exit_tx;   report->exit_ty = exit_ty;
    }
    if (!has_exit) { if (report) report->result = HN_VALID_NO_EXIT; return HN_VALID_NO_EXIT; }

    g_block_tx = -1; g_block_ty = -1; /* ordinary validation blocks nothing */
    snap_to_standable(l, &spawn_tx, &spawn_ty);
    snap_to_standable(l, &exit_tx, &exit_ty);

    if (!cell_open(l, spawn_tx, spawn_ty)) {
        if (report) report->result = HN_VALID_SPAWN_BLOCKED;
        return HN_VALID_SPAWN_BLOCKED;
    }

    int reachable = 0;
    bool found = bfs_reach(l, spawn_tx, spawn_ty, exit_tx, exit_ty, &reachable);

    if (report) {
        report->reachable_cells = reachable;
        report->result = found ? HN_VALID_OK : HN_VALID_EXIT_UNREACHABLE;
    }
    return found ? HN_VALID_OK : HN_VALID_EXIT_UNREACHABLE;
}

hn_validate_result hn_validate_no_shortcuts(const hn_level *l, hn_validate_report *report) {
    /* A level that isn't even solvable yet isn't meaningfully checkable for
     * bypassable gates -- run the ordinary check first and bail out with
     * whatever it found. */
    hn_validate_result base = hn_validate_level(l, report);
    if (base != HN_VALID_OK) return base;

    int spawn_tx, spawn_ty, exit_tx, exit_ty;
    locate_spawn_exit(l, &spawn_tx, &spawn_ty, &exit_tx, &exit_ty);
    snap_to_standable(l, &spawn_tx, &spawn_ty);
    snap_to_standable(l, &exit_tx, &exit_ty);

    for (int i = 0; i < l->entity_count; ++i) {
        const hn_entity_desc *e = &l->entities[i];
        if (e->kind != HN_ENT_DOOR) continue; /* checkpoints are respawn points, not gates -- see header */

        int btx = (int)(e->pos.x / HN_TILE_SIZE_PX);
        int bty = (int)(e->pos.y / HN_TILE_SIZE_PX);

        g_block_tx = btx; g_block_ty = bty;
        bool still_reachable = bfs_reach(l, spawn_tx, spawn_ty, exit_tx, exit_ty, NULL);
        g_block_tx = -1; g_block_ty = -1;

        if (still_reachable) {
            if (report) {
                report->result = HN_VALID_SHORTCUT_FOUND;
                report->shortcut_tx = btx;
                report->shortcut_ty = bty;
                report->shortcut_entity_kind = (int32_t)e->kind;
            }
            return HN_VALID_SHORTCUT_FOUND;
        }
    }

    if (report) report->result = HN_VALID_OK;
    return HN_VALID_OK;
}
