package com.amir.vpn.viewmodel

import android.app.Application
import android.content.Intent
import android.net.VpnService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amir.vpn.data.PingTester
import com.amir.vpn.data.PreferencesStore
import com.amir.vpn.data.ServerRepository
import com.amir.vpn.data.SubscriptionImporter
import com.amir.vpn.model.Server
import com.amir.vpn.vpn.AmirVpnService
import com.amir.vpn.vpn.TrafficMonitor
import com.amir.vpn.vpn.VpnConnectionState
import com.amir.vpn.vpn.XrayTunnelCore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * UI state for the whole app. The ViewModel never touches packets — it asks
 * [AmirVpnService] to connect/disconnect and reads [TrafficMonitor].
 *
 * The Android VPN permission handshake lives in MainActivity: [prepareConnect]
 * returns the system intent when one is needed, and the Activity calls
 * [startServiceAfterPermission] once the user grants it.
 */
class VpnViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val repository = ServerRepository(context)
    private val prefs = PreferencesStore(context)
    private val core = XrayTunnelCore()

    val servers: StateFlow<List<Server>> = repository.servers
    val traffic = TrafficMonitor.stats
    val connectionState = VpnConnectionState.state
    val connectionError = VpnConnectionState.errorMessage

    val selectedServerId: StateFlow<String?> = prefs.selectedServerId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val killSwitch: StateFlow<Boolean> = prefs.killSwitch
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val autoConnect: StateFlow<Boolean> = prefs.autoConnect
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val dnsChoice: StateFlow<String> = prefs.dnsChoice
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "cloudflare")

    /** True once a tunnel core (libv2ray.aar) is on the classpath. */
    val coreAvailable: Boolean get() = core.isAvailable
    val coreName: String get() = core.coreName

    private val _importMessage = MutableStateFlow<String?>(null)
    val importMessage: StateFlow<String?> = _importMessage.asStateFlow()

    private var pendingServer: Server? = null

    init {
        repository.loadBundled()
    }

    fun selectedServer(): Server? {
        val id = selectedServerId.value ?: return null
        return repository.findById(id)
    }

    fun selectServer(id: String) {
        viewModelScope.launch { prefs.setSelectedServerId(id) }
    }

    fun toggleFavorite(id: String) = repository.toggleFavorite(id)

    fun testPing(server: Server) {
        if (!server.isConnectable) return
        viewModelScope.launch {
            val ms = PingTester.measureTcpPing(server.host, server.port)
            repository.updatePing(server.id, ms)
        }
    }

    /** Imports a pasted link or a subscription URL. Returns how many servers arrived. */
    fun importSubscription(text: String) {
        viewModelScope.launch {
            val trimmed = text.trim()
            val imported = try {
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    SubscriptionImporter.fetchSubscription(trimmed)
                } else {
                    SubscriptionImporter.parseSubscription(trimmed)
                }
            } catch (_: Exception) {
                emptyList()
            }
            repository.addServers(imported)
            _importMessage.value = if (imported.isNotEmpty()) {
                "imported:${imported.size}"
            } else {
                "import_failed"
            }
        }
    }

    fun clearImportMessage() {
        _importMessage.value = null
    }

    /**
     * Returns the system VPN-permission intent when Android needs the user to
     * approve, or null when permission is already granted and we can connect.
     * Call [startServiceAfterPermission] after the user approves.
     */
    fun prepareConnect(server: Server): Intent? {
        if (!coreAvailable || !server.isConnectable) return null
        pendingServer = server
        return VpnService.prepare(context)
    }

    fun startServiceAfterPermission() {
        val server = pendingServer ?: return
        pendingServer = null
        context.startService(
            AmirVpnService.connectIntent(context, server.id, server.name, server.configUri)
        )
    }

    fun connectNow(server: Server) {
        if (!coreAvailable || !server.isConnectable) return
        pendingServer = server
        context.startService(
            AmirVpnService.connectIntent(context, server.id, server.name, server.configUri)
        )
    }

    fun disconnect() {
        context.startService(AmirVpnService.disconnectIntent(context))
    }

    fun setKillSwitch(enabled: Boolean) {
        viewModelScope.launch { prefs.setKillSwitch(enabled) }
    }

    fun setAutoConnect(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoConnect(enabled) }
    }

    fun setDnsChoice(choice: String) {
        viewModelScope.launch { prefs.setDnsChoice(choice) }
    }
}
