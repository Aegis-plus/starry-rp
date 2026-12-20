package com.aegisplus.starry.core.llm.internal

import com.aegisplus.starry.core.llm.LlmException
import com.aegisplus.starry.core.llm.UrlSecurity
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A prepared HTTP call. [body] null = GET. [secret] is scrubbed from error messages. */
internal data class HttpCall(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: JsonObject? = null,
    val secret: String? = null,
)

internal fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(30, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    // Local models can take minutes before the first token or the whole reply.
    .readTimeout(10, TimeUnit.MINUTES)
    .callTimeout(0, TimeUnit.MILLISECONDS)
    .build()

private val JSON_MEDIA = "application/json".toMediaType()

internal class HttpEngine(
    private val client: OkHttpClient,
    private val logger: ((String) -> Unit)?,
) {
    private fun build(call: HttpCall): Request {
        val builder = try {
            Request.Builder().url(call.url)
        } catch (e: IllegalArgumentException) {
            throw LlmException("Invalid URL: ${redactUrl(call.url)}", cause = e)
        }
        val url = builder.build().url
        // Cleartext is allowed by the app's network security config so LAN IPs work; enforce LAN-only here.
        if (!url.isHttps && !UrlSecurity.isLocalHost(url.host)) {
            throw LlmException(
                "Plain HTTP is only allowed for local network addresses (${url.host} is public). Use https://.",
            )
        }
        call.headers.forEach { (k, v) -> builder.header(k, v) }
        builder.tag(SecretTag::class.java, SecretTag(call.secret))
        if (call.body != null) {
            builder.post(call.body.toString().toRequestBody(JSON_MEDIA))
        }
        logger?.invoke("${if (call.body == null) "GET" else "POST"} ${redactUrl(call.url)} headers=${redactHeaders(call.headers)}")
        return builder.build()
    }

    /** Runs [call] and returns the response body; non-2xx → [LlmException]. Cancellable. */
    suspend fun execute(call: HttpCall): String {
        val request = build(call)
        val okCall = client.newCall(request)
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { okCall.cancel() }
            okCall.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    cont.resumeWithException(networkError(e, request, callSecret(call)))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = try {
                        response.use {
                            val text = it.body.string()
                            if (it.isSuccessful) Result.success(text) else Result.failure(httpError(it.code, text, it.message, callSecret(call)))
                        }
                    } catch (e: IOException) {
                        Result.failure(networkError(e, request, callSecret(call)))
                    }
                    result.fold(onSuccess = { cont.resume(it) }, onFailure = { cont.resumeWithException(it) })
                }
            })
        }
    }

    /**
     * Streams the response body line by line. Cancelling the collector cancels the HTTP call
     * and, if [onCancel] is given and the body was not read to the end, invokes it.
     */
    fun lines(call: HttpCall, onCancel: (() -> Unit)? = null): Flow<String> = callbackFlow {
        val request = build(call)
        val okCall = client.newCall(request)
        val finished = AtomicBoolean(false)
        okCall.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                finished.set(true)
                if (!call.isCanceled()) close(networkError(e, request, callSecret(call)))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        finished.set(true)
                        val text = try { it.body.string() } catch (_: IOException) { "" }
                        close(httpError(it.code, text, it.message, callSecret(call)))
                        return
                    }
                    try {
                        val source = it.body.source()
                        while (true) {
                            val line = source.readUtf8Line() ?: break
                            if (trySendBlocking(line).isFailure) return
                        }
                        finished.set(true)
                        close()
                    } catch (e: IOException) {
                        if (!call.isCanceled()) {
                            finished.set(true)
                            close(networkError(e, request, callSecret(call)))
                        }
                    }
                }
            }
        })
        awaitClose {
            if (!finished.get()) {
                okCall.cancel()
                onCancel?.invoke()
            }
        }
    }

    /** Sends [call] without waiting for or reading the reply (e.g. KoboldCpp's abort). */
    fun fireAndForget(call: HttpCall) {
        try {
            client.newCall(build(call)).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = Unit
                override fun onResponse(call: Call, response: Response) = response.close()
            })
        } catch (_: LlmException) {
            // Invalid URL: nothing to abort.
        }
    }

    private fun callSecret(call: Call): String? = call.request().tag(SecretTag::class.java)?.value
}

/** Carries the API key on the OkHttp request only so error messages can be scrubbed. */
private class SecretTag(val value: String?)

/** User-readable message for a non-2xx response, including the API's own error text. */
internal fun httpError(code: Int, body: String, statusText: String, secret: String?): LlmException {
    val detail = extractErrorMessage(body).ifBlank { statusText }
    val message = buildString {
        append("HTTP ").append(code)
        if (detail.isNotBlank()) append(": ").append(detail)
    }
    return LlmException(message.scrub(secret), httpStatus = code)
}

internal fun networkError(e: Throwable, request: Request, secret: String?): LlmException {
    val host = request.url.host
    val message = when (e) {
        is UnknownHostException -> "Cannot resolve host $host. Check the URL and your internet connection."
        is ConnectException -> "Connection refused by $host. Is the server running and reachable from this device?"
        is SocketTimeoutException -> "Timed out talking to $host."
        else -> {
            val text = e.message.orEmpty()
            if (text.contains("CLEARTEXT", ignoreCase = true)) {
                "Plain HTTP to $host is blocked. Use https://, or a local network address for local backends."
            } else {
                "Network error talking to $host: ${text.ifBlank { e.javaClass.simpleName }}"
            }
        }
    }
    return LlmException(message.scrub(secret), cause = e)
}

private const val MAX_ERROR_CHARS = 1000

/**
 * Pulls the human-readable part out of an API error body:
 * `{"error":{"message":..}}`, `{"error":".."}`, `{"message":..}`, `{"detail":..}`, else the raw text.
 */
internal fun extractErrorMessage(body: String): String {
    val trimmed = body.trim()
    if (trimmed.isEmpty()) return ""
    val json = parseJsonOrNull(trimmed)
    val fromJson = when {
        json == null -> null
        json["error"]["message"].str != null -> json["error"]["message"].str
        json["error"].str != null -> json["error"].str
        json[0]["error"]["message"].str != null -> json[0]["error"]["message"].str
        json["message"].str != null -> json["message"].str
        json["detail"].str != null -> json["detail"].str
        json["detail"]["message"].str != null -> json["detail"]["message"].str
        json["response"].str != null -> json["response"].str
        else -> null
    }
    val text = fromJson ?: trimmed
    return if (text.length > MAX_ERROR_CHARS) text.take(MAX_ERROR_CHARS) + "…" else text
}
