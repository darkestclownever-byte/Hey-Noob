/*
 * hn_player.h
 * Player state machine: idle, run, jump (variable height), dash, hurt, dying.
 */
#ifndef HEYNOOB_PLAYER_H
#define HEYNOOB_PLAYER_H

#include "hn_common.h"
#include "hn_input.h"
#include "hn_checkpoint.h"
#include "hn_entity.h"
#include "hn_physics.h"

#ifdef __cplusplus
extern "C" {
#endif

#define HN_PLAYER_MAX_JUMPS 2       /* double-jump enabled at higher difficulty */
#define HN_PLAYER_DASH_TIME 0.18f
#define HN_PLAYER_DASH_SPEED 520.0f
#define HN_PLAYER_MAX_SPEED  220.0f
#define HN_PLAYER_JUMP_VEL   460.0f

typedef enum hn_player_state {
    HN_PST_IDLE = 0,
    HN_PST_RUN,
    HN_PST_JUMP,
    HN_PST_FALL,
    HN_PST_DASH,
    HN_PST_HURT,
    HN_PST_DYING,
    HN_PST_WIN,
} hn_player_state;

typedef struct hn_player {
    hn_player_state state;
    hn_physbody    body;
    hn_v2          spawn;
    float          facing;
    int32_t        jumps_used;
    float          dash_t;
    float          hurt_t;
    float          invuln_t;
    float          coyote_t;
    float          jump_buffer_t;
    hn_checkpoint_state cp;
    int32_t        deaths;
    int32_t        level_coins;
    /* Fragile-tile crumble tracking (-1 tile when none). */
    int32_t        fragile_tx;
    int32_t        fragile_ty;
    float          fragile_t;
} hn_player;

void hn_player_init(hn_player *p, hn_v2 spawn);
void hn_player_respawn(hn_player *p);
void hn_player_step(hn_player *p,
                    const hn_input_state *in,
                    hn_level *level,
                    hn_entity_world *ew,
                    float dt);

bool hn_player_is_dead(const hn_player *p);
bool hn_player_has_won(const hn_player *p);

/* Movement sensitivity multiplier (0.3..2.5, 1.0 = default). */
void hn_player_set_sensitivity(float s);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_PLAYER_H */