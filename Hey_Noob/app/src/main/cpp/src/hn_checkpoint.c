/*
 * hn_checkpoint.c
 */
#include "hn_checkpoint.h"

void hn_checkpoint_reset(hn_checkpoint_state *s, hn_v2 spawn) {
    s->has_checkpoint = false;
    s->pos = spawn;
    s->facing = 1.0f;
    s->lives_left = 3;
    s->coins = 0;
    s->keys = 0;
}

void hn_checkpoint_set(hn_checkpoint_state *s, hn_v2 pos, float facing) {
    s->has_checkpoint = true;
    s->pos = pos;
    s->facing = facing;
}