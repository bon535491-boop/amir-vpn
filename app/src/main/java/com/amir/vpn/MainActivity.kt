package com.amir.vpn

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.amir.vpn.ui.AmirVpnApp
import com.amir.vpn.ui.theme.AmirVpnTheme
import com.amir.vpn.viewmodel.VpnViewModel

/**
 * Single activity. Owns the Android VPN-permission handshake: when the user
 * taps Connect and the system needs approval, [VpnService.prepare] returns an
 * intent — it is launched here, and on RESULT_OK the service is started.
 */
class MainActivity : ComponentActivity() {

    private val viewModel: VpnViewModel by viewModels()

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startServiceAfterPermission()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AmirVpnTheme {
                AmirVpnApp(
                    viewModel = viewModel,
                    onConnectRequested = { server ->
                        val permissionIntent = viewModel.prepareConnect(server)
                        if (permissionIntent != null) {
                            vpnPermissionLauncher.launch(permissionIntent)
                        } else {
                            viewModel.connectNow(server)
                        }
                    }
                )
            }
        }
    }

    @Deprecated("Used only for the VPN permission result path above.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
    }
}
