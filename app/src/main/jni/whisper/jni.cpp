#include <jni.h>
#include <string>
#include "whisper.h"

static std::string toUtf8(JNIEnv *env, jstring value) {
    const char *chars = env->GetStringUTFChars(value, nullptr);
    std::string result(chars ? chars : "");
    if (chars) env->ReleaseStringUTFChars(value, chars);
    return result;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_aicoba_asistenteks_dictation_WhisperNative_init(JNIEnv *env, jobject, jstring modelPath) {
    const auto path = toUtf8(env, modelPath);
    auto params = whisper_context_default_params();
    params.use_gpu = false;
    auto *ctx = whisper_init_from_file_with_params(path.c_str(), params);
    return reinterpret_cast<jlong>(ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_com_aicoba_asistenteks_dictation_WhisperNative_free(JNIEnv *, jobject, jlong pointer) {
    auto *ctx = reinterpret_cast<whisper_context *>(pointer);
    if (ctx) whisper_free(ctx);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_aicoba_asistenteks_dictation_WhisperNative_transcribe(JNIEnv *env, jobject, jlong pointer,
                                                               jfloatArray audio, jstring languageTag) {
    auto *ctx = reinterpret_cast<whisper_context *>(pointer);
    if (!ctx || !audio) return env->NewStringUTF("");
    const jsize count = env->GetArrayLength(audio);
    jfloat *samples = env->GetFloatArrayElements(audio, nullptr);
    if (!samples || count <= 0) {
        if (samples) env->ReleaseFloatArrayElements(audio, samples, JNI_ABORT);
        return env->NewStringUTF("");
    }
    const std::string requested = toUtf8(env, languageTag);
    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = 4;
    params.no_context = true;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.language = requested == "auto" ? "auto" : requested.c_str();
    params.detect_language = requested == "auto";
    const int code = whisper_full(ctx, params, samples, count);
    env->ReleaseFloatArrayElements(audio, samples, JNI_ABORT);
    if (code != 0) return env->NewStringUTF("");
    std::string result;
    const int segments = whisper_full_n_segments(ctx);
    for (int i = 0; i < segments; ++i) result += whisper_full_get_segment_text(ctx, i);
    return env->NewStringUTF(result.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_aicoba_asistenteks_dictation_WhisperNative_detectedLanguage(JNIEnv *env, jobject, jlong pointer) {
    auto *ctx = reinterpret_cast<whisper_context *>(pointer);
    if (!ctx) return env->NewStringUTF("und");
    const char *language = whisper_lang_str(whisper_full_lang_id(ctx));
    return env->NewStringUTF(language ? language : "und");
}
