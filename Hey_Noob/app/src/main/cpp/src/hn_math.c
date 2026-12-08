/*
 * hn_math.c
 */
#include "hn_math.h"

#include <math.h>

float hn_sqrtf(float v)        { return sqrtf(v); }
float hn_invsqrtf(float v)     { return 1.0f / sqrtf(v); }
float hn_sinf(float v)         { return sinf(v); }
float hn_cosf(float v)         { return cosf(v); }
float hn_atan2f(float y, float x) { return atan2f(y, x); }

hn_v2 hn_v2_make(float x, float y) { hn_v2 r = {x, y}; return r; }
hn_v2 hn_v2_add(hn_v2 a, hn_v2 b) { return hn_v2_make(a.x + b.x, a.y + b.y); }
hn_v2 hn_v2_sub(hn_v2 a, hn_v2 b) { return hn_v2_make(a.x - b.x, a.y - b.y); }
hn_v2 hn_v2_scale(hn_v2 a, float s) { return hn_v2_make(a.x * s, a.y * s); }
hn_v2 hn_v2_neg(hn_v2 a) { return hn_v2_make(-a.x, -a.y); }
float hn_v2_dot(hn_v2 a, hn_v2 b) { return a.x * b.x + a.y * b.y; }
float hn_v2_len2(hn_v2 a) { return a.x * a.x + a.y * a.y; }
float hn_v2_len(hn_v2 a) { return sqrtf(hn_v2_len2(a)); }

hn_v2 hn_v2_norm(hn_v2 a) {
    float l = hn_v2_len(a);
    if (l <= HN_FLT_EPS) return hn_v2_make(0.0f, 0.0f);
    return hn_v2_scale(a, 1.0f / l);
}

hn_aabb hn_aabb_make(float x, float y, float w, float h) {
    hn_aabb b = {x, y, w, h};
    return b;
}

hn_aabb hn_aabb_translate(hn_aabb b, float dx, float dy) {
    return hn_aabb_make(b.x + dx, b.y + dy, b.w, b.h);
}

hn_aabb hn_aabb_expand(hn_aabb b, float pad) {
    return hn_aabb_make(b.x - pad, b.y - pad, b.w + 2*pad, b.h + 2*pad);
}

bool hn_aabb_overlap(hn_aabb a, hn_aabb b) {
    if (a.x + a.w <= b.x) return false;
    if (b.x + b.w <= a.x) return false;
    if (a.y + a.h <= b.y) return false;
    if (b.y + b.h <= a.y) return false;
    return true;
}

hn_aabb hn_aabb_intersect(hn_aabb a, hn_aabb b) {
    float x1 = fmaxf(a.x, b.x);
    float y1 = fmaxf(a.y, b.y);
    float x2 = fminf(a.x + a.w, b.x + b.w);
    float y2 = fminf(a.y + a.h, b.y + b.h);
    return hn_aabb_make(x1, y1, fmaxf(0.0f, x2 - x1), fmaxf(0.0f, y2 - y1));
}