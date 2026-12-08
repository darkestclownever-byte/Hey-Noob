/*
 * hn_entity.h
 * Runtime entity system (player, enemies, traps, items).
 */
#ifndef HEYNOOB_ENTITY_H
#define HEYNOOB_ENTITY_H

#include "hn_common.h"
#include "hn_level.h"

#ifdef __cplusplus
extern "C" {
#endif

#define HN_ENTITY_CAP 256

typedef enum hn_entity_state {
    HN_ESTATE_IDLE = 0,
    HN_ESTATE_ACTIVE,
    HN_ESTATE_DYING,
    HN_ESTATE_DEAD,
    HN_ESTATE_TRIGGERED,
} hn_entity_state;

typedef struct hn_entity {
    hn_entity_kind  kind;
    hn_entity_state state;
    hn_v2 pos;
    hn_v2 vel;
    hn_v2 size;
    hn_aabb hitbox;
    hn_v2 spawn;
    uint32_t flags;
    int32_t id;

    /* Movement */
    float   speed;
    float   facing;       /* -1 left, +1 right */
    float   gravity_scale;
    int32_t hp;
    float   trigger_dist;

    /* Trap/enemy tunables */
    float   timer;
    float   cooldown;
    float   activation_t;
    bool    active;
    bool    on_ground;

    /* Render hint */
    uint8_t palette;      /* sprite variant */
    uint8_t anim;
    float   anim_t;

    /* Data-driven trigger config (copied from the level entity desc). */
    hn_emit  emit;
    hn_react react;
} hn_entity;

typedef struct hn_entity_world {
    hn_entity *pool;
    int32_t    count;
    int32_t    cap;
    uint32_t   next_id;
} hn_entity_world;

hn_result hn_entity_world_init(hn_entity_world *w, int32_t cap);
void      hn_entity_world_clear(hn_entity_world *w);
hn_result hn_entity_spawn(hn_entity_world *w, const hn_entity_desc *d, hn_v2 at);
hn_entity *hn_entity_get(hn_entity_world *w, int32_t id);
hn_entity *hn_entity_by_index(hn_entity_world *w, int32_t idx);
void      hn_entity_kill(hn_entity_world *w, int32_t id);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_ENTITY_H */