/*
 * hn_alloc.h
 * Bump + pool + free-list allocator for predictable gameplay memory.
 */
#ifndef HEYNOOB_ALLOC_H
#define HEYNOOB_ALLOC_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct hn_allocator hn_allocator;

hn_allocator *hn_alloc_default(void);  /* built-in arena using the OS */
void          hn_alloc_destroy(hn_allocator *a);

void *hn_alloc_alloc(hn_allocator *a, size_t n);
void *hn_alloc_calloc(hn_allocator *a, size_t n, size_t sz);
void *hn_alloc_realloc(hn_allocator *a, void *p, size_t old_n, size_t new_n);
char *hn_alloc_strdup(hn_allocator *a, const char *s);
void  hn_alloc_free(hn_allocator *a, void *p);   /* pool only; arena ignores */

size_t hn_alloc_used(const hn_allocator *a);
size_t hn_alloc_capacity(const hn_allocator *a);

/* Global accessor used everywhere else. */
hn_allocator *hn_alloc(void);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_ALLOC_H */