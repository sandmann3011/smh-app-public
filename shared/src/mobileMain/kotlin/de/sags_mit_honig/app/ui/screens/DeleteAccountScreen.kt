package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DeleteAccountScreen(onBack: () -> Unit, onDeleted: () -> Unit) {
    val scope         = rememberCoroutineScope()
    var busy          by remember { mutableStateOf(false) }
    var showConfirm   by remember { mutableStateOf(false) }
    var errorMsg      by remember { mutableStateOf<String?>(null) }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { if (!busy) showConfirm = false },
            icon   = { Icon(Icons.Outlined.Warning, null, tint = MaterialTheme.colorScheme.error) },
            title  = { Text("Konto wirklich löschen?") },
            text   = {
                Text("Diese Aktion kann nicht rückgängig gemacht werden. Dein Konto wird dauerhaft gelöscht.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            errorMsg = null
                            val ok = deleteAccountRequest()
                            busy = false
                            if (ok) {
                                showConfirm = false
                                onDeleted()
                            } else {
                                showConfirm = false
                                errorMsg = "Konto konnte nicht gelöscht werden. Bitte versuche es erneut."
                            }
                        }
                    },
                    enabled = !busy,
                    colors  = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor   = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    if (busy) CircularProgressIndicator(
                        modifier    = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color       = MaterialTheme.colorScheme.onError,
                    )
                    else Text("Jetzt endgültig löschen")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }, enabled = !busy) {
                    Text("Abbrechen")
                }
            },
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Benutzerkonto löschen",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Surface(
                color  = MaterialTheme.colorScheme.errorContainer,
                shape  = MaterialTheme.shapes.medium,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment     = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Warning,
                        contentDescription = null,
                        tint     = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text       = "Achtung – diese Aktion ist unwiderruflich",
                            style      = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color      = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text  = "Wenn du dein Konto löschst, werden deine Zugangsdaten dauerhaft gelöscht und du kannst dich nicht mehr anmelden. Bestehende Bestellungen und Rechnungen bleiben aus gesetzlichen Gründen erhalten.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            Text(
                text  = "Was passiert bei der Kontolöschung:",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BulletItem("Deine E-Mail-Adresse und dein Passwort werden unwiderruflich gelöscht")
                BulletItem("Du wirst sofort abgemeldet und kannst dich nicht mehr einloggen")
                BulletItem("Deine Bestellungen und Rechnungen bleiben aus gesetzlichen Gründen erhalten")
            }

            Spacer(Modifier.weight(1f))

            if (errorMsg != null) {
                Text(
                    text  = errorMsg ?: "",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Button(
                onClick  = { showConfirm = true },
                modifier = Modifier.fillMaxWidth(),
                colors   = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor   = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text("Kontolöschung jetzt durchführen")
            }

            OutlinedButton(
                onClick  = onBack,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Abbrechen")
            }
        }
    }
}

@Composable
private fun BulletItem(text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment     = Alignment.Top,
    ) {
        Text("•", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private suspend fun deleteAccountRequest(): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de")
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/account/delete")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout    = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
            outputStream.write("{}".toByteArray())
        }
        val code = conn.responseCode
        val body = (if (code == 200) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        code == 200 && body.contains("\"success\":true")
    } catch (e: Exception) { false }
}
