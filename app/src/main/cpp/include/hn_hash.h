/*
 * hn_hash.h
 * Non-cryptographic + cryptographic hashes used by the engine.
 *   - FNV-1a for in-memory keys.
 *   - SHA-256 wrapper backed by platform implementation for content integrity.
 */
#ifndef HEYNOOB_HASH_H
#define HEYNOOB_HASH_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

uint32_t hn_fnv1a(const void *data, size_t len);
uint32_t hn_fnv1a_str(const char *s);

#define HN_SHA256_DIGEST_SIZE 32
typedef struct hn_sha256 {
    uint8_t bytes[HN_SHA256_DIGEST_SIZE];
} hn_sha256;

/* Streaming SHA-256 (init/update/final). */
typedef struct hn_sha256_ctx {
    uint32_t state[8];
    uint64_t bitlen;
    uint8_t  buffer[64];
    size_t   buffer_len;
} hn_sha256_ctx;

void hn_sha256_init(hn_sha256_ctx *ctx);
void hn_sha256_update(hn_sha256_ctx *ctx, const void *data, size_t len);
void hn_sha256_final(hn_sha256_ctx *ctx, hn_sha256 *out);

/* One-shot convenience. */
hn_sha256 hn_sha256_of(const void *data, size_t len);

/* hex encoding (lowercase, no separator) into a 65-byte buffer (incl NUL). */
void hn_sha256_to_hex(const hn_sha256 *h, char *out65);
bool hn_sha256_from_hex(const char *hex, hn_sha256 *out);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_HASH_H */