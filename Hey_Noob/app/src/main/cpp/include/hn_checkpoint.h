/*
 * hn_checkpoint.h
 * Player respawn flow with optional checkpoints.
 */
#ifndef HEYNOOB_CHECKPOINT_H
#define HEYNOOB_CHECKPOINT_H

#include "hn_common.h"
#include "hn_entity.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct hn_checkpoint_state {
    bool  has_checkpoint;
    hn_v2 pos;
    float facing;
    int32_t lives_left;
    int32_t coins;
    int32_t keys;
} hn_checkpoint_state;

void hn_checkpoint_reset(hn_checkpoint_state *s, hn_v2 spawn);
void hn_checkpoint_set(hn_checkpoint_state *s, hn_v2 pos, float facing);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_CHECKPOINT_H */