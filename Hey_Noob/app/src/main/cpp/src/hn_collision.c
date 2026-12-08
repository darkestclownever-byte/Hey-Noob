/*
 * hn_collision.c
 */
#include "hn_collision.h"
#include "hn_math.h"

#include <math.h>

bool hn_collision_aabb_aabb(hn_aabb a, hn_aabb b, hn_collision_info *out) {
    if (a.x >= b.x + b.w || b.x >= a.x + a.w) return false;
    if (a.y >= b.y + b.h || b.y >= a.y + a.h) return false;
    if (out) {
        float dxL = (b.x + b.w) - a.x;
        float dxR = a.x + a.w - b.x;
        float dyT = (b.y + b.h) - a.y;
        float dyB = a.y + a.h - b.y;
        float px = dxL < dxR ? dxL : dxR;
        float py = dyT < dyB ? dyT : dyB;
        if (px < py) {
            out->normal = hn_v2_make(dxL < dxR ? -1 : 1, 0);
            out->penetration = px;
            out->mtv = hn_v2_scale(out->normal, px);
        } else {
            out->normal = hn_v2_make(0, dyT < dyB ? -1 : 1);
            out->penetration = py;
            out->mtv = hn_v2_scale(out->normal, py);
        }
    }
    return true;
}

bool hn_collision_point_aabb(hn_v2 p, hn_aabb b) {
    return p.x >= b.x && p.x <= b.x + b.w && p.y >= b.y && p.y <= b.y + b.h;
}

bool hn_collision_circle_aabb(hn_v2 center, float r, hn_aabb b, hn_collision_info *out) {
    float cx = hn_clampf(center.x, b.x, b.x + b.w);
    float cy = hn_clampf(center.y, b.y, b.y + b.h);
    hn_v2 d = hn_v2_sub(hn_v2_make(cx, cy), center);
    float l2 = hn_v2_len2(d);
    if (l2 <= r * r) {
        if (out) {
            float dl = sqrtf(l2);
            out->normal = dl > 1e-5f ? hn_v2_scale(d, 1.0f / dl) : hn_v2_make(0, -1);
            out->penetration = r - dl;
            out->mtv = hn_v2_scale(out->normal, out->penetration);
        }
        return true;
    }
    return false;
}