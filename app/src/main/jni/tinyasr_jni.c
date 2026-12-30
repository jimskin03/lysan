/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Thin JNI bridge between Lysan (Kotlin) and dkaraush/tinyasr C API.
 * Compiles cleanly for both Android NDK (arm64-v8a / x86_64) and host Linux JUnit tests.
 */

#define _GNU_SOURCE

#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#ifdef __linux__
#include <sched.h>
#endif

#ifdef __ANDROID__
#include <android/log.h>
#define LOG_TAG "TinyAsrJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#else
#define LOGI(...) do { fprintf(stderr, "[TinyAsrJNI I] "); fprintf(stderr, __VA_ARGS__); fprintf(stderr, "\n"); } while (0)
#define LOGW(...) do { fprintf(stderr, "[TinyAsrJNI W] "); fprintf(stderr, __VA_ARGS__); fprintf(stderr, "\n"); } while (0)
#define LOGE(...) do { fprintf(stderr, "[TinyAsrJNI E] "); fprintf(stderr, __VA_ARGS__); fprintf(stderr, "\n"); } while (0)
#endif

#include "tinyasr.h"
#include "tinylid.h"

static uint8_t *read_entire_file(const char *path, size_t *out_len) {
    if (path == NULL || path[0] == '\0') return NULL;
    FILE *f = fopen(path, "rb");
    if (f == NULL) return NULL;
    if (fseek(f, 0, SEEK_END) != 0) {
        fclose(f);
        return NULL;
    }
    long sz = ftell(f);
    if (sz <= 0 || sz > 128L * 1024L * 1024L) {
        fclose(f);
        return NULL;
    }
    if (fseek(f, 0, SEEK_SET) != 0) {
        fclose(f);
        return NULL;
    }
    uint8_t *buf = (uint8_t *)malloc((size_t)sz);
    if (buf == NULL) {
        fclose(f);
        return NULL;
    }
    size_t got = fread(buf, 1, (size_t)sz, f);
    fclose(f);
    if (got != (size_t)sz) {
        free(buf);
        return NULL;
    }
    *out_len = (size_t)sz;
    return buf;
}

static double monotonic_seconds(void) {
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) {
        return 0.0;
    }
    return (double)ts.tv_sec + (double)ts.tv_nsec * 1e-9;
}

static void set_err_out(JNIEnv *env, jobjectArray err_out, const char *msg) {
    if (err_out == NULL || msg == NULL) return;
    if ((*env)->GetArrayLength(env, err_out) < 1) return;
    jstring jmsg = (*env)->NewStringUTF(env, msg);
    if (jmsg != NULL) {
        (*env)->SetObjectArrayElement(env, err_out, 0, jmsg);
        (*env)->DeleteLocalRef(env, jmsg);
    }
}

static int pin_to_big_cores(void) {
#ifdef __linux__
    int cap[CPU_SETSIZE];
    int n = 0;
    int max_cap = 0;
    int big = 0;

    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max_cap) max_cap = cap[n];
    }

    if (n == 0 || max_cap <= 0) {
        return 0;
    }

    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) {
        if (cap[i] * 10 >= max_cap * 9) {
            CPU_SET(i, &set);
            big++;
        }
    }
    if (big > 0) {
        if (sched_setaffinity(0, sizeof(set), &set) != 0) {
            LOGW("sched_setaffinity failed for %d big cores", big);
            return 0;
        }
    }
    return big;
#else
    return 0;
#endif
}

typedef struct {
    char *data;
    size_t len;
    size_t cap;
} StrBuf;

static int sb_reserve(StrBuf *sb, size_t extra) {
    if (sb->len + extra + 1 <= sb->cap) return 1;
    size_t new_cap = sb->cap ? sb->cap * 2 : 1024;
    while (new_cap < sb->len + extra + 1) {
        if (new_cap > (size_t)64 * 1024 * 1024) return 0;
        new_cap *= 2;
    }
    char *p = (char *)realloc(sb->data, new_cap);
    if (p == NULL) return 0;
    sb->data = p;
    sb->cap = new_cap;
    return 1;
}

static int sb_append_str(StrBuf *sb, const char *s) {
    size_t n = strlen(s);
    if (!sb_reserve(sb, n)) return 0;
    memcpy(sb->data + sb->len, s, n);
    sb->len += n;
    sb->data[sb->len] = '\0';
    return 1;
}

