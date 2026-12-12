/*
 * hn_jni.h
 * JNI surface exposed to the Java/Kotlin side.
 */
#ifndef HEYNOOB_JNI_H
#define HEYNOOB_JNI_H

#include "hn_common.h"

/* Only expose the JNI-typed entry points when <jni.h> is already in scope
 * (i.e. in the JNI translation unit). Pure-C engine files include this header
 * solely for the hn_native_* declarations below. */
#ifdef _JNI_H
#define HN_JNI_TYPES_AVAILABLE 1
#endif

#ifdef __cplusplus
extern "C" {
#endif

enum {
    HN_JNI_VERSION = 1,
};

/*
 * Game lifecycle:
 *   nativeInit(settingsBlobJson)
 *   nativeLoadLevel(levelId | seed)
 *   nativeStep(dtSeconds, inputBlob)
 *   nativeShutdown()
 *
 * Renderer hooks (GameRenderer reads framebuffer produced by nativeRender()):
 *   nativeRenderFrame() -> uint8_t* pixels, w, h
 *
 * Save/Stats/Achievements are exposed through dedicated JNI entries.
 */

#ifdef HN_JNI_TYPES_AVAILABLE
HN_API void     hn_set_java_vm(JavaVM *vm);
#endif
HN_API void     hn_set_asset_manager(void *mgr);    /* AAssetManager* */

HN_API int32_t  hn_native_init(const char *settings_json);
HN_API void     hn_native_shutdown(void);

HN_API int32_t  hn_native_load_level(int32_t level_id);
HN_API int32_t  hn_native_load_seed(int32_t level_id, uint32_t seed);
HN_API int32_t  hn_native_load_level_json(int32_t level_id, const char *json, int32_t len);
HN_API void     hn_native_unload_level(void);
HN_API void     hn_native_pause(void);
HN_API void     hn_native_resume(void);
HN_API bool     hn_native_grant_extra_life(void);
HN_API int32_t  hn_native_extra_lives_remaining(void);
HN_API void     hn_native_restart(void);

HN_API void     hn_native_set_input(const int8_t *blob, int32_t len);
HN_API void     hn_native_set_buttons(int32_t held, float px, float py);
HN_API void     hn_native_set_buttons2(int32_t held, int32_t pressed);
HN_API void     hn_native_step(float dt);

HN_API int32_t  hn_native_render_bytes_per_pixel(void);
HN_API int32_t  hn_native_render(int32_t *out_w, int32_t *out_h, int32_t *out_stride);
HN_API const uint8_t *hn_native_render_buffer(void);

HN_API int32_t  hn_native_level_id(void);
HN_API int32_t  hn_native_deaths(void);
HN_API int32_t  hn_native_level_coins(void);
HN_API int32_t  hn_native_time_ms(void);
HN_API uint32_t hn_native_level_par_time_ms(void);
HN_API int32_t  hn_native_level_total_coins(void);
HN_API int32_t  hn_native_game_state(void);

HN_API int32_t  hn_native_save_progress(const char *json, int32_t len);
HN_API int32_t  hn_native_load_progress(char **out_json, int32_t *out_len);

HN_API int32_t  hn_native_achievement_progress(const char *id, int32_t value);
HN_API int32_t  hn_native_achievement_unlock(const char *id);

HN_API int64_t  hn_native_total_playtime(void);
HN_API int64_t  hn_native_total_deaths(void);
HN_API int64_t  hn_native_total_completions(void);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_JNI_H */