#include <jni.h>
#include <stddef.h>
#include <stdint.h>

struct recognition;
typedef void (*text_callback)(void *, const uint16_t *, size_t);
extern void recognition_prepare(const char *, text_callback, void *);
extern struct recognition *recognition_open(void);
extern void recognition_push(struct recognition *, const float *, size_t, text_callback, void *);
extern void recognition_finish(struct recognition *, text_callback, void *);
extern void recognition_close(struct recognition *);

struct text_result {
    JNIEnv *env;
    jstring value;
};

static void report(void *opaque, const uint16_t *text, size_t length) {
    struct text_result *result = opaque;
    JNIEnv *env = result->env;
    result->value = (*env)->NewString(env, length == 0 ? NULL : text, (jsize) length);
}

JNIEXPORT jstring JNICALL Java_io_kskvoicetype_android_LocalRecognition_nativePrepare(
        JNIEnv *env, jclass type, jstring model_dir) {
    (void) type;
    const char *path = (*env)->GetStringUTFChars(env, model_dir, NULL);
    if (path == NULL) {
        return NULL;
    }
    struct text_result result = {env, NULL};
    recognition_prepare(path, report, &result);
    (*env)->ReleaseStringUTFChars(env, model_dir, path);
    return result.value;
}

JNIEXPORT jlong JNICALL Java_io_kskvoicetype_android_LocalRecognition_nativeOpen(
        JNIEnv *env, jclass type) {
    (void) env;
    (void) type;
    return (jlong) (intptr_t) recognition_open();
}

JNIEXPORT jstring JNICALL Java_io_kskvoicetype_android_LocalRecognition_nativePush(
        JNIEnv *env, jclass type, jlong handle, jfloatArray pcm, jint offset, jint count) {
    (void) type;
    jfloat samples[320];
    if (count <= 0 || count > (jint) (sizeof samples / sizeof samples[0])) {
        return NULL;
    }
    (*env)->GetFloatArrayRegion(env, pcm, offset, count, samples);
    if ((*env)->ExceptionCheck(env)) {
        return NULL;
    }
    struct text_result result = {env, NULL};
    recognition_push((struct recognition *) (intptr_t) handle, samples, (size_t) count,
                     report, &result);
    return result.value;
}

JNIEXPORT jstring JNICALL Java_io_kskvoicetype_android_LocalRecognition_nativeFinish(
        JNIEnv *env, jclass type, jlong handle) {
    (void) type;
    struct text_result result = {env, NULL};
    recognition_finish((struct recognition *) (intptr_t) handle, report, &result);
    return result.value;
}

JNIEXPORT void JNICALL Java_io_kskvoicetype_android_LocalRecognition_nativeClose(
        JNIEnv *env, jclass type, jlong handle) {
    (void) env;
    (void) type;
    recognition_close((struct recognition *) (intptr_t) handle);
}
