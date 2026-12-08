/*
 * hn_achievements.h
 * Achievement engine. Server is source of truth, client mirrors unlocked state.
 */
#ifndef HEYNOOB_ACHIEVEMENTS_H
#define HEYNOOB_ACHIEVEMENTS_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

#define HN_ACH_MAX 64

typedef struct hn_achievement_def {
    const char *id;
    const char *name;
    const char *description;
    int32_t     points;
    bool        hidden;       /* don't reveal until earned */
} hn_achievement_def;

typedef struct hn_achievement_state {
    char id[40];
    int32_t progress;
    int32_t target;
    bool unlocked;
    int64_t unlocked_at_ms;
} hn_achievement_state;

hn_result hn_achievements_init(void);
void      hn_achievements_shutdown(void);

const hn_achievement_def *hn_achievements_list(size_t *out_count);

hn_result hn_achievements_unlock(const char *id);
hn_result hn_achievements_progress(const char *id, int32_t current);
bool      hn_achievements_is_unlocked(const char *id);
hn_result hn_achievements_snapshot(hn_achievement_state *out, size_t cap, size_t *out_count);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_ACHIEVEMENTS_H */