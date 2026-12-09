package com.amir.vpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.amir.vpn.MainActivity
import com.amir.vpn.R
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Connection state shared with the UI. The service is the only writer. */
enum class ConnectionState { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

object VpnConnectionState {
    val state = kotlinx.coroutines.flow.MutableStateFlow(ConnectionState.DISCONNECTED)
    val errorMessage = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

/**
 * The VPN service: establishes the TUN interface, runs in the foreground so
 * Android does not kill it, and hands the TUN file descriptor to the Xray
 * core ([XrayTunnelCore]).
 *
 * Packet flow: the Xray core reads packets from the TUN fd itself (its
 * built-in TUN inbound) and writes responses back into it — the app must
 * NOT read from the same fd. Real upload/download counters come from the
 * core's traffic stats, polled once a second by [statsLoop] into
 * [TrafficMonitor]; that is what the speed chart shows.
 *
 * The app's own traffic is excluded from the VPN
 * (`addDisallowedApplication`), so the core's outbound sockets can never
 * loop back into the tunnel.
 */
class AmirVpnService : VpnService() {

    companion object {
        const val ACTION_CONNECT = "com.amir.vpn.CONNECT"
        const val ACTION_DISCONNECT = "com.amir.vpn.DISCONNECT"
        const val EXTRA_SERVER_ID = "server_id"
        const val EXTRA_CONFIG_URI = "config_uri"
        const val EXTRA_SERVER_NAME = "server_name"

        private const val CHANNEL_ID = "amir_vpn"
        private const val NOTIFICATION_ID = 1
        private const val MTU = 1500
        private const val TAG = "AmirVpnService"

        fun connectIntent(context: Context, serverId: String, serverName: String, configUri: String): Intent =
            Intent(context, AmirVpnService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_SERVER_ID, serverId)
                putExtra(EXTRA_SERVER_NAME, serverName)
                putExtra(EXTRA_CONFIG_URI, configUri)
            }

        fun disconnectIntent(context: Context): Intent =
            Intent(context, AmirVpnService::class.java).apply { action = ACTION_DISCONNECT }
    }

    private val core: TunnelCore = XrayTunnelCore()
    private var tunFd: ParcelFileDescriptor? = null
    private var session: TunnelSession? = null
    private var statsThread: Thread? = null
    private val running = AtomicBoolean(false)
    private var uploadTotal: Long = 0
    private var downloadTotal: Long = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                val configUri = intent.getStringExtra(EXTRA_CONFIG_URI).orEmpty()
                val serverName = intent.getStringExtra(EXTRA_SERVER_NAME).orEmpty()
                if (!core.isAvailable) {
                    VpnConnectionState.errorMessage.value =
                        "Tunnel engine not installed (libv2ray.aar). See README."
                    VpnConnectionState.state.value = ConnectionState.ERROR
                    stopSelf()
                    return START_NOT_STICKY
                }
                startTunnel(configUri, serverName)
            }
            ACTION_DISCONNECT -> stopTunnel()
        }
        return START_STICKY
    }

    private fun startTunnel(configUri: String, serverName: String) {
        VpnConnectionState.state.value = ConnectionState.CONNECTING
        val builder = Builder()
            .setSession("Amir VPN")
            .addAddress("10.8.0.2", 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("1.1.1.1")
            .addDnsServer("8.8.8.8")
            .setMtu(MTU)
            .setConfigureIntent(configurePendingIntent())
        // Our own traffic (including the core's outbound sockets) must never
        // enter our own tunnel.
        try {
            builder.addDisallowedApplication(packageName)
        } catch (e: Exception) {
            Log.w(TAG, "Could not exclude own package from VPN: ${e.message}")
        }
        val fd = builder.establish()
        if (fd == null) {
            VpnConnectionState.errorMessage.value = "Could not establish the VPN interface."
            VpnConnectionState.state.value = ConnectionState.ERROR
            return
        }
        tunFd = fd
        // The 3-arg startForeground overload only exists from API 29.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(serverName),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, buildNotification(serverName))
        }
        TrafficMonitor.reset()
        uploadTotal = 0
        downloadTotal = 0
        try {
            // The core takes ownership of the TUN fd (reads/writes it
            // itself); this method returns once the core is running.
            session = core.start(this, configUri, fd)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start tunnel: ${e.message}")
            VpnConnectionState.errorMessage.value = e.message
            VpnConnectionState.state.value = ConnectionState.ERROR
            stopTunnel()
            return
        }
        running.set(true)
        statsThread = thread(name = "amir-vpn-stats", isDaemon = true) { statsLoop() }
        VpnConnectionState.state.value = ConnectionState.CONNECTED
    }

    /**
     * Polls the core's real traffic counters once a second and feeds the
     * running totals into [TrafficMonitor] — that is what the speed chart
     * shows. The core's counters reset on every read, so the deltas are
     * accumulated here.
     */
    private fun statsLoop() {
        try {
            while (running.get()) {
                Thread.sleep(1000)
                val delta = try {
                    session?.pollStats()
                } catch (_: Exception) {
                    null
                }
                if (delta != null) {
                    uploadTotal += delta.first
                    downloadTotal += delta.second
                }
                // Even with no traffic this keeps the connected-seconds
                // timer in TrafficMonitor ticking.
                TrafficMonitor.addBytes(uploadTotal, downloadTotal)
            }
        } catch (_: InterruptedException) {
            // Stopping — fall through to cleanup.
        }
    }

    private fun stopTunnel() {
        running.set(false)
        try {
            session?.stop()
        } catch (_: Exception) {
        }
        session = null
        // Give the core a moment to release the TUN fd before closing it.
        try {
            Thread.sleep(100)
        } catch (_: InterruptedException) {
        }
        try {
            tunFd?.close()
        } catch (_: Exception) {
        }
        tunFd = null
        statsThread?.interrupt()
        statsThread = null
        VpnConnectionState.state.value = ConnectionState.DISCONNECTED
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }

    private fun configurePendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
        return PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(serverName: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Amir VPN", NotificationManager.IMPORTANCE_LOW
            )
            manager?.createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Connected — $serverName")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(configurePendingIntent())
            .setOngoing(true)
            .build()
    }
}
