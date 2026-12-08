/*
 * hn_str.c - safe string utilities
 */
#include "hn_str.h"

#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <ctype.h>

size_t hn_strlen(const char *s)              { return s ? strlen(s) : 0; }
int    hn_strcmp(const char *a, const char *b) { return strcmp(a, b); }
int    hn_strncmp(const char *a, const char *b, size_t n) { return strncmp(a, b, n); }

char *hn_strncpy(char *dst, const char *src, size_t dst_sz) {
    if (!dst || dst_sz == 0) return dst;
    if (!src) { dst[0] = 0; return dst; }
    size_t i = 0;
    for (; i + 1 < dst_sz && src[i]; ++i) dst[i] = src[i];
    dst[i] = 0;
    return dst;
}

char *hn_strcat(char *dst, const char *src, size_t dst_sz) {
    if (!dst || dst_sz == 0) return dst;
    size_t dst_len = strnlen(dst, dst_sz);
    if (dst_len >= dst_sz) return dst;
    return hn_strncpy(dst + dst_len, src, dst_sz - dst_len);
}

int hn_snprintf(char *dst, size_t dst_sz, const char *fmt, ...) {
    va_list ap; va_start(ap, fmt);
    int n = vsnprintf(dst, dst_sz, fmt, ap);
    va_end(ap);
    if (dst_sz > 0 && n >= (int)dst_sz) dst[dst_sz - 1] = 0;
    return n;
}

long hn_strtol(const char *s, char **end, int base) { return strtol(s, end, base); }
int  hn_atoi(const char *s) { return atoi(s); }

bool hn_starts_with(const char *s, const char *prefix) {
    if (!s || !prefix) return false;
    size_t pl = strlen(prefix);
    return strncmp(s, prefix, pl) == 0;
}

bool hn_ends_with(const char *s, const char *suffix) {
    if (!s || !suffix) return false;
    size_t sl = strlen(s), sufl = strlen(suffix);
    return sl >= sufl && memcmp(s + sl - sufl, suffix, sufl) == 0;
}
/* end of hn_str.c */
