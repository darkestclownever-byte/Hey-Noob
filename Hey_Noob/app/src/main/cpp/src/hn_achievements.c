/*
 * hn_achievements.c
 *
 * Built-in achievement catalog. Server remains the source of truth for
 * unlocking — this module mirrors state for offline display.
 */
#include "hn_achievements.h"
#include "hn_save.h"
#include "hn_alloc.h"
#include "hn_log.h"
#include "hn_str.h"
#include "hn_timer.h"

#include <string.h>

#define TAG "ach"

static const hn_achievement_def k_defs[] = {
    { "first_blood",   "First Death",      "Die for the first time.",              5,   false },
    { "ten_deaths",    "Stubborn",         "Die 10 times in one level.",           10,  true  },
    { "no_checkpoint", "Trust Fall",       "Clear a level without a checkpoint.",  20,  false },
    { "fake_out",      "Tricked",          "Touch a fake exit.",                   10,  true  },
    { "speed_50",      "Quick Feet",       "Clear level 50 under par time.",       25,  false },
    { "world_one",     "World 1 Cleared",  "Complete all World 1 levels.",         30,  false },
    { "world_five",    "World 5 Cleared",  "Complete all World 5 levels.",         50,  false },
    { "all_coins",     "Coin Hoarder",     "Collect all coins in a level.",        15,  true  },
    { "dash_master",   "Dash Master",      "Dash 100 times total.",                20,  false },
    { "survivor",      "Survivor",         "Clear a level on first attempt.",      40,  true  },
    { "explorer",      "Explorer",         "Find 10 hidden traps.",                25,  true  },
    { "vip",           "VIP",              "Unlock the VIP membership.",            0,  true  },
};

static hn_achievement_state *g_states = NULL;
static size_t g_count = 0;

hn_result hn_achievements_init(void) {
    g_count = sizeof(k_defs) / sizeof(k_defs[0]);
    g_states = (hn_achievement_state*)hn_alloc_calloc(hn_alloc(), g_count, sizeof(hn_achievement_state));
    if (!g_states) return HN_E_NOMEM;
    for (size_t i = 0; i < g_count; ++i) {
        hn_strncpy(g_states[i].id, k_defs[i].id, sizeof(g_states[i].id));
        g_states[i].target = 1;
    }
    return HN_OK;
}

void hn_achievements_shutdown(void) {
    if (g_states) hn_alloc_free(hn_alloc(), g_states);
    g_states = NULL;
    g_count = 0;
}

const hn_achievement_def *hn_achievements_list(size_t *out_count) {
    if (out_count) *out_count = g_count;
    return k_defs;
}

static hn_achievement_state *find(const char *id) {
    for (size_t i = 0; i < g_count; ++i) {
        if (strcmp(g_states[i].id, id) == 0) return &g_states[i];
    }
    return NULL;
}

hn_result hn_achievements_unlock(const char *id) {
    hn_achievement_state *s = find(id);
    if (!s) return HN_E_INVALID;
    if (s->unlocked) return HN_OK;
    s->unlocked = true;
    s->unlocked_at_ms = (int64_t)hn_timer_now_ns() / 1000000;
    HN_LOGI(TAG, "achievement unlocked: %s", id);
    return HN_OK;
}

hn_result hn_achievements_progress(const char *id, int32_t current) {
    hn_achievement_state *s = find(id);
    if (!s) return HN_E_INVALID;
    s->progress = current;
    if (current >= s->target) return hn_achievements_unlock(id);
    return HN_OK;
}

bool hn_achievements_is_unlocked(const char *id) {
    hn_achievement_state *s = find(id);
    return s && s->unlocked;
}

hn_result hn_achievements_snapshot(hn_achievement_state *out, size_t cap, size_t *out_count) {
    if (!out || cap < g_count) return HN_E_BOUNDS;
    memcpy(out, g_states, g_count * sizeof(hn_achievement_state));
    if (out_count) *out_count = g_count;
    return HN_OK;
}