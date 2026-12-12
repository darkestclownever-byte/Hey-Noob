/*
 * hn_game.c
 */
#include "hn_game.h"
#include "hn_alloc.h"
#include "hn_log.h"
#include "hn_save.h"
#include "hn_enemy.h"
#include "hn_trap.h"
#include "hn_logic.h"
#include "hn_achievements.h"
#include "hn_stats.h"
#include "hn_timer.h"
#include "hn_math.h"

#include <stdlib.h>
#include <string.h>
#include <math.h>

#define TAG "game"

static hn_game g_game;
static bool    g_inited = false;

hn_game *hn_game_instance(void) { return &g_game; }

void hn_game_emit_sound(uint32_t id) {
    /* Enqueue; drop if the (tiny) queue is full — never overwrite. */
    int32_t next = (g_game.sound_tail + 1) % (int32_t)HN_ARRAY_LEN(g_game.sound_queue);
    if (next == g_game.sound_head) return;   /* full */
    g_game.sound_queue[g_game.sound_tail] = (uint8_t)id;
    g_game.sound_tail = next;
}

/* Pop one queued sound id (0 if none). Called from JNI once per drained event. */
int32_t hn_game_pop_sound(void) {
    if (g_game.sound_head == g_game.sound_tail) return 0;
    uint8_t id = g_game.sound_queue[g_game.sound_head];
    g_game.sound_head = (g_game.sound_head + 1) % (int32_t)HN_ARRAY_LEN(g_game.sound_queue);
    return id;
}

static const hn_settings k_defaults = {
    .music_volume = 0.8f,
    .sfx_volume = 0.9f,
    .haptics = true,
    .difficulty = HN_DIFF_NORMAL,
    .quality = 1,
    .tilt_enabled = false,
    .colorblind_safe = false,
};

hn_result hn_game_init(hn_settings s) {
    if (g_inited) return HN_OK;
    memset(&g_game, 0, sizeof(g_game));
    g_game.settings = s.difficulty == 0 && s.music_volume == 0
                      ? k_defaults : s;
    hn_entity_world_init(&g_game.entities, HN_ENTITY_CAP);
    hn_timer_init(&g_game.timer);
    hn_camera_init(&g_game.camera, 1080.0f, 1920.0f); /* placeholder, set by JNI */
    g_game.state = HN_GS_BOOT;
    g_game.frame = 0;
    hn_achievements_init();
    hn_stats_init();
    hn_save_load(NULL); /* best-effort, may fail */
    g_inited = true;
    return HN_OK;
}

void hn_game_shutdown(void) {
    if (!g_inited) return;
    hn_game_unload_level();
    hn_achievements_shutdown();
    hn_stats_shutdown();
    g_inited = false;
}

/* Shared: after a level's tiles + entity descriptors are populated, spawn the
 * runtime entities, position the player, reset camera + timer. */
static hn_result finalize_level(int32_t level_id) {
    hn_v2 player_spawn = g_game.level->spawn;
    for (int i = 0; i < g_game.level->entity_count; ++i) {
        const hn_entity_desc *d = &g_game.level->entities[i];
        hn_v2 at = d->pos;
        if (d->kind == HN_ENT_PLAYER_SPAWN) {
            player_spawn = at;
            continue;
        }
        hn_entity_spawn(&g_game.entities, d, at);
    }

    hn_player_init(&g_game.player, player_spawn);
    /* Reset the trigger system once entities exist (fresh attempt = fresh
     * channel state, gravity, and per-emitter scratch). */
    hn_logic_reset(g_game.level, &g_game.entities);
    /* Visible world area matches the software renderer in landscape
     * (fits ~11 tiles tall, ~19 tiles wide at 854x480 internal resolution). */
    hn_camera_init(&g_game.camera, 626.0f, 352.0f);
    hn_camera_set_target(&g_game.camera, player_spawn);
    /* Fresh attempt = fresh trail, so it doesn't jump from wherever the
     * previous attempt ended. trail_id itself (which cosmetic is equipped)
     * is untouched -- same as skin_id/hat_id/theme_id. */
    g_game.trail_head = 0;
    g_game.trail_filled = 0;
    g_game.trail_sample_counter = 0;

    g_game.current_level_id = level_id;
    g_game.ad_extra_lives_granted = 0;
    g_game.state = HN_GS_PLAYING;
    hn_timer_reset(&g_game.timer);
    return HN_OK;
}

hn_result hn_game_load_level(int32_t level_id) {
    return hn_game_load_level_seed(level_id, (uint32_t)level_id * 2654435761u);
}

