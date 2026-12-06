package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.e2e.E2EKeys
import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.launch

private const val DEVICES_URL = "https://www.sags-mit-honig.de/index.php/smh-app/keys/devices"

private class ChatDevice(
    val deviceId: Int,
    val name: String?,
    val platform: String?,
    val registeredAt: String?,
    val lastSeen: String?,
    val active: Boolean,
    val isCurrent: Boolean,
) {
    /** Geräte von vor dem Mehrgeräte-Update haben weder Namen noch Plattform. */
    val displayName: String
        get() = name ?: if (platform == null) "Älteres Gerät (vor dem Update)" else "Gerät $deviceId"
}

private suspend fun loadDevices(): List<ChatDevice>? = try {
    val raw = SmhApi.getText(DEVICES_URL) ?: error("keine Antwort")
    val arr = JSONObject(raw).optJSONArray("devices")
    (0 until (arr?.length() ?: 0)).map { i ->
        val o = arr!!.getJSONObject(i)
        ChatDevice(
            deviceId     = o.optInt("deviceId"),
            name         = o.optString("name").ifBlank { null },
            platform     = o.optString("platform").ifBlank { null },
            registeredAt = o.optString("registeredAt").ifBlank { null },
            lastSeen     = o.optString("lastSeen").ifBlank { null },
            active       = o.optBoolean("active"),
            isCurrent    = o.optBoolean("isCurrent"),
        )
    }
} catch (_: Exception) { null }

private suspend fun removeDevice(deviceId: Int): Boolean = try {
    val resp = SmhApi.postJson("$DEVICES_URL/remove", JSONObject().put("deviceId", deviceId).toString())
    JSONObject(resp.body).optBoolean("success")
} catch (_: Exception) { false }

/**
 * „Meine Geräte“: Geräte, auf denen das Konto am verschlüsselten Chat teilnimmt.
 * Andere Geräte lassen sich abmelden (z. B. verlorenes Handy) – sie bekommen danach
 * keine verschlüsselten Nachrichten mehr.
 */
@Composable
fun MyDevicesScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var devices  by remember { mutableStateOf<List<ChatDevice>?>(null) }
    var loading  by remember { mutableStateOf(true) }
    var error    by remember { mutableStateOf<String?>(null) }
    var toRemove by remember { mutableStateOf<ChatDevice?>(null) }
    var removing by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            loading = true
            // Dieses Gerät anmelden bzw. seine Nummer kennen, damit „Dieses Gerät“ stimmt
            UserSessionState.chatUserId.takeIf { it > 0 }?.let { E2EKeys.ensureInitialized(it) }
            val result = loadDevices()
            devices = result
            error = if (result == null) "Geräte konnten nicht geladen werden." else null
            loading = false
        }
    }
    LaunchedEffect(Unit) { reload() }

    toRemove?.let { device ->
        AlertDialog(
            onDismissRequest = { if (!removing) toRemove = null },
            title = { Text("Gerät abmelden?") },
            text  = {
                Text("„${device.displayName}“ erhält danach keine verschlüsselten Chat-Nachrichten mehr. " +
                     "Wird die App auf dem Gerät wieder geöffnet, meldet es sich als neues Gerät an und sieht nur noch neue Nachrichten.")
            },
            confirmButton = {
                TextButton(enabled = !removing, onClick = {
                    scope.launch {
                        removing = true
                        val ok = removeDevice(device.deviceId)
                        removing = false
                        toRemove = null
                        if (ok) reload() else error = "Gerät konnte nicht abgemeldet werden."
                    }
                }) { Text("Abmelden", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(enabled = !removing, onClick = { toRemove = null }) { Text("Abbrechen") } },
        )
    }

    Scaffold(topBar = { SmhTopBar(title = "Meine Geräte", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                loading && devices == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text(
                            "Auf diesen Geräten nimmt dein Konto am verschlüsselten Chat teil. Jedes Gerät hat eigene Schlüssel. " +
                            "Geräte, die 90 Tage nicht aktiv waren, erhalten automatisch keine Nachrichten mehr.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
                    if (devices?.isEmpty() == true) {
                        item { Text("Noch keine Geräte registriert. Öffne einen Chat, um dieses Gerät anzumelden.") }
                    }
                    items(devices.orEmpty(), key = { it.deviceId }) { device ->
                        DeviceCard(device, onRemove = { toRemove = device })
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(device: ChatDevice, onRemove: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = when (device.platform) {
                    "ios"     -> Icons.Default.PhoneIphone
                    "android" -> Icons.Default.PhoneAndroid
                    else      -> Icons.Default.Smartphone
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(device.displayName, fontWeight = FontWeight.SemiBold)
                    if (device.isCurrent) {
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text("Dieses Gerät", style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                }
                device.lastSeen?.let {
                    Text("Zuletzt aktiv: ${deDate(it)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                device.registeredAt?.let {
                    Text("Angemeldet seit: ${deDate(it, withTime = false)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!device.active) {
                    Text("Inaktiv – erhält keine Nachrichten", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
            }
            if (!device.isCurrent) {
                TextButton(onClick = onRemove) { Text("Abmelden", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
