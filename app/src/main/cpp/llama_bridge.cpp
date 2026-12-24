// JNI bridge between LlamaNative (Kotlin) and llama.cpp (pinned to tag b6000 in CMakeLists.txt).
// One model + one context per handle. Calls on a handle must be serialised by the caller (LlamaCppRuntime does this).
#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"

#define LOG_TAG "localintent_llama"
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace {

struct Engine {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    const llama_vocab *vocab = nullptr;
};

std::once_flag backend_once;

void throw_state(JNIEnv *env, const char *message) {
    jclass cls = env->FindClass("java/lang/IllegalStateException");
    if (cls != nullptr) env->ThrowNew(cls, message);
}

// Tokenise the prompt, feed it, then sample token by token under the grammar until end-of-generation or the budget.
std::string run(Engine &e, const std::string &prompt, const std::string &grammar, int max_tokens, std::string &err) {
    llama_memory_clear(llama_get_memory(e.ctx), true);

    int32_t n = llama_tokenize(e.vocab, prompt.c_str(), (int32_t)prompt.size(), nullptr, 0, true, true);
    if (n == INT32_MIN) { err = "prompt too large"; return {}; }
    if (n < 0) n = -n;
    std::vector<llama_token> tokens((size_t)n);
    if (llama_tokenize(e.vocab, prompt.c_str(), (int32_t)prompt.size(), tokens.data(), n, true, true) < 0) {
        err = "tokenize failed";
        return {};
    }
    if ((uint32_t)n >= llama_n_ctx(e.ctx)) { err = "prompt longer than context"; return {}; }

    llama_batch batch = llama_batch_get_one(tokens.data(), n);
    if (llama_decode(e.ctx, batch) != 0) { err = "decode failed on prompt"; return {}; }

    llama_sampler *chain = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (chain == nullptr) { err = "sampler init failed"; return {}; }
    // The grammar comes first, so greedy selection only ever sees tokens the grammar allows.
    llama_sampler *gram = llama_sampler_init_grammar(e.vocab, grammar.c_str(), "root");
    if (gram == nullptr) { llama_sampler_free(chain); err = "grammar rejected"; return {}; }
    llama_sampler_chain_add(chain, gram);
    llama_sampler_chain_add(chain, llama_sampler_init_greedy());

    std::string out;
    char piece[256];
    for (int i = 0; i < max_tokens; ++i) {
        llama_token id = llama_sampler_sample(chain, e.ctx, -1);  // samples AND accepts the token
        if (llama_vocab_is_eog(e.vocab, id)) break;

        int32_t len = llama_token_to_piece(e.vocab, id, piece, sizeof(piece), 0, false);
        if (len < 0) {
            std::vector<char> big((size_t)(-len));
            len = llama_token_to_piece(e.vocab, id, big.data(), (int32_t)big.size(), 0, false);
            if (len > 0) out.append(big.data(), (size_t)len);
        } else if (len > 0) {
            out.append(piece, (size_t)len);
        }

        llama_token next = id;
        llama_batch step = llama_batch_get_one(&next, 1);
        if (llama_decode(e.ctx, step) != 0) { err = "decode failed while generating"; break; }
    }
    llama_sampler_free(chain);  // also frees the grammar it owns
    return out;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_homoauctus_alterego_hh_localintent_LlamaNative_nativeLoad(JNIEnv *env, jobject, jstring jpath,
                                                                   jint n_ctx, jint n_threads) {
    std::call_once(backend_once, [] { llama_backend_init(); });

    const char *path = env->GetStringUTFChars(jpath, nullptr);
    if (path == nullptr) return 0;

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;   // CPU only: no Vulkan/OpenCL assumptions on arbitrary phones
    mparams.use_mmap = true;
    llama_model *model = llama_model_load_from_file(path, mparams);
    env->ReleaseStringUTFChars(jpath, path);
    if (model == nullptr) {
        throw_state(env, "model could not be loaded");
        return 0;
    }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = (uint32_t)n_ctx;
    cparams.n_batch = (uint32_t)n_ctx;
    cparams.n_threads = n_threads;
    cparams.n_threads_batch = n_threads;
    cparams.no_perf = true;
    llama_context *ctx = llama_init_from_model(model, cparams);
    if (ctx == nullptr) {
        llama_model_free(model);
        throw_state(env, "context could not be created");
        return 0;
    }

    auto *e = new Engine();
    e->model = model;
    e->ctx = ctx;
    e->vocab = llama_model_get_vocab(model);
    return reinterpret_cast<jlong>(e);
}

JNIEXPORT jstring JNICALL
Java_com_homoauctus_alterego_hh_localintent_LlamaNative_nativeGenerate(JNIEnv *env, jobject, jlong handle,
                                                                       jstring jprompt, jstring jgrammar,
                                                                       jint max_tokens) {
    auto *e = reinterpret_cast<Engine *>(handle);
    if (e == nullptr) { throw_state(env, "runtime is closed"); return nullptr; }

    const char *p = env->GetStringUTFChars(jprompt, nullptr);
    const char *g = env->GetStringUTFChars(jgrammar, nullptr);
    if (p == nullptr || g == nullptr) {
        if (p) env->ReleaseStringUTFChars(jprompt, p);
        if (g) env->ReleaseStringUTFChars(jgrammar, g);
        return nullptr;
    }
    std::string prompt(p), grammar(g);
    env->ReleaseStringUTFChars(jprompt, p);
    env->ReleaseStringUTFChars(jgrammar, g);

    std::string err;
    std::string out = run(*e, prompt, grammar, max_tokens, err);
    if (!err.empty()) {
        LOGW("generate: %s", err.c_str());
        throw_state(env, err.c_str());
        return nullptr;
    }
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT void JNICALL
Java_com_homoauctus_alterego_hh_localintent_LlamaNative_nativeFree(JNIEnv *, jobject, jlong handle) {
    auto *e = reinterpret_cast<Engine *>(handle);
    if (e == nullptr) return;
    if (e->ctx) llama_free(e->ctx);
    if (e->model) llama_model_free(e->model);
    delete e;
}

}  // extern "C"
