/* Standalone functional test for hn_validate_no_shortcuts().
 * Builds two synthetic levels by hand (no JSON/file I/O needed) and checks
 * the algorithm's verdict against the known-correct answer for each. */
#include "hn_validate.h"
#include <stdio.h>
#include <string.h>
#include <assert.h>

/* Minimal stand-in for hn_level.c's real implementation -- avoids pulling
 * in that file's own dependency chain (hn_logic.h/hn_alloc.h/hn_str.h) for
 * what is otherwise just a straight array index, matching the real
 * function's behavior exactly (see hn_level.c). */
uint8_t hn_level_get_tile(const hn_level *l, int32_t tx, int32_t ty) {
    if (!l) return HN_TILE_EMPTY;
    if (tx < 0 || tx >= l->tile_w || ty < 0 || ty >= l->tile_h) return HN_TILE_EMPTY;
    return l->tiles[(size_t)ty * l->tile_w + tx];
}

#define W 10
#define H 3

static void build_grid(uint8_t grid[H][W], bool punch_hole) {
    for (int y = 0; y < H; ++y)
        for (int x = 0; x < W; ++x)
            grid[y][x] = (y == 1) ? HN_TILE_EMPTY : HN_TILE_SOLID; /* row1 = corridor, 0/2 = walls */
    if (punch_hole) {
        /* Open a 3-wide gap in the ceiling around the checkpoint's column
         * so a 1-tile hop can hurdle straight over it. */
        grid[0][4] = HN_TILE_EMPTY;
        grid[0][5] = HN_TILE_EMPTY;
        grid[0][6] = HN_TILE_EMPTY;
    }
}

static hn_validate_result run_case(bool punch_hole, hn_validate_report *report) {
    static uint8_t grid[H][W];
    build_grid(grid, punch_hole);

    hn_entity_desc entities[3] = {0};
    entities[0].kind = HN_ENT_PLAYER_SPAWN;
    entities[0].pos.x = 0 * HN_TILE_SIZE_PX;
    entities[0].pos.y = 1 * HN_TILE_SIZE_PX;

    entities[1].kind = HN_ENT_EXIT_REAL;
    entities[1].pos.x = (W - 1) * HN_TILE_SIZE_PX;
    entities[1].pos.y = 1 * HN_TILE_SIZE_PX;

    entities[2].kind = HN_ENT_DOOR;
    entities[2].pos.x = 5 * HN_TILE_SIZE_PX;
    entities[2].pos.y = 1 * HN_TILE_SIZE_PX;

    hn_level l = {0};
    l.tile_w = W;
    l.tile_h = H;
    l.tiles = &grid[0][0];
    l.spawn.x = 0; l.spawn.y = HN_TILE_SIZE_PX;
    l.entities = entities;
    l.entity_count = 3;

    return hn_validate_no_shortcuts(&l, report);
}

int main(void) {
    hn_validate_report report;

    /* Case A: checkpoint sits in a strictly 1-tile-wide corridor -- there
     * is NO other way around it. Expect: NOT a shortcut (HN_VALID_OK). */
    hn_validate_result a = run_case(false, &report);
    printf("[Case A: true 1-wide gate]      result=%s\n", hn_validate_result_str(a));
    assert(a == HN_VALID_OK && "a real load-bearing gate was wrongly flagged as bypassable");

    /* Case B: same level, but a 1-tile-high gap punched in the ceiling
     * right at the checkpoint lets the player hop clean over it. Expect:
     * HN_VALID_SHORTCUT_FOUND, pointing at the checkpoint's own cell. */
    hn_validate_result b = run_case(true, &report);
    printf("[Case B: hoppable bypass exists] result=%s at (%d,%d) kind=%d\n",
           hn_validate_result_str(b), report.shortcut_tx, report.shortcut_ty,
           report.shortcut_entity_kind);
    assert(b == HN_VALID_SHORTCUT_FOUND && "a genuinely bypassable gate was missed");
    assert(report.shortcut_tx == 5 && report.shortcut_ty == 1);
    assert(report.shortcut_entity_kind == HN_ENT_DOOR);

    printf("\nALL ASSERTIONS PASSED -- hn_validate_no_shortcuts behaves correctly\n"
           "on both a genuine chokepoint and a genuinely bypassable gate.\n");
    return 0;
}
