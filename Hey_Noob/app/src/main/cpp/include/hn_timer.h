/*
 * hn_timer.h
 * Monotonic timer used for level time, animation, fixed-step physics.
 */
#ifndef HEYNOOB_TIMER_H
#define HEYNOOB_TIMER_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct hn_timer {
    uint64_t start_ns;
    uint64_t last_ns;
    uint64_t elapsed_ms;
    float    scale;
    bool     paused;
} hn_timer;

void     hn_timer_init(hn_timer *t);
void     hn_timer_tick(hn_timer *t);
void     hn_timer_reset(hn_timer *t);
void     hn_timer_pause(hn_timer *t, bool paused);
uint64_t hn_timer_now_ns(void);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_TIMER_H */