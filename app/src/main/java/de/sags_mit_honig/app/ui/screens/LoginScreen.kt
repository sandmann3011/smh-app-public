package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import de.sags_mit_honig.app.utils.AutoLogin
import de.sags_mit_honig.app.utils.BiometricHelper
import de.sags_mit_honig.app.utils.SessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.ui.ForgotPasswordDialog

@Composable
fun LoginScreen(
    prefillEmail: String = "",
    onLoginSuccess: (email: String, password: String) -> Unit,
    onRegisterRequested: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val sessionManager = remember { SessionManager(context) }
    val biometricHelper = remember { BiometricHelper(context as FragmentActivity) }
    var savedAccounts by remember { mutableStateOf(sessionManager.getSavedAccounts()) }
    val multiAccount = savedAccounts.size > 1

    // Button zeigen sobald Credentials gespeichert + Hardware vorhanden (unabhängig von biometricEnabled)
    val showBiometricButton = remember {
        sessionManager.hasCredentials() && biometricHelper.isAvailable() && !multiAccount
    }
    // Auto-Auslösung nur wenn Nutzer Biometrie bereits explizit aktiviert hat
    // und KEIN Multi-Account-Picker nötig ist (Picker hat Vorrang)
    val canUseBiometric = remember {
        showBiometricButton && sessionManager.biometricEnabled && !multiAccount
    }

    var email by remember { mutableStateOf(prefillEmail) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var showForgotDialog by remember { mutableStateOf(false) }
    var showSaveBiometricDialog by remember { mutableStateOf(false) }
    var pendingEmail by remember { mutableStateOf("") }
    var pendingPassword by remember { mutableStateOf("") }

    var showAccountPicker by remember { mutableStateOf(multiAccount) }

    // Account-Picker: wenn mehrere Accounts bekannt
    if (showAccountPicker) {
        AlertDialog(
            onDismissRequest = { showAccountPicker = false },
            title = { Text("Account auswählen") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Mit welchem Account möchtest du dich anmelden?",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    savedAccounts.forEach { accountEmail ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    showAccountPicker = false
                                    email = accountEmail
                                    val pw = sessionManager.getAccountPassword(accountEmail)
                                    if (pw.isNotEmpty() && biometricHelper.isAvailable()) {
                                        biometricHelper.authenticate(
                                            onSuccess = {
                                                scope.launch {
                                                    isLoading = true
                                                    val ok = AutoLogin.login(accountEmail, pw)
                                                    isLoading = false
                                                    if (ok) {
                                                        sessionManager.biometricEnabled = true
                                                        onLoginSuccess(accountEmail, pw)
                                                    } else {
                                                        password = pw
                                                        errorMessage = "Automatischer Login fehlgeschlagen."
                                                    }
                                                }
                                            },
                                            onError = { password = pw },
                                        )
                                    } else {
                                        password = pw
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(accountEmail, maxLines = 1) }
                            IconButton(onClick = {
                                sessionManager.removeAccount(accountEmail)
                                savedAccounts = sessionManager.getSavedAccounts()
                                if (savedAccounts.isEmpty()) showAccountPicker = false
                            }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Account entfernen",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                    TextButton(
                        onClick = { showAccountPicker = false },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Anderen Account verwenden") }
                }
            },
            confirmButton = {},
            dismissButton = {},
        )
    }

    // Nach manuellem Login: Zugangsdaten biometrisch sichern?
    if (showSaveBiometricDialog) {
        AlertDialog(
            onDismissRequest = {
                showSaveBiometricDialog = false
                onLoginSuccess(pendingEmail, pendingPassword)
            },
            title = { Text("Biometrische Anmeldung") },
            text  = { Text("Möchtest du dich zukünftig per Fingerabdruck oder Gesichtserkennung anmelden, ohne jedes Mal dein Passwort eingeben zu müssen?") },
            confirmButton = {
                TextButton(onClick = {
                    sessionManager.biometricEnabled = true
                    showSaveBiometricDialog = false
                    onLoginSuccess(pendingEmail, pendingPassword)
                }) { Text("Aktivieren") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSaveBiometricDialog = false
                    onLoginSuccess(pendingEmail, pendingPassword)
                }) { Text("Nein danke") }
            },
        )
    }

    // Biometrie-Login automatisch auslösen wenn Zugangsdaten gespeichert sind
    if (canUseBiometric) {
        LaunchedEffect(Unit) {
            biometricHelper.authenticate(
                onSuccess = {
                    scope.launch {
                        isLoading = true
                        val ok = AutoLogin.login(sessionManager.savedEmail, sessionManager.savedPassword)
                        isLoading = false
                        if (ok) onLoginSuccess(sessionManager.savedEmail, sessionManager.savedPassword)
                        else errorMessage = "Automatischer Login fehlgeschlagen. Bitte manuell anmelden."
                    }
                },
                onError = { /* Nutzer hat abgebrochen → Formular bleibt sichtbar */ },
            )
        }
    }

    if (showForgotDialog) {
        ForgotPasswordDialog(
            prefillEmail = email,
            onDismiss    = { showForgotDialog = false },
        )
    }

    val passwordFocus = remember { FocusRequester() }

    // Hilfsfunktion: nach erfolgreichem manuellen Login Zugangsdaten sichern + Biometrie anbieten
    fun handleManualLoginSuccess(em: String, pw: String) {
        sessionManager.saveAccountCredentials(em, pw)
        if (biometricHelper.isAvailable() && !sessionManager.biometricEnabled) {
            pendingEmail = em
            pendingPassword = pw
            showSaveBiometricDialog = true
        } else {
            onLoginSuccess(em, pw)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "sags-mit-honig.de",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Dein Imker-Portal",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
            )
            Spacer(modifier = Modifier.height(40.dp))

            // Biometrie-Schaltfläche wenn Zugangsdaten gespeichert + Hardware vorhanden
            if (showBiometricButton) {
                OutlinedButton(
                    onClick = {
                        biometricHelper.authenticate(
                            onSuccess = {
                                scope.launch {
                                    isLoading = true
                                    val ok = AutoLogin.login(sessionManager.savedEmail, sessionManager.savedPassword)
                                    isLoading = false
                                    if (ok) {
                                        sessionManager.biometricEnabled = true
                                        sessionManager.saveAccountCredentials(sessionManager.savedEmail, sessionManager.savedPassword)
                                        onLoginSuccess(sessionManager.savedEmail, sessionManager.savedPassword)
                                    } else {
                                        errorMessage = "Automatischer Login fehlgeschlagen. Bitte manuell anmelden."
                                    }
                                }
                            },
                            onError = { errorMessage = it },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled  = !isLoading,
                ) {
                    Icon(Icons.Filled.Fingerprint, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Mit Fingerabdruck / Gesicht anmelden")
                }
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Anmeldung mit Apple/Google: Geräte-Token läuft wie ein gespeichertes Passwort weiter
            de.sags_mit_honig.shared.ui.SocialLoginKnoepfe(onAngemeldet = { e ->
                val gespeichert = de.sags_mit_honig.shared.auth.DEVICE_TOKEN_PREFIX + e.geraeteToken
                sessionManager.saveAccountCredentials(e.email, gespeichert)
                onLoginSuccess(e.email, gespeichert)
            })

            OutlinedTextField(
                value = email,
                onValueChange = { email = it; errorMessage = "" },
                label = { Text("E-Mail") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { passwordFocus.requestFocus() }
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { password = it; errorMessage = "" },
                label = { Text("Passwort") },
                singleLine = true,
                visualTransformation = if (passwordVisible)
                    VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (email.isNotEmpty() && password.isNotEmpty() && !isLoading) {
                            scope.launch {
                                isLoading = true
                                val ok = AutoLogin.login(email, password)
                                isLoading = false
                                if (ok) handleManualLoginSuccess(email, password)
                                else errorMessage = "Login fehlgeschlagen. Bitte prüfe deine Zugangsdaten."
                            }
                        }
                    }
                ),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible)
                                Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            contentDescription = null,
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(passwordFocus),
            )

            if (errorMessage.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                TextButton(onClick = { showForgotDialog = true }) {
                    Text(
                        "Passwort vergessen?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    scope.launch {
                        isLoading = true
                        errorMessage = ""
                        val ok = AutoLogin.login(email, password)
                        isLoading = false
                        if (ok) handleManualLoginSuccess(email, password)
                        else errorMessage = "Login fehlgeschlagen. Bitte prüfe deine Zugangsdaten."
                    }
                },
                enabled = email.isNotEmpty() && password.isNotEmpty() && !isLoading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text("Anmelden")
                }
            }

            if (onRegisterRequested != null) {
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text  = "Noch kein Konto?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick  = onRegisterRequested,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Neues Konto erstellen")
                }
            }
        }
    }
}
