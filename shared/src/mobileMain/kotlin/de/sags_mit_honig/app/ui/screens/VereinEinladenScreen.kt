package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private suspend fun sendEinladung(email: String): Pair<Boolean, String?> =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val bodyBytes = """{"email":${JSONObject.quote(email)}}""".toByteArray()
            val conn = URL("$BASE_URL/smh-app/verein/einladen")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 15_000; readTimeout = 15_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Content-Length", bodyBytes.size.toString())
                setRequestProperty("Cookie", cookies)
            }
            conn.outputStream.use { it.write(bodyBytes) }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val j = JSONObject(raw)
            val ok  = j.optBoolean("success", false)
            val err = if (j.isNull("error")) null else j.optString("error").ifBlank { null }
            Pair(ok, err)
        } catch (e: Exception) {
            Pair(false, "Verbindungsfehler: ${e.message}")
        }
    }

@Composable
fun VereinEinladenScreen(onBack: () -> Unit) {
    val scope      = rememberCoroutineScope()
    val keyboard   = LocalSoftwareKeyboardController.current
    val vereinName = UserSessionState.vereinName

    var emailInput  by remember { mutableStateOf("") }
    var sending     by remember { mutableStateOf(false) }
    var successMsg  by remember { mutableStateOf<String?>(null) }
    var errorMsg    by remember { mutableStateOf<String?>(null) }
    var emailError  by remember { mutableStateOf(false) }

    fun doSend() {
        val email = emailInput.trim()
        if (!EMAIL_REGEX.matches(email)) {
            emailError = true; return
        }
        emailError = false
        keyboard?.hide()
        sending = true; successMsg = null; errorMsg = null
        scope.launch {
            val (ok, err) = sendEinladung(email)
            if (ok) {
                successMsg = "Einladung wurde erfolgreich an $email gesendet."
                emailInput = ""
            } else {
                errorMsg = err ?: "Die Einladung konnte nicht gesendet werden."
            }
            sending = false
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(title = "Mitglieder einladen", canNavigateBack = true, onNavigateBack = onBack)
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {

            // Intro-Karte
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text       = "Lade deine Mitglieder ein",
                        fontWeight = FontWeight.Bold,
                        fontSize   = 18.sp,
                        color      = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text  = buildString {
                            append("Vergrößere deine Ortsgruppe ")
                            if (vereinName.isNotBlank()) append("\"$vereinName\" ")
                            append("in der App – ganz einfach per E-Mail-Einladung.\n\n")
                            append("Die Eingeladenen erhalten eine attraktive Mail mit Schritt-für-Schritt-Anleitung, ")
                            append("QR-Code und direktem Link zum Google Play Store.\n\n")
                            append("Alle Vereinsfunktionen – Chat, Kalender, Dateiablage und Abstimmungen – ")
                            append("sind für Vereinsmitglieder dauerhaft und vollständig kostenlos.")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        lineHeight = 22.sp,
                    )
                }
            }

            // E-Mail-Eingabe
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text       = "E-Mail-Adresse des Einzuladenden",
                    fontWeight = FontWeight.SemiBold,
                    style      = MaterialTheme.typography.bodyMedium,
                    color      = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedTextField(
                    value         = emailInput,
                    onValueChange = { emailInput = it; emailError = false; successMsg = null; errorMsg = null },
                    placeholder   = { Text("name@beispiel.de") },
                    leadingIcon   = { Icon(Icons.Default.Email, contentDescription = null) },
                    isError       = emailError,
                    supportingText = if (emailError) ({
                        Text("Bitte gib eine gültige E-Mail-Adresse ein.")
                    }) else null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction    = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = { doSend() }),
                    singleLine      = true,
                    modifier        = Modifier.fillMaxWidth(),
                )
            }

            // Senden-Button
            Button(
                onClick  = { doSend() },
                enabled  = emailInput.isNotBlank() && !sending,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (sending) {
                    CircularProgressIndicator(
                        modifier   = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color      = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Wird gesendet…")
                } else {
                    Icon(Icons.Default.Send, contentDescription = null,
                        modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Einladung senden", fontWeight = FontWeight.SemiBold)
                }
            }

            // Erfolgs-/Fehlermeldung
            successMsg?.let { msg ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text     = "✓ $msg",
                        color    = MaterialTheme.colorScheme.onTertiaryContainer,
                        style    = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            errorMsg?.let { msg ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text     = msg,
                        color    = MaterialTheme.colorScheme.onErrorContainer,
                        style    = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            // Hinweis
            Text(
                text      = "Nach dem Beitritt muss der Antrag noch vom Vorstand genehmigt werden.",
                style     = MaterialTheme.typography.bodySmall,
                color     = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier  = Modifier.fillMaxWidth(),
            )
        }
    }
}

// Wie android.util.Patterns.EMAIL_ADDRESS (vereinfacht)
private val EMAIL_REGEX = Regex("[a-zA-Z0-9+._%\\-]{1,256}@[a-zA-Z0-9][a-zA-Z0-9\\-]{0,64}(\\.[a-zA-Z0-9][a-zA-Z0-9\\-]{0,25})+")
