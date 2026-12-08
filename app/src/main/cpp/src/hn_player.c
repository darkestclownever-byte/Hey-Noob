/*
 * hn_player.c
 *
 * Player controller: variable-height jump, dash, double-jump (unlocked higher),
 * coyote time, jump buffering, hurt/death, checkpoint respawn.
 */
#include "hn_player.h"
#include "hn_physics.h"
#include "hn_collision.h"
#include "hn_trap.h"
#include "hn_enemy.h"
#include "hn_level.h"
#include "hn_stats.h"
#include "hn_achievements.h"
#include "hn_math.h"
#include "hn_game.h"   /* hn_game_emit_sound + HN_SND_* */

#include <math.h>
#include <string.h>

/* Movement sensitivity multiplier (0.5..2.0), set from settings. */
static float g_sensitivity = 1.0f;
void hn_player_set_sensitivity(float s) {
    g_sensitivity = s < 0.3f ? 0.3f : (s > 2.5f ? 2.5f : s);
}

void hn_player_init(hn_player *p, hn_v2 spawn) {
    memset(p, 0, sizeof(*p));
    p->spawn = spawn;
    p->facing = 1.0f;
    p->state = HN_PST_IDLE;
    p->body.gravity_scale = 1.0f;
    hn_player_respawn(p);
    hn_checkpoint_reset(&p->cp, spawn);
}

void hn_player_respawn(hn_player *p) {
    hn_v2 at = p->cp.has_checkpoint ? p->cp.pos : p->spawn;
    /* Position center at spawn, feet at spawn.y */
    hn_v2 box_pos = hn_v2_make(at.x - HN_TILE_SIZE_PX * 0.35f,
                               at.y - HN_TILE_SIZE_PX * 0.85f);
    p->body.box = hn_aabb_make(box_pos.x, box_pos.y,
                               HN_TILE_SIZE_PX * 0.7f, HN_TILE_SIZE_PX * 0.85f);
    p->body.pos = box_pos;
    p->body.vel = hn_v2_make(0, 0);
    p->body.on_ground = false;
    p->body.on_wall = false;
    p->body.fragile_tx = -1;
    p->body.fragile_ty = -1;
    p->state = HN_PST_IDLE;
    p->facing = p->cp.has_checkpoint ? p->cp.facing : 1.0f;
    p->jumps_used = 0;
    p->dash_t = 0;
    p->hurt_t = 0;
    p->invuln_t = 0.6f;
    p->coyote_t = 0;
    p->jump_buffer_t = 0;
    p->fragile_tx = -1;
    p->fragile_ty = -1;
    p->fragile_t = 0;
}

static void check_tile_hazard(hn_player *p, hn_level *l) {
    /* Scan every tile the player's body overlaps (with a small inset so you
     * don't die from merely brushing a corner). ANY hazard tile = death — the
     * player can touch spikes from the side, above or below, not just underfoot. */
    hn_aabb b = p->body.box;
    float inset = 3.0f;
    int32_t tx0 = (int32_t)((b.x + inset) / HN_TILE_SIZE_PX);
    int32_t ty0 = (int32_t)((b.y + inset) / HN_TILE_SIZE_PX);
    int32_t tx1 = (int32_t)((b.x + b.w - inset) / HN_TILE_SIZE_PX);
    int32_t ty1 = (int32_t)((b.y + b.h - inset) / HN_TILE_SIZE_PX);

    bool touched_hazard = false;
    for (int32_t ty = ty0; ty <= ty1 && !touched_hazard; ++ty) {
        for (int32_t tx = tx0; tx <= tx1; ++tx) {
            if (hn_level_get_tile(l, tx, ty) == HN_TILE_HAZARD) {
                touched_hazard = true;
                break;
            }
        }
    }

    if (touched_hazard && p->invuln_t <= 0.0f) {
        p->state = HN_PST_DYING;
        p->hurt_t = 0.8f;
        p->deaths++;
        hn_game_emit_sound(HN_SND_DEATH);
    }
    /* (Fragile-tile crumbling is handled in the physics step via
     * body.fragile_tx/ty, not here.) */
}

