/*
 * hn_jni.c
 *
 * JNI surface exposed to com.ultrahacker.heynoob.engine.GameEngine
 */
#include <jni.h>
#include <string.h>

#include "hn_common.h"
#include "hn_log.h"
#include "hn_game.h"
#include "hn_input.h"
#include "hn_save.h"
#include "hn_achievements.h"
#include "hn_stats.h"
#include "hn_platform_android.h"
#include "hn_render.h"
#include "hn_logic.h"
#include "hn_validate.h"
#include "hn_jni.h"   /* forward declarations for the hn_native_* functions */

#define TAG "jni"

/* C-safe export macro. In a .c translation unit functions already have C
 * linkage, so we only need the JNI visibility/calling-convention markers. */
#ifndef JNI_EXPORT
#define JNI_EXPORT JNIEXPORT
#endif

JavaVM *g_jvm = NULL;
void   *g_asset_manager = NULL;

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)reserved;
    g_jvm = vm;
    hn_log_init();
    HN_LOGI(TAG, "JNI_OnLoad complete");
    return JNI_VERSION_1_6;
}

HN_API void hn_set_java_vm(JavaVM *vm) { g_jvm = vm; }
HN_API void hn_set_asset_manager(void *mgr) { g_asset_manager = mgr; }

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeInit(JNIEnv *env, jclass clz, jstring settings_json) {
    (void)clz;
    const char *s = settings_json ? (*env)->GetStringUTFChars(env, settings_json, NULL) : "{}";
    int32_t r = hn_native_init(s);
    if (settings_json) (*env)->ReleaseStringUTFChars(env, settings_json, s);
    HN_LOGI(TAG, "nativeInit -> %d", r);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeShutdown(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    hn_native_shutdown();
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeLoadLevel(JNIEnv *env, jclass clz, jint level_id) {
    (void)env; (void)clz;
    hn_native_load_level((int32_t)level_id);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeLoadSeed(JNIEnv *env, jclass clz, jint level_id, jlong seed) {
    (void)env; (void)clz;
    hn_native_load_seed((int32_t)level_id, (uint32_t)seed);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeLoadLevelJson(JNIEnv *env, jclass clz, jint level_id, jstring json) {
    (void)clz;
    if (!json) { hn_native_load_level((int32_t)level_id); return; }
    const char *s = (*env)->GetStringUTFChars(env, json, NULL);
    jsize len = (*env)->GetStringUTFLength(env, json);
    hn_native_load_level_json((int32_t)level_id, s, (int32_t)len);
    (*env)->ReleaseStringUTFChars(env, json, s);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeUnloadLevel(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    hn_native_unload_level();
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativePause(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    hn_native_pause();
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeResume(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    hn_native_resume();
}

JNI_EXPORT jboolean JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeGrantExtraLife(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return hn_native_grant_extra_life() ? JNI_TRUE : JNI_FALSE;
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeExtraLivesRemaining(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jint)hn_native_extra_lives_remaining();
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeRestart(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    hn_native_restart();
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeStep(JNIEnv *env, jclass clz, jfloat dt) {
    (void)env; (void)clz;
    hn_native_step((float)dt);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeSetInput(JNIEnv *env, jclass clz, jbyteArray blob) {
    (void)clz;
    if (!blob) return;
    jsize len = (*env)->GetArrayLength(env, blob);
    jbyte *bytes = (*env)->GetByteArrayElements(env, blob, NULL);
    hn_native_set_input((const int8_t*)bytes, (int32_t)len);
    (*env)->ReleaseByteArrayElements(env, blob, bytes, JNI_ABORT);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeSetButtons(JNIEnv *env, jclass clz,
                                                                    jint held, jfloat px, jfloat py) {
    (void)env; (void)clz;
    hn_native_set_buttons((int32_t)held, (float)px, (float)py);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeSetButtons2(JNIEnv *env, jclass clz,
                                                                     jint held, jint pressed) {
    (void)env; (void)clz;
    hn_native_set_buttons2((int32_t)held, (int32_t)pressed);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeSetSensitivity(JNIEnv *env, jclass clz, jfloat s) {
    (void)env; (void)clz;
    hn_player_set_sensitivity((float)s);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeSetArchetype(JNIEnv *env, jclass clz, jint archetype) {
    (void)env; (void)clz;
    hn_logic_set_archetype((int)archetype);
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeValidateLevel(JNIEnv *env, jclass clz, jstring json) {
    (void)clz;
    if (!json) return (jint)HN_VALID_NO_EXIT;
    const char *s = (*env)->GetStringUTFChars(env, json, NULL);
    jsize len = (*env)->GetStringUTFLength(env, json);
    hn_validate_result r = HN_VALID_TOO_BIG;
    hn_level *l = NULL;
    if (hn_level_alloc(&l) == HN_OK && l) {
        if (hn_level_from_json(l, s, (size_t)len) == HN_OK) {
            r = hn_validate_level(l, NULL);
        }
        hn_level_free(l);
    }
    (*env)->ReleaseStringUTFChars(env, json, s);
    return (jint)r;
}

/* Pop one queued sound id (0 when the queue is empty). The Java side calls
 * this in a loop each frame so multiple same-frame events all play. */
JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeTakeSoundEvents(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jint)hn_game_pop_sound();
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeRenderFormat(JNIEnv *env, jclass clz, jintArray out) {
    (void)clz;
    int32_t w = 0, h = 0, s = 0;
    int32_t bpp = hn_native_render(&w, &h, &s);
    jint arr[3] = { bpp, w, h };
    (*env)->SetIntArrayRegion(env, out, 0, 3, arr);
    return (jint)(w * h * bpp);
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeCopyRender(JNIEnv *env, jclass clz, jbyteArray out) {
    (void)clz;
    const uint8_t *src = hn_native_render_buffer();
    if (!src) return 0;
    int32_t w = 0, h = 0, s = 0;
    int32_t bpp = hn_native_render(&w, &h, &s);
    jsize cap = (*env)->GetArrayLength(env, out);
    jsize bytes = (jsize)(w * h * bpp);
    if (bytes > cap) bytes = cap;
    (*env)->SetByteArrayRegion(env, out, 0, bytes, (const jbyte*)src);
    return bytes;
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeGameState(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jint)hn_native_game_state();
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeDeaths(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jint)hn_native_deaths();
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeLevelCoins(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jint)hn_native_level_coins();
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeLevelParTimeMs(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jint)hn_native_level_par_time_ms();
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeLevelTotalCoins(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jint)hn_native_level_total_coins();
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeSetSkin(JNIEnv *env, jclass clz, jint skinId) {
    (void)env; (void)clz;
    hn_game_set_skin(hn_game_instance(), (int32_t)skinId);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeSetTheme(JNIEnv *env, jclass clz, jint themeId) {
    (void)env; (void)clz;
    hn_game_set_theme(hn_game_instance(), (int32_t)themeId);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeSetHat(JNIEnv *env, jclass clz, jint hatId) {
    (void)env; (void)clz;
    hn_game_set_hat(hn_game_instance(), (int32_t)hatId);
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeSetTrail(JNIEnv *env, jclass clz, jint trailId) {
    (void)env; (void)clz;
    hn_game_set_trail(hn_game_instance(), (int32_t)trailId);
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeTimeMs(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jint)hn_native_time_ms();
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeLevelId(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jint)hn_native_level_id();
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeAchievementProgress(JNIEnv *env, jclass clz, jstring id, jint value) {
    (void)clz;
    const char *s = id ? (*env)->GetStringUTFChars(env, id, NULL) : "";
    int32_t r = hn_native_achievement_progress(s, (int32_t)value);
    if (id) (*env)->ReleaseStringUTFChars(env, id, s);
    return (jint)r;
}

JNI_EXPORT jint JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeAchievementUnlock(JNIEnv *env, jclass clz, jstring id) {
    (void)clz;
    const char *s = id ? (*env)->GetStringUTFChars(env, id, NULL) : "";
    int32_t r = hn_native_achievement_unlock(s);
    if (id) (*env)->ReleaseStringUTFChars(env, id, s);
    return (jint)r;
}

JNI_EXPORT jlong JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeTotalPlaytime(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jlong)hn_native_total_playtime();
}

JNI_EXPORT jlong JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeTotalDeaths(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jlong)hn_native_total_deaths();
}

JNI_EXPORT jlong JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeTotalCompletions(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    return (jlong)hn_native_total_completions();
}

JNI_EXPORT jlong JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeTotalJumps(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    hn_stats_summary s; hn_stats_summary_get(&s);
    return (jlong)s.total_jumps;
}

JNI_EXPORT jlong JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeTotalDashes(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    hn_stats_summary s; hn_stats_summary_get(&s);
    return (jlong)s.total_dashes;
}

JNI_EXPORT jlong JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeFakeExits(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    hn_stats_summary s; hn_stats_summary_get(&s);
    return (jlong)s.fake_exits_used;
}

JNI_EXPORT jlong JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeHiddenTraps(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    hn_stats_summary s; hn_stats_summary_get(&s);
    return (jlong)s.hidden_traps_triggered;
}

JNI_EXPORT void JNICALL
Java_com_ultrahacker_heynoob_engine_NativeBridge_nativeSetPaths(JNIEnv *env, jclass clz,
                                                                  jstring app, jstring cache,
                                                                  jstring ext, jstring tmp) {
    (void)clz;
    const char *a = app   ? (*env)->GetStringUTFChars(env, app,   NULL) : NULL;
    const char *c = cache ? (*env)->GetStringUTFChars(env, cache, NULL) : NULL;
    const char *e = ext   ? (*env)->GetStringUTFChars(env, ext,   NULL) : NULL;
    const char *t = tmp   ? (*env)->GetStringUTFChars(env, tmp,   NULL) : NULL;
    hn_platform_set_dirs(a, c, e, t);
    if (app)   (*env)->ReleaseStringUTFChars(env, app,   a);
    if (cache) (*env)->ReleaseStringUTFChars(env, cache, c);
    if (ext)   (*env)->ReleaseStringUTFChars(env, ext,   e);
    if (tmp)   (*env)->ReleaseStringUTFChars(env, tmp,   t);
}

/* --- Pure-C side of the API (called from JNI wrappers) --- */

HN_API int32_t hn_native_init(const char *settings_json) {
    (void)settings_json;
    hn_settings s = {0};
    s.music_volume = 0.8f; s.sfx_volume = 0.9f;
    s.haptics = true; s.difficulty = HN_DIFF_NORMAL; s.quality = 1;
    return (int32_t)hn_game_init(s);
}

HN_API void hn_native_shutdown(void) { hn_game_shutdown(); }
HN_API int32_t hn_native_load_level(int32_t level_id) { return (int32_t)hn_game_load_level(level_id); }
HN_API int32_t hn_native_load_seed(int32_t level_id, uint32_t seed) { return (int32_t)hn_game_load_level_seed(level_id, seed); }
HN_API int32_t hn_native_load_level_json(int32_t level_id, const char *json, int32_t len) {
    return (int32_t)hn_game_load_level_json(level_id, json, (size_t)(len > 0 ? len : 0));
}
HN_API void hn_native_unload_level(void) { hn_game_unload_level(); }
HN_API void hn_native_pause(void) { hn_game_pause(); }
HN_API void hn_native_resume(void) { hn_game_resume(); }
HN_API bool hn_native_grant_extra_life(void) { return hn_game_grant_extra_life(); }
HN_API int32_t hn_native_extra_lives_remaining(void) {
    return (int32_t)hn_game_extra_lives_remaining(hn_game_instance());
}
HN_API void hn_native_restart(void) { hn_game_restart_level(); }

HN_API void hn_native_set_input(const int8_t *blob, int32_t len) {
    hn_input_state s;
    memset(&s, 0, sizeof(s));
    if (blob && len >= (int)sizeof(hn_input_state)) {
        memcpy(&s, blob, sizeof(hn_input_state));
    }
    hn_game_set_input(&s);
}

/* Explicit-field input. `pressed` carries momentary presses latched on the Java
 * side (jump/dash) so a fast tap between frames is never dropped; we OR it with
 * the freshly-held edge. `released` still comes from the held-mask delta. */
static uint32_t s_prev_held = 0;
HN_API void hn_native_set_buttons2(int32_t held, int32_t pressed) {
    hn_input_state s;
    memset(&s, 0, sizeof(s));
    uint32_t h = (uint32_t)held;
    s.buttons_held = h | (uint32_t)pressed;   /* ensure latched taps count as held this frame */
    s.buttons_pressed = ((uint32_t)pressed) | (h & ~s_prev_held);
    s.buttons_released = ~h & s_prev_held;
    s.pointer_count = 1;
    s.pointers[0].active = (s.buttons_held != 0);
    s_prev_held = h;
    hn_game_set_input(&s);
}

/* Back-compat wrapper (no explicit pressed mask). */
HN_API void hn_native_set_buttons(int32_t held, float px, float py) {
    (void)px; (void)py;
    hn_native_set_buttons2(held, 0);
}

HN_API void hn_native_step(float dt) { hn_game_update(dt); }

HN_API int32_t hn_native_render_bytes_per_pixel(void) { return 4; }

/* Render the current frame into the software framebuffer and report its size.
 * The pixel data is fetched separately via hn_native_render_buffer(). */
static const uint8_t *g_last_frame = NULL;

HN_API int32_t hn_native_render(int32_t *out_w, int32_t *out_h, int32_t *out_stride) {
    g_last_frame = hn_render_frame(hn_game_instance(), out_w, out_h, out_stride);
    return 4; /* bytes per pixel (RGBA8888) */
}

HN_API const uint8_t *hn_native_render_buffer(void) {
    if (!g_last_frame) {
        int32_t w, h, s;
        g_last_frame = hn_render_frame(hn_game_instance(), &w, &h, &s);
    }
    return g_last_frame;
}

HN_API int32_t hn_native_level_id(void)  { return hn_game_current_level(hn_game_instance()); }
HN_API int32_t hn_native_deaths(void)    { return (int32_t)hn_game_deaths(hn_game_instance()); }
HN_API int32_t hn_native_level_coins(void) { return (int32_t)hn_game_coins(hn_game_instance()); }
HN_API int32_t hn_native_time_ms(void)   { return (int32_t)hn_game_time_ms(hn_game_instance()); }
HN_API int32_t hn_native_game_state(void) { return (int32_t)hn_game_instance()->state; }

/* Level par time in ms (0 if unset) -- powers the "Quick Feet" achievement
 * (clear a level under its par time). Read directly from the loaded level's
 * par_time_ms field, same as clear_gradient()/draw_player() read skin_id
 * etc. directly off hn_game -- no separate accessor needed on the C side. */
HN_API uint32_t hn_native_level_par_time_ms(void) {
    hn_game *g = hn_game_instance();
    return (g && g->level) ? g->level->par_time_ms : 0;
}

/* Total number of coin entities placed in the current level (not how many
 * the player has collected -- that's hn_native_level_coins()). Powers the
 * "Coin Hoarder" achievement (collect every coin in a level). Counted on
 * demand by scanning the level's entity descriptors rather than cached,
 * since it's only queried once per level completion, not every frame. */
HN_API int32_t hn_native_level_total_coins(void) {
    hn_game *g = hn_game_instance();
    if (!g || !g->level) return 0;
    int32_t n = 0;
    for (int32_t i = 0; i < g->level->entity_count; ++i) {
        if (g->level->entities[i].kind == HN_ENT_COIN) n++;
    }
    return n;
}

HN_API int32_t hn_native_save_progress(const char *json, int32_t len) {
    (void)json; (void)len;
    hn_save_state s;
    hn_save_load(&s);
    return hn_save_store(&s) == HN_OK ? 0 : -1;
}
HN_API int32_t hn_native_load_progress(char **out_json, int32_t *out_len) {
    if (out_json) *out_json = NULL;
    if (out_len) *out_len = 0;
    return 0;
}

HN_API int32_t hn_native_achievement_progress(const char *id, int32_t value) {
    return (int32_t)hn_achievements_progress(id, value);
}
HN_API int32_t hn_native_achievement_unlock(const char *id) {
    return (int32_t)hn_achievements_unlock(id);
}

HN_API int64_t hn_native_total_playtime(void) {
    hn_stats_summary s; hn_stats_summary_get(&s);
    return s.total_playtime_ms;
}
HN_API int64_t hn_native_total_deaths(void) {
    hn_stats_summary s; hn_stats_summary_get(&s);
    return s.total_deaths;
}
HN_API int64_t hn_native_total_completions(void) {
    hn_stats_summary s; hn_stats_summary_get(&s);
    return s.total_completions;
}