static int sb_append_words_json(StrBuf *sb, const char *arr_json, int *word_count) {
    if (arr_json == NULL) return 1;
    const char *p = arr_json;
    while (*p == ' ' || *p == '\t' || *p == '\n' || *p == '\r') p++;
    if (*p != '[') return 1;
    p++;
    while (*p == ' ' || *p == '\t' || *p == '\n' || *p == '\r') p++;
    if (*p == ']') return 1;

    const char *end = arr_json + strlen(arr_json);
    while (end > p && (end[-1] == ' ' || end[-1] == '\t' || end[-1] == '\n' || end[-1] == '\r')) end--;
    if (end <= p || end[-1] != ']') return 1;
    end--;
    while (end > p && (end[-1] == ' ' || end[-1] == '\t' || end[-1] == '\n' || end[-1] == '\r')) end--;
    if (end <= p) return 1;

    if (*word_count > 0) {
        if (!sb_append_str(sb, ",")) return 0;
    }
    size_t chunk_len = (size_t)(end - p);
    if (!sb_reserve(sb, chunk_len)) return 0;
    memcpy(sb->data + sb->len, p, chunk_len);
    sb->len += chunk_len;
    sb->data[sb->len] = '\0';
    (*word_count)++;
    return 1;
}

JNIEXPORT jint JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeVersion(JNIEnv *env, jobject thiz) {
    (void)env;
    (void)thiz;
    return (jint)tinyasr_version();
}

JNIEXPORT jint JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativePinToBigCores(JNIEnv *env, jobject thiz) {
    (void)env;
    (void)thiz;
    return (jint)pin_to_big_cores();
}

JNIEXPORT jlong JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeLoadModels(
        JNIEnv *env,
        jobject thiz,
        jstring asr_path,
        jstring vad_path,
        jstring para_path,
        jint threads,
        jobjectArray err_out) {
    (void)thiz;
    if (asr_path == NULL || vad_path == NULL) {
        set_err_out(env, err_out, "ASR or VAD path is null");
        return 0L;
    }

    const char *c_asr = (*env)->GetStringUTFChars(env, asr_path, NULL);
    const char *c_vad = (*env)->GetStringUTFChars(env, vad_path, NULL);
    const char *c_para = (para_path != NULL) ? (*env)->GetStringUTFChars(env, para_path, NULL) : NULL;

    if (c_asr == NULL || c_vad == NULL) {
        if (c_asr) (*env)->ReleaseStringUTFChars(env, asr_path, c_asr);
        if (c_vad) (*env)->ReleaseStringUTFChars(env, vad_path, c_vad);
        if (c_para) (*env)->ReleaseStringUTFChars(env, para_path, c_para);
        set_err_out(env, err_out, "Failed to read path strings");
        return 0L;
    }

    char err[512];
    err[0] = '\0';
    tinyasr_models *m = tinyasr_load_file(c_asr, c_vad, err, sizeof(err));
    if (m == NULL) {
        LOGE("tinyasr_load_file failed: %s", err[0] ? err : "unknown error");
        set_err_out(env, err_out, err[0] ? err : "tinyasr_load_file failed");
    } else {
        if (c_para != NULL && c_para[0] != '\0') {
            char para_err[256];
            para_err[0] = '\0';
            if (tinyasr_set_para_file(m, c_para, para_err, sizeof(para_err)) != 1) {
                LOGW("tinyasr_set_para_file failed (continuing without paragraphing): %s", para_err);
            }
        }
        uint32_t t = (threads > 0) ? (uint32_t)threads : 1u;
        tinyasr_set_threads(m, t);
        LOGI("Loaded TinyASR model (%u langs, %u threads, API v%u)",
             tinyasr_lang_count(m), t, tinyasr_version());
    }

    (*env)->ReleaseStringUTFChars(env, asr_path, c_asr);
    (*env)->ReleaseStringUTFChars(env, vad_path, c_vad);
    if (c_para) (*env)->ReleaseStringUTFChars(env, para_path, c_para);

    return (jlong)(intptr_t)m;
}

JNIEXPORT void JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeFreeModels(
        JNIEnv *env, jobject thiz, jlong models_ptr) {
    (void)env;
    (void)thiz;
    if (models_ptr != 0L) {
        tinyasr_free((tinyasr_models *)(intptr_t)models_ptr);
    }
}

