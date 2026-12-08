/*
 * hn_render.h
 * Software renderer: rasterizes the current game state into an RGBA8888
 * framebuffer that the GLES layer uploads as a texture.
 *
 * This is intentionally a simple CPU rasterizer (rects + sprites drawn as
 * colored blocks) so the game is fully playable without a GPU sprite pipeline.
 * It runs comfortably at 60 FPS at the internal resolution below.
 */
#ifndef HEYNOOB_RENDER_H
#define HEYNOOB_RENDER_H

#include "hn_common.h"
#include "hn_game.h"

#ifdef __cplusplus
extern "C" {
#endif

/* Internal render resolution (landscape). Upscaled to the screen by GLES. */
#define HN_RENDER_W 854
#define HN_RENDER_H 480

/* Render the game into the internal framebuffer. Returns the buffer. */
const uint8_t *hn_render_frame(hn_game *g, int32_t *out_w, int32_t *out_h, int32_t *out_stride);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_RENDER_H */