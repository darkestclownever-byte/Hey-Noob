/*
 * hn_trap.h
 * Trap activation, telegraph, hidden reveals, fake-exit deception.
 */
#ifndef HEYNOOB_TRAP_H
#define HEYNOOB_TRAP_H

#include "hn_common.h"
#include "hn_entity.h"
#include "hn_level.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef enum hn_trap_phase {
    HN_TRAP_HIDDEN = 0,
    HN_TRAP_TELEGRAPH,
    HN_TRAP_ACTIVE,
    HN_TRAP_COOLDOWN,
} hn_trap_phase;

typedef struct hn_trap_state {
    hn_trap_phase phase;
    float timer;
    float telegraph_dur;
    float active_dur;
    float cooldown_dur;
    bool  revealed;
} hn_trap_state;

void hn_trap_init(hn_trap_state *t);
void hn_trap_tick(hn_trap_state *t, float dt, float difficulty_scale);

/* Fake exits lie to the player. */
bool hn_trap_is_fake_exit(hn_entity *e);

/*
 * Entity-driven trap behaviour (Drop / Laser / Crush). Advances the trap's
 * phase/movement and keeps its hitbox current. `e->active` is set true while
 * the trap is in its DEADLY window — the player-collision code kills only then.
 */
void hn_trap_entity_tick(hn_entity *e, const hn_entity *player, hn_level *l, float dt);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_TRAP_H */