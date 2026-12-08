/*
 * hn_level.h
 * Level data: tiles, entities, exits, traps, checkpoints, metadata.
 */
#ifndef HEYNOOB_LEVEL_H
#define HEYNOOB_LEVEL_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

#define HN_TILE_SIZE_PX 32
#define HN_LEVEL_MAX_W 256
#define HN_LEVEL_MAX_H 128

typedef enum hn_tile {
    HN_TILE_EMPTY   = 0,
    HN_TILE_SOLID   = 1,
    HN_TILE_HAZARD  = 2,        /* spikes, lava */
    HN_TILE_ICE     = 3,
    HN_TILE_BOUNCE  = 4,
    HN_TILE_CONVEYOR_L = 5,
    HN_TILE_CONVEYOR_R = 6,
    HN_TILE_FRAGILE = 7,
    HN_TILE_LADDER  = 8,
    HN_TILE_WATER   = 9,
    HN_TILE_FAKE    = 10,       /* looks solid, isn't */
    HN_TILE_HIDDEN  = 11,       /* invisible until close */
} hn_tile;

typedef enum hn_entity_kind {
    HN_ENT_NONE = 0,
    HN_ENT_PLAYER_SPAWN = 1,
    HN_ENT_EXIT_REAL = 2,
    HN_ENT_EXIT_FAKE = 3,        /* looks like exit, kills player */
    HN_ENT_CHECKPOINT = 4,
    HN_ENT_COIN = 5,
    HN_ENT_KEY = 6,
    HN_ENT_DOOR = 7,
    HN_ENT_SWITCH = 8,
    HN_ENT_PORTAL = 9,
    HN_ENT_SPRING = 10,
    HN_ENT_CRATE = 11,
    HN_ENT_ENEMY_WALKER = 20,
    HN_ENT_ENEMY_FLYER  = 21,
    HN_ENT_ENEMY_SHOOTER= 22,
    HN_ENT_TRAP_DROP     = 30,
    HN_ENT_TRAP_LASER    = 31,
    HN_ENT_TRAP_CRUSH    = 32,
    HN_ENT_TRAP_SURPRISE = 33,  /* reveals on trigger */
    HN_ENT_NARRATOR      = 40,
    HN_ENT_PROJECTILE    = 50,  /* fired by shooters; hurts the player */
} hn_entity_kind;

/* ---- Data-driven trigger system (Troll Design Bible) --------------------
 * An emitter writes to a signal CHANNEL when its condition holds; a reaction
 * reads a channel and applies an effect. Emitters and reactions never touch
 * each other directly — the channel is the decoupling layer. This is what
 * lets one entity + config express dozens of Bible mechanics (timed door,
 * sequence plate, gravity troll, surprise reveal, trust switch) with no new
 * enums. See docs/troll_trigger_system_design.md. */
#define HN_MAX_CHANNELS 32

typedef enum hn_emit_trigger {
    HN_EMIT_NONE = 0,
    HN_EMIT_PLATE,       /* player standing on the emitter's tile region     */
    HN_EMIT_SWITCH,      /* player touches the emitter (rising-edge toggle)   */
    HN_EMIT_ZONE,        /* player inside the emitter's AABB                  */
    HN_EMIT_TIMER,       /* level clock reaches `at` seconds                  */
    HN_EMIT_KEY,         /* the emitter (a key) has been collected            */
    HN_EMIT_EXIT_REACH,  /* player has reached the real exit                  */
    HN_EMIT_ON_JUMP,     /* player is jumping (reverse-mechanic troll)        */
    HN_EMIT_ON_MOVE,     /* player is moving horizontally                     */
    HN_EMIT_ARCHETYPE,   /* current player archetype matches emit.at (Adaptive
                          * Troll Memory). ONLY feeds psychological/optional
                          * reactions — never the solution path.              */
} hn_emit_trigger;

typedef enum hn_emit_mode {
    HN_EMODE_WHILE = 0,  /* channel = 1 while condition true, else 0          */
    HN_EMODE_TOGGLE,     /* flip 0<->1 on each rising edge (latched)          */
    HN_EMODE_PULSE,      /* channel = 1 for one frame on rising edge          */
} hn_emit_mode;

