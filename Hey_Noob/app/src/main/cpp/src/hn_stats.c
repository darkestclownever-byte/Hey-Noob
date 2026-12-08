/*
 * hn_stats.c
 */
#include "hn_stats.h"
#include "hn_save.h"
#include "hn_alloc.h"
#include "hn_log.h"
#include "hn_timer.h"

#include <string.h>

#define TAG "stats"

#define HN_STATS_ENTRIES 1024

static hn_stats_entry  *g_entries = NULL;
static hn_stats_summary g_summary = {0};
static size_t g_entry_count = 0;

hn_result hn_stats_init(void) {
    g_entries = (hn_stats_entry*)hn_alloc_calloc(hn_alloc(), HN_STATS_ENTRIES, sizeof(hn_stats_entry));
    g_entry_count = 0;
    memset(&g_summary, 0, sizeof(g_summary));
    return HN_OK;
}

void hn_stats_shutdown(void) {
    if (g_entries) hn_alloc_free(hn_alloc(), g_entries);
    g_entries = NULL;
    g_entry_count = 0;
}

static hn_stats_entry *find_or_create(int32_t level_id) {
    for (size_t i = 0; i < g_entry_count; ++i) {
        if (g_entries[i].level_id == level_id) return &g_entries[i];
    }
    if (g_entry_count >= HN_STATS_ENTRIES) return NULL;
    hn_stats_entry *e = &g_entries[g_entry_count++];
    e->level_id = level_id;
    return e;
}

hn_result hn_stats_record_attempt(int32_t level_id, bool completed, uint32_t time_ms, uint32_t deaths) {
    hn_stats_entry *e = find_or_create(level_id);
    if (!e) return HN_E_NOMEM;
    e->attempts++;
    e->last_played_ms = (int64_t)hn_timer_now_ns() / 1000000;
    if (completed) {
        e->completions++;
        if (time_ms < e->best_time_ms || e->best_time_ms == 0) e->best_time_ms = time_ms;
        if (deaths < e->best_deaths   || e->best_deaths == 0) e->best_deaths = deaths;
        g_summary.total_completions++;
    }
    return HN_OK;
}

hn_result hn_stats_record_jump(void) { g_summary.total_jumps++; return HN_OK; }
hn_result hn_stats_record_dash(void) { g_summary.total_dashes++; return HN_OK; }
hn_result hn_stats_record_coin(void) { g_summary.total_coins++;  return HN_OK; }
hn_result hn_stats_record_fake_exit(void) { g_summary.fake_exits_used++; return HN_OK; }
hn_result hn_stats_record_hidden_trap(void) { g_summary.hidden_traps_triggered++; return HN_OK; }

hn_result hn_stats_summary_get(hn_stats_summary *out) {
    if (!out) return HN_E_INVALID;
    *out = g_summary;
    return HN_OK;
}

hn_result hn_stats_for_level(int32_t level_id, hn_stats_entry *out) {
    if (!out) return HN_E_INVALID;
    memset(out, 0, sizeof(*out));
    hn_stats_entry *e = find_or_create(level_id);
    if (e) *out = *e;
    return HN_OK;
}