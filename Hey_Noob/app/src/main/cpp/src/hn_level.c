/*
 * hn_level.c
 *
 * Level storage + procedural generator + JSON/binary load.
 */
#include "hn_level.h"
#include "hn_logic.h"
#include "hn_alloc.h"
#include "hn_log.h"
#include "hn_str.h"

#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include <math.h>

#define TAG "level"

typedef struct hn_level_hdr {
    char     magic[4];
    uint32_t version;
    int32_t  w;
    int32_t  h;
    uint32_t difficulty;
    uint32_t par_time_ms;
    uint32_t entity_count;
    uint32_t flags;
    char     name[64];
} hn_level_hdr;

hn_result hn_level_alloc(hn_level **out) {
    if (!out) return HN_E_INVALID;
    hn_allocator *a = hn_alloc();
    hn_level *l = (hn_level*)hn_alloc_calloc(a, 1, sizeof(hn_level));
    if (!l) return HN_E_NOMEM;
    l->tile_w = 32; l->tile_h = 16;
    l->tile_seed = 0xDEADBEEF;
    hn_level_resize(l, l->tile_w, l->tile_h);
    *out = l;
    return HN_OK;
}

void hn_level_free(hn_level *l) {
    if (!l) return;
    hn_alloc_free(hn_alloc(), l->tiles);
    hn_alloc_free(hn_alloc(), l->decor);
    hn_alloc_free(hn_alloc(), l->entities);
    l->tiles = NULL;
    l->decor = NULL;
    l->entities = NULL;
    l->entity_count = 0;
    l->entity_cap = 0;
    /* The level struct itself was allocated by hn_level_alloc(); free it. */
    hn_alloc_free(hn_alloc(), l);
}

hn_result hn_level_resize(hn_level *l, int32_t w, int32_t h) {
    if (!l || w <= 0 || h <= 0) return HN_E_INVALID;
    if (w > HN_LEVEL_MAX_W || h > HN_LEVEL_MAX_H) return HN_E_BOUNDS;
    size_t n = (size_t)w * (size_t)h;
    l->tiles = (uint8_t*)hn_alloc_realloc(hn_alloc(), l->tiles,
                                          (size_t)l->tile_w * (size_t)l->tile_h,
                                          n);
    if (!l->tiles) return HN_E_NOMEM;
    if (h != l->tile_h || w != l->tile_w) {
        memset(l->tiles, 0, n);
        l->decor = (uint16_t*)hn_alloc_realloc(hn_alloc(), l->decor,
                                               (size_t)l->tile_w * (size_t)l->tile_h * sizeof(uint16_t),
                                               n * sizeof(uint16_t));
        if (l->decor) memset(l->decor, 0, n * sizeof(uint16_t));
    }
    l->tile_w = w;
    l->tile_h = h;
    return HN_OK;
}

hn_result hn_level_add_entity(hn_level *l, const hn_entity_desc *e) {
    if (!l || !e) return HN_E_INVALID;
    if (l->entity_count >= l->entity_cap) {
        int32_t newcap = l->entity_cap ? l->entity_cap * 2 : 16;
        l->entities = (hn_entity_desc*)hn_alloc_realloc(hn_alloc(),
            l->entities,
            l->entity_cap * sizeof(hn_entity_desc),
            newcap * sizeof(hn_entity_desc));
        if (!l->entities) return HN_E_NOMEM;
        l->entity_cap = newcap;
    }
    l->entities[l->entity_count++] = *e;
    return HN_OK;
}

uint8_t hn_level_get_tile(const hn_level *l, int32_t tx, int32_t ty) {
    if (!l) return HN_TILE_EMPTY;
    if (tx < 0 || tx >= l->tile_w || ty < 0 || ty >= l->tile_h) return HN_TILE_EMPTY;
    return l->tiles[(size_t)ty * l->tile_w + tx];
}

