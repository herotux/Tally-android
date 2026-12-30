#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <time.h>
#include "tinyasr.h"

static _Thread_local char last_error[512];

static double monotonic_seconds(void) {
    struct timespec value;
    if (clock_gettime(CLOCK_MONOTONIC, &value) != 0) return 0.0;
    return (double)value.tv_sec + (double)value.tv_nsec / 1000000000.0;
}

JNIEXPORT jlong JNICALL
Java_app_chobkhat_speech_TinyAsrNative_nativeLoad(
        JNIEnv *env, jclass type, jstring asr_path, jstring vad_path) {
    (void)type;
    last_error[0] = '\0';
    if (asr_path == NULL || vad_path == NULL) {
        snprintf(last_error, sizeof(last_error), "مسیر فایل مدل مشخص نشده است.");
        return 0;
    }

    const char *asr = (*env)->GetStringUTFChars(env, asr_path, NULL);
    const char *vad = (*env)->GetStringUTFChars(env, vad_path, NULL);
    if (asr == NULL || vad == NULL) {
        if (asr != NULL) (*env)->ReleaseStringUTFChars(env, asr_path, asr);
        if (vad != NULL) (*env)->ReleaseStringUTFChars(env, vad_path, vad);
        snprintf(last_error, sizeof(last_error), "دریافت مسیر فایل مدل ناموفق بود.");
        return 0;
    }

    tinyasr_models *models = tinyasr_load_file(asr, vad, last_error, sizeof(last_error));
    (*env)->ReleaseStringUTFChars(env, asr_path, asr);
    (*env)->ReleaseStringUTFChars(env, vad_path, vad);
    if (models != NULL) tinyasr_set_threads(models, 2);
    return (jlong)(intptr_t)models;
}

JNIEXPORT jstring JNICALL
Java_app_chobkhat_speech_TinyAsrNative_nativeLastError(JNIEnv *env, jclass type) {
    (void)type;
    return (*env)->NewStringUTF(env, last_error);
}

JNIEXPORT void JNICALL
Java_app_chobkhat_speech_TinyAsrNative_nativeFreeModels(
        JNIEnv *env, jclass type, jlong handle) {
    (void)env; (void)type;
    tinyasr_free((tinyasr_models *)(intptr_t)handle);
}

JNIEXPORT jlong JNICALL
Java_app_chobkhat_speech_TinyAsrNative_nativeNewSession(
        JNIEnv *env, jclass type, jlong models_handle, jstring language) {
    (void)type;
    last_error[0] = '\0';
    if (models_handle == 0 || language == NULL) return 0;
    const char *lang = (*env)->GetStringUTFChars(env, language, NULL);
    if (lang == NULL) return 0;
    tinyasr_session *session = tinyasr_session_new(
            (const tinyasr_models *)(intptr_t)models_handle,
            lang, monotonic_seconds, 0, 0, last_error, sizeof(last_error));
    (*env)->ReleaseStringUTFChars(env, language, lang);
    return (jlong)(intptr_t)session;
}

JNIEXPORT jstring JNICALL
Java_app_chobkhat_speech_TinyAsrNative_nativePushAudio(
        JNIEnv *env, jclass type, jlong session_handle, jbyteArray pcm,
        jint offset, jint length) {
    (void)type;
    if (session_handle == 0 || pcm == NULL || offset < 0 || length < 2 ||
        (length & 1) != 0 || offset + length > (*env)->GetArrayLength(env, pcm)) {
        return NULL;
    }

    const size_t count = (size_t)length / 2;
    float *samples = (float *)malloc(count * sizeof(float));
    if (samples == NULL) return NULL;

    jbyte *bytes = (*env)->GetByteArrayElements(env, pcm, NULL);
    if (bytes == NULL) {
        free(samples);
        return NULL;
    }
    const uint8_t *input = (const uint8_t *)bytes + offset;
    for (size_t i = 0; i < count; ++i) {
        const uint16_t raw = (uint16_t)input[i * 2] | ((uint16_t)input[i * 2 + 1] << 8);
        samples[i] = (float)(int16_t)raw / 32768.0f;
    }
    (*env)->ReleaseByteArrayElements(env, pcm, bytes, JNI_ABORT);

    const char *events = tinyasr_session_push(
            (tinyasr_session *)(intptr_t)session_handle, samples, count);
    free(samples);
    return events != NULL ? (*env)->NewStringUTF(env, events) : NULL;
}

JNIEXPORT jstring JNICALL
Java_app_chobkhat_speech_TinyAsrNative_nativeFinishSession(
        JNIEnv *env, jclass type, jlong session_handle) {
    (void)type;
    if (session_handle == 0) return NULL;
    const char *events = tinyasr_session_finish(
            (tinyasr_session *)(intptr_t)session_handle);
    return events != NULL ? (*env)->NewStringUTF(env, events) : NULL;
}

JNIEXPORT void JNICALL
Java_app_chobkhat_speech_TinyAsrNative_nativeFreeSession(
        JNIEnv *env, jclass type, jlong handle) {
    (void)env; (void)type;
    tinyasr_session_free((tinyasr_session *)(intptr_t)handle);
}
