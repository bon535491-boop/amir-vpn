package com.amir.vpn.vpn

import android.os.ParcelFileDescriptor

/**
 * The one integration point where a real tunnel core plugs in.
 *
 * Amir VPN's UI and [AmirVpnService] never talk to a core directly — they talk
 * to this interface. Implement it for Xray (libv2ray.aar) or for a Mihomo
 * gomobile AAR; the service hands the implementation the established TUN file
 * descriptor and the server's config URI, and the core owns the packets.
 *
 * Until an implementation reports [isAvailable] == true, the app refuses to
 * connect (see [XrayTunnelCore]) instead of pretending to protect traffic.
 */
interface TunnelSession {
    /** Stops the tunnel and releases the core's resources. */
    fun stop()
}

interface TunnelCore {
    val coreName: String
    val isAvailable: Boolean
    /**
     * Starts tunnelling [configUri] through [tunFd].
     * @throws CoreNotInstalledException when the core's native library is absent.
     */
    fun start(configUri: String, tunFd: ParcelFileDescriptor): TunnelSession
}

class CoreNotInstalledException(message: String) : Exception(message)

/**
 * Xray core via the gomobile `libv2ray.aar`.
 *
 * HOW TO ENABLE: download `libv2ray.aar` from the Xray-core releases and copy
 * it to `app/libs/`. It is detected here with reflection — no code change is
 * needed once the file is on the classpath. The real wiring (calling
 * `Libv2ray.runV2ray(...)` with a V2Ray JSON config generated from the
 * server's config URI, and feeding it the TUN fd) belongs in [start]; it is
 * intentionally not faked here, because a stub that "connects" without moving
 * packets would silently break the user's internet.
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

    override fun start(configUri: String, tunFd: ParcelFileDescriptor): TunnelSession {
        if (!isAvailable) {
            throw CoreNotInstalledException(
                "Xray core (libv2ray.aar) is not installed. " +
                    "Download it from the Xray-core releases and copy it to app/libs/ — see README."
            )
        }
        // Real implementation goes here:
        //   1. Build a V2Ray JSON config from configUri (see SubscriptionImporter).
        //   2. Libv2ray.runV2ray(configJson) and hand it the TUN fd.
        //   3. Return a TunnelSession whose stop() calls Libv2ray.stopV2ray().
        throw UnsupportedOperationException(
            "libv2ray is present but the runV2ray wiring is not implemented yet. " +
                "See the TODO in XrayTunnelCore.start()."
        )
    }
}
