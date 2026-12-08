/*
 * hn_entity.c
 */
#include "hn_entity.h"
#include "hn_alloc.h"
#include "hn_log.h"
#include "hn_math.h"

#include <stdlib.h>
#include <string.h>

#define TAG "entity"

hn_result hn_entity_world_init(hn_entity_world *w, int32_t cap) {
    if (!w || cap <= 0) return HN_E_INVALID;
    w->pool = (hn_entity*)hn_alloc_calloc(hn_alloc(), cap, sizeof(hn_entity));
    if (!w->pool) return HN_E_NOMEM;
    w->count = 0;
    w->cap = cap;
    w->next_id = 1;
    return HN_OK;
}

void hn_entity_world_clear(hn_entity_world *w) {
    if (!w) return;
    memset(w->pool, 0, sizeof(hn_entity) * w->cap);
    w->count = 0;
}

hn_entity *hn_entity_by_index(hn_entity_world *w, int32_t idx) {
    if (!w || idx < 0 || idx >= w->cap) return NULL;
    return &w->pool[idx];
}

hn_entity *hn_entity_get(hn_entity_world *w, int32_t id) {
    for (int32_t i = 0; i < w->count; ++i) {
        if (w->pool[i].id == id) return &w->pool[i];
    }
    return NULL;
}

hn_result hn_entity_spawn(hn_entity_world *w, const hn_entity_desc *d, hn_v2 at) {
    if (!w || !d) return HN_E_INVALID;
    if (w->count >= w->cap) return HN_E_BOUNDS;
    hn_entity *e = &w->pool[w->count++];
    memset(e, 0, sizeof(*e));
    e->kind = d->kind;
    e->pos = at;
    e->size = d->size.x > 0 && d->size.y > 0
              ? d->size
              : hn_v2_make(HN_TILE_SIZE_PX * 0.8f, HN_TILE_SIZE_PX * 0.8f);
    e->vel = hn_v2_make(0, 0);
    e->spawn = at;
    e->hitbox = hn_aabb_make(at.x - e->size.x * 0.5f,
                              at.y - e->size.y,
                              e->size.x, e->size.y);
    e->flags = d->flags;
    e->id = (d->id > 0) ? d->id : (int32_t)w->next_id++;
    e->state = HN_ESTATE_IDLE;
    e->hp = 1;
    e->facing = 1.0f;
    e->gravity_scale = 1.0f;
    e->palette = (uint8_t)(d->flags & 0xFF);
    e->emit = d->emit;
    e->react = d->react;
    return HN_OK;
}

void hn_entity_kill(hn_entity_world *w, int32_t id) {
    if (!w) return;
    hn_entity *e = hn_entity_get(w, id);
    if (e) e->state = HN_ESTATE_DEAD;
}