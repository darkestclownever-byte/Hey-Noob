/*
 * hn_camera.h
 * 2D camera with smooth follow + deadzones.
 */
#ifndef HEYNOOB_CAMERA_H
#define HEYNOOB_CAMERA_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct hn_camera {
    hn_v2  pos;          /* world-space top-left */
    hn_v2  desired;      /* smoothing goal (top-left), set from the target */
    hn_v2  viewport;     /* size in world units */
    float  smoothing;    /* follow rate per second (frame-rate independent) */
    hn_aabb deadzone;    /* in screen units relative to pos */
    float  shake_amp;
    float  shake_t;
    hn_v2  shake_offset;
} hn_camera;

void hn_camera_init(hn_camera *c, float w, float h);
void hn_camera_resize(hn_camera *c, float w, float h);
void hn_camera_set_target(hn_camera *c, hn_v2 target);
void hn_camera_shake(hn_camera *c, float amplitude, float duration_s);
void hn_camera_update(hn_camera *c, float dt);
hn_v2  hn_camera_world_to_screen(const hn_camera *c, hn_v2 world);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_CAMERA_H */