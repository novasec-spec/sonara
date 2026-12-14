// JNI bridge between SONARA (Kotlin) and whisper.cpp. Everything runs on the phone.
// Text comes back as UTF-8 bytes (JSON with hex-encoded strings), so letters split across tokens
// never reach Java as broken strings.
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <cstdio>
#include <string>
#include <thread>
#include "whisper.h"

#define TAG "SonaraWhisper"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)

namespace {

struct Holder {
    whisper_context *ctx = nullptr;
    std::atomic<int> progress{0};
    std::atomic<bool> cancel{false};
};

void on_progress(whisper_context *, whisper_state *, int p, void *user) {
    static_cast<Holder *>(user)->progress.store(p);
}

bool should_abort(void *user) { return static_cast<Holder *>(user)->cancel.load(); }

bool encoder_begin(whisper_context *, whisper_state *, void *user) { return !static_cast<Holder *>(user)->cancel.load(); }

void hex(std::string &out, const char *s) {
    static const char *d = "0123456789abcdef";
    for (const unsigned char *p = reinterpret_cast<const unsigned char *>(s); p && *p; ++p) {
        out.push_back(d[*p >> 4]);
        out.push_back(d[*p & 15]);
    }
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_novasec_sonara_auto_WhisperNative_init(JNIEnv *env, jobject, jstring jpath, jint heads) {
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    // Word timing from the model's own attention (DTW): much closer to when words are sung than the
    // plain token times. Needs the alignment heads for the model size, and no flash attention.
    // heads: 1 tiny, 2 base, 3 small, anything else off.
    if (heads >= 1 && heads <= 3) {
        cp.flash_attn = false;
        cp.dtw_token_timestamps = true;
        cp.dtw_aheads_preset = heads == 1 ? WHISPER_AHEADS_TINY : heads == 2 ? WHISPER_AHEADS_BASE : WHISPER_AHEADS_SMALL;
    }
    whisper_context *ctx = whisper_init_from_file_with_params(path, cp);
    env->ReleaseStringUTFChars(jpath, path);
    if (!ctx) { LOGW("could not load the speech model"); return 0; }
    auto *h = new Holder();
    h->ctx = ctx;
    return reinterpret_cast<jlong>(h);
}

extern "C" JNIEXPORT void JNICALL
Java_com_novasec_sonara_auto_WhisperNative_free(JNIEnv *, jobject, jlong handle) {
    auto *h = reinterpret_cast<Holder *>(handle);
    if (!h) return;
    if (h->ctx) whisper_free(h->ctx);
    delete h;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_novasec_sonara_auto_WhisperNative_progress(JNIEnv *, jobject, jlong handle) {
    auto *h = reinterpret_cast<Holder *>(handle);
    return h ? h->progress.load() : 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_novasec_sonara_auto_WhisperNative_cancel(JNIEnv *, jobject, jlong handle) {
    auto *h = reinterpret_cast<Holder *>(handle);
    if (h) h->cancel.store(true);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_novasec_sonara_auto_WhisperNative_systemInfo(JNIEnv *env, jobject) {
    return env->NewStringUTF(whisper_print_system_info());
}

// Returns JSON bytes: {"lang":"en","segments":[{"t0":ms,"t1":ms,"nsp":0.1,"h":"<hex text>",
// "tokens":[{"t0":ms,"t1":ms,"d":ms or -1 (DTW word time),"p":0.9,"h":"<hex>"}]}]}, or null when cancelled or failed.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_novasec_sonara_auto_WhisperNative_transcribe(JNIEnv *env, jobject, jlong handle, jfloatArray jpcm,
                                                      jint threads, jstring jlang, jstring jprompt) {
    auto *h = reinterpret_cast<Holder *>(handle);
    if (!h || !h->ctx) return nullptr;
    h->progress.store(0);
    h->cancel.store(false);

    const char *lang = env->GetStringUTFChars(jlang, nullptr);
    const char *prompt = jprompt ? env->GetStringUTFChars(jprompt, nullptr) : nullptr;
    std::string langCopy(lang);

    whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.n_threads = threads > 0 ? threads : 2;
    p.language = langCopy.c_str();
    p.detect_language = false;
    p.translate = false;
    p.no_context = true;             // one wrong line shouldn't steer the rest
    p.single_segment = false;
    p.print_progress = false;
    p.print_realtime = false;
    p.print_timestamps = false;
    p.print_special = false;
    p.token_timestamps = true;
    p.thold_pt = 0.01f;
    p.suppress_blank = true;
    p.suppress_nst = true;           // no "(music)" or "[applause]" style tokens
    p.no_speech_thold = 0.6f;
    p.max_len = 0;
    if (prompt && prompt[0]) p.initial_prompt = prompt;
    p.progress_callback = on_progress;
    p.progress_callback_user_data = h;
    p.abort_callback = should_abort;
    p.abort_callback_user_data = h;
    p.encoder_begin_callback = encoder_begin;
    p.encoder_begin_callback_user_data = h;

    jsize n = env->GetArrayLength(jpcm);
    jfloat *pcm = env->GetFloatArrayElements(jpcm, nullptr);
    int rc = whisper_full(h->ctx, p, pcm, n);
    env->ReleaseFloatArrayElements(jpcm, pcm, JNI_ABORT);
    env->ReleaseStringUTFChars(jlang, lang);
    if (prompt) env->ReleaseStringUTFChars(jprompt, prompt);

    if (rc != 0 || h->cancel.load()) {
        LOGW("transcribe stopped: rc=%d cancelled=%d", rc, h->cancel.load() ? 1 : 0);
        return nullptr;
    }

    std::string out;
    out.reserve(64 * 1024);
    out += "{\"lang\":\"";
    int lid = whisper_full_lang_id(h->ctx);
    const char *ls = lid >= 0 ? whisper_lang_str(lid) : nullptr;
    out += ls ? ls : "";
    out += "\",\"segments\":[";
    const whisper_token eot = whisper_token_eot(h->ctx);
    const int ns = whisper_full_n_segments(h->ctx);
    char num[96];
    for (int i = 0; i < ns; ++i) {
        if (i) out += ',';
        snprintf(num, sizeof num, "{\"t0\":%lld,\"t1\":%lld,\"nsp\":%.3f,\"h\":\"",
                 (long long) whisper_full_get_segment_t0(h->ctx, i) * 10,
                 (long long) whisper_full_get_segment_t1(h->ctx, i) * 10,
                 whisper_full_get_segment_no_speech_prob(h->ctx, i));
        out += num;
        hex(out, whisper_full_get_segment_text(h->ctx, i));
        out += "\",\"tokens\":[";
        const int nt = whisper_full_n_tokens(h->ctx, i);
        bool first = true;
        for (int j = 0; j < nt; ++j) {
            whisper_token_data td = whisper_full_get_token_data(h->ctx, i, j);
            if (td.id >= eot) continue;  // timestamps and other special tokens
            if (!first) out += ',';
            first = false;
            snprintf(num, sizeof num, "{\"t0\":%lld,\"t1\":%lld,\"d\":%lld,\"p\":%.3f,\"h\":\"",
                     (long long) td.t0 * 10, (long long) td.t1 * 10,
                     (long long) (td.t_dtw >= 0 ? td.t_dtw * 10 : -1), td.p);
            out += num;
            hex(out, whisper_full_get_token_text(h->ctx, i, j));
            out += "\"}";
        }
        out += "]}";
    }
    out += "]}";
    LOGI("transcribed %d segments, language %s", ns, ls ? ls : "?");

    jbyteArray arr = env->NewByteArray(static_cast<jsize>(out.size()));
    env->SetByteArrayRegion(arr, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte *>(out.data()));
    return arr;
}
