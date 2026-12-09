package com.amir.vpn.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "amir_vpn_prefs")

/** Small user preferences, stored with DataStore (no secrets are kept here). */
class PreferencesStore(private val context: Context) {

    companion object {
        private val SELECTED_SERVER_ID = stringPreferencesKey("selected_server_id")
        private val KILL_SWITCH = booleanPreferencesKey("kill_switch")
        private val AUTO_CONNECT = booleanPreferencesKey("auto_connect")
        private val DNS_CHOICE = stringPreferencesKey("dns_choice") // "cloudflare" | "google"
    }

    val selectedServerId: Flow<String?> = context.dataStore.data.map { it[SELECTED_SERVER_ID] }
    val killSwitch: Flow<Boolean> = context.dataStore.data.map { it[KILL_SWITCH] ?: false }
    val autoConnect: Flow<Boolean> = context.dataStore.data.map { it[AUTO_CONNECT] ?: false }
    val dnsChoice: Flow<String> = context.dataStore.data.map { it[DNS_CHOICE] ?: "cloudflare" }

    suspend fun setSelectedServerId(id: String?) {
        context.dataStore.edit { prefs ->
            if (id == null) prefs.remove(SELECTED_SERVER_ID) else prefs[SELECTED_SERVER_ID] = id
        }
    }

    suspend fun setKillSwitch(enabled: Boolean) {
        context.dataStore.edit { it[KILL_SWITCH] = enabled }
    }

    suspend fun setAutoConnect(enabled: Boolean) {
        context.dataStore.edit { it[AUTO_CONNECT] = enabled }
    }

    suspend fun setDnsChoice(choice: String) {
        context.dataStore.edit { it[DNS_CHOICE] = choice }
    }
}
