/*
 * hn_save_format.h
 * Save serialization (compact binary + checksum). Cloud-ready.
 */
#ifndef HEYNOOB_SAVE_FORMAT_H
#define HEYNOOB_SAVE_FORMAT_H

#include "hn_common.h"
#include "hn_save.h"

#ifdef __cplusplus
extern "C" {
#endif

hn_result hn_save_pack(const hn_save_state *s, void **out, size_t *out_len);
hn_result hn_save_unpack(const void *data, size_t len, hn_save_state *out);
uint32_t  hn_save_crc(const void *data, size_t len);

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_SAVE_FORMAT_H */