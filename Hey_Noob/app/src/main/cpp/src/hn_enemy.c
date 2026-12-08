/*
 * hn_enemy.c
 *
 * Walker, flyer, shooter + projectiles.
 *
 * Fixes vs. the earlier draft:
 *  - Walker chase REPLACES patrol movement (no double speed).
 *  - Grounded enemies (walker/shooter) get gravity + floor collision, and turn
 *    around at ledges/walls instead of floating off into the air.
 *  - Shooter actually fires projectiles on a cooldown when the player is in
 *    range and roughly on the same level.
 */
#include "hn_enemy.h"
#include "hn_entity.h"
#include "hn_math.h"
#include "hn_level.h"

#include <math.h>
#include <string.h>

#define ENEMY_GRAVITY     1400.0f
#define WALKER_SPEED      70.0f
#define WALKER_CHASE_MULT 1.6f
#define PROJECTILE_LIFE   3.0f

void hn_enemy_init_ai(hn_enemy_ai *ai) {
    ai->aggro_radius = 6.0f * HN_TILE_SIZE_PX;
    ai->patrol_left  = -3.0f * HN_TILE_SIZE_PX;
    ai->patrol_right =  3.0f * HN_TILE_SIZE_PX;
    ai->shoot_cooldown = 1.6f;
    ai->projectile_speed = 260.0f;
}

/* Is the tile at world (wx, wy) solid? */
static bool solid_at(hn_level *l, float wx, float wy) {
    int tx = (int)(wx / HN_TILE_SIZE_PX);
    int ty = (int)(wy / HN_TILE_SIZE_PX);
    uint8_t t = hn_level_get_tile(l, tx, ty);
    return t != HN_TILE_EMPTY && t != HN_TILE_HAZARD;
}

/* Apply gravity + snap the enemy onto the floor; report whether it's grounded
 * and whether there's ground ahead (for ledge turning). */
static void ground_move(hn_entity *e, hn_level *l, float dt) {
    e->vel.y += ENEMY_GRAVITY * dt;
    if (e->vel.y > 1400.0f) e->vel.y = 1400.0f;
    e->pos.y += e->vel.y * dt;

    float half_w = e->size.x * 0.5f;
    /* Feet sample point just below the entity. */
    float feet = e->pos.y + 1.0f;
    if (solid_at(l, e->pos.x, feet)) {
        /* Snap up to the top of the tile we're overlapping. */
        int ty = (int)(feet / HN_TILE_SIZE_PX);
        e->pos.y = (float)ty * HN_TILE_SIZE_PX;
        e->vel.y = 0;
        e->on_ground = true;
    } else {
        e->on_ground = false;
    }
    (void)half_w;
}

static void tick_walker(hn_entity *e, hn_enemy_ai *ai, const hn_entity *player,
                        hn_level *l, float dt) {
    e->anim_t += dt;
    if (e->anim_t > 0.4f) { e->anim_t -= 0.4f; e->anim = (uint8_t)((e->anim + 1) & 1); }

    float speed = WALKER_SPEED;
    /* Aggro: chase the player instead of patrolling (not in addition to). */
    bool chasing = false;
    if (player) {
        float dx = player->pos.x - e->pos.x;
        if (fabsf(dx) < ai->aggro_radius) {
            e->facing = dx > 0 ? 1.0f : -1.0f;
            speed *= WALKER_CHASE_MULT;
            chasing = true;
        }
    }
    if (!chasing) {
        /* Patrol between bounds around the spawn. */
        float base = e->spawn.x;
        if (e->pos.x < base + ai->patrol_left)  e->facing = 1.0f;
        if (e->pos.x > base + ai->patrol_right) e->facing = -1.0f;
    }

    /* Wall / ledge check ahead: turn around if a wall is in front or there's
     * no ground to step onto. */
    float ahead_x = e->pos.x + e->facing * (e->size.x * 0.5f + 2.0f);
    bool wall_ahead   = solid_at(l, ahead_x, e->pos.y - e->size.y * 0.5f);
    bool ground_ahead = solid_at(l, ahead_x, e->pos.y + HN_TILE_SIZE_PX * 0.5f);
    if (wall_ahead || (!ground_ahead && e->on_ground)) {
        e->facing = -e->facing;
    } else {
        e->pos.x += e->facing * speed * dt;
    }

    ground_move(e, l, dt);
    e->hitbox.x = e->pos.x - e->size.x * 0.5f;
    e->hitbox.y = e->pos.y - e->size.y;
}

