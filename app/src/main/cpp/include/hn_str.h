/*
 * hn_str.h
 * Safe string utilities.
 */
#ifndef HEYNOOB_STR_H
#define HEYNOOB_STR_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

size_t hn_strlen(const char *s);
int    hn_strcmp(const char *a, const char *b);
int    hn_strncmp(const char *a, const char *b, size_t n);
char  *hn_strncpy(char *dst, const char *src, size_t dst_sz);
char  *hn_strcat(char *dst, const char *src, size_t dst_sz);
int    hn_snprintf(char *dst, size_t dst_sz, const char *fmt, ...);
long   hn_strtol(const char *s, char **end, int base);
int    hn_atoi(const char *s);

bool   hn_starts_with(const char *s, const char *prefix);
bool   hn_ends_with(const char *s, const char *suffix);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_STR_H */