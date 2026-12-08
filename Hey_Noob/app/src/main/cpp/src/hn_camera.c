/*
 * hn_camera.c - 2D camera with smooth follow + deadzone + shake
 */
#include "hn_camera.h"
#include "hn_math.h"

#include <string.h>
#include <math.h>
#include <stdlib.h>

void hn_camera_init(hn_camera *c, float w, float h) {
    memset(c, 0, sizeof(*c));
    c->viewport = hn_v2_make(w, h);
    /* Follow rate in "units per second" for the exponential smoother in
     * hn_camera_update — frame-rate independent (not a per-frame lerp factor). */
    c->smoothing = 10.0f;
    c->deadzone  = hn_aabb_make(w * 0.35f, h * 0.35f, w * 0.3f, h * 0.3f);
}

void hn_camera_resize(hn_camera *c, float w, float h) {
    float px = c->pos.x, py = c->pos.y;
    c->viewport = hn_v2_make(w, h);
    c->deadzone = hn_aabb_make(w * 0.35f, h * 0.35f, w * 0.3f, h * 0.3f);
    c->pos = hn_v2_make(px, py);
}

void hn_camera_set_target(hn_camera *c, hn_v2 target) {
    /* Deadzone is a screen-space rectangle (relative to the camera's top-left).
     * The camera only wants to scroll when the target leaves that rectangle,
     * and only enough to bring it back to the edge. This just records the goal;
     * the actual (frame-rate-independent) smoothing happens in _update(). */
    float rel_x = target.x - c->pos.x;
    float rel_y = target.y - c->pos.y;

    float minX = c->deadzone.x;
    float maxX = c->deadzone.x + c->deadzone.w;
    float minY = c->deadzone.y;
    float maxY = c->deadzone.y + c->deadzone.h;

    c->desired = c->pos;
    if (rel_x < minX)      c->desired.x = target.x - minX;
    else if (rel_x > maxX) c->desired.x = target.x - maxX;
    if (rel_y < minY)      c->desired.y = target.y - minY;
    else if (rel_y > maxY) c->desired.y = target.y - maxY;
}

void hn_camera_shake(hn_camera *c, float amplitude, float duration_s) {
    if (amplitude > c->shake_amp) c->shake_amp = amplitude;
    c->shake_t = duration_s;
}

void hn_camera_update(hn_camera *c, float dt) {
    /* Frame-rate-independent exponential smoothing toward the desired position.
     * factor = 1 - e^(-rate*dt) gives the same visual follow speed at 30, 60 or
     * 120 fps (a fixed per-frame lerp would move twice as fast at 120 fps). */
    float factor = 1.0f - expf(-c->smoothing * dt);
    factor = hn_clampf(factor, 0.0f, 1.0f);
    c->pos.x = hn_lerpf(c->pos.x, c->desired.x, factor);
    c->pos.y = hn_lerpf(c->pos.y, c->desired.y, factor);

    if (c->shake_t > 0.0f) {
        c->shake_t -= dt;
        float t = hn_clampf(c->shake_t, 0.0f, 1.0f);
        float k = c->shake_amp * t;
        c->shake_offset.x = (float)((rand() & 0xFF) - 128) / 128.0f * k;
        c->shake_offset.y = (float)((rand() & 0xFF) - 128) / 128.0f * k;
        if (c->shake_t <= 0.0f) {
            c->shake_amp = 0;
            c->shake_offset = hn_v2_make(0, 0);
        }
    } else {
        c->shake_offset = hn_v2_make(0, 0);
    }
}

hn_v2 hn_camera_world_to_screen(const hn_camera *c, hn_v2 world) {
    return hn_v2_sub(world, hn_v2_add(c->pos, c->shake_offset));
}