package com.amir.vpn.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.util.Log
import com.amir.vpn.data.XrayConfigBuilder
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The one integration point where the real tunnel core plugs in.
 *
 * Amir VPN's UI and [AmirVpnService] never talk to the core directly — they
 * talk to this interface. The service hands the implementation the
 * established TUN file descriptor and the server's config URI, and the core
 * owns the packets.
 *
 * The engine is Xray via the official `libv2ray.aar` from
 * 2dust/AndroidLibXrayLite (see `app/libs/`). Its API, verified against the
 * AAR itself (classes.jar + libv2ray-sources.jar) and the Go source in
 * AndroidLibXrayLite, is:
 *  - [Libv2ray.initCoreEnv] once per process (asset dir + XUDP key).
 *  - [Libv2ray.newCoreController] with a [CoreCallbackHandler].
 *  - [CoreController.startLoop] with the V2Ray JSON config and the TUN fd
 *    as an int — Xray's built-in TUN inbound reads packets from that fd
 *    itself (env `xray.tun.fd`); no separate tun2socks binary is needed.
 *  - [CoreController.stopLoop] to shut down; [CoreController.queryAllOutboundTrafficStats]
 *    for real traffic counters.
 */
interface TunnelSession {
    /** Stops the tunnel and releases the core's resources. */
    fun stop()

    /**
     * Bytes (upload, download) transferred since the last call, or null when
     * no counters are available yet. Counters reset on every read, so the
     * caller must accumulate the deltas.
     */
    fun pollStats(): Pair<Long, Long>? = null
}

interface TunnelCore {
    val coreName: String
    val isAvailable: Boolean

    /**
     * Starts tunnelling [configUri] through [tunFd].
     * @throws CoreNotInstalledException when the core's native library is absent.
     * @throws IllegalArgumentException when the server link cannot be turned
     * into a valid Xray config.
     * @throws IllegalStateException when the core fails to start.
     */
    fun start(context: Context, configUri: String, tunFd: ParcelFileDescriptor): TunnelSession
}

class CoreNotInstalledException(message: String) : Exception(message)

/**
 * Xray core via the gomobile `libv2ray.aar` in `app/libs/`.
 *
 * Lifecycle, exactly as the upstream library expects it:
 *  1. `go.Seq.setContext(appContext)` once (gomobile needs the app context
 *     before any native call).
 *  2. Copy `geoip.dat` / `geosite.dat` from the APK assets into
 *     `filesDir/xray_assets/` and pass that dir to
 *     `Libv2ray.initCoreEnv(dir, xudpKey)` once per process.
 *  3. Build the V2Ray JSON config from the server link
 *     ([XrayConfigBuilder]) and start the core with
 *     `controller.startLoop(config, tunFd.fd)`. The core reads TUN packets
 *     itself; the app must NOT read from the same fd.
 *  4. `controller.stopLoop()` on disconnect, then close the TUN fd.
 */
class XrayTunnelCore : TunnelCore {

    override val coreName: String = "Xray (libv2ray)"

    override val isAvailable: Boolean
        get() = try {
            Class.forName("libv2ray.Libv2ray")
            true
        } catch (_: ClassNotFoundException) {
            false
        }

    private val envReady = AtomicBoolean(false)

    /** Called by the Go core on its own threads; keep it trivial and fast. */
    private val callback = object : CoreCallbackHandler {
        override fun startup(): Long {
            Log.i(TAG, "Xray core started")
            return 0
        }

        override fun shutdown(): Long {
            Log.i(TAG, "Xray core stopped")
            return 0
        }

        override fun onEmitStatus(code: Long, message: String?): Long {
            Log.i(TAG, "Xray status [$code]: $message")
            return 0
        }
    }

    override fun start(
        context: Context,
        configUri: String,
        tunFd: ParcelFileDescriptor
    ): TunnelSession {
        if (!isAvailable) {
            throw CoreNotInstalledException(
                "Xray core (libv2ray.aar) is not installed."
            )
        }
        val appContext = context.applicationContext
        ensureEnvInitialized(appContext)
        val config = XrayConfigBuilder.buildConfig(
            configUri,
            outboundInterface(appContext)
        )
        val controller = try {
            Libv2ray.newCoreController(callback)
        } catch (e: Exception) {
            throw IllegalStateException("Could not create Xray core: ${e.message}", e)
        }
        try {
            controller.startLoop(config, tunFd.fd)
        } catch (e: Exception) {
            throw IllegalStateException("Xray failed to start: ${e.message}", e)
        }
        return XraySession(controller)
    }

    /**
     * Name of the physical network interface (e.g. "wlan0") Xray should bind
     * its own outbound sockets to, so its traffic never loops back into the
     * TUN. Null means the config builder falls back to "auto".
     */
    private fun outboundInterface(context: Context): String? {
        return try {
            val cm =
                context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.getLinkProperties(cm.activeNetwork)?.interfaceName
        } catch (_: Exception) {
            null
        }
    }

    private fun ensureEnvInitialized(appContext: Context) {
        if (envReady.getAndSet(true)) return
        Seq.setContext(appContext)
        val assetDir = File(appContext.filesDir, "xray_assets").apply { mkdirs() }
        copyAssetIfNeeded(appContext, "geoip.dat", File(assetDir, "geoip.dat"))
        copyAssetIfNeeded(appContext, "geosite.dat", File(assetDir, "geosite.dat"))
        val xudpKey = try {
            Settings.Secure.getString(
                appContext.contentResolver,
                Settings.Secure.ANDROID_ID
            )?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } ?: "amir-vpn-xudp-key"
        Libv2ray.initCoreEnv(assetDir.absolutePath, xudpKey)
        Log.i(TAG, "Xray env initialized (assets: ${assetDir.absolutePath})")
    }

    private fun copyAssetIfNeeded(context: Context, assetName: String, dest: File) {
        try {
            val assetSize = try {
                context.assets.openFd(assetName).length
            } catch (_: Exception) {
                -1L
            }
            if (dest.exists() && dest.length() > 0 &&
                (assetSize <= 0 || dest.length() == assetSize)
            ) {
                return
            }
            context.assets.open(assetName).use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
        } catch (e: Exception) {
            // geoip.dat is only needed for geoip:private routing; the core
            // can still start without it. Log and continue.
            Log.w(TAG, "Could not copy $assetName to ${dest.absolutePath}: ${e.message}")
        }
    }

    private companion object {
        const val TAG = "AmirVpnCore"
    }
}

/** A running core instance. [stop] is idempotent. */
private class XraySession(
    private val controller: CoreController
) : TunnelSession {

    private val stopped = AtomicBoolean(false)

    override fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        try {
            controller.stopLoop()
        } catch (e: Exception) {
            Log.w("AmirVpnCore", "Error stopping Xray core: ${e.message}")
        }
    }

    override fun pollStats(): Pair<Long, Long>? {
        if (stopped.get()) return null
        val raw = try {
            controller.queryAllOutboundTrafficStats()
        } catch (_: Exception) {
            return null
        }
        if (raw.isBlank()) return null
        // Format: "tag,direction,value;tag,direction,value;..." with
        // direction uplink|downlink; counters reset on every read.
        var up = 0L
        var down = 0L
        raw.split(';').forEach { part ->
            val fields = part.split(',')
            if (fields.size == 3 && fields[0] == "proxy") {
                when (fields[1]) {
                    "uplink" -> up += fields[2].toLongOrNull() ?: 0L
                    "downlink" -> down += fields[2].toLongOrNull() ?: 0L
                }
            }
        }
        return if (up == 0L && down == 0L) null else up to down
    }
}