hn_result hn_level_set_tile(hn_level *l, int32_t tx, int32_t ty, uint8_t t) {
    if (!l) return HN_E_INVALID;
    if (tx < 0 || tx >= l->tile_w || ty < 0 || ty >= l->tile_h) return HN_E_BOUNDS;
    l->tiles[(size_t)ty * l->tile_w + tx] = t;
    return HN_OK;
}

/* --- JSON parsing (tiny hand-rolled, supports exactly our schema) --- */

static const char *skip_ws(const char *p) {
    while (*p == ' ' || *p == '\t' || *p == '\n' || *p == '\r') p++;
    return p;
}

static bool expect_char(const char **p, char c) {
    p = (const char**)p; /* no-op cast for symmetry */
    const char *q = skip_ws(*p);
    if (*q != c) return false;
    *((const char**)p) = q + 1;
    return true;
}

static bool expect_key(const char **p, const char *key) {
    const char *q = skip_ws(*p);
    if (*q != '"') return false;
    q++;
    size_t kl = strlen(key);
    if (strncmp(q, key, kl) != 0 || q[kl] != '"') return false;
    q += kl + 1;
    q = skip_ws(q);
    if (*q != ':') return false;
    q++;
    *((const char**)p) = q;
    return true;
}

static bool parse_str(const char **p, char *out, size_t cap) {
    const char *q = skip_ws(*p);
    if (*q != '"') return false;
    q++;
    size_t i = 0;
    while (*q && *q != '"') {
        if (i + 1 >= cap) return false;
        out[i++] = *q++;
    }
    if (*q != '"') return false;
    out[i] = 0;
    *((const char**)p) = q + 1;
    return true;
}

static bool parse_int(const char **p, int32_t *out) {
    const char *q = skip_ws(*p);
    char *endp;
    long v = strtol(q, &endp, 10);
    if (endp == q) return false;
    *out = (int32_t)v;
    *((const char**)p) = endp;
    return true;
}

static bool parse_uint(const char **p, uint32_t *out) {
    int32_t tmp;
    if (!parse_int(p, &tmp)) return false;
    *out = (uint32_t)tmp;
    return true;
}

static bool parse_float(const char **p, float *out) {
    const char *q = skip_ws(*p);
    char *endp;
    float v = strtof(q, &endp);
    if (endp == q) return false;
    *out = v;
    *((const char**)p) = endp;
    return true;
}

static bool parse_bool(const char **p, bool *out) {
    const char *q = skip_ws(*p);
    if (strncmp(q, "true", 4) == 0) { *out = true;  *((const char**)p) = q+4; return true; }
    if (strncmp(q, "false", 5) == 0){ *out = false; *((const char**)p) = q+5; return true; }
    return false;
}

/* Skip an arbitrary JSON value (string, number, bool, null, object, array) so
 * unknown keys (e.g. "world", "meta") don't fail the parse. Handles nesting. */
static bool skip_value(const char **p) {
    const char *q = skip_ws(*p);
    if (*q == '"') {
        q++;
        while (*q && *q != '"') { if (*q == '\\' && q[1]) q++; q++; }
        if (*q != '"') return false;
        q++;
    } else if (*q == '{' || *q == '[') {
        char open = *q, close = (open == '{') ? '}' : ']';
        int depth = 0;
        bool in_str = false;
        while (*q) {
            if (in_str) {
                if (*q == '\\' && q[1]) q++;
                else if (*q == '"') in_str = false;
            } else {
                if (*q == '"') in_str = true;
                else if (*q == open) depth++;
                else if (*q == close) { depth--; if (depth == 0) { q++; break; } }
            }
            q++;
        }
    } else {
        /* number, true, false, null */
        while (*q && *q != ',' && *q != '}' && *q != ']' &&
               *q != ' ' && *q != '\n' && *q != '\r' && *q != '\t') q++;
    }
    *((const char**)p) = q;
    return true;
}

/* Read a quoted key and advance past the following ':'. Returns false if the
 * next token isn't a "key": pair. On success, out_key holds the key name. */
