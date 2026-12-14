package com.bud.ai.data.server

import com.bud.ai.tools.ToolCall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.SocketTimeoutException
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.X509TrustManager

/** What the server said about one request. */
sealed interface ServerAnswer {
    data class Tool(val call: ToolCall) : ServerAnswer
    data class Reply(val text: String) : ServerAnswer
    /** The model answered, but the answer failed validation. */
    data class Invalid(val reason: String) : ServerAnswer
    /** No usable answer: offline, timed out, refused, not paired... */
    data class Unavailable(val reason: String) : ServerAnswer
}

/** Lets the router be tested without a network. */
fun interface ServerPlanning {
    suspend fun plan(text: String, now: LocalDateTime, requestId: String): ServerAnswer
}

/**
 * HTTPS client for BUD's own server. Trusts exactly one certificate (pinned by SHA-256 from the pairing
 * code): no certificate authority, no other server, can answer in its place.
 */
class BudServerClient(
    private val config: ServerConfig,
    private val connectTimeoutMs: Int = 3_000,
    private val readTimeoutMs: Int = 20_000,
) : ServerPlanning {

    private val ssl: SSLContext = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(PinnedTrust(config.fingerprint)), SecureRandom())
    }

    private fun open(path: String): HttpsURLConnection =
        (URL(config.baseUrl + path).openConnection() as HttpsURLConnection).apply {
            sslSocketFactory = ssl.socketFactory
            // The certificate itself is pinned above, which is stronger than a hostname check. We still require
            // the host to be the paired one.
            hostnameVerifier = javax.net.ssl.HostnameVerifier { host, _ -> host.equals(config.host, ignoreCase = true) }
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            useCaches = false
        }

    /** Null when reachable and paired; otherwise a reason to show the user. */
    suspend fun check(): String? = withContext(Dispatchers.IO) {
        try {
            val health = open("/v1/health")
            if (health.responseCode != 200) return@withContext "Server answered ${health.responseCode}"
            val body = JSONObject(health.inputStream.bufferedReader().readText())
            if (!body.optBoolean("model_loaded")) return@withContext "Server is running but has no model loaded"
            // An empty request proves the token is accepted without asking the model anything.
            val probe = open("/v1/plan").apply {
                requestMethod = "POST"; doOutput = true
                setRequestProperty("Authorization", "Bearer ${config.token}")
                setRequestProperty("Content-Type", "application/json")
            }
            probe.outputStream.use { it.write("{}".toByteArray()) }
            when (probe.responseCode) {
                401 -> "The server refused the access token. Pair again with a new code."
                422 -> null // authorised; the empty request was (correctly) rejected as invalid
                else -> "Unexpected answer ${probe.responseCode}"
            }
        } catch (e: Exception) {
            describe(e)
        }
    }

    override suspend fun plan(text: String, now: LocalDateTime, requestId: String): ServerAnswer = withContext(Dispatchers.IO) {
        try {
            val c = open("/v1/plan").apply {
                requestMethod = "POST"; doOutput = true
                setRequestProperty("Authorization", "Bearer ${config.token}")
                setRequestProperty("Content-Type", "application/json")
            }
            val body = JSONObject()
                .put("text", text.take(500))
                .put("now", now.withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
                .put("request_id", requestId)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            when (val code = c.responseCode) {
                200 -> parse(JSONObject(c.inputStream.bufferedReader().readText()))
                401 -> ServerAnswer.Unavailable("the server no longer accepts this phone's token")
                429 -> ServerAnswer.Unavailable("the server is busy")
                503 -> ServerAnswer.Unavailable("the server has no model loaded")
                504 -> ServerAnswer.Unavailable("the model took too long")
                else -> ServerAnswer.Unavailable("the server answered $code")
            }
        } catch (e: Exception) {
            ServerAnswer.Unavailable(describe(e))
        }
    }

    companion object {
        fun parse(json: JSONObject): ServerAnswer {
            if (!json.optBoolean("valid")) return ServerAnswer.Invalid(json.optString("reason", "invalid"))
            val result = json.optJSONObject("result") ?: return ServerAnswer.Invalid("no result")
            if (result.has("reply")) {
                val text = result.optString("reply").trim()
                return if (text.isEmpty()) ServerAnswer.Invalid("empty reply") else ServerAnswer.Reply(text.take(400))
            }
            val tool = result.optString("tool")
            val args = result.optJSONObject("args") ?: JSONObject()
            val map = args.keys().asSequence().associateWith { args.get(it).toString() }
            return if (tool.isBlank()) ServerAnswer.Invalid("no tool") else ServerAnswer.Tool(ToolCall(tool, map))
        }

        private fun describe(e: Exception): String = when (e) {
            is SocketTimeoutException -> "the server didn't answer in time"
            // Only a pinning failure is a certificate problem; a TLS connection that just closes means nobody answered.
            is SSLException -> if (generateSequence<Throwable>(e) { it.cause }.any { it is CertificateException })
                "the server's certificate doesn't match the paired one" else "the server can't be reached"
            is java.net.ConnectException, is java.net.UnknownHostException, is java.net.NoRouteToHostException ->
                "the server can't be reached"
            else -> e.message ?: e.javaClass.simpleName
        }
    }
}

/** Accepts only the server certificate whose SHA-256 equals the paired fingerprint. */
private class PinnedTrust(private val fingerprint: String) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("No certificate")
        val actual = MessageDigest.getInstance("SHA-256").digest(leaf.encoded).joinToString("") { "%02x".format(it) }
        if (!MessageDigest.isEqual(actual.toByteArray(), fingerprint.toByteArray())) {
            throw CertificateException("Certificate does not match the paired BUD server")
        }
        leaf.checkValidity()
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
        throw CertificateException("Not used")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
