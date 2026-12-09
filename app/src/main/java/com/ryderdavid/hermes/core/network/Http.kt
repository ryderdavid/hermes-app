package com.ryderdavid.hermes.core.network

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.str
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonElement
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Shared HTTP stack: one connection pool for the whole app. */
object Http {
    /** Falls back to a host's last known address when DNS fails; see [useAddressStore]. */
    val dns = LastKnownAddressDns()

    /** Keeps remembered addresses across restarts; call once at app start, before any request. */
    fun useAddressStore(store: AddressStore) {
        dns.store = store
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .dns(dns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** For streams: no read timeout, the turn decides when it is done. */
    val streaming: OkHttpClient = client.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    val JSON = "application/json; charset=utf-8".toMediaType()
}

class HttpException(val code: Int, message: String) : IOException(message)

/** A failure explained in words a person can act on. */
fun Throwable.friendlyMessage(): String = when (this) {
    is HttpException -> when (code) {
        401, 403 -> "The server refused the key (HTTP $code). Check the API key."
        404 -> "Not found on the server (HTTP 404). Check the address and path prefix."
        in 500..599 -> "The server had an error (HTTP $code). ${message.orEmpty()}".trim()
        else -> message ?: "HTTP $code"
    }
    is java.net.UnknownHostException -> "Can't find that host. Check the address, or your network/VPN."
    is java.net.ConnectException -> "Can't reach the server. Is Hermes running and the port right?"
    is java.net.SocketTimeoutException -> "The server took too long to answer."
    is javax.net.ssl.SSLException -> "Secure connection failed: ${message.orEmpty()}"
    else -> message ?: javaClass.simpleName
}

suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCompleted) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            cont.resume(response)
        }
    })
}

fun JsonElement.toBody(): RequestBody = HermesJson.encodeToString(JsonElement.serializer(), this).toRequestBody(Http.JSON)

/** Reads a JSON body, turning non-2xx answers into [HttpException] with the server's own message. */
fun Response.jsonOrThrow(): JsonElement = use { r ->
    val text = r.body.string()
    if (!r.isSuccessful) {
        val parsed = runCatching { HermesJson.parseToJsonElement(text) }.getOrNull()
        val detail = parsed.obj?.let { o ->
            o.str("detail", "message") ?: o["error"].obj?.str("message") ?: o.str("error")
        } ?: text.take(200).ifBlank { r.message }
        throw HttpException(r.code, detail)
    }
    if (text.isBlank()) kotlinx.serialization.json.JsonObject(emptyMap())
    else HermesJson.parseToJsonElement(text)
}

fun Request.Builder.json(method: String, body: JsonElement?): Request.Builder =
    method(method, body?.toBody() ?: if (method == "GET" || method == "DELETE") null else "{}".toRequestBody(Http.JSON))
