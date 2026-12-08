/*
 * hn_log.c - logging façade
 */
#include "hn_log.h"

#include <stdarg.h>
#include <stdio.h>
#include <time.h>

#if defined(__ANDROID__)
#include <android/log.h>
#endif

static hn_log_level g_min = HN_LOG_INFO;

void hn_log_init(void) {
#if defined(__ANDROID__)
    g_min = HN_LOG_INFO;
#endif
}

void hn_log_set_min_level(hn_log_level level) { g_min = level; }
hn_log_level hn_log_get_min_level(void) { return g_min; }

static int to_android_priority(hn_log_level lvl) {
#if defined(__ANDROID__)
    switch (lvl) {
        case HN_LOG_VERBOSE: return ANDROID_LOG_VERBOSE;
        case HN_LOG_DEBUG:   return ANDROID_LOG_DEBUG;
        case HN_LOG_INFO:    return ANDROID_LOG_INFO;
        case HN_LOG_WARN:    return ANDROID_LOG_WARN;
        case HN_LOG_ERROR:   return ANDROID_LOG_ERROR;
        case HN_LOG_FATAL:   return ANDROID_LOG_FATAL;
    }
#endif
    return 0;
}

void hn_log_write(hn_log_level level, const char *tag, const char *fmt, ...) {
    if (level < g_min) return;

    char buf[2048];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);

#if defined(__ANDROID__)
    __android_log_write(to_android_priority(level), tag ? tag : "heynoob", buf);
#else
    const char *lvl_s = "INFO";
    switch (level) {
        case HN_LOG_VERBOSE: lvl_s = "VERB"; break;
        case HN_LOG_DEBUG:   lvl_s = "DEBUG"; break;
        case HN_LOG_INFO:    lvl_s = "INFO"; break;
        case HN_LOG_WARN:    lvl_s = "WARN"; break;
        case HN_LOG_ERROR:   lvl_s = "ERROR"; break;
        case HN_LOG_FATAL:   lvl_s = "FATAL"; break;
    }
    fprintf(stderr, "[%s/%s] %s\n", lvl_s, tag ? tag : "heynoob", buf);
#endif
}

const char *hn_result_str(hn_result r) {
    switch (r) {
        case HN_OK:                 return "OK";
        case HN_E_INVALID:          return "INVALID";
        case HN_E_NOMEM:            return "NOMEM";
        case HN_E_IO:               return "IO";
        case HN_E_FORMAT:           return "FORMAT";
        case HN_E_HASH:             return "HASH";
        case HN_E_BOUNDS:           return "BOUNDS";
        case HN_E_LOCKED:           return "LOCKED";
        case HN_E_NETWORK:          return "NETWORK";
        case HN_E_LICENSE:          return "LICENSE";
        case HN_E_INTEGRITY:        return "INTEGRITY";
        case HN_E_UNSUPPORTED:      return "UNSUPPORTED";
        case HN_E_TIMEOUT:          return "TIMEOUT";
        case HN_E_CANCELLED:        return "CANCELLED";
    }
    return "UNKNOWN";
}