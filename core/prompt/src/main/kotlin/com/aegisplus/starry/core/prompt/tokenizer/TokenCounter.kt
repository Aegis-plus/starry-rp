package com.aegisplus.starry.core.prompt.tokenizer

import com.knuddels.jtokkit.Encodings
import com.knuddels.jtokkit.api.Encoding
import com.knuddels.jtokkit.api.EncodingType
import kotlin.math.ceil

/** Counts tokens of text. Implementations must be thread-safe. */
interface TokenCounter {
    fun count(text: String): Int

    /**
     * Tokens of one chat-completion message the way ST's `/api/tokenizers/openai/count` counts a
     * single message: 3 per message + role + content (+ name + 1) + 3 padding, minus the 2 the
     * client subtracts when `full` is false (`countTokensOpenAIAsync`).
     */
    fun countMessage(role: String, content: String, name: String? = null): Int {
        var n = 3 + count(role) + count(content)
        if (name != null) n += count(name) + 1
        return n + 3 - 2
    }

    companion object {
        /** ST "None" tokenizer: `Math.ceil(text.length / CHARACTERS_PER_TOKEN_RATIO)`. */
        val ESTIMATE: TokenCounter = object : TokenCounter {
            override fun count(text: String) = ceil(text.length / 3.35).toInt()
        }

        private val registry by lazy { Encodings.newLazyEncodingRegistry() }

        /** tiktoken o200k_base (gpt-4o, o-series, gpt-4.1, gpt-5…). */
        val O200K: TokenCounter by lazy { Tiktoken(registry.getEncoding(EncodingType.O200K_BASE)) }

        /** tiktoken cl100k_base (gpt-4, gpt-3.5). */
        val CL100K: TokenCounter by lazy { Tiktoken(registry.getEncoding(EncodingType.CL100K_BASE)) }

        /**
         * Picks a counter for a model id, roughly like ST's `getTokenizerModel`: tiktoken for
         * OpenAI-family models, the "None" estimate for everything else (exact HF tokenizers come later).
         */
        fun forModel(model: String): TokenCounter {
            val m = model.lowercase()
            return when {
                m.contains("gpt-4o") || m.contains("gpt-4.1") || m.contains("gpt-4.5") || m.contains("gpt-5") ||
                    Regex("(^|/)o\\d").containsMatchIn(m) || m.contains("chatgpt") -> O200K
                m.contains("gpt-4") || m.contains("gpt-3.5") -> CL100K
                else -> ESTIMATE
            }
        }
    }
}

private class Tiktoken(private val encoding: Encoding) : TokenCounter {
    override fun count(text: String): Int = if (text.isEmpty()) 0 else encoding.countTokensOrdinary(text)
}