static bool read_any_key(const char **p, char *out_key, size_t cap) {
    const char *q = skip_ws(*p);
    if (*q != '"') return false;
    q++;
    size_t i = 0;
    while (*q && *q != '"') { if (i + 1 < cap) out_key[i++] = *q; q++; }
    if (*q != '"') return false;
    out_key[i] = 0;
    q = skip_ws(q + 1);
    if (*q != ':') return false;
    *((const char**)p) = q + 1;
    return true;
}

/* Parse an "emit"/"listen" sub-object into the entity descriptor. Small string
 * enums keep hand-authored + editor-exported JSON readable. Unknown keys inside
 * are skipped for forward-compat. */
static uint8_t emit_trigger_id(const char *s) {
    if (!strcmp(s, "plate"))  return HN_EMIT_PLATE;
    if (!strcmp(s, "switch")) return HN_EMIT_SWITCH;
    if (!strcmp(s, "zone"))   return HN_EMIT_ZONE;
    if (!strcmp(s, "timer"))  return HN_EMIT_TIMER;
    if (!strcmp(s, "key"))    return HN_EMIT_KEY;
    if (!strcmp(s, "exit"))   return HN_EMIT_EXIT_REACH;
    if (!strcmp(s, "jump"))   return HN_EMIT_ON_JUMP;
    if (!strcmp(s, "move"))   return HN_EMIT_ON_MOVE;
    if (!strcmp(s, "archetype")) return HN_EMIT_ARCHETYPE;
    return HN_EMIT_NONE;
}
static float archetype_id(const char *s) {
    if (!strcmp(s, "collector"))   return (float)HN_ARCH_COLLECTOR;
    if (!strcmp(s, "cautious"))    return (float)HN_ARCH_CAUTIOUS;
    if (!strcmp(s, "speedrunner")) return (float)HN_ARCH_SPEEDRUNNER;
    if (!strcmp(s, "aggressive"))  return (float)HN_ARCH_AGGRESSIVE;
    return (float)HN_ARCH_NEUTRAL;
}
static uint8_t emit_mode_id(const char *s) {
    if (!strcmp(s, "toggle")) return HN_EMODE_TOGGLE;
    if (!strcmp(s, "pulse"))  return HN_EMODE_PULSE;
    return HN_EMODE_WHILE;
}
static uint8_t react_kind_id(const char *s) {
    if (!strcmp(s, "tile"))    return HN_REACT_TILE;
    if (!strcmp(s, "gravity")) return HN_REACT_GRAVITY;
    if (!strcmp(s, "arm"))     return HN_REACT_TRAP_ARM;
    if (!strcmp(s, "despawn")) return HN_REACT_DESPAWN;
    if (!strcmp(s, "kill"))    return HN_REACT_KILL;
    if (!strcmp(s, "shake"))   return HN_REACT_SHAKE;
    if (!strcmp(s, "sound"))   return HN_REACT_SOUND;
    return HN_REACT_NONE;
}

static bool parse_emit_obj(const char **p, hn_emit *em) {
    if (!expect_char(p, '{')) return false;
    char sval[24]; int32_t ival; float fval;
    while (**p && **p != '}') {
        if (expect_key(p, "trigger")) { if (!parse_str(p, sval, sizeof(sval))) return false; em->trigger = emit_trigger_id(sval); }
        else if (expect_key(p, "ch"))     { if (!parse_int(p, &ival)) return false; em->channel = (uint8_t)ival; }
        else if (expect_key(p, "mode"))   { if (!parse_str(p, sval, sizeof(sval))) return false; em->mode = emit_mode_id(sval); }
        else if (expect_key(p, "invert")) { bool b; if (!parse_bool(p, &b)) return false; em->invert = b ? 1 : 0; }
        else if (expect_key(p, "once"))   { bool b; if (!parse_bool(p, &b)) return false; em->once = b ? 1 : 0; }
        else if (expect_key(p, "delay"))  { if (!parse_float(p, &fval)) return false; em->delay = fval; }
        else if (expect_key(p, "at"))     { if (!parse_float(p, &fval)) return false; em->at = fval; }
        else if (expect_key(p, "arch"))   { if (!parse_str(p, sval, sizeof(sval))) return false; em->at = archetype_id(sval); }
        else { char junk[32]; if (!read_any_key(p, junk, sizeof(junk))) return false; if (!skip_value(p)) return false; }
        if (**p == ',') (*p)++;
    }
    return expect_char(p, '}');
}

