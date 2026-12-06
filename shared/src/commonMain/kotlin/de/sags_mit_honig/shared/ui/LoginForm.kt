package de.sags_mit_honig.shared.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.net.SmhApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardCapitalization
import de.sags_mit_honig.app.utils.AutoLogin
import de.sags_mit_honig.app.utils.LoginResult
import de.sags_mit_honig.app.utils.UserRole
import de.sags_mit_honig.app.utils.UserRoleLoader
import de.sags_mit_honig.shared.auth.Credentials
import de.sags_mit_honig.shared.auth.DEVICE_TOKEN_PREFIX
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Login-Formular (iOS) im Aufbau von Androids LoginScreen: Überschrift,
// optional Schnell-Anmeldung (Face ID), E-Mail/Passwort, „Passwort vergessen?“,
// Anmelden und „Noch kein Konto?“. Android behält seinen LoginScreen mit
// Fingerabdruck und Mehrfach-Konten, nutzt aber denselben Passwort-Dialog.
// ---------------------------------------------------------------------------
@Composable
fun LoginForm(
    onLoggedIn: (UserRole, Credentials) -> Unit,
    modifier: Modifier = Modifier,
    prefillEmail: String = "",
    onRegisterRequested: (() -> Unit)? = null,
    quickLoginLabel: String? = null,
    onQuickLogin: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var email    by remember { mutableStateOf(prefillEmail) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var busy     by remember { mutableStateOf(false) }
    var error    by remember { mutableStateOf<String?>(null) }
    var showForgotDialog by remember { mutableStateOf(false) }

    if (showForgotDialog) {
        ForgotPasswordDialog(prefillEmail = email, onDismiss = { showForgotDialog = false })
    }

    fun submit() {
        if (busy || email.isBlank() || password.isBlank()) return
        busy  = true
        error = null
        scope.launch {
            val response = AutoLogin.loginDetailed(email.trim(), password)
            val result = response.result
            val role = if (result == LoginResult.SUCCESS) UserRoleLoader.getRole() else UserRole.GUEST
            busy = false
            error = when {
                result == LoginResult.SUCCESS && role != UserRole.GUEST -> null
                result == LoginResult.SUCCESS ->
                    "Angemeldet, aber die Kontodaten konnten nicht geladen werden. Bitte erneut versuchen."
                result == LoginResult.TWO_FACTOR_REQUIRED ->
                    "Für dieses Konto ist die Zwei-Faktor-Anmeldung aktiv. Das wird in der iOS-App noch nicht unterstützt."
                result == LoginResult.WRONG_CREDENTIALS && response.serverMessages.isNotEmpty() ->
                    response.serverMessages.joinToString("\n")
                result == LoginResult.WRONG_CREDENTIALS ->
                    "Anmeldung fehlgeschlagen. Bitte E-Mail und Passwort prüfen."
                else -> "Keine Verbindung zum Server. Bitte später erneut versuchen."
            }
            if (error == null) onLoggedIn(role, Credentials(email.trim(), password))
        }
    }

    Column(
        modifier            = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text  = "sags-mit-honig.de",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text  = "Dein Imker-Portal",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(40.dp))

        // Anmeldung mit Apple/Google: Konto ist danach fertig, auch ein neues
        SocialLoginKnoepfe(onAngemeldet = { e ->
            busy = true; error = null
            scope.launch {
                val role = UserRoleLoader.getRole()
                busy = false
                if (role == UserRole.GUEST) error = "Angemeldet, aber die Kontodaten konnten nicht geladen werden. Bitte erneut versuchen."
                else onLoggedIn(role, Credentials(e.email, DEVICE_TOKEN_PREFIX + e.geraeteToken))
            }
        })
        Spacer(Modifier.height(8.dp))

        // Schnell-Anmeldung mit gespeichertem Konto (Face ID / Touch ID)
        if (quickLoginLabel != null && onQuickLogin != null) {
            OutlinedButton(onClick = onQuickLogin, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
                Icon(Icons.Filled.Fingerprint, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(quickLoginLabel)
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))
        }

        OutlinedTextField(
            value           = email,
            onValueChange   = { email = it; error = null },
            label           = { Text("E-Mail") },
            singleLine      = true,
            keyboardOptions = KeyboardOptions(
                keyboardType       = KeyboardType.Email,
                imeAction          = ImeAction.Next,
                capitalization     = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
            ),
            modifier        = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value                = password,
            onValueChange        = { password = it; error = null },
            label                = { Text("Passwort") },
            singleLine           = true,
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions      = KeyboardOptions(
                keyboardType       = KeyboardType.Password,
                imeAction          = ImeAction.Done,
                capitalization     = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
            ),
            keyboardActions      = KeyboardActions(onDone = { submit() }),
            trailingIcon         = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null)
                }
            },
            modifier             = Modifier.fillMaxWidth(),
        )
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            TextButton(onClick = { showForgotDialog = true }) {
                Text("Passwort vergessen?", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick  = { submit() },
            enabled  = !busy && email.isNotBlank() && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
            else Text("Anmelden")
        }

        if (onRegisterRequested != null) {
            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))
            Text(
                text  = "Noch kein Konto?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onRegisterRequested, modifier = Modifier.fillMaxWidth()) {
                Text("Neues Konto erstellen")
            }
        }
    }
}

