/*
 * hn_input.c
 */
#include "hn_input.h"
#include <string.h>

void hn_input_begin_frame(hn_input_state *s, uint64_t frame) {
    s->frame = frame;
    s->buttons_pressed = 0;
    s->buttons_released = 0;
    for (int i = 0; i < s->pointer_count; ++i) {
        s->pointers[i].just_pressed = false;
        s->pointers[i].just_released = false;
    }
}

void hn_input_set_pointer(hn_input_state *s, int32_t id, float x, float y, bool down) {
    /* Look for existing. */
    int slot = -1;
    for (int i = 0; i < s->pointer_count; ++i) {
        if (s->pointers[i].id == id) { slot = i; break; }
    }
    if (slot < 0) {
        if (s->pointer_count >= HN_INPUT_MAX_POINTERS) return;
        slot = s->pointer_count++;
        s->pointers[slot] = (hn_pointer){.id = id};
    }
    hn_pointer *p = &s->pointers[slot];
    p->x = x; p->y = y;
    if (down && !p->active)  { p->active = true;  p->just_pressed = true; }
    if (!down && p->active)  { p->active = false; p->just_released = true; }
}

void hn_input_set_button(hn_input_state *s, hn_button b, bool down) {
    bool was = (s->buttons_held & b) != 0;
    if (down && !was) {
        s->buttons_held |= b;
        s->buttons_pressed |= b;
    } else if (!down && was) {
        s->buttons_held &= ~b;
        s->buttons_released |= b;
    }
}

void hn_input_set_tilt(hn_input_state *s, float x, float y) {
    s->tilt.x = x; s->tilt.y = y;
}

uint32_t hn_input_button_state(const hn_input_state *s, hn_button b, hn_action a) {
    switch (a) {
        case HN_ACT_PRESSED:  return (s->buttons_pressed & b) ? 1 : 0;
        case HN_ACT_RELEASED: return (s->buttons_released & b) ? 1 : 0;
        case HN_ACT_HELD:     return (s->buttons_held & b) ? 1 : 0;
    }
    return 0;
}