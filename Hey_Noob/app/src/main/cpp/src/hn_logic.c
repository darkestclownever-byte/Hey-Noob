/*
 * hn_logic.c
 * Implementation of the data-driven trigger system. See hn_logic.h.
 */
#include "hn_logic.h"
#include "hn_math.h"
#include "hn_log.h"

#include <string.h>

#define TAG "logic"

/* Adaptive Troll Memory: current archetype, pushed from the app before load.
 * Cross-level player state — NOT cleared by hn_logic_reset. */
static int s_archetype = HN_ARCH_NEUTRAL;

void hn_logic_set_archetype(int a) {
    s_archetype = (a >= 0 && a < HN_ARCH_COUNT) ? a : HN_ARCH_NEUTRAL;
}
int hn_logic_archetype(void) { return s_archetype; }

static inline int clamp_ch(int ch) {
    return (ch >= 0 && ch < HN_MAX_CHANNELS) ? ch : -1;
}

int hn_logic_channel(const hn_level *l, int ch) {
    ch = clamp_ch(ch);
    if (!l || ch < 0) return 0;
    return l->channel_val[ch];
}

void hn_logic_reset(hn_level *l, hn_entity_world *ew) {
    if (!l) return;
    memset(l->channel_val, 0, sizeof(l->channel_val));
    memset(l->channel_next, 0, sizeof(l->channel_next));
    memset(l->channel_pulse, 0, sizeof(l->channel_pulse));
    l->gravity_dir = 1.0f;
    /* Clear per-emitter/-reaction runtime scratch so a retry starts identically. */
    if (ew) {
        for (int i = 0; i < ew->count; ++i) {
            hn_entity *e = &ew->pool[i];
            e->emit._hold_t = 0.0f;
            e->emit._cur = 0;
            e->emit._prev = 0;
            e->emit._spent = 0;
            e->react._prev = 0;
        }
    }
}

/* Raw (pre-delay, pre-invert) condition for one emitter this frame. */
static bool emit_condition(const hn_entity *e, hn_aabb player_box,
                           bool player_won, bool player_jumping,
                           bool player_moving, float level_time_s) {
    switch (e->emit.trigger) {
        case HN_EMIT_PLATE:
        case HN_EMIT_SWITCH:
        case HN_EMIT_ZONE:
            return hn_aabb_overlap(player_box, e->hitbox);
        case HN_EMIT_TIMER:
            return level_time_s >= e->emit.at;
        case HN_EMIT_KEY:
            /* A key emits once collected (its entity is consumed/dead). */
            return e->state == HN_ESTATE_DEAD;
        case HN_EMIT_EXIT_REACH:
            return player_won;
        case HN_EMIT_ON_JUMP:
            /* BUGFIX: this used to fire on ANY jump anywhere in the level,
             * because it never checked the player's position -- unlike
             * PLATE/SWITCH/ZONE above. For the reverse-mechanic troll ("don't
             * jump in THIS stretch") that meant one jump anywhere, even in an
             * unrelated section (or a different troll entirely), could kill
             * the player instantly. Now scoped to the trigger's own tile,
             * same as the other spatial triggers. */
            return player_jumping && hn_aabb_overlap(player_box, e->hitbox);
        case HN_EMIT_ON_MOVE:
            return player_moving && hn_aabb_overlap(player_box, e->hitbox);
        case HN_EMIT_ARCHETYPE:
            /* Fires when the local player's archetype matches emit.at. */
            return s_archetype == (int)(e->emit.at + 0.5f);
        default:
            return false;
    }
}

