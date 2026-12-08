/*
 * hn_hash.c - FNV-1a + SHA-256
 *
 * SHA-256 implementation based on the public-domain reference by Brad Conte.
 */
#include "hn_hash.h"
#include "hn_str.h"
#include "hn_log.h"

#include <string.h>

#define FNV_OFFSET 2166136261u
#define FNV_PRIME  16777619u

uint32_t hn_fnv1a(const void *data, size_t len) {
    const uint8_t *p = (const uint8_t*)data;
    uint32_t h = FNV_OFFSET;
    for (size_t i = 0; i < len; ++i) {
        h ^= p[i];
        h *= FNV_PRIME;
    }
    return h;
}

uint32_t hn_fnv1a_str(const char *s) {
    if (!s) return 0;
    return hn_fnv1a(s, strlen(s));
}

/* --- SHA-256 (public domain) --- */

static const uint32_t SHA256_K[64] = {
    0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
    0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
    0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
    0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
    0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
    0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
    0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
    0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
};

#define ROTR(x, n) (((x) >> (n)) | ((x) << (32 - (n))))

static void sha256_transform(hn_sha256_ctx *ctx, const uint8_t *data) {
    uint32_t w[64];
    for (int i = 0; i < 16; ++i) {
        w[i] = ((uint32_t)data[i*4] << 24) | ((uint32_t)data[i*4+1] << 16) |
               ((uint32_t)data[i*4+2] << 8) | (uint32_t)data[i*4+3];
    }
    for (int i = 16; i < 64; ++i) {
        uint32_t s0 = ROTR(w[i-15], 7) ^ ROTR(w[i-15], 18) ^ (w[i-15] >> 3);
        uint32_t s1 = ROTR(w[i-2], 17) ^ ROTR(w[i-2], 19) ^ (w[i-2] >> 10);
        w[i] = w[i-16] + s0 + w[i-7] + s1;
    }
    uint32_t a=ctx->state[0], b=ctx->state[1], c=ctx->state[2], d=ctx->state[3];
    uint32_t e=ctx->state[4], f=ctx->state[5], g=ctx->state[6], h=ctx->state[7];
    for (int i = 0; i < 64; ++i) {
        uint32_t S1 = ROTR(e,6) ^ ROTR(e,11) ^ ROTR(e,25);
        uint32_t ch = (e & f) ^ ((~e) & g);
        uint32_t t1 = h + S1 + ch + SHA256_K[i] + w[i];
        uint32_t S0 = ROTR(a,2) ^ ROTR(a,13) ^ ROTR(a,22);
        uint32_t mj = (a & b) ^ (a & c) ^ (b & c);
        uint32_t t2 = S0 + mj;
        h = g; g = f; f = e; e = d + t1;
        d = c; c = b; b = a; a = t1 + t2;
    }
    ctx->state[0]+=a; ctx->state[1]+=b; ctx->state[2]+=c; ctx->state[3]+=d;
    ctx->state[4]+=e; ctx->state[5]+=f; ctx->state[6]+=g; ctx->state[7]+=h;
}

void hn_sha256_init(hn_sha256_ctx *ctx) {
    ctx->state[0]=0x6a09e667; ctx->state[1]=0xbb67ae85;
    ctx->state[2]=0x3c6ef372; ctx->state[3]=0xa54ff53a;
    ctx->state[4]=0x510e527f; ctx->state[5]=0x9b05688c;
    ctx->state[6]=0x1f83d9ab; ctx->state[7]=0x5be0cd19;
    ctx->bitlen = 0;
    ctx->buffer_len = 0;
}

void hn_sha256_update(hn_sha256_ctx *ctx, const void *data, size_t len) {
    const uint8_t *p = (const uint8_t*)data;
    while (len > 0) {
        size_t room = 64 - ctx->buffer_len;
        size_t chunk = len < room ? len : room;
        memcpy(ctx->buffer + ctx->buffer_len, p, chunk);
        ctx->buffer_len += chunk;
        p += chunk;
        len -= chunk;
        if (ctx->buffer_len == 64) {
            sha256_transform(ctx, ctx->buffer);
            ctx->bitlen += 512;
            ctx->buffer_len = 0;
        }
    }
}

void hn_sha256_final(hn_sha256_ctx *ctx, hn_sha256 *out) {
    ctx->bitlen += (uint64_t)ctx->buffer_len * 8;
    ctx->buffer[ctx->buffer_len++] = 0x80;
    if (ctx->buffer_len > 56) {
        while (ctx->buffer_len < 64) ctx->buffer[ctx->buffer_len++] = 0;
        sha256_transform(ctx, ctx->buffer);
        ctx->buffer_len = 0;
    }
    while (ctx->buffer_len < 56) ctx->buffer[ctx->buffer_len++] = 0;
    for (int i = 7; i >= 0; --i) {
        ctx->buffer[ctx->buffer_len++] = (uint8_t)((ctx->bitlen >> (i*8)) & 0xFF);
    }
    sha256_transform(ctx, ctx->buffer);
    for (int i = 0; i < 8; ++i) {
        out->bytes[i*4+0] = (uint8_t)((ctx->state[i] >> 24) & 0xFF);
        out->bytes[i*4+1] = (uint8_t)((ctx->state[i] >> 16) & 0xFF);
        out->bytes[i*4+2] = (uint8_t)((ctx->state[i] >> 8) & 0xFF);
        out->bytes[i*4+3] = (uint8_t)(ctx->state[i] & 0xFF);
    }
}

hn_sha256 hn_sha256_of(const void *data, size_t len) {
    hn_sha256_ctx ctx; hn_sha256 out;
    hn_sha256_init(&ctx);
    hn_sha256_update(&ctx, data, len);
    hn_sha256_final(&ctx, &out);
    return out;
}

static int hex_nibble(uint8_t b, char *out) {
    static const char hex[] = "0123456789abcdef";
    out[0] = hex[b & 0xF];
    out[1] = hex[(b >> 4) & 0xF];
    return 2;
}

void hn_sha256_to_hex(const hn_sha256 *h, char *out65) {
    for (int i = 0; i < HN_SHA256_DIGEST_SIZE; ++i) {
        hex_nibble(h->bytes[i], out65 + i*2);
    }
    out65[64] = 0;
}

bool hn_sha256_from_hex(const char *hex, hn_sha256 *out) {
    if (!hex) return false;
    size_t n = strlen(hex);
    if (n != 64) return false;
    for (int i = 0; i < 32; ++i) {
        char c1 = hex[i*2], c2 = hex[i*2+1];
        int h1 = (c1 >= '0' && c1 <= '9') ? c1 - '0' :
                 (c1 >= 'a' && c1 <= 'f') ? c1 - 'a' + 10 :
                 (c1 >= 'A' && c1 <= 'F') ? c1 - 'A' + 10 : -1;
        int h2 = (c2 >= '0' && c2 <= '9') ? c2 - '0' :
                 (c2 >= 'a' && c2 <= 'f') ? c2 - 'a' + 10 :
                 (c2 >= 'A' && c2 <= 'F') ? c2 - 'A' + 10 : -1;
        if (h1 < 0 || h2 < 0) return false;
        out->bytes[i] = (uint8_t)((h1 << 4) | h2);
    }
    return true;
}