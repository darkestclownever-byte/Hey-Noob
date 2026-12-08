/*
 * hn_physics.h
 * 2D physics: AABB solver, gravity, jump, friction, conveyor, bounce, fragile.
 */
#ifndef HEYNOOB_PHYSICS_H
#define HEYNOOB_PHYSICS_H

#include "hn_common.h"
#include "hn_level.h"
#include "hn_entity.h"
#include "hn_input.h"

#ifdef __cplusplus
extern "C" {
#endif

#define HN_MAX_COLLISIONS 16
#define HN_PHYS_MAX_RUN_SPEED 220.0f

/* Single source of truth for gravity so every player state (normal, jump,
 * hurt, dying) falls at a consistent rate — no sudden "heavy/light" feel. */
#define HN_GRAVITY 1200.0f
#define HN_MAX_FALL_SPEED 1200.0f

typedef struct hn_physbody {
    hn_aabb box;
    hn_v2   pos;
    hn_v2   vel;
    bool    on_ground;
    bool    on_wall;
    bool    in_water;
    float   gravity_scale;
    /* Set by the solver when the body is resting on a FRAGILE tile this frame
     * (-1 when not). The player step uses this to start the crumble timer. */
    int32_t fragile_tx;
    int32_t fragile_ty;
} hn_physbody;

typedef struct hn_phys_hit {
    hn_aabb tile_box;
    hn_v2   normal;       /* points out of the surface */
    int32_t tx;
    int32_t ty;
    uint8_t tile;
    bool    resolved;
} hn_phys_hit;

typedef struct hn_phys_ctx {
    hn_physbody body;
    hn_phys_hit hits[HN_MAX_COLLISIONS];
    int32_t     hit_count;
} hn_phys_ctx;

void hn_physics_step(hn_phys_ctx *ctx,
                     hn_level *level,
                     const hn_entity_world *entities,
                     float dt,
                     const hn_input_state *input);

/* Static queries */
bool hn_physics_tile_solid(const hn_level *level, int32_t tx, int32_t ty);
bool hn_physics_aabb_intersects_solid(const hn_level *level, hn_aabb box);
bool hn_physics_aabb_intersects_any(const hn_level *level, hn_entity_world *ew, hn_aabb box, int32_t *hit_id);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_PHYSICS_H */