/*
 * hn_math.h
 * Math helpers used by the engine (fixed point, vectors, interpolation).
 */
#ifndef HEYNOOB_MATH_H
#define HEYNOOB_MATH_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

#ifndef HN_PI
#define HN_PI 3.14159265358979323846f
#endif

#define HN_FLT_EPS  1e-5f
#define HN_DEG2RAD(d) ((d) * (HN_PI / 180.0f))
#define HN_RAD2DEG(r) ((r) * (180.0f / HN_PI))

HN_INLINE float hn_clampf(float v, float lo, float hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

HN_INLINE int32_t hn_clampi(int32_t v, int32_t lo, int32_t hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

HN_INLINE float hn_lerpf(float a, float b, float t) {
    return a + (b - a) * t;
}

HN_INLINE float hn_saturate(float v) {
    return hn_clampf(v, 0.0f, 1.0f);
}

HN_INLINE float hn_signf(float v) {
    return (v > 0.0f) - (v < 0.0f);
}

HN_INLINE float hn_minf(float a, float b) { return a < b ? a : b; }
HN_INLINE float hn_maxf(float a, float b) { return a > b ? a : b; }

float hn_sqrtf(float v);
float hn_invsqrtf(float v);     /* fast inverse sqrt */
float hn_sinf(float v);
float hn_cosf(float v);
float hn_atan2f(float y, float x);

hn_v2 hn_v2_make(float x, float y);
hn_v2 hn_v2_add(hn_v2 a, hn_v2 b);
hn_v2 hn_v2_sub(hn_v2 a, hn_v2 b);
hn_v2 hn_v2_scale(hn_v2 a, float s);
hn_v2 hn_v2_neg(hn_v2 a);
float hn_v2_dot(hn_v2 a, hn_v2 b);
float hn_v2_len(hn_v2 a);
float hn_v2_len2(hn_v2 a);
hn_v2 hn_v2_norm(hn_v2 a);

hn_aabb hn_aabb_make(float x, float y, float w, float h);
hn_aabb hn_aabb_translate(hn_aabb b, float dx, float dy);
hn_aabb hn_aabb_expand(hn_aabb b, float pad);
bool    hn_aabb_overlap(hn_aabb a, hn_aabb b);
hn_aabb hn_aabb_intersect(hn_aabb a, hn_aabb b);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_MATH_H */