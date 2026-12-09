package com.amir.vpn.vpn

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Live traffic counters. All values come from the VPN service's packet pump —
 *  nothing here is simulated or hard-coded. */
data class TrafficStats(
    val uploadBytes: Long = 0,
    val downloadBytes: Long = 0,
    val upBps: Long = 0,
    val downBps: Long = 0,
    val connectedSeconds: Long = 0,
    /** Last 60 per-second download samples, for the speed chart. */
    val downSamples: List<Float> = emptyList()
)

/**
 * Single source of truth for traffic, shared between [AmirVpnService] (which
 * writes) and the UI (which reads). The service is the only writer.
 */
object TrafficMonitor {

    private const val MAX_SAMPLES = 60

    private val _stats = MutableStateFlow(TrafficStats())
    val stats: StateFlow<TrafficStats> = _stats.asStateFlow()

    private var lastSampleAtMs: Long = 0
    private var lastUploadBytes: Long = 0
    private var lastDownloadBytes: Long = 0
    private var startedAtMs: Long = 0

    @Synchronized
    fun reset() {
        startedAtMs = System.currentTimeMillis()
        lastSampleAtMs = startedAtMs
        lastUploadBytes = 0
        lastDownloadBytes = 0
        _stats.value = TrafficStats()
    }

    /**
     * Called by the packet pump with the running totals. Rates are computed
     * from the delta since the previous call, sampled at most once per second.
     */
    @Synchronized
    fun addBytes(uploadTotal: Long, downloadTotal: Long) {
        val now = System.currentTimeMillis()
        val current = _stats.value
        val elapsedMs = now - lastSampleAtMs
        if (elapsedMs < 1000) {
            _stats.value = current.copy(
                uploadBytes = uploadTotal,
                downloadBytes = downloadTotal,
                connectedSeconds = (now - startedAtMs) / 1000
            )
            return
        }
        val upBps = (uploadTotal - lastUploadBytes) * 1000 / elapsedMs
        val downBps = (downloadTotal - lastDownloadBytes) * 1000 / elapsedMs
        lastSampleAtMs = now
        lastUploadBytes = uploadTotal
        lastDownloadBytes = downloadTotal
        val samples = (current.downSamples + downBps.toFloat()).takeLast(MAX_SAMPLES)
        _stats.value = current.copy(
            uploadBytes = uploadTotal,
            downloadBytes = downloadTotal,
            upBps = upBps,
            downBps = downBps,
            connectedSeconds = (now - startedAtMs) / 1000,
            downSamples = samples
        )
    }
}
