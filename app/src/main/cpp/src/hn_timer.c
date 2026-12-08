/*
 * hn_timer.c
 */
#ifndef _POSIX_C_SOURCE
#define _POSIX_C_SOURCE 200809L
#endif

#include "hn_timer.h"

#include <time.h>

uint64_t hn_timer_now_ns(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t)ts.tv_sec * 1000000000ull + (uint64_t)ts.tv_nsec;
}

void hn_timer_init(hn_timer *t) {
    t->start_ns = hn_timer_now_ns();
    t->last_ns = t->start_ns;
    t->elapsed_ms = 0;
    t->scale = 1.0f;
    t->paused = false;
}

void hn_timer_tick(hn_timer *t) {
    uint64_t now = hn_timer_now_ns();
    if (!t->paused) {
        uint64_t dt = now - t->last_ns;
        t->elapsed_ms += (uint64_t)((double)dt * 1e-6 * t->scale);
    }
    t->last_ns = now;
}

void hn_timer_reset(hn_timer *t) {
    t->start_ns = hn_timer_now_ns();
    t->last_ns = t->start_ns;
    t->elapsed_ms = 0;
    /* BUGFIX: this used to leave `paused` untouched. If the timer was ever
     * paused (e.g. opening the pause menu, or an overlay causing the
     * activity to briefly lose focus), every level loaded afterwards -- for
     * the rest of the session -- would have a timer stuck at 0. Because the
     * exit/victory check in hn_game.c requires elapsed_ms > 250ms before it
     * accepts a win, a stuck-at-0 timer also silently blocked the exit gate
     * from ever working, even though the player was standing right on it. */
    t->paused = false;
}

void hn_timer_pause(hn_timer *t, bool paused) {
    if (paused != t->paused) {
        t->paused = paused;
        if (!paused) t->last_ns = hn_timer_now_ns();
    }
}