static bool parse_react_obj(const char **p, hn_react *rc) {
    if (!expect_char(p, '{')) return false;
    char sval[24]; int32_t ival;
    while (**p && **p != '}') {
        if (expect_key(p, "react")) { if (!parse_str(p, sval, sizeof(sval))) return false; rc->kind = react_kind_id(sval); }
        else if (expect_key(p, "ch"))     { if (!parse_int(p, &ival)) return false; rc->channel = (uint8_t)ival; }
        else if (expect_key(p, "invert")) { bool b; if (!parse_bool(p, &b)) return false; rc->invert = b ? 1 : 0; }
        else if (expect_key(p, "on"))     { if (!parse_int(p, &ival)) return false; rc->on = (uint8_t)ival; }
        else if (expect_key(p, "off"))    { if (!parse_int(p, &ival)) return false; rc->off = (uint8_t)ival; }
        else { char junk[32]; if (!read_any_key(p, junk, sizeof(junk))) return false; if (!skip_value(p)) return false; }
        if (**p == ',') (*p)++;
    }
    return expect_char(p, '}');
}

hn_result hn_level_from_json(hn_level *l, const char *json, size_t json_len) {
    if (!l || !json) return HN_E_INVALID;
    /* The schema:
     *   { "id":1, "w":32, "h":16, "name":"...", "difficulty":1, "par_time_ms":30000,
     *     "spawn":[x,y], "tiles":"...", "entities":[ {kind,x,y,flags,id}, ... ] }
     */
    if (json_len == 0) json_len = strlen(json);
    const char *p = skip_ws(json);
    if (!expect_char(&p, '{')) return HN_E_FORMAT;

    int32_t id = 0, w = 0, h = 0, par_ms = 0;
    char name[64] = {0};
    uint32_t difficulty = 1;
    hn_v2 spawn = {0, 0};
    const char *tiles_rle = NULL;
    size_t tiles_rle_len = 0;

    while (*p && *p != '}') {
        if (expect_key(&p, "id"))         { if (!parse_int(&p, &id)) return HN_E_FORMAT; }
        else if (expect_key(&p, "w"))     { if (!parse_int(&p, &w))  return HN_E_FORMAT; }
        else if (expect_key(&p, "h"))     { if (!parse_int(&p, &h))  return HN_E_FORMAT; }
        else if (expect_key(&p, "name"))  { if (!parse_str(&p, name, sizeof(name))) return HN_E_FORMAT; }
        else if (expect_key(&p, "difficulty")) { if (!parse_uint(&p, &difficulty)) return HN_E_FORMAT; }
        else if (expect_key(&p, "par_time_ms")) { if (!parse_int(&p, &par_ms)) return HN_E_FORMAT; }
        else if (expect_key(&p, "spawn")) {
            if (!expect_char(&p, '[')) return HN_E_FORMAT;
            if (!parse_float(&p, &spawn.x)) return HN_E_FORMAT;
            if (!expect_char(&p, ',')) return HN_E_FORMAT;
            if (!parse_float(&p, &spawn.y)) return HN_E_FORMAT;
            if (!expect_char(&p, ']')) return HN_E_FORMAT;
        }
        else if (expect_key(&p, "tiles")) {
            /* Capture the RLE tile string; decoded after the grid is sized. */
            const char *q = skip_ws(p);
            if (*q != '"') return HN_E_FORMAT;
            q++;
            tiles_rle = q;
            while (*q && *q != '"') q++;
            if (*q != '"') return HN_E_FORMAT;
            tiles_rle_len = (size_t)(q - tiles_rle);
            p = q + 1;
        }
        else if (expect_key(&p, "entities")) {
            if (!expect_char(&p, '[')) return HN_E_FORMAT;
            while (*p && *p != ']') {
                if (!expect_char(&p, '{')) return HN_E_FORMAT;
                hn_entity_desc e = {0};
                while (*p && *p != '}') {
                    if (expect_key(&p, "kind"))        { if (!parse_int(&p, (int32_t*)&e.kind)) return HN_E_FORMAT; }
                    else if (expect_key(&p, "x"))      { if (!parse_float(&p, &e.pos.x)) return HN_E_FORMAT; }
                    else if (expect_key(&p, "y"))      { if (!parse_float(&p, &e.pos.y)) return HN_E_FORMAT; }
                    else if (expect_key(&p, "w"))      { if (!parse_float(&p, &e.size.x)) return HN_E_FORMAT; }
                    else if (expect_key(&p, "h"))      { if (!parse_float(&p, &e.size.y)) return HN_E_FORMAT; }
                    else if (expect_key(&p, "flags"))  { if (!parse_uint(&p, &e.flags)) return HN_E_FORMAT; }
                    else if (expect_key(&p, "id"))     { if (!parse_int(&p, &e.id)) return HN_E_FORMAT; }
                    else if (expect_key(&p, "emit"))   { if (!parse_emit_obj(&p, &e.emit)) return HN_E_FORMAT; }
                    else if (expect_key(&p, "listen")) { if (!parse_react_obj(&p, &e.react)) return HN_E_FORMAT; }
                    else return HN_E_FORMAT;
                    if (*p == ',') p++;
                }
                if (!expect_char(&p, '}')) return HN_E_FORMAT;
                hn_level_add_entity(l, &e);
                if (*p == ',') p++;
            }
            if (!expect_char(&p, ']')) return HN_E_FORMAT;
        }
        else {
            /* Unknown key (e.g. "world", "meta", "chapter"): skip its value so
             * forward-compatible fields don't break parsing. */
            char junk[64];
            if (!read_any_key(&p, junk, sizeof(junk))) return HN_E_FORMAT;
            if (!skip_value(&p)) return HN_E_FORMAT;
        }
        if (*p == ',') p++;
    }
    if (w > 0 && h > 0) hn_level_resize(l, w, h);
    l->id = id;
    l->difficulty = difficulty;
    l->par_time_ms = par_ms;
    l->spawn = spawn;
    hn_strncpy(l->name, name, sizeof(l->name));

    /* Decode the RLE tile grid: "count:tile;count:tile;...;*" (row-major).
     * '*' fills the remainder with EMPTY. */
    if (tiles_rle && l->tiles && w > 0 && h > 0) {
        size_t total = (size_t)w * (size_t)h;
        memset(l->tiles, 0, total);
        size_t idx = 0;
        const char *c = tiles_rle;
        const char *end = tiles_rle + tiles_rle_len;
        while (c < end && idx < total) {
            if (*c == '*') break;                  /* rest is EMPTY */
            long count = strtol(c, (char**)&c, 10);
            if (c >= end || *c != ':') break;
            c++;                                   /* skip ':' */
            long tile = strtol(c, (char**)&c, 10);
            for (long k = 0; k < count && idx < total; ++k) {
                l->tiles[idx++] = (uint8_t)tile;
            }
            if (c < end && *c == ';') c++;         /* skip ';' */
        }
    }

    if (!l->entity_count) {
        /* Inject a default spawn + exit. */
        hn_entity_desc spawn_d = { .kind = HN_ENT_PLAYER_SPAWN, .pos = spawn };
        hn_entity_desc exit_d  = { .kind = HN_ENT_EXIT_REAL,
                                   .pos = { spawn.x + (l->tile_w - 2) * HN_TILE_SIZE_PX,
                                            spawn.y } };
        hn_level_add_entity(l, &spawn_d);
        hn_level_add_entity(l, &exit_d);
    } else if (l->entity_count == 1) {
        hn_entity_desc exit_d = { .kind = HN_ENT_EXIT_REAL,
                                  .pos = { spawn.x + 6 * HN_TILE_SIZE_PX, spawn.y } };
        hn_level_add_entity(l, &exit_d);
    }
    return HN_OK;
}

