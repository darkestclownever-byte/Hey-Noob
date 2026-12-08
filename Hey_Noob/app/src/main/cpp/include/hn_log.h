/*
 * hn_log.h
 * Lightweight logging facade with Android logcat on Android, stderr elsewhere.
 */
#ifndef HEYNOOB_LOG_H
#define HEYNOOB_LOG_H

#include "hn_common.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef enum hn_log_level {
    HN_LOG_VERBOSE = 0,
    HN_LOG_DEBUG   = 1,
    HN_LOG_INFO    = 2,
    HN_LOG_WARN    = 3,
    HN_LOG_ERROR   = 4,
    HN_LOG_FATAL   = 5,
} hn_log_level;

void hn_log_init(void);
void hn_log_set_min_level(hn_log_level level);
hn_log_level hn_log_get_min_level(void);
void hn_log_write(hn_log_level level, const char *tag, const char *fmt, ...);

#define HN_LOGV(tag, ...) hn_log_write(HN_LOG_VERBOSE, (tag), __VA_ARGS__)
#define HN_LOGD(tag, ...) hn_log_write(HN_LOG_DEBUG,   (tag), __VA_ARGS__)
#define HN_LOGI(tag, ...) hn_log_write(HN_LOG_INFO,    (tag), __VA_ARGS__)
#define HN_LOGW(tag, ...) hn_log_write(HN_LOG_WARN,    (tag), __VA_ARGS__)
#define HN_LOGE(tag, ...) hn_log_write(HN_LOG_ERROR,   (tag), __VA_ARGS__)
#define HN_LOGF(tag, ...) hn_log_write(HN_LOG_FATAL,   (tag), __VA_ARGS__)

#ifdef __cplusplus
}
#endif

#endif /* HEYNOOB_LOG_H */