JNIEXPORT jobjectArray JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeGetLanguages(
        JNIEnv *env, jobject thiz, jlong models_ptr) {
    (void)thiz;
    jclass str_cls = (*env)->FindClass(env, "java/lang/String");
    if (str_cls == NULL) return NULL;
    if (models_ptr == 0L) {
        return (*env)->NewObjectArray(env, 0, str_cls, NULL);
    }
    tinyasr_models *m = (tinyasr_models *)(intptr_t)models_ptr;
    uint32_t count = tinyasr_lang_count(m);
    jobjectArray arr = (*env)->NewObjectArray(env, (jsize)count, str_cls, NULL);
    if (arr == NULL) return NULL;
    for (uint32_t i = 0; i < count; i++) {
        const char *code = tinyasr_lang(m, i);
        jstring s = (*env)->NewStringUTF(env, code ? code : "");
        if (s != NULL) {
            (*env)->SetObjectArrayElement(env, arr, (jsize)i, s);
            (*env)->DeleteLocalRef(env, s);
        }
    }
    return arr;
}

JNIEXPORT jlong JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeSessionNew(
        JNIEnv *env,
        jobject thiz,
        jlong models_ptr,
        jstring lang,
        jint beam,
        jboolean low_cpu,
        jobjectArray err_out) {
    (void)thiz;
    if (models_ptr == 0L) {
        set_err_out(env, err_out, "Model is not loaded");
        return 0L;
    }
    if (lang == NULL) {
        set_err_out(env, err_out, "Language code is null");
        return 0L;
    }
    const char *c_lang = (*env)->GetStringUTFChars(env, lang, NULL);
    if (c_lang == NULL) {
        set_err_out(env, err_out, "Failed to read language code");
        return 0L;
    }
    char err[512];
    err[0] = '\0';
    tinyasr_models *m = (tinyasr_models *)(intptr_t)models_ptr;
    uint32_t b = (beam >= 0) ? (uint32_t)beam : 0u;
    tinyasr_session *s = tinyasr_session_new(m, c_lang, monotonic_seconds, b, low_cpu ? 1 : 0, err, sizeof(err));
    if (s == NULL) {
        LOGE("tinyasr_session_new(%s) failed: %s", c_lang, err[0] ? err : "unknown error");
        set_err_out(env, err_out, err[0] ? err : "tinyasr_session_new failed");
    }
    (*env)->ReleaseStringUTFChars(env, lang, c_lang);
    return (jlong)(intptr_t)s;
}

JNIEXPORT void JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeSessionSetContext(
        JNIEnv *env,
        jobject thiz,
        jlong session_ptr,
        jstring title,
        jstring description,
        jstring caption,
        jfloat score) {
    (void)thiz;
    if (session_ptr == 0L) return;
    tinyasr_session *s = (tinyasr_session *)(intptr_t)session_ptr;
    const char *c_title = title ? (*env)->GetStringUTFChars(env, title, NULL) : NULL;
    const char *c_desc = description ? (*env)->GetStringUTFChars(env, description, NULL) : NULL;
    const char *c_cap = caption ? (*env)->GetStringUTFChars(env, caption, NULL) : NULL;
    tinyasr_session_set_context(s, c_title, c_desc, c_cap, (float)score);
    if (c_title) (*env)->ReleaseStringUTFChars(env, title, c_title);
    if (c_desc) (*env)->ReleaseStringUTFChars(env, description, c_desc);
    if (c_cap) (*env)->ReleaseStringUTFChars(env, caption, c_cap);
}