hn_result hn_game_load_level_seed(int32_t level_id, uint32_t seed) {
    if (!g_inited) return HN_E_INVALID;
    hn_game_unload_level();

    hn_level_alloc(&g_game.level);
    hn_result r = hn_level_generate(g_game.level, seed,
                                   g_game.settings.difficulty);
    if (r != HN_OK) return r;
    return finalize_level(level_id);
}

hn_result hn_game_load_level_json(int32_t level_id, const char *json, size_t json_len) {
    if (!g_inited) return HN_E_INVALID;
    if (!json || json_len == 0) {
        /* No JSON provided: fall back to deterministic generation. */
        return hn_game_load_level_seed(level_id, (uint32_t)level_id * 2654435761u);
    }
    hn_game_unload_level();

    hn_level_alloc(&g_game.level);
    hn_result r = hn_level_from_json(g_game.level, json, json_len);
    if (r != HN_OK) {
        HN_LOGW(TAG, "level %d JSON parse failed (%s); generating",
                level_id, hn_result_str(r));
        hn_level_free(g_game.level);
        g_game.level = NULL;
        return hn_game_load_level_seed(level_id, (uint32_t)level_id * 2654435761u);
    }
    return finalize_level(level_id);
}

void hn_game_unload_level(void) {
    if (g_game.level) {
        hn_level_free(g_game.level);
        g_game.level = NULL;
    }
    hn_entity_world_clear(&g_game.entities);
}

void hn_game_pause(void)   { g_game.state = HN_GS_PAUSED; hn_timer_pause(&g_game.timer, true); }
void hn_game_resume(void)  { g_game.state = HN_GS_PLAYING; hn_timer_pause(&g_game.timer, false); }
bool hn_game_grant_extra_life(void) {
    if (!g_inited || !g_game.level || g_game.state != HN_GS_GAMEOVER ||
        g_game.player.deaths <= 0 ||
        g_game.ad_extra_lives_granted >= HN_MAX_AD_EXTRA_LIVES) {
        return false;
    }

    /* GAMEOVER is entered on the same frame as the final death, so the usual
     * death animation/respawn path is no longer stepped. Rewind the native
     * attempt count and explicitly restore the player at their checkpoint. */
    g_game.ad_extra_lives_granted++;
    g_game.player.deaths--;
    hn_player_respawn(&g_game.player);
    g_game.state = HN_GS_PLAYING;
    hn_timer_pause(&g_game.timer, false);
    g_game.render_needed = true;
    return true;
}

uint32_t hn_game_extra_lives_remaining(const hn_game *g) {
    if (!g || g->ad_extra_lives_granted >= HN_MAX_AD_EXTRA_LIVES) return 0;
    return HN_MAX_AD_EXTRA_LIVES - g->ad_extra_lives_granted;
}
void hn_game_restart_level(void) {
    int32_t lid = g_game.current_level_id;
    uint32_t seed = (uint32_t)lid * 2654435761u;
    hn_game_load_level_seed(lid, seed);
}

void hn_game_set_input(const hn_input_state *in) {
    if (in) g_game.input = *in;
}

static void tick_ai(float dt) {
    /* Player entity ref for aggro. */
    const hn_entity *player = NULL;
    /* For now we use a minimal "player" pseudo-entity constructed in place. */
    hn_entity p;
    memset(&p, 0, sizeof(p));
    p.kind = HN_ENT_PLAYER_SPAWN;
    p.pos = hn_v2_make(g_game.player.body.pos.x + g_game.player.body.box.w * 0.5f,
                       g_game.player.body.pos.y);
    p.hitbox = g_game.player.body.box;
    player = &p;

    hn_enemy_ai ai;
    hn_enemy_init_ai(&ai);
    for (int i = 0; i < g_game.entities.count; ++i) {
        hn_entity *e = &g_game.entities.pool[i];
        if (e->state == HN_ESTATE_DEAD) continue;
        switch (e->kind) {
            case HN_ENT_ENEMY_WALKER:
            case HN_ENT_ENEMY_FLYER:
            case HN_ENT_ENEMY_SHOOTER:
                hn_enemy_tick(e, &ai, player, g_game.level, &g_game.entities, dt);
                break;
            case HN_ENT_PROJECTILE:
                hn_projectile_tick(e, g_game.level, dt);
                break;
            case HN_ENT_TRAP_DROP:
            case HN_ENT_TRAP_LASER:
            case HN_ENT_TRAP_CRUSH:
                hn_trap_entity_tick(e, player, g_game.level, dt);
                break;
            default: break;
        }
    }
}