static void check_entity_interactions(hn_player *p, hn_entity_world *ew) {
    for (int i = 0; i < ew->count; ++i) {
        hn_entity *e = &ew->pool[i];
        if (!e || e->state == HN_ESTATE_DEAD) continue;
        if (!hn_aabb_overlap(p->body.box, e->hitbox)) continue;

        switch (e->kind) {
            case HN_ENT_CHECKPOINT:
                if (!e->active) {  /* first activation only */
                    hn_checkpoint_set(&p->cp, p->body.pos, p->facing);
                    e->state = HN_ESTATE_TRIGGERED;
                    e->active = true;
                    hn_game_emit_sound(HN_SND_CHECKPOINT);
                }
                break;
            case HN_ENT_COIN:
                p->level_coins++;
                e->state = HN_ESTATE_DEAD;
                hn_stats_record_coin();
                hn_game_emit_sound(HN_SND_COIN);
                break;
            case HN_ENT_EXIT_REAL:
                p->state = HN_PST_WIN;
                hn_game_emit_sound(HN_SND_VICTORY);
                break;
            case HN_ENT_EXIT_FAKE:
                if (p->invuln_t <= 0.0f) {
                    p->state = HN_PST_DYING;
                    p->hurt_t = 0.8f;
                    p->deaths++;
                    hn_stats_record_fake_exit();
                    hn_game_emit_sound(HN_SND_DEATH);
                }
                break;
            case HN_ENT_ENEMY_WALKER:
            case HN_ENT_ENEMY_FLYER:
            case HN_ENT_ENEMY_SHOOTER:
                /* Bounce-on-head: if player is falling and above the enemy. */
                if (p->body.vel.y > 0 &&
                    p->body.pos.y + p->body.box.h <= e->hitbox.y + e->hitbox.h * 0.5f) {
                    p->body.vel.y = -HN_PLAYER_JUMP_VEL * 0.6f;
                    e->state = HN_ESTATE_DYING;
                    hn_stats_record_jump();
                } else if (p->invuln_t <= 0.0f) {
                    p->state = HN_PST_HURT;
                    p->hurt_t = 0.4f;
                    p->deaths++;
                    p->invuln_t = 1.0f;
                    hn_game_emit_sound(HN_SND_DEATH);
                }
                break;
            case HN_ENT_TRAP_SURPRISE:
                if (p->invuln_t <= 0.0f) {
                    p->state = HN_PST_DYING;
                    p->hurt_t = 0.8f;
                    p->deaths++;
                    e->state = HN_ESTATE_TRIGGERED;
                    hn_stats_record_hidden_trap();
                    hn_game_emit_sound(HN_SND_DEATH);
                }
                break;
            case HN_ENT_PROJECTILE:
                /* Shooter bullet: hurts, then despawns. */
                if (p->invuln_t <= 0.0f) {
                    p->state = HN_PST_DYING;
                    p->hurt_t = 0.8f;
                    p->deaths++;
                    hn_game_emit_sound(HN_SND_DEATH);
                }
                e->state = HN_ESTATE_DEAD;
                break;
            case HN_ENT_TRAP_LASER:
            case HN_ENT_TRAP_CRUSH:
                /* Deadly only during the active (firing/slamming) window. */
                if (e->active && p->invuln_t <= 0.0f) {
                    p->state = HN_PST_DYING;
                    p->hurt_t = 0.8f;
                    p->deaths++;
                    hn_game_emit_sound(HN_SND_DEATH);
                }
                break;
            case HN_ENT_TRAP_DROP:
                /* Deadly once it has been triggered and is falling/landed. */
                if (e->active && p->invuln_t <= 0.0f) {
                    p->state = HN_PST_DYING;
                    p->hurt_t = 0.8f;
                    p->deaths++;
                    hn_game_emit_sound(HN_SND_DEATH);
                }
                break;
            default: break;
        }
    }
}

