/*
 * jni_helpers.h
 * Macros + typedefs to centralize JNI boilerplate for the engine bridge.
 */
#ifndef HEYNOOB_JNI_HELPERS_H
#define HEYNOOB_JNI_HELPERS_H

#include <jni.h>

#define JNI_EXPORT extern "C" __attribute__((visibility("default"))) JNIEXPORT JNICALL

#define HN_JNI_TRY(env) do { if ((env) == nullptr) return; } while (0)

#endif /* HEYNOOB_JNI_HELPERS_H */