void hn_game_update(float dt) {
    if (!g_inited) return;
    if (g_game.state == HN_GS_PAUSED) return;

    /* Smooth dt */
    if (dt <= 0.0f || dt > 0.1f) dt = 1.0f / 60.0f;
    g_game.dt = dt;
    hn_timer_tick(&g_game.timer);

    if (g_game.state == HN_GS_PLAYING && g_game.level) {
        /* Input (held + press/release edges) is set each frame from the Java
         * side via hn_native_set_buttons; don't wipe the edges here. */
        g_game.frame++;
        /* Trigger system first: emitters/reactions set tile solidity + gravity
         * for THIS frame before the player physics reads them. Uses the player
         * box from the previous frame (standard 1-frame logic latency). */
        hn_logic_out lout;
        bool p_jumping = (g_game.player.state == HN_PST_JUMP);
        bool p_moving  = (fabsf(g_game.player.body.vel.x) > 40.0f);
        hn_logic_step(g_game.level, &g_game.entities,
                      g_game.player.body.box,
                      hn_player_has_won(&g_game.player),
                      p_jumping, p_moving,
                      (float)g_game.timer.elapsed_ms / 1000.0f, dt, &lout);
        /* Carry out the effects the logic requested (it can't touch the player,
         * camera or sound queue directly). */
        if (lout.kill_player && g_game.player.invuln_t <= 0.0f &&
            g_game.player.state != HN_PST_DYING) {
            g_game.player.state = HN_PST_DYING;
            g_game.player.hurt_t = 0.8f;
            g_game.player.deaths++;
            hn_game_emit_sound(HN_SND_DEATH);
        }
        if (lout.shake_amp > 0.0f)
            hn_camera_shake(&g_game.camera, lout.shake_amp, 0.3f);
        if (lout.sound_id > 0)
            hn_game_emit_sound((uint32_t)lout.sound_id);
        hn_player_step(&g_game.player, &g_game.input, g_game.level, &g_game.entities, dt);
        tick_ai(dt);

        hn_v2 target = hn_v2_make(g_game.player.body.pos.x + g_game.player.body.box.w * 0.5f,
                                   g_game.player.body.pos.y + g_game.player.body.box.h * 0.5f);
        hn_camera_set_target(&g_game.camera, target);
        hn_camera_update(&g_game.camera, dt);

        /* Die-retry model: death is handled inside the player step (respawn at
         * checkpoint + death counter). We do NOT flip to a game-over screen on
         * every death. Victory requires actually reaching the real exit, with a
         * short grace period so a level can never "instantly" complete. */
        if (hn_player_has_won(&g_game.player) && g_game.timer.elapsed_ms > 250) {
            g_game.state = HN_GS_VICTORY;
            hn_stats_record_attempt(g_game.current_level_id, true,
                                    (uint32_t)g_game.timer.elapsed_ms,
                                    (uint32_t)g_game.player.deaths);
        } else if (hn_player_has_won(&g_game.player)) {
            /* Won too early (spawn overlap / glitch): reset to a live state. */
            g_game.player.state = HN_PST_IDLE;
        }

        /* 3-attempts rule: after HN_MAX_ATTEMPTS deaths on this level it's game
         * over (the UI sends the player back to level selection). */
        if (g_game.player.deaths >= HN_MAX_ATTEMPTS) {
            g_game.state = HN_GS_GAMEOVER;
        }
        g_game.render_needed = true;
    }
}

void hn_game_request_render(void) { g_game.render_needed = true; }
bool hn_game_render_pending(void)  { return g_game.render_needed; }

uint32_t hn_game_deaths(const hn_game *g)    { return g ? (uint32_t)g->player.deaths : 0; }
uint32_t hn_game_coins(const hn_game *g)      { return g ? (uint32_t)g->player.level_coins : 0; }
void     hn_game_set_skin(hn_game *g, int32_t skin_id) { if (g) g->skin_id = skin_id; }
void     hn_game_set_theme(hn_game *g, int32_t theme_id) { if (g) g->theme_id = theme_id; }
void     hn_game_set_hat(hn_game *g, int32_t hat_id) { if (g) g->hat_id = hat_id; }
void     hn_game_set_trail(hn_game *g, int32_t trail_id) { if (g) g->trail_id = trail_id; }
uint32_t hn_game_time_ms(const hn_game *g)    { return g ? (uint32_t)g->timer.elapsed_ms : 0; }
int32_t  hn_game_current_level(const hn_game *g) { return g ? g->current_level_id : 0; }