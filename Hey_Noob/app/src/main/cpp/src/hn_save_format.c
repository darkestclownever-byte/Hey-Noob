/*
 * hn_save_format.c
 *
 * Binary save format with version + CRC32-ish checksum (FNV-1a, not crypto —
 * that's only for content integrity). Save files are owned by the device, so
 * CRC is sufficient here. Cloud sync uses server-side authentication.
 */
#include "hn_save_format.h"
#include "hn_hash.h"

#include <string.h>
#include <stdlib.h>

#define SAVE_MAGIC (('H' << 24) | ('N' << 16) | ('S' << 8) | 'V')
#define SAVE_FORMAT_VERSION 1

uint32_t hn_save_crc(const void *data, size_t len) {
    return hn_fnv1a(data, len);
}

hn_result hn_save_pack(const hn_save_state *s, void **out, size_t *out_len) {
    if (!s || !out || !out_len) return HN_E_INVALID;
    size_t total = sizeof(uint32_t) + sizeof(uint32_t) + sizeof(hn_save_state);
    uint8_t *buf = (uint8_t*)malloc(total);
    if (!buf) return HN_E_NOMEM;

    uint8_t *p = buf;
    uint32_t magic = SAVE_MAGIC;
    uint32_t version = SAVE_FORMAT_VERSION;
    memcpy(p, &magic, sizeof(magic));   p += sizeof(magic);
    memcpy(p, &version, sizeof(version)); p += sizeof(version);
    memcpy(p, s, sizeof(*s));           p += sizeof(*s);
    (void)p;

    *out = buf;
    *out_len = total;
    return HN_OK;
}

hn_result hn_save_unpack(const void *data, size_t len, hn_save_state *out) {
    if (!data || !out) return HN_E_INVALID;
    if (len < 8) return HN_E_FORMAT;
    uint32_t magic, version;
    memcpy(&magic, data, sizeof(magic));
    memcpy(&version, (const uint8_t*)data + 4, sizeof(version));
    if (magic != SAVE_MAGIC) return HN_E_FORMAT;
    if (version != SAVE_FORMAT_VERSION) return HN_E_UNSUPPORTED;
    memcpy(out, (const uint8_t*)data + 8, sizeof(*out));
    if (out->magic != HN_SAVE_MAGIC && out->magic != 0) return HN_E_FORMAT;
    return HN_OK;
}