/*
 * hn_collision.h
 * Swept AABB / dynamic overlap tests. Shared between gameplay and rendering queries.
 */
#ifndef HEYNOOB_COLLISION_H
#define HEYNOOB_COLLISION_H

#include "hn_common.h"
#include "hn_entity.h"
#include "hn_level.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct hn_collision_info {
    hn_v2 mtv;        /* minimum translation vector to separate */
    hn_v2 normal;
    float penetration;
} hn_collision_info;

bool hn_collision_aabb_aabb(hn_aabb a, hn_aabb b, hn_collision_info *out);
bool hn_collision_point_aabb(hn_v2 p, hn_aabb b);
bool hn_collision_circle_aabb(hn_v2 center, float r, hn_aabb b, hn_collision_info *out);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_COLLISION_H */