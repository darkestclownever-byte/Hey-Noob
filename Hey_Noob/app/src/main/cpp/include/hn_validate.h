/*
 * hn_validate.h
 * Level Lab solvability validator.
 *
 * Enforces the Troll Design Bible's "be-fair" guarantee for community levels:
 * a level must have a spawn, a real exit, and the exit must be REACHABLE from
 * the spawn by a surviving player. Runs a grid BFS with a jump/fall movement
 * model (footholds, bounded jump height, air control, gravity-derived reach).
 *
 * Scope (v1, deliberately honest):
 *  - Models the STATIC tile grid at load. Trigger-revealed geometry (doors that
 *    open, spikes that appear) is NOT simulated yet — a level whose only path
 *    needs a channel to open should be validated with that channel's geometry.
 *  - Reachability is mildly optimistic (a precise physics run may be stricter),
 *    but it reliably catches the gross breakages the Bible bans: unreachable /
 *    walled-off exits, island soft-locks, missing spawn/exit.
 */
#ifndef HEYNOOB_VALIDATE_H
#define HEYNOOB_VALIDATE_H

#include "hn_common.h"
#include "hn_level.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef enum hn_validate_result {
    HN_VALID_OK = 0,          /* exit is reachable from spawn                 */
    HN_VALID_NO_SPAWN,        /* no player spawn                              */
    HN_VALID_NO_EXIT,         /* no real exit entity                         */
    HN_VALID_SPAWN_BLOCKED,   /* spawn isn't a standable cell                */
    HN_VALID_EXIT_UNREACHABLE,/* exit exists but can't be reached (soft-lock)*/
    HN_VALID_TOO_BIG,         /* grid exceeds validator limits               */
    HN_VALID_SHORTCUT_FOUND,  /* a checkpoint/door can be bypassed entirely  */
} hn_validate_result;

typedef struct hn_validate_report {
    hn_validate_result result;
    int32_t reachable_cells;  /* how many cells the player can occupy         */
    int32_t spawn_tx, spawn_ty;
    int32_t exit_tx, exit_ty;
    /* Only set when result == HN_VALID_SHORTCUT_FOUND: the bypassable
     * checkpoint/door and its entity kind (see hn_level.h HN_ENT_*). */
    int32_t shortcut_tx, shortcut_ty;
    int32_t shortcut_entity_kind;
} hn_validate_report;

/* Validate a level. `report` (optional) receives details. Returns the result. */
hn_validate_result hn_validate_level(const hn_level *l, hn_validate_report *report);

/*
 * Single-solution / no-shortcuts check (the Troll Design Bible's other
 * guarantee, alongside solvability): confirms the exit is NOT reachable if
 * any HN_ENT_DOOR in the level is removed from the path -- i.e. every locked
 * gate the designer placed is actually load-bearing, not decorative.
 * HN_ENT_CHECKPOINT is deliberately NOT checked here -- a checkpoint is a
 * respawn point, not a gate; it's normal and fine for a player to walk past
 * one without stepping on it (open boss arenas do this constantly), so
 * treating "checkpoint not on the only path" as a violation would flag
 * ordinary level design as broken. Requires hn_validate_level() to already
 * return HN_VALID_OK (a level that's already broken isn't meaningfully
 * checkable for this).
 *
 * Scope (v1, deliberately honest, same spirit as hn_validate_level):
 *  - Blocks one tile at a time (the gate entity's own cell). A gate placed
 *    across a corridor wider than one tile will falsely read as
 *    "bypassable" here, because the BFS can still route around through the
 *    rest of the corridor -- this heuristic assumes single-tile-wide gates,
 *    which matches how this project's levels are actually built, but it is
 *    not a proof for wider gates.
 *  - Like hn_validate_level, this reasons about the STATIC tile grid; it
 *    doesn't model a key/switch's own unlock logic, only whether the gate's
 *    physical cell is geometrically load-bearing.
 *  - Reports only the FIRST bypassable gate found (entity iteration order),
 *    not every one in the level -- rerun after fixing one to find the next.
 */
hn_validate_result hn_validate_no_shortcuts(const hn_level *l, hn_validate_report *report);

const char *hn_validate_result_str(hn_validate_result r);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_VALIDATE_H */
