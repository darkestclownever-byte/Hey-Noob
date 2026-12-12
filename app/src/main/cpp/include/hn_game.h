/*
 * hn_game.h
 * High-level game state, run loop, configuration.
 */
#ifndef HEYNOOB_GAME_H
#define HEYNOOB_GAME_H

#include "hn_common.h"
#include "hn_level.h"
#include "hn_entity.h"
#include "hn_player.h"
#include "hn_camera.h"
#include "hn_input.h"
#include "hn_timer.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef enum hn_game_state {
    HN_GS_BOOT = 0,
    HN_GS_MENU,
    HN_GS_LOADING,
    HN_GS_PLAYING,
    HN_GS_PAUSED,
    HN_GS_GAMEOVER,
    HN_GS_VICTORY,
    HN_GS_CREDITS,
    HN_GS_SHUTDOWN,
} hn_game_state;

typedef enum hn_difficulty {
    HN_DIFF_EASY = 0,
    HN_DIFF_NORMAL = 1,
    HN_DIFF_HARD = 2,
    HN_DIFF_NIGHTMARE = 3,
} hn_difficulty;

typedef struct hn_settings {
    float music_volume;
    float sfx_volume;
    bool  haptics;
    hn_difficulty difficulty;
    int   quality;            /* 0..2 (low..high) */
    bool  tilt_enabled;
    bool  colorblind_safe;
} hn_settings;

/* Number of sampled positions kept for the cosmetic trail effect. */
#define HN_TRAIL_HISTORY 8

typedef struct hn_game {
    hn_game_state  state;
    hn_settings    settings;
    hn_level      *level;          /* owned */
    hn_entity_world entities;
    hn_player      player;
    hn_camera      camera;
    hn_input_state input;
    hn_timer       timer;
    uint64_t       frame;
    float          dt;             /* smoothed */
    int32_t        current_level_id;
    uint32_t       ad_extra_lives_granted;
    bool           render_needed;
    /* Cosmetic only -- which shop skin's color palette draw_player() uses.
     * Set from Kotlin via hn_native_set_skin() whenever the equipped skin
     * changes, independent of gameplay/save state. */
    int32_t        skin_id;
    /* Cosmetic only -- which shop theme's background gradient clear_gradient()
     * uses. Same pattern as skin_id. */
    int32_t        theme_id;
    /* Cosmetic only -- which shop hat (if any) draw_player() draws above the
     * cap. 0 = none. Same pattern as skin_id/theme_id. */
    int32_t        hat_id;
    /* Cosmetic only -- which shop trail draw_trail() renders behind the
     * player. 0 = none. Same pattern as skin_id/theme_id/hat_id. */
    int32_t        trail_id;
    /* Recent player positions, sampled a few times a second by the renderer
     * to draw a fading trail. Reset per level load (finalize_level) so a
     * fresh spawn doesn't show a trail from the previous attempt. */
    hn_v2          trail_hist[HN_TRAIL_HISTORY];
    int32_t        trail_head;
    int32_t        trail_filled;
    int32_t        trail_sample_counter;
    /* Sound-event FIFO consumed by the Java side each frame. A queue (not a
     * bitmask) so repeated events in one frame — e.g. two coins — each play. */
    uint8_t        sound_queue[32];
    int32_t        sound_head;
    int32_t        sound_tail;
} hn_game;

/* Sound event ids polled via hn_native_take_sound_events(). */
enum {
    HN_SND_JUMP       = 1,
    HN_SND_DEATH      = 2,
    HN_SND_COIN       = 3,
    HN_SND_CHECKPOINT = 4,
    HN_SND_VICTORY    = 5,
};

/* Attempts (deaths) allowed before game over, plus a strict cap on rewarded
 * extra attempts for one fresh level run. */
#define HN_MAX_ATTEMPTS 3
#define HN_MAX_AD_EXTRA_LIVES 2

void hn_game_emit_sound(uint32_t id);
int32_t hn_game_pop_sound(void);

/* Singleton accessor; lifecycle owned by JNI surface. */
hn_game *hn_game_instance(void);

hn_result hn_game_init(hn_settings s);
void      hn_game_shutdown(void);
hn_result hn_game_load_level(int32_t level_id);
hn_result hn_game_load_level_seed(int32_t level_id, uint32_t seed);
hn_result hn_game_load_level_json(int32_t level_id, const char *json, size_t json_len);
void      hn_game_unload_level(void);

void hn_game_pause(void);
void hn_game_resume(void);
/* Consume one attempt and restore a live player from GAMEOVER. */
bool hn_game_grant_extra_life(void);
uint32_t hn_game_extra_lives_remaining(const hn_game *g);
void hn_game_restart_level(void);

void hn_game_set_input(const hn_input_state *in);
void hn_game_update(float dt);
void hn_game_request_render(void);
bool hn_game_render_pending(void);

/* Stats accessors (used by UI overlay) */
uint32_t hn_game_deaths(const hn_game *g);
uint32_t hn_game_coins(const hn_game *g);
void     hn_game_set_skin(hn_game *g, int32_t skin_id);
void     hn_game_set_theme(hn_game *g, int32_t theme_id);
void     hn_game_set_hat(hn_game *g, int32_t hat_id);
void     hn_game_set_trail(hn_game *g, int32_t trail_id);
uint32_t hn_game_time_ms(const hn_game *g);
int32_t  hn_game_current_level(const hn_game *g);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_GAME_H */