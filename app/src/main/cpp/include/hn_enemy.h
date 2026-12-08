/*
 * hn_enemy.h
 * Enemy AI: walker, flyer, shooter. Tuned for low-end CPUs.
 */
#ifndef HEYNOOB_ENEMY_H
#define HEYNOOB_ENEMY_H

#include "hn_common.h"
#include "hn_entity.h"
#include "hn_level.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct hn_enemy_ai {
    float aggro_radius;
    float patrol_left;
    float patrol_right;
    float shoot_cooldown;
    float projectile_speed;
} hn_enemy_ai;

void hn_enemy_init_ai(hn_enemy_ai *ai);

/* Advance one enemy. Needs the level (gravity + floor/edge collision for
 * grounded enemies) and the entity world (shooters spawn projectiles). */
void hn_enemy_tick(hn_entity *e, hn_enemy_ai *ai, const hn_entity *player,
                   hn_level *level, hn_entity_world *ew, float dt);

/* Spawn a projectile travelling horizontally from (x,y) in `dir`. */
void hn_enemy_spawn_projectile(hn_entity_world *ew, hn_v2 pos, float dir, float speed);

/* Advance all active projectiles (movement + lifetime). */
void hn_projectile_tick(hn_entity *e, hn_level *level, float dt);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_ENEMY_H */