package com.bud.ai.data.server

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Saved pairing. [config] is null when not paired (or the encrypted token can no longer be opened). */
data class ServerState(val config: ServerConfig? = null, val enabled: Boolean = true)

class ServerRepository(private val dataStore: DataStore<Preferences>) {
    private object Keys {
        val host = stringPreferencesKey("server_host")
        val port = intPreferencesKey("server_port")
        val fingerprint = stringPreferencesKey("server_fingerprint")
        val sealedToken = stringPreferencesKey("server_token_sealed")
        val enabled = booleanPreferencesKey("server_enabled")
    }

    val state: Flow<ServerState> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { p ->
            val host = p[Keys.host]
            val port = p[Keys.port]
            val fp = p[Keys.fingerprint]
            val token = p[Keys.sealedToken]?.let(SecretBox::open)
            val config = if (host != null && port != null && fp != null && token != null) ServerConfig(host, port, token, fp) else null
            ServerState(config, p[Keys.enabled] ?: true)
        }
        .distinctUntilChanged()

    suspend fun save(config: ServerConfig) = dataStore.edit {
        it[Keys.host] = config.host
        it[Keys.port] = config.port
        it[Keys.fingerprint] = config.fingerprint
        it[Keys.sealedToken] = SecretBox.seal(config.token)
        it[Keys.enabled] = true
    }

    suspend fun setEnabled(value: Boolean) = dataStore.edit { it[Keys.enabled] = value }

    suspend fun forget() = dataStore.edit {
        it.remove(Keys.host); it.remove(Keys.port); it.remove(Keys.fingerprint); it.remove(Keys.sealedToken)
    }
}
