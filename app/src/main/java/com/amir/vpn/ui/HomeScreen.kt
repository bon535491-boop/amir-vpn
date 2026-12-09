package com.amir.vpn.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amir.vpn.R
import com.amir.vpn.model.Server
import com.amir.vpn.ui.theme.AmirGreen
import com.amir.vpn.ui.theme.AmirRed
import com.amir.vpn.ui.theme.AmirTeal
import com.amir.vpn.viewmodel.VpnViewModel
import com.amir.vpn.vpn.ConnectionState
import java.util.Locale

/** Human-readable byte counts, e.g. 1.5 MB, 320 KB. */
fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.size - 1) {
        value /= 1024
        unit++
    }
    return String.format(Locale.US, "%.1f %s", value, units[unit])
}

fun formatBps(bps: Long): String = formatBytes(bps) + "/s"

fun formatDuration(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

/** Home tab: big connect button, status, selected server, live traffic + chart. */
@Composable
fun HomeScreen(
    viewModel: VpnViewModel,
    onConnectRequested: (Server) -> Unit,
    modifier: Modifier = Modifier
) {
    val connectionState by viewModel.connectionState.collectAsState()
    val connectionError by viewModel.connectionError.collectAsState()
    val traffic by viewModel.traffic.collectAsState()
    val server = viewModel.selectedServer()
    val coreAvailable = viewModel.coreAvailable

    val statusColor = when (connectionState) {
        ConnectionState.CONNECTED -> AmirGreen
        ConnectionState.CONNECTING -> MaterialTheme.colorScheme.primary
        ConnectionState.ERROR -> AmirRed
        ConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    }
    val statusText = when (connectionState) {
        ConnectionState.CONNECTED -> stringResource(R.string.status_connected)
        ConnectionState.CONNECTING -> stringResource(R.string.status_connecting)
        ConnectionState.ERROR -> stringResource(R.string.status_error)
        ConnectionState.DISCONNECTED -> stringResource(R.string.status_disconnected)
    }
    val isConnected = connectionState == ConnectionState.CONNECTED
    val canConnect = coreAvailable && server?.isConnectable == true && !isConnected

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(8.dp))
        Icon(
            imageVector = Icons.Filled.Shield,
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier.size(48.dp)
        )
        Text(
            text = stringResource(R.string.app_name),
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )
        Text(text = statusText, color = statusColor, fontWeight = FontWeight.Medium)
        if (connectionState == ConnectionState.ERROR && connectionError != null) {
            Text(
                text = connectionError!!,
                color = AmirRed,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                if (isConnected) viewModel.disconnect()
                else if (server != null) onConnectRequested(server)
            },
            enabled = isConnected || canConnect,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isConnected) AmirRed else AmirTeal
            ),
            modifier = Modifier.size(160.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Filled.PowerSettingsNew,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = stringResource(
                        if (isConnected) R.string.disconnect else R.string.connect
                    ),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Text(
            text = stringResource(
                if (isConnected) R.string.tap_to_disconnect else R.string.tap_to_connect
            ),
            modifier = Modifier.padding(top = 12.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )

        Spacer(Modifier.height(24.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.selected_server),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = server?.let { "${it.name} (${it.protocol})" }
                        ?: stringResource(R.string.no_server_selected)
                )
            }
        }

        if (!coreAvailable) {
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AmirRed.copy(alpha = 0.12f))
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.core_missing_title),
                        fontWeight = FontWeight.Bold,
                        color = AmirRed
                    )
                    Text(text = stringResource(R.string.core_missing_body))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            TrafficStat(stringResource(R.string.download), formatBps(traffic.downBps))
            TrafficStat(stringResource(R.string.upload), formatBps(traffic.upBps))
            TrafficStat(stringResource(R.string.duration), formatDuration(traffic.connectedSeconds))
            TrafficStat(
                stringResource(R.string.data_used),
                formatBytes(traffic.uploadBytes + traffic.downloadBytes)
            )
        }

        Spacer(Modifier.height(16.dp))
        Text(text = stringResource(R.string.speed), fontWeight = FontWeight.Bold)
        SpeedChart(samples = traffic.downSamples, modifier = Modifier.fillMaxWidth().height(90.dp))
    }
}

@Composable
private fun TrafficStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        Text(text = value, fontWeight = FontWeight.Bold)
    }
}

/** Simple line chart of the last 60 per-second download samples. */
@Composable
private fun SpeedChart(samples: List<Float>, modifier: Modifier = Modifier) {
    val lineColor = AmirTeal
    Canvas(modifier = modifier) {
        if (samples.size < 2) return@Canvas
        val max = (samples.maxOrNull() ?: 0f).coerceAtLeast(1f)
        val stepX = size.width / (samples.size - 1)
        val path = Path()
        samples.forEachIndexed { index, sample ->
            val x = index * stepX
            val y = size.height - (sample / max) * size.height
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 3f, cap = StrokeCap.Round)
        )
        // Baseline.
        drawLine(
            color = Color.Gray.copy(alpha = 0.4f),
            start = Offset(0f, size.height - 1f),
            end = Offset(size.width, size.height - 1f),
            strokeWidth = 1f
        )
    }
}
