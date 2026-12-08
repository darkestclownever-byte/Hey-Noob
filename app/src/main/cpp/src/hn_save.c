/*
 * hn_save.c
 *
 * Local save file (binary, integrity-tagged). The Cloud field is reserved
 * for the future cloud save provider; the file format is forward-compatible.
 */
#include "hn_save.h"
#include "hn_save_format.h"
#include "hn_platform_android.h"
#include "hn_alloc.h"
#include "hn_log.h"
#include "hn_str.h"

#include <stdlib.h>
#include <string.h>

#define TAG "save"

#define SAVE_FILE_NAME "progress.bin"
#define SAVE_BACKUP    "progress.bin.bak"

bool hn_save_exists(void) {
    char path[512];
    hn_snprintf(path, sizeof(path), "%s/%s", hn_platform_app_dir(), SAVE_FILE_NAME);
    return hn_platform_path_exists(path);
}

hn_result hn_save_load(hn_save_state *out) {
    char path[512];
    hn_snprintf(path, sizeof(path), "%s/%s", hn_platform_app_dir(), SAVE_FILE_NAME);

    void *data = NULL;
    size_t len = 0;
    hn_result r = hn_platform_read_file(path, &data, &len);
    if (r != HN_OK) {
        HN_LOGI(TAG, "no save yet, starting fresh");
        if (out) memset(out, 0, sizeof(*out));
        return HN_OK;
    }

    hn_save_state s;
    r = hn_save_unpack(data, len, &s);
    free(data);
    if (r != HN_OK) {
        HN_LOGE(TAG, "save unpack failed: %s", hn_result_str(r));
        if (out) memset(out, 0, sizeof(*out));
        return r;
    }
    if (out) *out = s;
    return HN_OK;
}

hn_result hn_save_store(const hn_save_state *s) {
    if (!s) return HN_E_INVALID;
    void *buf = NULL;
    size_t len = 0;
    hn_result r = hn_save_pack(s, &buf, &len);
    if (r != HN_OK) return r;

    char path[512];
    hn_snprintf(path, sizeof(path), "%s/%s", hn_platform_app_dir(), SAVE_FILE_NAME);

    /* write_file with atomic=true writes to "<path>.tmp" then renames over the
     * destination, so a crash mid-write never corrupts the existing save. */
    r = hn_platform_write_file(path, buf, len, true);
    free(buf);
    return r;
}

hn_result hn_save_clear(void) {
    /* Not exposed yet. Kept for parity. */
    return HN_OK;
}

hn_result hn_save_update_progress(hn_save_progress *p, bool merged) {
    (void)p; (void)merged;
    return HN_OK;
}

hn_result hn_save_apply_cloud_state(const hn_save_state *cloud) {
    if (!cloud) return HN_E_INVALID;
    return hn_save_store(cloud);
}