/** Gibt (true, null) bei Erfolg oder (false, Fehlermeldung) zurück. */
private suspend fun sendPasswordForgot(email: String): Pair<Boolean, String?> =
    try {
        val body = JSONObject().put("email", email).toString()
        val resp = SmhApi.postJson("https://www.sags-mit-honig.de/index.php/smh-app/passwordForgot", body, timeoutMs = 15_000)
        val json = JSONObject(resp.body)
        if (json.optBoolean("success", false)) Pair(true, null)
        else Pair(false, json.optString("error", "Unbekannter Fehler"))
    } catch (e: Exception) { Pair(false, "Verbindungsfehler: ${e.message}") }

/** „Passwort vergessen“: Link zum Zurücksetzen anfordern (Android und iOS). */
@Composable
fun ForgotPasswordDialog(prefillEmail: String, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var forgotEmail by remember { mutableStateOf(prefillEmail) }
    var isSending   by remember { mutableStateOf(false) }
    var sent        by remember { mutableStateOf(false) }
    var errorMsg    by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSending) onDismiss() },
        title = { Text("Passwort vergessen") },
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!sent) {
                    Text(
                        "Gib deine E-Mail-Adresse ein. Du erhältst einen Link zum Zurücksetzen deines Passworts.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value           = forgotEmail,
                        onValueChange   = { forgotEmail = it; errorMsg = null },
                        label           = { Text("E-Mail") },
                        singleLine      = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType       = KeyboardType.Email,
                            capitalization     = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                        ),
                        modifier        = Modifier.fillMaxWidth(),
                    )
                    errorMsg?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text(
                        "Eine E-Mail wurde an $forgotEmail gesendet. Bitte prüfe deinen Posteingang und folge den Anweisungen.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            if (!sent) {
                TextButton(
                    enabled = forgotEmail.isNotBlank() && !isSending,
                    onClick = {
                        scope.launch {
                            isSending = true
                            errorMsg  = null
                            val (ok, err) = sendPasswordForgot(forgotEmail.trim())
                            isSending = false
                            if (ok) sent = true else errorMsg = err ?: "Unbekannter Fehler"
                        }
                    },
                ) {
                    if (isSending) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("Zurücksetzen")
                }
            } else {
                TextButton(onClick = onDismiss) { Text("Schließen") }
            }
        },
        dismissButton = {
            if (!sent) TextButton(onClick = onDismiss, enabled = !isSending) { Text("Abbrechen") }
        },
    )
}