typedef struct hn_emit {
    uint8_t trigger;     /* hn_emit_trigger; HN_EMIT_NONE = no emitter        */
    uint8_t channel;     /* target channel (0..HN_MAX_CHANNELS-1)             */
    uint8_t mode;        /* hn_emit_mode                                      */
    uint8_t invert;      /* NEGATE: condition is treated as its opposite      */
    uint8_t once;        /* fire only the first time, then latch off          */
    float   delay;       /* seconds the condition must hold before emitting   */
    float   at;          /* TIMER: level time (s) at which to fire            */
    /* runtime scratch (reset on level load) */
    float   _hold_t;     /* how long the raw condition has held               */
    uint8_t _cur;        /* current latched output (toggle)                   */
    uint8_t _prev;       /* previous raw condition, for edge detection        */
    uint8_t _spent;      /* `once` already consumed                           */
} hn_emit;

typedef enum hn_react_kind {
    HN_REACT_NONE = 0,
    HN_REACT_TILE,       /* set tile at pos: `off` when inactive, `on` active */
                         /*   door: off=SOLID on=EMPTY; spike: off=EMPTY on=HAZARD */
    HN_REACT_GRAVITY,    /* active -> gravity flips (level->gravity_dir)       */
    HN_REACT_TRAP_ARM,   /* active -> arm the entity (surprise trap becomes live) */
    HN_REACT_DESPAWN,    /* active -> entity disappears                        */
    HN_REACT_KILL,       /* active -> kills the player (reverse-mechanic troll)*/
    HN_REACT_SHAKE,      /* active -> camera shake (panic/mislead troll)       */
    HN_REACT_SOUND,      /* active (rising) -> emit a misleading sound cue     */
} hn_react_kind;

typedef struct hn_react {
    uint8_t kind;        /* hn_react_kind; HN_REACT_NONE = no reaction        */
    uint8_t channel;     /* channel to listen on                              */
    uint8_t invert;      /* act when channel == 0 instead of != 0             */
    uint8_t on;          /* HN_REACT_TILE: tile id when active; SOUND: snd id;
                          *   SHAKE: amplitude (px)                            */
    uint8_t off;         /* HN_REACT_TILE: tile id when inactive              */
    uint8_t _prev;       /* runtime: previous active state (rising-edge fire) */
} hn_react;

typedef struct hn_entity_desc {
    hn_entity_kind kind;
    hn_v2 pos;
    hn_v2 size;       /* for triggers */
    uint32_t flags;   /* variant */
    int32_t id;       /* editor id */
    hn_emit emit;     /* optional: condition -> channel (HN_EMIT_NONE = none) */
    hn_react react;   /* optional: channel -> effect (HN_REACT_NONE = none) */
} hn_entity_desc;

typedef struct hn_level {
    int32_t      id;
    int32_t      world;
    int32_t      chapter;
    uint32_t     difficulty;
    uint32_t     par_time_ms;
    uint32_t     best_time_ms;
    uint32_t     best_deaths;
    bool         completed;
    char         name[64];

    int32_t      tile_w;
    int32_t      tile_h;
    uint8_t     *tiles;          /* tile_w * tile_h, packed */
    uint16_t    *decor;          /* optional decoration layer */
    uint32_t     tile_seed;      /* for procedural fallbacks */

    /* Entities */
    hn_entity_desc *entities;
    int32_t          entity_count;
    int32_t          entity_cap;

    /* Player spawn (always at least 1). */
    hn_v2 spawn;

    /* ---- Trigger-system runtime state (reset each load) ---- */
    int16_t channel_val[HN_MAX_CHANNELS];   /* committed channel values      */
    int16_t channel_next[HN_MAX_CHANNELS];  /* next-frame accumulator        */
    uint8_t channel_pulse[HN_MAX_CHANNELS]; /* set for one frame on a pulse  */
    float   gravity_dir;                    /* +1 normal, -1 flipped         */

    /* Time of day lighting (visual hint for renderer). */
    float bg_v;
} hn_level;

hn_result hn_level_alloc(hn_level **out);
void      hn_level_free(hn_level *l);
hn_result hn_level_resize(hn_level *l, int32_t w, int32_t h);
hn_result hn_level_add_entity(hn_level *l, const hn_entity_desc *e);

/* Loading from JSON string. Used at runtime by download manager + bundled assets. */
hn_result hn_level_from_json(hn_level *l, const char *json, size_t json_len);

/* Pack/unpack a compact binary representation for storage + download. */
hn_result hn_level_pack(const hn_level *l, void **out, size_t *out_len);
hn_result hn_level_unpack(hn_level *l, const void *data, size_t data_len);

/* Deterministic generator. Given seed + difficulty, fills an empty level. */
hn_result hn_level_generate(hn_level *l, uint32_t seed, uint32_t difficulty);

uint8_t  hn_level_get_tile(const hn_level *l, int32_t tx, int32_t ty);
hn_result hn_level_set_tile(hn_level *l, int32_t tx, int32_t ty, uint8_t t);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_LEVEL_H */