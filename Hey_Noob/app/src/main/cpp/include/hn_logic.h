/*
 * hn_logic.h
 * Data-driven trigger system: emitters -> signal channels -> reactions.
 * Deterministic, single-threaded, runs on the game tick. This is the engine
 * substrate for the Troll Design Bible's mechanics (timed doors, sequence
 * plates, gravity trolls, surprise reveals, trust switches) — one entity plus
 * an emit/react config expresses each, with no per-mechanic enums.
 *
 * See docs/troll_trigger_system_design.md.
 */
#ifndef HEYNOOB_LOGIC_H
#define HEYNOOB_LOGIC_H

#include "hn_common.h"
#include "hn_level.h"
#include "hn_entity.h"

#ifdef __cplusplus
extern "C" {
#endif

/* Adaptive Troll Memory: the game classifies the local player's habits into one
 * archetype (Kotlin side) and pushes it here before a level loads. Levels can
 * carry HN_EMIT_ARCHETYPE emitters that fire only for a matching archetype,
 * driving *psychological* trolls (fake cues, optional avoidable hazards). The
 * core solution stays identical for everyone — see the fairness rule in
 * docs/troll_trigger_system_design.md. */
typedef enum hn_archetype {
    HN_ARCH_NEUTRAL = 0,
    HN_ARCH_COLLECTOR,    /* grabs every coin -> some coins become bait       */
    HN_ARCH_CAUTIOUS,     /* avoids plates/risks -> a plate becomes the answer */
    HN_ARCH_SPEEDRUNNER,  /* clears fast -> some puzzles demand patience       */
    HN_ARCH_AGGRESSIVE,   /* rushes in -> a rushed path gets punished          */
    HN_ARCH_COUNT,
} hn_archetype;

void         hn_logic_set_archetype(int archetype);
int          hn_logic_archetype(void);

/* Effects the logic step wants the game layer to apply this frame. hn_logic
 * itself has no access to the camera, player or sound queue, so it records
 * intent here and hn_game.c carries it out. */
typedef struct hn_logic_out {
    bool  kill_player;   /* a KILL reaction fired (reverse-mechanic troll)    */
    float shake_amp;     /* max camera-shake amplitude requested (0 = none)   */
    int   sound_id;      /* a misleading sound to play (0 = none)             */
} hn_logic_out;

/* Reset channel state + gravity + per-emitter scratch. Call once after the
 * level's entities have been spawned (fresh attempt = fresh logic state). */
void hn_logic_reset(hn_level *l, hn_entity_world *ew);

/* Advance the logic one frame:
 *   Phase A  evaluate every emitter -> channel_next accumulator
 *   Phase B  commit channel_next -> channel_val (double-buffered, so the result
 *            is independent of entity order = deterministic + replay-safe)
 *   Phase C  apply every reaction from the committed channel values
 * player_box is the player's world-space AABB; level_time_s is the level clock.
 * `out` (optional) receives kill/shake/sound intents for the game layer. */
void hn_logic_step(hn_level *l, hn_entity_world *ew,
                   hn_aabb player_box, bool player_won,
                   bool player_jumping, bool player_moving,
                   float level_time_s, float dt,
                   hn_logic_out *out);

/* Read a committed channel value (0 if out of range). */
int  hn_logic_channel(const hn_level *l, int ch);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_LOGIC_H */
