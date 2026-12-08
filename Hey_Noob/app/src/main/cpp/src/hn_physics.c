/*
 * hn_physics.c
 *
 * A simple AABB collision resolution suitable for platformers.
 * Operates against a tile grid plus entities.
 */
#include "hn_physics.h"
#include "hn_math.h"
#include "hn_log.h"

#include <string.h>
#include <math.h>

#define TAG "physics"

#define MAX_SUBSTEPS 4

bool hn_physics_tile_solid(const hn_level *level, int32_t tx, int32_t ty) {
    uint8_t t = hn_level_get_tile(level, tx, ty);
    switch (t) {
        case HN_TILE_SOLID:
        case HN_TILE_ICE:
        case HN_TILE_BOUNCE:
        case HN_TILE_FRAGILE:
        case HN_TILE_HIDDEN:
            return true;
        /* FAKE looks solid but the player falls straight through it — the
         * whole point of the troll. LADDER/WATER/HAZARD are non-blocking too. */
        case HN_TILE_FAKE:
        case HN_TILE_LADDER:
        default:
            return false;
    }
}

bool hn_physics_aabb_intersects_solid(const hn_level *level, hn_aabb box) {
    int32_t tx0 = (int32_t)(box.x / HN_TILE_SIZE_PX);
    int32_t ty0 = (int32_t)(box.y / HN_TILE_SIZE_PX);
    int32_t tx1 = (int32_t)((box.x + box.w) / HN_TILE_SIZE_PX);
    int32_t ty1 = (int32_t)((box.y + box.h) / HN_TILE_SIZE_PX);
    for (int32_t ty = ty0; ty <= ty1; ++ty) {
        for (int32_t tx = tx0; tx <= tx1; ++tx) {
            if (hn_physics_tile_solid(level, tx, ty)) return true;
        }
    }
    return false;
}

bool hn_physics_aabb_intersects_any(const hn_level *level, hn_entity_world *ew,
                                    hn_aabb box, int32_t *hit_id) {
    if (!level || !ew) return false;
    if (hn_physics_aabb_intersects_solid(level, box)) {
        if (hit_id) *hit_id = -1;
        return true;
    }
    for (int32_t i = 0; i < ew->count; ++i) {
        hn_entity *e = &ew->pool[i];
        if (e->state == HN_ESTATE_DEAD) continue;
        if (hn_aabb_overlap(box, e->hitbox)) {
            if (hit_id) *hit_id = e->id;
            return true;
        }
    }
    return false;
}

/* Step a physbody against the static tile world. */
static void step_axis(hn_phys_ctx *ctx, hn_level *level, bool horizontal, float dt) {
    hn_physbody *b = &ctx->body;
    float v = horizontal ? b->vel.x : b->vel.y;
    float dx = horizontal ? v * dt : b->pos.x;
    float dy = horizontal ? b->pos.y : b->vel.y * dt;

    if (horizontal) {
        b->pos.x += dx;
        b->box.x = b->pos.x - 0; /* box positioned below */
    } else {
        b->pos.y += dy;
    }
    b->box.x = b->pos.x;
    b->box.y = b->pos.y;

    /* Tile sweep */
    int32_t tx0 = (int32_t)(b->box.x / HN_TILE_SIZE_PX);
    int32_t ty0 = (int32_t)(b->box.y / HN_TILE_SIZE_PX);
    int32_t tx1 = (int32_t)((b->box.x + b->box.w) / HN_TILE_SIZE_PX);
    int32_t ty1 = (int32_t)((b->box.y + b->box.h) / HN_TILE_SIZE_PX);

    b->on_ground = false;
    b->on_wall = false;
    b->fragile_tx = -1;
    b->fragile_ty = -1;
    for (int32_t ty = ty0; ty <= ty1; ++ty) {
        for (int32_t tx = tx0; tx <= tx1; ++tx) {
            uint8_t t = hn_level_get_tile(level, tx, ty);
            /* Only genuinely solid tiles block. FAKE falls through, HAZARD is a
             * non-blocking kill-tile, LADDER/WATER are passable. */
            if (!hn_physics_tile_solid(level, tx, ty)) continue;
            hn_aabb tile_box = hn_aabb_make(tx * HN_TILE_SIZE_PX,
                                            ty * HN_TILE_SIZE_PX,
                                            HN_TILE_SIZE_PX, HN_TILE_SIZE_PX);
            if (!hn_aabb_overlap(b->box, tile_box)) continue;
            /* Compute MTV */
            float oxL = (tile_box.x + tile_box.w) - b->box.x;
            float oxR = b->box.x + b->box.w - tile_box.x;
            float oyT = (tile_box.y + tile_box.h) - b->box.y;
            float oyB = b->box.y + b->box.h - tile_box.y;
            float px = oxL < oxR ? oxL : oxR;
            float py = oyT < oyB ? oyT : oyB;
            if (px < py) {
                if (horizontal) {
                    if (px == oxL) b->pos.x += px;
                    else            b->pos.x -= px;
                    b->vel.x = 0;
                    b->on_wall = true;
                }
            } else {
                if (!horizontal) {
                    if (py == oyT) {
                        b->pos.y += py;
                        b->vel.y = 0;
                    } else {
                        b->pos.y -= py;
                        b->vel.y = 0;
                        b->on_ground = true;
                        /* Standing on a fragile tile: remember it so the player
                         * step can start its crumble timer. */
                        if (t == HN_TILE_FRAGILE) {
                            b->fragile_tx = tx;
                            b->fragile_ty = ty;
                        }
                    }
                }
            }
            b->box.x = b->pos.x;
            b->box.y = b->pos.y;
            (void)t;
        }
    }
}

void hn_physics_step(hn_phys_ctx *ctx, hn_level *level,
                     const hn_entity_world *entities, float dt,
                     const hn_input_state *input) {
    if (!ctx || !level) return;

    hn_physbody *b = &ctx->body;
    /* Apply gravity (single constant shared across all states). gravity_dir
     * (from the trigger system) flips the world for gravity-troll levels;
     * guard against an uninitialised 0 so gravity never silently vanishes. */
    float gdir = (level && level->gravity_dir != 0.0f) ? level->gravity_dir : 1.0f;
    b->vel.y += HN_GRAVITY * dt * b->gravity_scale * gdir;
    if (b->vel.y >  HN_MAX_FALL_SPEED) b->vel.y =  HN_MAX_FALL_SPEED;
    if (b->vel.y < -HN_MAX_FALL_SPEED) b->vel.y = -HN_MAX_FALL_SPEED;

    /* Horizontal control */
    float want_dx = 0;
    if (input) {
        if (input->buttons_held & HN_BTN_LEFT)  want_dx -= HN_PHYS_MAX_RUN_SPEED;
        if (input->buttons_held & HN_BTN_RIGHT) want_dx += HN_PHYS_MAX_RUN_SPEED;
    }
    b->vel.x = hn_lerpf(b->vel.x, want_dx, hn_clampf(dt * 8.0f, 0.0f, 1.0f));

    /* Substep axis separately to avoid corner-jumping */
    int substeps = 1;
    if (fabsf(b->vel.x) > 200.0f || fabsf(b->vel.y) > 400.0f) substeps = MAX_SUBSTEPS;
    float sdt = dt / (float)substeps;
    for (int i = 0; i < substeps; ++i) {
        step_axis(ctx, level, true,  sdt);
        step_axis(ctx, level, false, sdt);
    }
    b->box.x = b->pos.x;
    b->box.y = b->pos.y;

    (void)entities;
}