JNIEXPORT jstring JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeSessionPush(
        JNIEnv *env,
        jobject thiz,
        jlong session_ptr,
        jfloatArray pcm,
        jint offset,
        jint length) {
    (void)thiz;
    if (session_ptr == 0L || pcm == NULL || length <= 0 || offset < 0) {
        return (*env)->NewStringUTF(env, "[]");
    }
    jsize arr_len = (*env)->GetArrayLength(env, pcm);
    if (offset >= arr_len || length > arr_len - offset) {
        return (*env)->NewStringUTF(env, "[]");
    }
    if ((size_t)length > SIZE_MAX / sizeof(float)) {
        return (*env)->NewStringUTF(env, "[]");
    }

    float stack_buf[4096];
    float *heap_buf = NULL;
    float *buf = stack_buf;
    if (length > 4096) {
        heap_buf = (float *)malloc((size_t)length * sizeof(float));
        if (heap_buf == NULL) {
            return (*env)->NewStringUTF(env, "[]");
        }
        buf = heap_buf;
    }
    (*env)->GetFloatArrayRegion(env, pcm, offset, length, buf);
    if ((*env)->ExceptionCheck(env)) {
        free(heap_buf);
        return (*env)->NewStringUTF(env, "[]");
    }
    tinyasr_session *s = (tinyasr_session *)(intptr_t)session_ptr;
    const char *json = tinyasr_session_push(s, buf, (size_t)length);
    free(heap_buf);
    return (*env)->NewStringUTF(env, json ? json : "[]");
}

JNIEXPORT jstring JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeSessionFinish(
        JNIEnv *env, jobject thiz, jlong session_ptr) {
    (void)thiz;
    if (session_ptr == 0L) {
        return (*env)->NewStringUTF(env, "[]");
    }
    tinyasr_session *s = (tinyasr_session *)(intptr_t)session_ptr;
    const char *json = tinyasr_session_finish(s);
    return (*env)->NewStringUTF(env, json ? json : "[]");
}

JNIEXPORT void JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeSessionFree(
        JNIEnv *env, jobject thiz, jlong session_ptr) {
    (void)env;
    (void)thiz;
    if (session_ptr != 0L) {
        tinyasr_session_free((tinyasr_session *)(intptr_t)session_ptr);
    }
}

JNIEXPORT jstring JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeTranscribeFile(
        JNIEnv *env,
        jobject thiz,
        jlong models_ptr,
        jstring lang,
        jfloatArray pcm,
        jint beam,
        jobjectArray err_out) {
    (void)thiz;
    if (models_ptr == 0L || lang == NULL || pcm == NULL) {
        set_err_out(env, err_out, "Invalid arguments to nativeTranscribeFile");
        return (*env)->NewStringUTF(env, "[]");
    }
    jsize total_len = (*env)->GetArrayLength(env, pcm);
    if (total_len <= 0) {
        return (*env)->NewStringUTF(env, "[]");
    }
    const char *c_lang = (*env)->GetStringUTFChars(env, lang, NULL);
    if (c_lang == NULL) {
        set_err_out(env, err_out, "Failed to read language string");
        return (*env)->NewStringUTF(env, "[]");
    }

    char err[512];
    err[0] = '\0';
    tinyasr_models *m = (tinyasr_models *)(intptr_t)models_ptr;
    uint32_t b = (beam >= 0) ? (uint32_t)beam : 0u;
    tinyasr_file *f = tinyasr_file_new(m, c_lang, b, err, sizeof(err));
    (*env)->ReleaseStringUTFChars(env, lang, c_lang);
    if (f == NULL) {
        set_err_out(env, err_out, err[0] ? err : "tinyasr_file_new failed");
        return (*env)->NewStringUTF(env, "[]");
    }

    StrBuf sb = {NULL, 0, 0};
    int word_chunks = 0;
    int ok = sb_append_str(&sb, "[");

    const jsize chunk_size = 16000;
    float *buf = (float *)malloc((size_t)chunk_size * sizeof(float));
    if (buf == NULL) ok = 0;

    jsize pos = 0;
    while (ok && pos < total_len) {
        jsize n = total_len - pos;
        if (n > chunk_size) n = chunk_size;
        (*env)->GetFloatArrayRegion(env, pcm, pos, n, buf);
        tinyasr_file_push(f, buf, (size_t)n);
        pos += n;
        const char *piece;
        while (ok && (piece = tinyasr_file_next(f)) != NULL) {
            ok = sb_append_words_json(&sb, piece, &word_chunks);
        }
    }
    free(buf);

    if (ok) {
        tinyasr_file_finish(f);
        const char *piece;
        while (ok && (piece = tinyasr_file_next(f)) != NULL) {
            ok = sb_append_words_json(&sb, piece, &word_chunks);
        }
    }
    tinyasr_file_free(f);

    if (ok) ok = sb_append_str(&sb, "]");
    jstring result;
    if (ok && sb.data != NULL) {
        result = (*env)->NewStringUTF(env, sb.data);
    } else {
        set_err_out(env, err_out, "Out of memory assembling transcription JSON");
        result = (*env)->NewStringUTF(env, "[]");
    }
    free(sb.data);
    return result;
}