hn_result hn_level_pack(const hn_level *l, void **out, size_t *out_len) {
    if (!l || !out || !out_len) return HN_E_INVALID;
    size_t tile_bytes = (size_t)l->tile_w * l->tile_h;
    size_t ent_bytes = (size_t)l->entity_count * sizeof(hn_entity_desc);
    size_t total = sizeof(hn_level_hdr) + tile_bytes + ent_bytes + 4; /* crc */
    uint8_t *buf = (uint8_t*)malloc(total);
    if (!buf) return HN_E_NOMEM;

    hn_level_hdr hdr;
    memset(&hdr, 0, sizeof(hdr));
    hn_strncpy(hdr.magic, "HNLV", sizeof(hdr.magic));
    hdr.version = 1;
    hdr.w = l->tile_w;
    hdr.h = l->tile_h;
    hdr.difficulty = l->difficulty;
    hdr.par_time_ms = l->par_time_ms;
    hdr.entity_count = l->entity_count;
    hdr.flags = 0;
    hn_strncpy(hdr.name, l->name, sizeof(hdr.name));

    uint8_t *p = buf;
    memcpy(p, &hdr, sizeof(hdr)); p += sizeof(hdr);
    if (tile_bytes) memcpy(p, l->tiles, tile_bytes); p += tile_bytes;
    if (ent_bytes)  memcpy(p, l->entities, ent_bytes); p += ent_bytes;
    /* CRC placeholder */
    uint32_t crc = 0;
    *p = crc; p += 4;

    *out = buf;
    *out_len = total;
    return HN_OK;
}

