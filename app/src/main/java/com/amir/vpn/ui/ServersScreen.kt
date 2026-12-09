package com.amir.vpn.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.amir.vpn.R
import com.amir.vpn.model.Server
import com.amir.vpn.viewmodel.VpnViewModel

/** Servers tab: search, per-server ping test, favourites, subscription import. */
@Composable
fun ServersScreen(
    viewModel: VpnViewModel,
    modifier: Modifier = Modifier
) {
    val servers by viewModel.servers.collectAsState()
    val selectedId by viewModel.selectedServerId.collectAsState()
    val importMessage by viewModel.importMessage.collectAsState()
    var query by remember { mutableStateOf("") }
    var importText by remember { mutableStateOf("") }

    val visible = servers.filter {
        query.isBlank() ||
            it.name.contains(query, ignoreCase = true) ||
            it.country.contains(query, ignoreCase = true) ||
            it.protocol.name.contains(query, ignoreCase = true)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = stringResource(R.string.servers_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.servers_hint),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            modifier = Modifier.padding(vertical = 8.dp)
        )

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(stringResource(R.string.search_servers)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(visible, key = { it.id }) { server ->
                ServerRow(
                    server = server,
                    selected = server.id == selectedId,
                    onSelect = { viewModel.selectServer(server.id) },
                    onPing = { viewModel.testPing(server) },
                    onFavorite = { viewModel.toggleFavorite(server.id) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.import_title),
            fontWeight = FontWeight.Bold
        )
        OutlinedTextField(
            value = importText,
            onValueChange = { importText = it },
            label = { Text(stringResource(R.string.import_hint)) },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    viewModel.importSubscription(importText)
                    importText = ""
                },
                enabled = importText.isNotBlank()
            ) {
                Text(stringResource(R.string.import_button))
            }
            when {
                importMessage?.startsWith("imported:") == true -> {
                    val count = importMessage!!.substringAfter(":").toIntOrNull() ?: 0
                    Text(stringResource(R.string.imported_count, count))
                }
                importMessage == "import_failed" -> {
                    Text(
                        stringResource(R.string.import_failed),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun ServerRow(
    server: Server,
    selected: Boolean,
    onSelect: () -> Unit,
    onPing: () -> Unit,
    onFavorite: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() },
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = server.name, fontWeight = FontWeight.Bold)
                    if (server.requiresAccount) {
                        Text(
                            text = " · ${stringResource(R.string.free_badge)}",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    text = listOfNotNull(
                        server.country.takeIf { it.isNotBlank() },
                        server.protocol.name,
                        if (server.requiresAccount) stringResource(R.string.needs_account) else null,
                        server.note.takeIf { it.isNotBlank() }
                    ).joinToString(" — "),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                if (server.isConnectable) {
                    Text(
                        text = server.pingMs?.let { stringResource(R.string.ping_ms, it) }
                            ?: stringResource(R.string.ping_unavailable)
                    )
                }
            }
            if (server.isConnectable) {
                IconButton(onClick = onPing) {
                    Icon(Icons.Filled.Speed, contentDescription = stringResource(R.string.test_ping))
                }
            }
            IconButton(onClick = onFavorite) {
                Icon(
                    imageVector = if (server.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = stringResource(R.string.favorite)
                )
            }
        }
    }
}