void hn_player_step(hn_player *p, const hn_input_state *in, hn_level *l,
                    hn_entity_world *ew, float dt) {
    if (!p || !l) return;

    /* Death animation: a little hop, then fall using the SAME gravity as normal
     * play (no sudden "lighter" feel). Collision is skipped so the corpse can
     * drop off-screen; respawn triggers when the timer ends. */
    if (p->state == HN_PST_DYING) {
        p->hurt_t -= dt;
        p->body.vel.y += HN_GRAVITY * dt;
        if (p->body.vel.y > HN_MAX_FALL_SPEED) p->body.vel.y = HN_MAX_FALL_SPEED;
        p->body.pos.y += p->body.vel.y * dt;
        p->body.box.y = p->body.pos.y;
        p->invuln_t = fmaxf(0.0f, p->invuln_t - dt);
        if (p->hurt_t <= 0.0f) {
            hn_player_respawn(p);
        }
        return;
    }

    /* Horizontal intent this frame; also used later for state sync. */
    float want = 0.0f;

    /* Hurt flow (stunned, no control). Do NOT move the body here — the shared
     * physics step below applies gravity + collision exactly once, so the
     * player never double-falls or phases through the floor. We only bleed off
     * horizontal speed and count down the stun. */
    if (p->state == HN_PST_HURT) {
        p->hurt_t -= dt;
        p->body.vel.x *= 0.9f;
        /* invuln_t is decremented once at the end of this function — not here,
         * or it would tick down at double rate. */
        if (p->hurt_t <= 0.0f) p->state = HN_PST_FALL;
    } else {
        /* Movement (scaled by sensitivity) */
        if (in) {
            if (in->buttons_held & HN_BTN_LEFT)  want -= HN_PLAYER_MAX_SPEED * g_sensitivity;
            if (in->buttons_held & HN_BTN_RIGHT) want += HN_PLAYER_MAX_SPEED * g_sensitivity;
        }
        p->body.vel.x = hn_lerpf(p->body.vel.x, want, hn_clampf(dt * 10.0f, 0.0f, 1.0f));
        if (want > 0.01f) p->facing = 1;
        else if (want < -0.01f) p->facing = -1;

        /* Jump / variable height */
        bool jump_pressed = in && (in->buttons_pressed & HN_BTN_JUMP);
        if (jump_pressed) p->jump_buffer_t = 0.15f;
        p->jump_buffer_t = fmaxf(0.0f, p->jump_buffer_t - dt);
        if (p->body.on_ground) { p->coyote_t = 0.12f; p->jumps_used = 0; }
        else                   { p->coyote_t = fmaxf(0.0f, p->coyote_t - dt); }

        if (p->jump_buffer_t > 0.0f &&
            (p->coyote_t > 0.0f || p->jumps_used < HN_PLAYER_MAX_JUMPS)) {
            p->body.vel.y = -HN_PLAYER_JUMP_VEL * (p->jumps_used == 0 ? 1.0f : 0.85f);
            p->body.on_ground = false;
            p->jump_buffer_t = 0;
            p->coyote_t = 0;
            p->jumps_used++;
            p->state = HN_PST_JUMP;
            hn_stats_record_jump();
            hn_game_emit_sound(HN_SND_JUMP);
        }

        /* Variable height release: letting go of jump early trims the ascent,
         * but we CLAMP to a usable minimum (never repeatedly halve). A very
         * quick tap — common while you're also holding forward — used to get
         * cut to a tiny dead hop that felt like "jump didn't work". Now a tap
         * always yields at least ~55% of full jump height: an unmistakable jump. */
        if (in && !(in->buttons_held & HN_BTN_JUMP)) {
            float min_rise = -HN_PLAYER_JUMP_VEL * 0.55f;
            if (p->body.vel.y < min_rise) p->body.vel.y = min_rise;
        }

        /* Dash */
        if (in && (in->buttons_pressed & HN_BTN_DASH) && p->dash_t <= 0.0f) {
            p->body.vel.x = HN_PLAYER_DASH_SPEED * (in->buttons_held & HN_BTN_LEFT ? -1 : 1);
            if (!(in->buttons_held & (HN_BTN_LEFT|HN_BTN_RIGHT))) p->body.vel.x = HN_PLAYER_DASH_SPEED * p->facing;
            p->dash_t = HN_PLAYER_DASH_TIME;
            p->invuln_t = fmaxf(p->invuln_t, 0.1f);
            hn_stats_record_dash();
        }
        if (p->dash_t > 0.0f) p->dash_t = fmaxf(0.0f, p->dash_t - dt);
    }

    /* Gravity + collision step. During HURT the player has no control, so we
     * pass no input (physics still applies gravity + collision once). */
    hn_phys_ctx pc;
    pc.body = p->body;
    pc.hit_count = 0;
    hn_physics_step(&pc, l, ew, dt, (p->state == HN_PST_HURT) ? NULL : in);
    p->body = pc.body;

    /* Fragile floor: touching one ARMS it. Once armed the crumble timer keeps
     * ticking whether or not the player is still standing on it — so hopping on
     * and off doesn't cancel the break (fixes the "touch + jump" exploit). */
    if (p->fragile_tx < 0 && p->body.fragile_tx >= 0) {
        /* Newly armed. */
        p->fragile_tx = p->body.fragile_tx;
        p->fragile_ty = p->body.fragile_ty;
        p->fragile_t  = 0.35f;
    }
    if (p->fragile_tx >= 0) {
        p->fragile_t -= dt;
        if (p->fragile_t <= 0.0f) {
            hn_level_set_tile(l, p->fragile_tx, p->fragile_ty, HN_TILE_EMPTY);
            p->fragile_tx = -1;
            p->fragile_ty = -1;
        }
    }

    /* Fell off the bottom of the level -> death. */
    float level_bottom = (float)(l->tile_h * HN_TILE_SIZE_PX) + 2.0f * HN_TILE_SIZE_PX;
    if (p->body.pos.y > level_bottom && p->state != HN_PST_WIN) {
        p->state = HN_PST_DYING;
        p->hurt_t = 0.6f;
        p->deaths++;
        hn_game_emit_sound(HN_SND_DEATH);
        return;
    }

    /* Gameplay checks (skip if already won this frame). */
    if (p->state != HN_PST_WIN) {
        check_tile_hazard(p, l);
        check_entity_interactions(p, ew);
    }

    /* State sync */
    if (p->state == HN_PST_WIN || p->state == HN_PST_DYING) { /* keep */ }
    else if (p->state == HN_PST_HURT) { /* keep */ }
    else if (p->body.on_ground) p->state = want != 0 ? HN_PST_RUN : HN_PST_IDLE;
    else if (p->body.vel.y < 0) p->state = HN_PST_JUMP;
    else                        p->state = HN_PST_FALL;

    p->invuln_t = fmaxf(0.0f, p->invuln_t - dt);
}

bool hn_player_is_dead(const hn_player *p) { return p && p->state == HN_PST_DYING; }
bool hn_player_has_won(const hn_player *p) { return p && p->state == HN_PST_WIN; }