hn_result hn_level_unpack(hn_level *l, const void *data, size_t data_len) {
    if (!l || !data || data_len < sizeof(hn_level_hdr)) return HN_E_INVALID;
    const hn_level_hdr *hdr = (const hn_level_hdr*)data;
    if (memcmp(hdr->magic, "HNLV", 4) != 0) return HN_E_FORMAT;
    if (hdr->version != 1) return HN_E_UNSUPPORTED;

    hn_level_resize(l, hdr->w, hdr->h);
    l->id = hdr->version;
    l->difficulty = hdr->difficulty;
    l->par_time_ms = hdr->par_time_ms;
    hn_strncpy(l->name, hdr->name, sizeof(l->name));

    const uint8_t *p = (const uint8_t*)data + sizeof(hn_level_hdr);
    size_t tile_bytes = (size_t)hdr->w * hdr->h;
    memcpy(l->tiles, p, tile_bytes); p += tile_bytes;
    for (uint32_t i = 0; i < hdr->entity_count; ++i) {
        hn_entity_desc d;
        memcpy(&d, p, sizeof(d)); p += sizeof(d);
        hn_level_add_entity(l, &d);
    }
    return HN_OK;
}

/* --- Deterministic procedural generator --- */

static uint32_t xorshift(uint32_t *s) {
    uint32_t x = *s;
    x ^= x << 13; x ^= x >> 17; x ^= x << 5;
    *s = x;
    return x;
}

static uint8_t  pick(uint32_t *s, uint8_t lo, uint8_t hi) {
    return lo + (xorshift(s) % (hi - lo + 1));
}