/* ==================== Spoken Language ID (tinylid) ==================== */

JNIEXPORT jlong JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeLidLoad(
        JNIEnv *env,
        jobject thiz,
        jstring model_path,
        jstring vad_path,
        jint threads) {
    (void)thiz;
    if (model_path == NULL) return 0L;
    const char *c_model = (*env)->GetStringUTFChars(env, model_path, NULL);
    if (c_model == NULL) return 0L;

    size_t model_len = 0;
    uint8_t *model_bytes = read_entire_file(c_model, &model_len);
    (*env)->ReleaseStringUTFChars(env, model_path, c_model);
    if (model_bytes == NULL) {
        LOGE("nativeLidLoad: failed to read tinylid model");
        return 0L;
    }

    TinylidModel *m = tinylid_load(model_bytes, model_len);
    free(model_bytes);
    if (m == NULL) {
        LOGE("tinylid_load failed");
        return 0L;
    }

    if (vad_path != NULL) {
        const char *c_vad = (*env)->GetStringUTFChars(env, vad_path, NULL);
        if (c_vad != NULL) {
            size_t vad_len = 0;
            uint8_t *vad_bytes = read_entire_file(c_vad, &vad_len);
            (*env)->ReleaseStringUTFChars(env, vad_path, c_vad);
            if (vad_bytes != NULL) {
                if (tinylid_set_vad(m, vad_bytes, vad_len) != 0) {
                    LOGW("tinylid_set_vad failed (continuing without VAD filtering)");
                }
                free(vad_bytes);
            }
        }
    }

    uint32_t t = (threads > 0) ? (uint32_t)threads : 1u;
    tinylid_set_threads(m, t);
    LOGI("Loaded tinylid (%u languages, %u threads)", tinylid_num_languages(m), t);
    return (jlong)(intptr_t)m;
}

JNIEXPORT void JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeLidFree(
        JNIEnv *env, jobject thiz, jlong lid_ptr) {
    (void)env;
    (void)thiz;
    if (lid_ptr != 0L) {
        tinylid_free((TinylidModel *)(intptr_t)lid_ptr);
    }
}

JNIEXPORT jstring JNICALL
Java_helium314_keyboard_voice_engine_TinyAsrNative_nativeLidDetect(
        JNIEnv *env,
        jobject thiz,
        jlong lid_ptr,
        jfloatArray pcm,
        jint length,
        jstring candidates,
        jfloatArray prob_out) {
    (void)thiz;
    if (lid_ptr == 0L || pcm == NULL || length <= 0) return NULL;
    jsize arr_len = (*env)->GetArrayLength(env, pcm);
    if (length > arr_len) length = arr_len;
    if (length <= 0 || (size_t)length > SIZE_MAX / sizeof(float)) return NULL;

    float *buf = (float *)malloc((size_t)length * sizeof(float));
    if (buf == NULL) return NULL;
    (*env)->GetFloatArrayRegion(env, pcm, 0, length, buf);
    if ((*env)->ExceptionCheck(env)) {
        free(buf);
        return NULL;
    }

    const char *c_cand = (candidates != NULL) ? (*env)->GetStringUTFChars(env, candidates, NULL) : NULL;
    char lang_out[64];
    lang_out[0] = '\0';
    float p = 0.0f;
    TinylidModel *m = (TinylidModel *)(intptr_t)lid_ptr;
    int32_t rc = tinylid_detect(m, buf, (size_t)length, c_cand, lang_out, sizeof(lang_out), &p);
    if (c_cand != NULL) (*env)->ReleaseStringUTFChars(env, candidates, c_cand);
    free(buf);

    if (prob_out != NULL && (*env)->GetArrayLength(env, prob_out) >= 1) {
        jfloat jp = (jfloat)p;
        (*env)->SetFloatArrayRegion(env, prob_out, 0, 1, &jp);
    }

    if (rc != 1 || lang_out[0] == '\0') {
        return NULL;
    }
    return (*env)->NewStringUTF(env, lang_out);
}
