/*
 * hn_common.h
 * Shared types and macros for the Hey! Noob native engine.
 */
#ifndef HEYNOOB_COMMON_H
#define HEYNOOB_COMMON_H

#include <stdint.h>
#include <stdbool.h>
#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

#define HN_API __attribute__((visibility("default")))
#define HN_INLINE static inline __attribute__((always_inline))
#define HN_PACKED __attribute__((packed))

/*
 * The engine sources are C11 but use `nullptr` for readability/parity with the
 * C++ JNI shim. Provide it for pre-C23 C compilers.
 */
#if !defined(__cplusplus) && !defined(nullptr) && (__STDC_VERSION__ < 202311L)
#define nullptr ((void *)0)
#endif

/* Compile-time string length helpers. */
#define HN_STRLEN_LIT(s) (sizeof(s) - 1u)

/* Bounds-checked array macro helpers. */
#define HN_ARRAY_LEN(a) (sizeof(a) / sizeof((a)[0]))

/* Branch hints. */
#define HN_LIKELY(x)   __builtin_expect(!!(x), 1)
#define HN_UNLIKELY(x) __builtin_expect(!!(x), 0)

/* 2D vector. */
typedef struct hn_v2 {
    float x;
    float y;
} hn_v2;

/* Integer grid position. */
typedef struct hn_iv2 {
    int32_t x;
    int32_t y;
} hn_iv2;

/* Axis-aligned bounding box. */
typedef struct hn_aabb {
    float x;        /* left */
    float y;        /* top */
    float w;        /* width  (>= 0) */
    float h;        /* height (>= 0) */
} hn_aabb;

/* Result codes returned by native API. */
typedef enum hn_result {
    HN_OK = 0,
    HN_E_INVALID = -1,
    HN_E_NOMEM = -2,
    HN_E_IO = -3,
    HN_E_FORMAT = -4,
    HN_E_HASH = -5,
    HN_E_BOUNDS = -6,
    HN_E_LOCKED = -7,
    HN_E_NETWORK = -8,
    HN_E_LICENSE = -9,
    HN_E_INTEGRITY = -10,
    HN_E_UNSUPPORTED = -11,
    HN_E_TIMEOUT = -12,
    HN_E_CANCELLED = -13,
} hn_result;

const char *hn_result_str(hn_result r);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_COMMON_H */