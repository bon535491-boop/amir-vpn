package com.amir.vpn.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.amir.vpn.R
import com.amir.vpn.viewmodel.VpnViewModel

/** Settings tab: kill-switch, auto-connect, DNS choice, core status, about. */
@Composable
fun SettingsScreen(
    viewModel: VpnViewModel,
    modifier: Modifier = Modifier
) {
    val killSwitch by viewModel.killSwitch.collectAsState()
    val autoConnect by viewModel.autoConnect.collectAsState()
    val dnsChoice by viewModel.dnsChoice.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(16.dp))

        SettingRow(
            title = stringResource(R.string.kill_switch),
            description = stringResource(R.string.kill_switch_desc),
            checked = killSwitch,
            onCheckedChange = { viewModel.setKillSwitch(it) }
        )
        SettingRow(
            title = stringResource(R.string.auto_connect),
            description = stringResource(R.string.auto_connect_desc),
            checked = autoConnect,
            onCheckedChange = { viewModel.setAutoConnect(it) }
        )

        Spacer(Modifier.height(16.dp))
        Text(text = stringResource(R.string.dns_title), fontWeight = FontWeight.Bold)
        DnsOption(
            label = stringResource(R.string.dns_cloudflare),
            selected = dnsChoice == "cloudflare",
            onSelect = { viewModel.setDnsChoice("cloudflare") }
        )
        DnsOption(
            label = stringResource(R.string.dns_google),
            selected = dnsChoice == "google",
            onSelect = { viewModel.setDnsChoice("google") }
        )

        Spacer(Modifier.height(16.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = if (viewModel.coreAvailable) {
                        stringResource(R.string.core_ready, viewModel.coreName)
                    } else {
                        stringResource(R.string.core_missing_title)
                    },
                    fontWeight = FontWeight.Bold
                )
                if (!viewModel.coreAvailable) {
                    Text(text = stringResource(R.string.core_missing_body))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(text = stringResource(R.string.about_title), fontWeight = FontWeight.Bold)
        Text(
            text = stringResource(R.string.about_body),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun SettingRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontWeight = FontWeight.Medium)
            Text(
                text = description,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun DnsOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(text = label)
    }
}
