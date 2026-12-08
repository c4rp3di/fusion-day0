// Puente JNI mínimo entre Kotlin (com.day0.survival.ai.LlamaEngine) y llama.cpp.
// Se crea un contexto nuevo por cada generación para no depender de la API de la caché KV,
// que cambia entre versiones de llama.cpp.
#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <cstring>
#include <algorithm>
#include "llama.h"

#define TAG "Day0Llama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

struct Day0Model {
    llama_model *model = nullptr;
    int n_ctx = 2048;
    int threads = 4;
};

static bool g_backend_init = false;

// Mueve a `out` los caracteres UTF-8 completos de `pending`; deja en `pending` la cola incompleta.
static void flush_utf8(std::string &pending, std::string &out) {
    size_t i = 0, n = pending.size();
    while (i < n) {
        unsigned char c = (unsigned char) pending[i];
        size_t len = c < 0x80 ? 1 : (c >> 5) == 6 ? 2 : (c >> 4) == 14 ? 3 : (c >> 3) == 30 ? 4 : 0;
        if (len == 0) { i++; continue; }                 // byte suelto inválido: se descarta
        if (i + len > n) break;                          // secuencia incompleta: espera al siguiente token
        bool ok = true;
        for (size_t k = 1; k < len; k++) if (((unsigned char) pending[i + k] >> 6) != 2) { ok = false; break; }
        if (ok) out.append(pending, i, len);
        i += len;
    }
    pending.erase(0, i);
}

static jstring make_jstring(JNIEnv *env, jclass strCls, jmethodID ctor, jstring charset, const std::string &utf8) {
    jbyteArray arr = env->NewByteArray((jsize) utf8.size());
    env->SetByteArrayRegion(arr, 0, (jsize) utf8.size(), reinterpret_cast<const jbyte *>(utf8.data()));
    jstring js = (jstring) env->NewObject(strCls, ctor, arr, charset);
    env->DeleteLocalRef(arr);
    return js;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_day0_survival_ai_LlamaEngine_nativeLoad(JNIEnv *env, jobject /*thiz*/, jstring jpath, jint nCtx, jint threads) {
    if (!g_backend_init) { llama_backend_init(); g_backend_init = true; }
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    llama_model_params mp = llama_model_default_params();
    mp.use_mmap = true;
    llama_model *model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(jpath, path);
    if (!model) { LOGE("no se pudo cargar el modelo"); return 0; }
    auto *h = new Day0Model();
    h->model = model;
    h->n_ctx = nCtx;
    h->threads = threads;
    return reinterpret_cast<jlong>(h);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_day0_survival_ai_LlamaEngine_nativeGenerate(JNIEnv *env, jobject /*thiz*/, jlong handle, jstring jprompt,
                                                      jint maxTokens, jobject cb) {
    auto *h = reinterpret_cast<Day0Model *>(handle);
    if (!h || !h->model) return env->NewStringUTF("");

    const char *prompt_c = env->GetStringUTFChars(jprompt, nullptr);
    std::string prompt(prompt_c);
    env->ReleaseStringUTFChars(jprompt, prompt_c);

    const llama_vocab *vocab = llama_model_get_vocab(h->model);

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = h->n_ctx;
    cp.n_batch = 512;
    cp.n_threads = h->threads;
    cp.n_threads_batch = h->threads;
    llama_context *ctx = llama_init_from_model(h->model, cp);
    if (!ctx) { LOGE("no se pudo crear el contexto"); return env->NewStringUTF(""); }

    int n_prompt = -llama_tokenize(vocab, prompt.c_str(), (int) prompt.size(), nullptr, 0, true, true);
    if (n_prompt <= 0) { llama_free(ctx); return env->NewStringUTF(""); }
    std::vector<llama_token> toks(n_prompt);
    if (llama_tokenize(vocab, prompt.c_str(), (int) prompt.size(), toks.data(), (int) toks.size(), true, true) < 0) {
        llama_free(ctx);
        return env->NewStringUTF("");
    }
    if (n_prompt >= h->n_ctx - 8) {
        LOGE("prompt demasiado largo para el contexto");
        llama_free(ctx);
        return env->NewStringUTF("");
    }

    llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(0.5f));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    jclass cbClass = env->GetObjectClass(cb);
    jmethodID onToken = env->GetMethodID(cbClass, "onToken", "(Ljava/lang/String;)Z");

    std::string result;
    std::string pending;
    jclass strCls = env->FindClass("java/lang/String");
    jmethodID strCtor = env->GetMethodID(strCls, "<init>", "([BLjava/lang/String;)V");
    jstring charset = env->NewStringUTF("UTF-8");
    llama_batch batch = llama_batch_get_one(toks.data(), (int) toks.size());
    int generated = 0;
    int limit = std::min((int) maxTokens, h->n_ctx - n_prompt - 4);
    llama_token new_id;

    while (generated < limit) {
        if (llama_decode(ctx, batch) != 0) { LOGE("llama_decode falló"); break; }
        new_id = llama_sampler_sample(smpl, ctx, -1);
        if (llama_vocab_is_eog(vocab, new_id)) break;
        char buf[256];
        int n = llama_token_to_piece(vocab, new_id, buf, sizeof(buf), 0, true);
        if (n < 0) break;
        std::string piece(buf, n);
        result += piece;
        generated++;
        if (onToken != nullptr) {
            pending += piece;
            std::string ready;
            flush_utf8(pending, ready);
            if (!ready.empty()) {
                jstring js = make_jstring(env, strCls, strCtor, charset, ready);
                if (env->ExceptionCheck()) { env->ExceptionClear(); }
                else if (js) {
                    jboolean cont = env->CallBooleanMethod(cb, onToken, js);
                    env->DeleteLocalRef(js);
                    if (!cont) break;
                }
            }
        }
        batch = llama_batch_get_one(&new_id, 1);
    }

    llama_sampler_free(smpl);
    llama_free(ctx);
    // Se devuelve cadena vacía: Kotlin ya acumuló las piezas notificadas (evita NewStringUTF con UTF-8 inválido)
    return env->NewStringUTF("");
}

extern "C" JNIEXPORT void JNICALL
Java_com_day0_survival_ai_LlamaEngine_nativeFree(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto *h = reinterpret_cast<Day0Model *>(handle);
    if (!h) return;
    if (h->model) llama_model_free(h->model);
    delete h;
}
