package com.homoauctus.alterego.hh.localintent

import java.io.File

/** JNI entry points, implemented in app/src/main/cpp/llama_bridge.cpp. Only loaded when a runtime is created. */
internal object LlamaNative {
    init {
        System.loadLibrary("localintent_llama")
    }

    external fun nativeLoad(path: String, nCtx: Int, nThreads: Int): Long
    external fun nativeGenerate(handle: Long, prompt: String, grammar: String, maxTokens: Int): String
    external fun nativeFree(handle: Long)
}

/**
 * llama.cpp behind [LocalModelRuntime]. Loads one GGUF file and keeps it resident. The model is only ever
 * opened by path after [ModelFileVerifier] has matched its SHA-256, so call [load] with a verified file.
 */
class LlamaCppRuntime private constructor(private var handle: Long) : LocalModelRuntime, AutoCloseable {

    @Synchronized
    override fun generate(prompt: String, grammar: String): String {
        check(handle != 0L) { "runtime is closed" }
        return LlamaNative.nativeGenerate(handle, chatMl(prompt), grammar, MAX_TOKENS)
    }

    @Synchronized
    override fun close() {
        if (handle != 0L) {
            LlamaNative.nativeFree(handle)
            handle = 0L
        }
    }

    companion object {
        const val N_CTX = 2048
        const val MAX_TOKENS = 256

        /** Qwen/LFM2-style ChatML wrapper. The model's own template in the GGUF uses the same tokens. */
        fun chatMl(userPrompt: String): String =
            "<|im_start|>user\n$userPrompt<|im_end|>\n<|im_start|>assistant\n"

        /** Throws [LocalModelUnavailable] when the native library or the model cannot be loaded. */
        fun load(verifiedModel: File, threads: Int = 4): LlamaCppRuntime {
            val handle = try {
                LlamaNative.nativeLoad(verifiedModel.absolutePath, N_CTX, threads)
            } catch (e: UnsatisfiedLinkError) {
                throw LocalModelUnavailable("native llama library is not in this build")
            } catch (e: IllegalStateException) {
                throw LocalModelUnavailable(e.message ?: "model could not be loaded")
            }
            return LlamaCppRuntime(handle)
        }
    }
}
