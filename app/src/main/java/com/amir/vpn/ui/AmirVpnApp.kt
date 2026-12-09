package com.amir.vpn.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.amir.vpn.R
import com.amir.vpn.model.Server
import com.amir.vpn.viewmodel.VpnViewModel

private enum class Tab { HOME, SERVERS, SETTINGS }

/** Root composable: bottom navigation over Home / Servers / Settings. */
@Composable
fun AmirVpnApp(
    viewModel: VpnViewModel,
    onConnectRequested: (Server) -> Unit
) {
    var tab by remember { mutableStateOf(Tab.HOME) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == Tab.HOME,
                    onClick = { tab = Tab.HOME },
                    icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_home)) }
                )
                NavigationBarItem(
                    selected = tab == Tab.SERVERS,
                    onClick = { tab = Tab.SERVERS },
                    icon = { Icon(Icons.Filled.Public, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_servers)) }
                )
                NavigationBarItem(
                    selected = tab == Tab.SETTINGS,
                    onClick = { tab = Tab.SETTINGS },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_settings)) }
                )
            }
        }
    ) { padding ->
        when (tab) {
            Tab.HOME -> HomeScreen(
                viewModel = viewModel,
                onConnectRequested = onConnectRequested,
                modifier = Modifier.padding(padding)
            )
            Tab.SERVERS -> ServersScreen(
                viewModel = viewModel,
                modifier = Modifier.padding(padding)
            )
            Tab.SETTINGS -> SettingsScreen(
                viewModel = viewModel,
                modifier = Modifier.padding(padding)
            )
        }
    }
}
