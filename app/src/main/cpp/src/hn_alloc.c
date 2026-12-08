/*
 * hn_alloc.c - allocator
 *
 * IMPORTANT: this is a thin malloc/free wrapper, NOT a moving arena. The engine
 * holds long-lived pointers (hn_game.level, level->tiles, entities.pool,
 * achievements, stats). A moving/arena allocator that realloc()s its backing
 * store would invalidate all of them on growth — which previously caused
 * use-after-free crashes in hn_physics_step (l->tiles dangling). Using malloc
 * keeps every returned pointer stable for its lifetime.
 */
#include "hn_alloc.h"

#include <stdlib.h>
#include <string.h>

/* Kept only so hn_alloc()/hn_alloc_default() return a stable non-NULL handle;
 * the allocator carries no state (malloc/free are used directly). */
struct hn_allocator {
    size_t live_bytes;   /* best-effort accounting */
};

static hn_allocator g_alloc;

hn_allocator *hn_alloc_default(void) { return &g_alloc; }

void hn_alloc_destroy(hn_allocator *a) {
    if (a) a->live_bytes = 0;
}

void *hn_alloc_alloc(hn_allocator *a, size_t n) {
    if (n == 0) return NULL;
    void *p = malloc(n);
    if (p && a) a->live_bytes += n;
    return p;
}

void *hn_alloc_calloc(hn_allocator *a, size_t n, size_t sz) {
    if (n == 0 || sz == 0) return NULL;
    void *p = calloc(n, sz);
    if (p && a) a->live_bytes += n * sz;
    return p;
}

void *hn_alloc_realloc(hn_allocator *a, void *p, size_t old_n, size_t new_n) {
    (void)old_n;
    if (new_n == 0) { free(p); return NULL; }
    void *np = realloc(p, new_n);
    (void)a;
    return np;
}

char *hn_alloc_strdup(hn_allocator *a, const char *s) {
    if (!s) return NULL;
    size_t n = strlen(s) + 1;
    char *out = (char *)hn_alloc_alloc(a, n);
    if (out) memcpy(out, s, n);
    return out;
}

void hn_alloc_free(hn_allocator *a, void *p) {
    (void)a;
    free(p);
}

size_t hn_alloc_used(const hn_allocator *a)     { return a ? a->live_bytes : 0; }
size_t hn_alloc_capacity(const hn_allocator *a) { return a ? a->live_bytes : 0; }

hn_allocator *hn_alloc(void) { return &g_alloc; }
