package com.amir.vpn.data

import android.content.Context
import com.amir.vpn.model.Protocol
import com.amir.vpn.model.Server
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Gson DTO for assets/servers.json — nullable on purpose, so a hand-edited
 *  file with a missing field maps to a sane default instead of a null crash. */
private data class ServerDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("countryCode") val countryCode: String? = null,
    @SerializedName("protocol") val protocol: String? = null,
    @SerializedName("host") val host: String? = null,
    @SerializedName("port") val port: Int? = null,
    @SerializedName("configUri") val configUri: String? = null,
    @SerializedName("requiresAccount") val requiresAccount: Boolean? = null,
    @SerializedName("note") val note: String? = null,
    @SerializedName("pingMs") val pingMs: Int? = null,
    @SerializedName("loadPercent") val loadPercent: Int? = null,
    @SerializedName("isFavorite") val isFavorite: Boolean? = null
) {
    fun toServer(): Server? {
        val safeId = id?.takeIf { it.isNotBlank() } ?: return null
        return Server(
            id = safeId,
            name = name?.takeIf { it.isNotBlank() } ?: safeId,
            country = country.orEmpty(),
            countryCode = countryCode.orEmpty(),
            protocol = try {
                Protocol.valueOf(protocol ?: "OTHER")
            } catch (_: IllegalArgumentException) {
                Protocol.OTHER
            },
            host = host.orEmpty(),
            port = port ?: 0,
            configUri = configUri.orEmpty(),
            requiresAccount = requiresAccount ?: false,
            note = note.orEmpty(),
            pingMs = pingMs,
            loadPercent = loadPercent,
            isFavorite = isFavorite ?: false
        )
    }
}

private data class ServerListDto(
    @SerializedName("servers") val servers: List<ServerDto>? = null
)

/**
 * Owns the server list: the bundled entries from assets/servers.json plus any
 * servers the user imported (kept in memory for this skeleton; a production
 * app would persist them, e.g. in Room or DataStore).
 */
class ServerRepository(private val context: Context) {

    private val gson = Gson()
    private val _servers = MutableStateFlow<List<Server>>(emptyList())
    val servers: StateFlow<List<Server>> = _servers.asStateFlow()

    /** Loads the bundled list. Safe to call repeatedly; imported servers stay. */
    fun loadBundled() {
        val bundled = try {
            context.assets.open("servers.json").bufferedReader().use { reader ->
                gson.fromJson(reader, ServerListDto::class.java)
                    ?.servers.orEmpty().mapNotNull { it.toServer() }
            }
        } catch (_: Exception) {
            emptyList()
        }
        val imported = _servers.value.filter { it.id.startsWith("imported-") }
        _servers.value = bundled + imported
    }

    fun addServers(newServers: List<Server>) {
        if (newServers.isEmpty()) return
        val existingIds = _servers.value.map { it.id }.toSet()
        val fresh = newServers.filter { it.id !in existingIds }
        if (fresh.isNotEmpty()) _servers.value = _servers.value + fresh
    }

    fun updatePing(id: String, pingMs: Int?) {
        _servers.value = _servers.value.map {
            if (it.id == id) it.copy(pingMs = pingMs) else it
        }
    }

    fun toggleFavorite(id: String) {
        _servers.value = _servers.value.map {
            if (it.id == id) it.copy(isFavorite = !it.isFavorite) else it
        }
    }

    fun findById(id: String): Server? = _servers.value.firstOrNull { it.id == id }

    /** Fastest connectable server by measured ping; null when none was tested. */
    fun fastestConnectable(): Server? =
        _servers.value.filter { it.isConnectable && it.pingMs != null }
            .minByOrNull { it.pingMs ?: Int.MAX_VALUE }
}