void hn_logic_step(hn_level *l, hn_entity_world *ew,
                   hn_aabb player_box, bool player_won,
                   bool player_jumping, bool player_moving,
                   float level_time_s, float dt,
                   hn_logic_out *out) {
    if (out) { out->kill_player = false; out->shake_amp = 0.0f; out->sound_id = 0; }
    if (!l || !ew) return;

    /* ---- Phase A: evaluate emitters into the next-frame accumulator ---- */
    memset(l->channel_next, 0, sizeof(l->channel_next));
    memset(l->channel_pulse, 0, sizeof(l->channel_pulse));

    for (int i = 0; i < ew->count; ++i) {
        hn_entity *e = &ew->pool[i];
        if (e->emit.trigger == HN_EMIT_NONE) continue;
        int ch = clamp_ch(e->emit.channel);
        if (ch < 0) continue;

        bool cond = emit_condition(e, player_box, player_won,
                                   player_jumping, player_moving, level_time_s);
        if (e->emit.invert) cond = !cond;

        /* Delay: the condition must hold continuously for `delay` seconds. */
        if (cond) e->emit._hold_t += dt;
        else      e->emit._hold_t = 0.0f;
        bool held = cond && (e->emit._hold_t >= e->emit.delay);

        /* `once`: after the first activation the emitter latches off. */
        if (e->emit._spent) held = false;

        int out = 0;
        bool rising = held && !e->emit._prev;
        switch (e->emit.mode) {
            case HN_EMODE_WHILE:
                out = held ? 1 : 0;
                break;
            case HN_EMODE_TOGGLE:
                if (rising) e->emit._cur = e->emit._cur ? 0 : 1;
                out = e->emit._cur;
                break;
            case HN_EMODE_PULSE:
                if (rising) { out = 1; l->channel_pulse[ch] = 1; }
                break;
            default: break;
        }
        if (rising && e->emit.once) e->emit._spent = 1;
        e->emit._prev = held ? 1 : 0;

        if (out > l->channel_next[ch]) l->channel_next[ch] = (int16_t)out;
    }

    /* ---- Phase B: commit (order-independent double buffer) ---- */
    memcpy(l->channel_val, l->channel_next, sizeof(l->channel_val));

    /* ---- Phase C: apply reactions from committed channel values ---- */
    l->gravity_dir = 1.0f;   /* normal unless a gravity reactor flips it below */
    for (int i = 0; i < ew->count; ++i) {
        hn_entity *e = &ew->pool[i];
        if (e->react.kind == HN_REACT_NONE) continue;
        int ch = clamp_ch(e->react.channel);
        if (ch < 0) continue;

        bool active = l->channel_val[ch] != 0;
        if (e->react.invert) active = !active;
        bool rising = active && !e->react._prev;
        e->react._prev = active ? 1 : 0;

        switch (e->react.kind) {
            case HN_REACT_TILE: {
                int32_t tx = (int32_t)(e->pos.x / HN_TILE_SIZE_PX);
                int32_t ty = (int32_t)(e->pos.y / HN_TILE_SIZE_PX);
                hn_level_set_tile(l, tx, ty, active ? e->react.on : e->react.off);
                break;
            }
            case HN_REACT_GRAVITY:
                /* Any active gravity reactor flips the world this frame. */
                if (active) l->gravity_dir = -1.0f;
                break;
            case HN_REACT_TRAP_ARM:
                /* Arm the carrying entity: DROP/LASER/CRUSH traps read `active`
                 * in the player collision test, so this makes them live. */
                e->active = active;
                if (active && e->state == HN_ESTATE_IDLE)
                    e->state = HN_ESTATE_ACTIVE;
                break;
            case HN_REACT_DESPAWN:
                if (active) e->state = HN_ESTATE_DEAD;
                break;
            case HN_REACT_KILL:
                /* Reverse-mechanic troll: the game layer performs the actual
                 * kill (it owns the player). Latch on while active. */
                if (active && out) out->kill_player = true;
                break;
            case HN_REACT_SHAKE:
                if (active && out) {
                    float amp = e->react.on > 0 ? (float)e->react.on : 8.0f;
                    if (amp > out->shake_amp) out->shake_amp = amp;
                }
                break;
            case HN_REACT_SOUND:
                /* Misleading audio cue: play once on the rising edge. */
                if (rising && out && e->react.on) out->sound_id = e->react.on;
                break;
            default: break;
        }
    }
}