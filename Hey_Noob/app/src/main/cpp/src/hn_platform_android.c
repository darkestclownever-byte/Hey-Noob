/*
 * hn_platform_android.c
 *
 * Android-specific paths + asset reads. Backed by Java calls from the
 * JNI surface; pure-C portion uses standard libc.
 */
#include "hn_platform_android.h"
#include "hn_log.h"
#include "hn_str.h"

#include <stdio.h>
#include <unistd.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <errno.h>

#define TAG "platform"

static char g_app_dir[256] = {0};
static char g_cache_dir[256] = {0};
static char g_external_dir[256] = {0};
static char g_temp_dir[256] = "/data/local/tmp";

const char *hn_platform_app_dir(void)      { return g_app_dir[0]      ? g_app_dir      : "/data/data/com.ultrahacker.heynoob/files"; }
const char *hn_platform_cache_dir(void)    { return g_cache_dir[0]    ? g_cache_dir    : "/data/data/com.ultrahacker.heynoob/cache"; }
const char *hn_platform_external_dir(void) { return g_external_dir[0] ? g_external_dir : "/sdcard/Android/data/com.ultrahacker.heynoob"; }
const char *hn_platform_temp_dir(void)     { return g_temp_dir; }

void hn_platform_set_dirs(const char *app, const char *cache, const char *ext, const char *tmp) {
    if (app)   hn_strncpy(g_app_dir,      app,   sizeof(g_app_dir));
    if (cache) hn_strncpy(g_cache_dir,    cache, sizeof(g_cache_dir));
    if (ext)   hn_strncpy(g_external_dir, ext,   sizeof(g_external_dir));
    if (tmp)   hn_strncpy(g_temp_dir,     tmp,   sizeof(g_temp_dir));
}

hn_result hn_platform_mkdir_p(const char *path) {
    if (!path) return HN_E_INVALID;
    char tmp[512];
    hn_strncpy(tmp, path, sizeof(tmp));
    for (char *p = tmp + 1; *p; ++p) {
        if (*p == '/') {
            *p = 0;
            if (mkdir(tmp, 0700) != 0 && errno != EEXIST) {
                HN_LOGW(TAG, "mkdir %s failed: %s", tmp, strerror(errno));
                *p = '/';
                continue;
            }
            *p = '/';
        }
    }
    if (mkdir(tmp, 0700) != 0 && errno != EEXIST) return HN_E_IO;
    return HN_OK;
}

bool hn_platform_path_exists(const char *path) {
    if (!path) return false;
    struct stat st;
    return stat(path, &st) == 0;
}

hn_result hn_platform_read_file(const char *path, void **out, size_t *out_len) {
    if (!path || !out || !out_len) return HN_E_INVALID;
    FILE *f = fopen(path, "rb");
    if (!f) return HN_E_IO;
    fseek(f, 0, SEEK_END);
    long sz = ftell(f);
    fseek(f, 0, SEEK_SET);
    if (sz <= 0) { fclose(f); return HN_E_IO; }
    void *buf = malloc((size_t)sz);
    if (!buf) { fclose(f); return HN_E_NOMEM; }
    size_t got = fread(buf, 1, (size_t)sz, f);
    fclose(f);
    if (got != (size_t)sz) { free(buf); return HN_E_IO; }
    *out = buf;
    *out_len = (size_t)sz;
    return HN_OK;
}

hn_result hn_platform_write_file(const char *path, const void *data, size_t len, bool atomic) {
    if (!path) return HN_E_INVALID;
    char tmp[512];
    if (atomic) {
        hn_snprintf(tmp, sizeof(tmp), "%s.tmp", path);
    } else {
        hn_strncpy(tmp, path, sizeof(tmp));
    }
    FILE *f = fopen(tmp, "wb");
    if (!f) return HN_E_IO;
    if (len > 0 && data) {
        size_t wrote = fwrite(data, 1, len, f);
        if (wrote != len) { fclose(f); return HN_E_IO; }
    }
    fclose(f);
    if (atomic) {
        if (rename(tmp, path) != 0) {
            /* Fallback: copy. */
            FILE *src = fopen(tmp, "rb");
            FILE *dst = fopen(path, "wb");
            if (!dst) { fclose(src); return HN_E_IO; }
            char buf[4096]; size_t n;
            while ((n = fread(buf, 1, sizeof(buf), src)) > 0) fwrite(buf, 1, n, dst);
            fclose(src); fclose(dst);
            unlink(tmp);
        }
    }
    return HN_OK;
}

hn_result hn_platform_read_asset(const char *name, void **out, size_t *out_len) {
    if (!name || !out || !out_len) return HN_E_INVALID;
    /* Asset access goes through JNI surface, not directly here. */
    return HN_E_UNSUPPORTED;
}

const char *hn_platform_get_locale(void) {
    return "en-US";
}