hn_result hn_level_generate(hn_level *l, uint32_t seed, uint32_t difficulty) {
    if (!l) return HN_E_INVALID;
    int32_t w = 48, h = 18;
    if (difficulty >= 2) { w = 64; h = 22; }
    if (difficulty >= 3) { w = 80; h = 28; }
    hn_level_resize(l, w, h);
    memset(l->tiles, 0, (size_t)w * h);

    uint32_t r = seed ? seed : 0x12345678u;
    /* Floor */
    for (int32_t x = 0; x < w; ++x) l->tiles[(h-1)*w + x] = HN_TILE_SOLID;
    /* Platforms */
    int32_t platforms = 8 + (int32_t)difficulty * 4;
    for (int32_t i = 0; i < platforms; ++i) {
        int32_t y = 2 + (int32_t)(xorshift(&r) % (h - 6));
        int32_t x0 = 2 + (int32_t)(xorshift(&r) % (w - 8));
        int32_t len = 2 + (int32_t)(xorshift(&r) % 5);
        for (int32_t x = x0; x < x0 + len && x < w - 1; ++x) {
            uint8_t t = HN_TILE_SOLID;
            if (difficulty >= 2 && (xorshift(&r) & 0x7) == 0) t = HN_TILE_FRAGILE;
            if (difficulty >= 3 && (xorshift(&r) & 0xF) == 0) t = HN_TILE_HAZARD;
            l->tiles[y * w + x] = t;
        }
    }
    /* Spikes (hazards) on the floor */
    int32_t spikes = 2 + (int32_t)difficulty * 4;
    for (int32_t i = 0; i < spikes; ++i) {
        int32_t x = 2 + (int32_t)(xorshift(&r) % (w - 4));
        l->tiles[(h - 2) * w + x] = HN_TILE_HAZARD;
    }
    /* Hidden tile (looks empty until stepped on) */
    if (difficulty >= 1) {
        int32_t hx = w / 2, hy = h - 3;
        l->tiles[hy * w + hx] = HN_TILE_HIDDEN;
    }
    /* Player spawn + real exit */
    hn_v2 spawn = { HN_TILE_SIZE_PX * 1.5f, (h - 3) * HN_TILE_SIZE_PX };
    hn_v2 exitp = { (w - 2) * HN_TILE_SIZE_PX, (h - 3) * HN_TILE_SIZE_PX };

    hn_entity_desc spawn_d = { .kind = HN_ENT_PLAYER_SPAWN, .pos = spawn };
    hn_entity_desc exit_d  = { .kind = HN_ENT_EXIT_REAL, .pos = exitp };
    hn_level_add_entity(l, &spawn_d);
    hn_level_add_entity(l, &exit_d);

    /* Fake exit that's actually a trap */
    if (difficulty >= 1) {
        hn_v2 fexit = { spawn.x + 6 * HN_TILE_SIZE_PX, (h - 3) * HN_TILE_SIZE_PX };
        hn_entity_desc f = { .kind = HN_ENT_EXIT_FAKE, .pos = fexit };
        hn_level_add_entity(l, &f);
    }
    /* A couple of checkpoints */
    if (difficulty >= 1) {
        hn_entity_desc cp = { .kind = HN_ENT_CHECKPOINT, .pos = { spawn.x + 12 * HN_TILE_SIZE_PX, (h - 3) * HN_TILE_SIZE_PX } };
        hn_level_add_entity(l, &cp);
    }
    /* Enemies */
    int32_t enemies = 1 + (int32_t)difficulty * 2;
    for (int32_t i = 0; i < enemies; ++i) {
        hn_entity_kind k = HN_ENT_ENEMY_WALKER;
        if (difficulty >= 2 && (xorshift(&r) & 0x3) == 0) k = HN_ENT_ENEMY_FLYER;
        if (difficulty >= 3 && (xorshift(&r) & 0x7) == 0) k = HN_ENT_ENEMY_SHOOTER;
        float ex = spawn.x + 6.0f * HN_TILE_SIZE_PX + (float)(i * 8) * HN_TILE_SIZE_PX;
        hn_entity_desc e = { .kind = k, .pos = { ex, (h - 3) * HN_TILE_SIZE_PX } };
        hn_level_add_entity(l, &e);
    }
    /* Surprise trap */
    if (difficulty >= 2) {
        hn_entity_desc st = { .kind = HN_ENT_TRAP_SURPRISE, .pos = { spawn.x + 8 * HN_TILE_SIZE_PX, (h - 3) * HN_TILE_SIZE_PX } };
        hn_level_add_entity(l, &st);
    }
    l->tile_seed = seed;
    l->difficulty = difficulty;
    return HN_OK;
}