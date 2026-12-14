package com.bud.ai.data.server

/**
 * Where BUD's own server is and how to trust it. Comes from the pairing code printed by
 * `python -m budserver setup` (or `pair`):  bud1:https://HOST:PORT#t=TOKEN&fp=SHA256_OF_CERTIFICATE
 */
data class ServerConfig(
    val host: String,
    val port: Int,
    /** Access token. Kept only in memory and, encrypted, in app storage. */
    val token: String,
    /** SHA-256 of the server's certificate (lowercase hex). Only this exact certificate is trusted. */
    val fingerprint: String,
) {
    val baseUrl: String get() = "https://$host:$port"
    val display: String get() = "$host:$port"
}

object ServerPairing {
    private val code = Regex("""^bud1:(https?)://([A-Za-z0-9.\-]+):(\d{1,5})#(.+)$""")

    sealed interface Parsed {
        data class Ok(val config: ServerConfig) : Parsed
        data class Bad(val reason: String) : Parsed
    }

    fun parse(input: String): Parsed {
        val m = code.matchEntire(input.trim().replace(Regex("\\s+"), ""))
            ?: return Parsed.Bad("That isn't a BUD pairing code. It starts with bud1:https://")
        val (scheme, host, portText, fragment) = m.destructured
        val fields = fragment.split("&").mapNotNull { part ->
            part.split("=", limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] }
        }.toMap()
        val port = portText.toInt()
        val token = fields["t"].orEmpty()
        val fp = fields["fp"].orEmpty().lowercase()
        return when {
            scheme != "https" || fp.isEmpty() ->
                Parsed.Bad("This server has no TLS certificate. BUD only connects to its server over an encrypted connection.")
            port !in 1..65535 -> Parsed.Bad("The port in the code is not valid.")
            token.length < 16 -> Parsed.Bad("The access token in the code is missing or too short.")
            !fp.matches(Regex("[0-9a-f]{64}")) -> Parsed.Bad("The certificate fingerprint in the code is not valid.")
            else -> Parsed.Ok(ServerConfig(host, port, token, fp))
        }
    }
}
