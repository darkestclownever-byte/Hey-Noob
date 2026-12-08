/*
 * hn_trap.c
 */
#include "hn_trap.h"
#include "hn_math.h"

#include <math.h>

void hn_trap_init(hn_trap_state *t) {
    t->phase = HN_TRAP_HIDDEN;
    t->timer = 0.0f;
    t->telegraph_dur = 0.6f;
    t->active_dur    = 0.4f;
    t->cooldown_dur  = 1.5f;
    t->revealed = false;
}

void hn_trap_tick(hn_trap_state *t, float dt, float scale) {
    t->timer += dt;
    switch (t->phase) {
        case HN_TRAP_HIDDEN:
            if (t->revealed) { t->phase = HN_TRAP_TELEGRAPH; t->timer = 0; }
            break;
        case HN_TRAP_TELEGRAPH:
            if (t->timer >= t->telegraph_dur * scale) {
                t->phase = HN_TRAP_ACTIVE; t->timer = 0;
            }
            break;
        case HN_TRAP_ACTIVE:
            if (t->timer >= t->active_dur) {
                t->phase = HN_TRAP_COOLDOWN; t->timer = 0;
            }
            break;
        case HN_TRAP_COOLDOWN:
            if (t->timer >= t->cooldown_dur / scale) {
                t->phase = HN_TRAP_HIDDEN; t->timer = 0;
                t->revealed = true;
            }
            break;
    }
}

bool hn_trap_is_fake_exit(hn_entity *e) {
    return e && e->kind == HN_ENT_EXIT_FAKE;
}

/* --- Entity-driven traps ------------------------------------------------- */

#define LASER_LEN   (6.0f * HN_TILE_SIZE_PX)   /* beam length downward  */
#define LASER_WIDTH (HN_TILE_SIZE_PX * 0.5f)
#define CRUSH_LEN   (5.0f * HN_TILE_SIZE_PX)   /* crusher travel        */
#define DROP_SPEED  520.0f

static void tick_laser(hn_entity *e, float dt) {
    /* Cycle: charge (safe, telegraph) -> fire (deadly) -> cooldown. */
    e->timer += dt;
    float charge = 0.9f, fire = 0.55f, cool = 1.1f;
    float period = charge + fire + cool;
    float t = fmodf(e->timer, period);
    e->active = (t >= charge && t < charge + fire);
    /* Vertical beam below the emitter. */
    e->hitbox = hn_aabb_make(e->pos.x - LASER_WIDTH * 0.5f, e->pos.y,
                             LASER_WIDTH, LASER_LEN);
    e->anim_t = t / period;  /* render hint: 0..1 through the cycle */
}

static void tick_crush(hn_entity *e, float dt) {
    /* Slam down, pause, retract. Deadly while descending or slammed. */
    e->timer += dt;
    float wait = 1.0f, down = 0.35f, hold = 0.4f, up = 0.9f;
    float period = wait + down + hold + up;
    float t = fmodf(e->timer, period);
    float offset;
    if (t < wait)                 { offset = 0.0f;                 e->active = false; }
    else if (t < wait + down)     { offset = (t - wait) / down * CRUSH_LEN; e->active = true; }
    else if (t < wait + down + hold) { offset = CRUSH_LEN;         e->active = true; }
    else                          { offset = (1.0f - (t - wait - down - hold) / up) * CRUSH_LEN; e->active = false; }
    float top = e->spawn.y + offset;
    e->pos.y = top;
    e->hitbox = hn_aabb_make(e->pos.x - e->size.x * 0.5f, top,
                             e->size.x, e->size.y);
}

static void tick_drop(hn_entity *e, const hn_entity *player, hn_level *l, float dt) {
    /* Armed until the player walks under it, then falls. Resets after landing. */
    if (!e->active) {
        if (player) {
            float dx = fabsf(player->pos.x - e->pos.x);
            if (dx < HN_TILE_SIZE_PX * 0.8f && player->pos.y > e->pos.y) {
                e->active = true;          /* trigger */
                e->vel.y = 0.0f;
            }
        }
        e->hitbox = hn_aabb_make(e->pos.x - e->size.x * 0.5f, e->pos.y,
                                 e->size.x, e->size.y);
        return;
    }
    /* Falling. */
    e->vel.y += DROP_SPEED * dt;
    e->pos.y += e->vel.y * dt;
    e->hitbox = hn_aabb_make(e->pos.x - e->size.x * 0.5f, e->pos.y,
                             e->size.x, e->size.y);
    /* Landed on solid ground -> rest (still hurts on contact for a moment). */
    int tx = (int)(e->pos.x / HN_TILE_SIZE_PX);
    int ty = (int)((e->pos.y + e->size.y) / HN_TILE_SIZE_PX);
    uint8_t t = hn_level_get_tile(l, tx, ty);
    if (t != HN_TILE_EMPTY && t != HN_TILE_HAZARD) {
        e->timer += dt;
        if (e->timer > 2.0f) {             /* re-arm at original position */
            e->pos = e->spawn;
            e->vel.y = 0.0f;
            e->active = false;
            e->timer = 0.0f;
        }
    }
}

void hn_trap_entity_tick(hn_entity *e, const hn_entity *player, hn_level *l, float dt) {
    if (!e || e->state == HN_ESTATE_DEAD) return;
    switch (e->kind) {
        case HN_ENT_TRAP_LASER: tick_laser(e, dt); break;
        case HN_ENT_TRAP_CRUSH: tick_crush(e, dt); break;
        case HN_ENT_TRAP_DROP:  tick_drop(e, player, l, dt); break;
        default: break;
    }
}