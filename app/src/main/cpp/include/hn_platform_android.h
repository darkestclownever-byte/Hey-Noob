/*
 * hn_platform_android.h
 * Thin Android-specific shims (assets, file paths, JNI bridges).
 */
#ifndef HEYNOOB_PLATFORM_ANDROID_H
#define HEYNOOB_PLATFORM_ANDROID_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

const char *hn_platform_app_dir(void);    /* /data/data/<pkg>/files */
const char *hn_platform_cache_dir(void);  /* /data/data/<pkg>/cache */
const char *hn_platform_external_dir(void);
const char *hn_platform_temp_dir(void);

/* Set base directories from the Java side (called once at startup). */
void hn_platform_set_dirs(const char *app, const char *cache,
                          const char *ext, const char *tmp);

hn_result hn_platform_mkdir_p(const char *path);
bool      hn_platform_path_exists(const char *path);

/* Read whole file into buf (caller frees with hn_alloc_free). */
hn_result hn_platform_read_file(const char *path, void **out, size_t *out_len);
hn_result hn_platform_write_file(const char *path, const void *data, size_t len, bool atomic);

/* Asset access (read-only, bundled inside APK). */
hn_result hn_platform_read_asset(const char *name, void **out, size_t *out_len);

const char *hn_platform_get_locale(void);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_PLATFORM_ANDROID_H */