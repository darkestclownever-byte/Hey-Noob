/*
 * hn_input.h
 * Frame-local input snapshot + virtual gamepad / keyboard layout.
 */
#ifndef HEYNOOB_INPUT_H
#define HEYNOOB_INPUT_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

#define HN_INPUT_MAX_POINTERS  8
#define HN_INPUT_MAX_KEYS      32

typedef enum hn_button {
    HN_BTN_LEFT     = 1 << 0,
    HN_BTN_RIGHT    = 1 << 1,
    HN_BTN_UP       = 1 << 2,
    HN_BTN_DOWN     = 1 << 3,
    HN_BTN_JUMP     = 1 << 4,
    HN_BTN_DASH     = 1 << 5,
    HN_BTN_PAUSE    = 1 << 6,
    HN_BTN_RESTART  = 1 << 7,
    HN_BTN_INTERACT = 1 << 8,
} hn_button;

typedef enum hn_action {
    HN_ACT_PRESSED  = 1,   /* edge: just pressed this frame */
    HN_ACT_RELEASED = 2,   /* edge: just released this frame */
    HN_ACT_HELD     = 3,   /* state: currently down */
} hn_action;

typedef struct hn_pointer {
    int32_t id;
    float   x;
    float   y;
    bool    active;
    bool    just_pressed;
    bool    just_released;
} hn_pointer;

typedef struct hn_input_state {
    /* Pointer / touch */
    hn_pointer pointers[HN_INPUT_MAX_POINTERS];
    int32_t    pointer_count;

    /* Aggregated buttons (combination of touch zones, keys, gamepad). */
    uint32_t buttons_held;
    uint32_t buttons_pressed;
    uint32_t buttons_released;

    /* Last absolute movement (e.g., accelerometer-derived tilt). */
    hn_v2 tilt;

    /* Frame counter for which this snapshot is valid. */
    uint64_t frame;
} hn_input_state;

void hn_input_begin_frame(hn_input_state *s, uint64_t frame);
void hn_input_set_pointer(hn_input_state *s, int32_t id, float x, float y, bool down);
void hn_input_set_button(hn_input_state *s, hn_button b, bool down);
void hn_input_set_tilt(hn_input_state *s, float x, float y);

uint32_t hn_input_button_state(const hn_input_state *s, hn_button b, hn_action a);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_INPUT_H */