static void tick_flyer(hn_entity *e, hn_enemy_ai *ai, const hn_entity *player, float dt) {
    /* Flyers ignore gravity; sine-wave hover + drift toward the player. */
    e->anim_t += dt;
    e->vel.y = sinf(e->anim_t * 4.0f) * 60.0f;
    if (player) {
        float dx = player->pos.x - e->pos.x;
        if (fabsf(dx) < ai->aggro_radius) e->facing = dx > 0 ? 1.0f : -1.0f;
    }
    e->pos.x += e->facing * HN_TILE_SIZE_PX * 1.4f * dt;
    e->pos.y += e->vel.y * dt;
    e->hitbox.x = e->pos.x - e->size.x * 0.5f;
    e->hitbox.y = e->pos.y - e->size.y;
}

static void tick_shooter(hn_entity *e, hn_enemy_ai *ai, const hn_entity *player,
                         hn_level *l, hn_entity_world *ew, float dt) {
    e->anim_t += dt;
    e->cooldown -= dt;
    if (player) {
        float dx = player->pos.x - e->pos.x;
        float dy = player->pos.y - e->pos.y;
        float dist = sqrtf(dx * dx + dy * dy);
        if (dist < ai->aggro_radius * 1.5f) {
            e->facing = dx > 0 ? 1.0f : -1.0f;
            /* Fire when roughly level with the player and off cooldown. */
            if (e->cooldown <= 0.0f && fabsf(dy) < HN_TILE_SIZE_PX * 2.0f) {
                hn_v2 muzzle = { e->pos.x + e->facing * e->size.x * 0.6f,
                                 e->pos.y - e->size.y * 0.5f };
                hn_enemy_spawn_projectile(ew, muzzle, e->facing, ai->projectile_speed);
                e->cooldown = ai->shoot_cooldown;
            }
        }
    }
    ground_move(e, l, dt);
    e->hitbox.x = e->pos.x - e->size.x * 0.5f;
    e->hitbox.y = e->pos.y - e->size.y;
}

void hn_enemy_tick(hn_entity *e, hn_enemy_ai *ai, const hn_entity *player,
                   hn_level *level, hn_entity_world *ew, float dt) {
    if (!e || e->state == HN_ESTATE_DEAD) return;
    switch (e->kind) {
        case HN_ENT_ENEMY_WALKER:  tick_walker(e, ai, player, level, dt); break;
        case HN_ENT_ENEMY_FLYER:   tick_flyer(e, ai, player, dt); break;
        case HN_ENT_ENEMY_SHOOTER: tick_shooter(e, ai, player, level, ew, dt); break;
        default: break;
    }
}

void hn_enemy_spawn_projectile(hn_entity_world *ew, hn_v2 pos, float dir, float speed) {
    if (!ew) return;
    hn_entity_desc d;
    memset(&d, 0, sizeof(d));
    d.kind = HN_ENT_PROJECTILE;
    d.pos = pos;
    d.size = hn_v2_make(HN_TILE_SIZE_PX * 0.35f, HN_TILE_SIZE_PX * 0.35f);
    if (hn_entity_spawn(ew, &d, pos) != HN_OK) return;
    hn_entity *p = &ew->pool[ew->count - 1];
    p->vel = hn_v2_make(dir * speed, 0.0f);
    p->facing = dir >= 0 ? 1.0f : -1.0f;
    p->timer = PROJECTILE_LIFE;
    p->gravity_scale = 0.0f;
    p->state = HN_ESTATE_ACTIVE;
}

void hn_projectile_tick(hn_entity *e, hn_level *level, float dt) {
    if (!e || e->state == HN_ESTATE_DEAD) return;
    e->timer -= dt;
    e->pos.x += e->vel.x * dt;
    e->pos.y += e->vel.y * dt;
    e->hitbox.x = e->pos.x - e->size.x * 0.5f;
    e->hitbox.y = e->pos.y - e->size.y * 0.5f;
    /* Despawn on lifetime end or when hitting solid terrain. */
    if (e->timer <= 0.0f || solid_at(level, e->pos.x, e->pos.y)) {
        e->state = HN_ESTATE_DEAD;
    }
}
