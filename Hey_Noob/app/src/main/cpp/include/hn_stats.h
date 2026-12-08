/*
 * hn_stats.h
 * Persisted gameplay statistics: deaths per level, best times, total jumps, etc.
 */
#ifndef HEYNOOB_STATS_H
#define HEYNOOB_STATS_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct hn_stats_entry {
    int32_t level_id;
    uint32_t best_time_ms;
    uint32_t best_deaths;
    uint32_t attempts;
    uint32_t completions;
    int64_t  last_played_ms;
} hn_stats_entry;

typedef struct hn_stats_summary {
    int64_t total_playtime_ms;
    int64_t total_deaths;
    int64_t total_jumps;
    int64_t total_dashes;
    int64_t total_coins;
    int64_t total_completions;
    int64_t fake_exits_used;
    int64_t hidden_traps_triggered;
} hn_stats_summary;

hn_result hn_stats_init(void);
void      hn_stats_shutdown(void);

hn_result hn_stats_record_attempt(int32_t level_id, bool completed, uint32_t time_ms, uint32_t deaths);
hn_result hn_stats_record_jump(void);
hn_result hn_stats_record_dash(void);
hn_result hn_stats_record_coin(void);
hn_result hn_stats_record_fake_exit(void);
hn_result hn_stats_record_hidden_trap(void);

hn_result hn_stats_summary_get(hn_stats_summary *out);
hn_result hn_stats_for_level(int32_t level_id, hn_stats_entry *out);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_STATS_H */