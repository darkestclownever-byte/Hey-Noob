/*
 * hn_save.h
 * Save system: local file + cloud-ready schema. Versioned, signed, encrypted.
 */
#ifndef HEYNOOB_SAVE_H
#define HEYNOOB_SAVE_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

#define HN_SAVE_MAGIC      0x484E5356u   /* 'HNSV' */
#define HN_SAVE_VERSION    1u

typedef struct hn_save_progress {
    int32_t current_level;
    int32_t furthest_world;
    int32_t furthest_level;
    int32_t coins;
    int32_t total_deaths;
    int32_t total_completions;
    int64_t total_playtime_ms;
    int64_t last_played_at_ms;
    int32_t lives;
    uint32_t difficulty;
    bool    has_cloud;
} hn_save_progress;

typedef struct hn_save_state {
    uint32_t          magic;
    uint32_t          version;
    hn_save_progress  progress;
    uint8_t           settings_blob[128];
    uint8_t           achievements_blob[256];
    uint8_t           reserved[64];
} hn_save_state;

hn_result hn_save_load(hn_save_state *out);
hn_result hn_save_store(const hn_save_state *s);
hn_result hn_save_clear(void);

bool      hn_save_exists(void);

hn_result hn_save_update_progress(hn_save_progress *p, bool merged);
hn_result hn_save_apply_cloud_state(const hn_save_state *cloud);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_SAVE_H */