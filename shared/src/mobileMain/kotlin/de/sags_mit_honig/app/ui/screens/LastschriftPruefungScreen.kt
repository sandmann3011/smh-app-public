package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.SepaValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.IO

// ── Daten laden / speichern ───────────────────────────────────────────────────

internal data class LastschriftStatus(
    val iban: String,
    val bic: String,
    val mandatErteilt: Boolean,
)

internal suspend fun loadLastschriftStatus(): LastschriftStatus = withContext(Dispatchers.IO) {
    try {
        val raw = SmhApi.get("$BASE_URL/smh-app/user/me").body
        val json = JSONObject(raw)
        LastschriftStatus(
            iban          = json.optString("IBAN", ""),
            bic           = json.optString("BIC", ""),
            mandatErteilt = json.optBoolean("mandatErteilt", false),
        )
    } catch (_: Exception) { LastschriftStatus("", "", false) }
}

private suspend fun saveBankdaten(iban: String, bic: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = JSONObject().apply { put("IBAN", iban); put("BIC", bic) }.toString()
        val raw = SmhApi.postJson("$BASE_URL/smh-app/kundendaten/update", body).body
        JSONObject(raw).optBoolean("success", false)
    } catch (_: Exception) { false }
}

private suspend fun grantMandat(screen: String = "Zur-Kasse-Prüfung"): Boolean = withContext(Dispatchers.IO) {
    try {
        val body = JSONObject().apply { put("mandatErteilt", true); put("screen", screen) }.toString()
        val raw = SmhApi.postJson("$BASE_URL/smh-app/user/mandat", body).body
        JSONObject(raw).optBoolean("success", false)
    } catch (_: Exception) { false }
}

// ── Screen ────────────────────────────────────────────────────────────────────

/**
 * Zwischenscreen vor dem Kassenschritt bei Lastschrift-Zahlung.
 * Wird nur angezeigt wenn IBAN/BIC fehlen oder kein Mandat erteilt.
 * Nach erfolgreichem Abschluss ruft [onComplete] auf – der Aufrufer
 * kann dann selectPaymentAndGetOverview fortsetzen.
 */
@Composable
fun LastschriftPruefungScreen(
    onBack: () -> Unit,
    onComplete: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    var ibanInput by remember { mutableStateOf("") }
    var bicInput  by remember { mutableStateOf("") }
    var mandatChecked by remember { mutableStateOf(false) }
    var loading   by remember { mutableStateOf(true) }
    var busy      by remember { mutableStateOf(false) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }

    // Bestehende Werte vorladen
    LaunchedEffect(Unit) {
        val status = loadLastschriftStatus()
        ibanInput     = status.iban
        bicInput      = status.bic
        mandatChecked = status.mandatErteilt
        loading       = false
    }

    // Live-Validierung
    val ibanNorm   = SepaValidator.normalizeIban(ibanInput)
    val ibanResult = if (ibanNorm.length >= 5) SepaValidator.validateIban(ibanNorm) else null
    val ibanError  = (ibanResult as? SepaValidator.IbanResult.Invalid)?.reason

    val bicNorm    = SepaValidator.normalizeBic(bicInput)
    val bicResult  = if (bicNorm.length >= 4) SepaValidator.validateBic(bicNorm) else null
    val bicError   = (bicResult as? SepaValidator.BicResult.Invalid)?.reason

    val ibanValid  = ibanResult is SepaValidator.IbanResult.Valid
    val bicValid   = bicResult  is SepaValidator.BicResult.Valid
    val canProceed = ibanValid && bicValid && mandatChecked && !busy

    Scaffold(
        topBar = {
            SmhTopBar(
                title = "Bankverbindung & Mandat",
                canNavigateBack = true,
                onNavigateBack = onBack,
            )
        },
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Erklärungstext
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
            ) {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.AccountBalance, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
                    Text(
                        "Für die Zahlung per Lastschrift benötigen wir Ihre Bankverbindung und Ihr SEPA-Lastschriftmandat.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            Text("Bankverbindung", style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary)

            // IBAN
            OutlinedTextField(
                value = ibanInput,
                onValueChange = { ibanInput = it.uppercase() },
                label = { Text("IBAN *") },
                placeholder = { Text("DE12 3456 7890 1234 5678 90") },
                singleLine = true,
                isError = ibanError != null,
                supportingText = {
                    when {
                        ibanError != null -> Text(ibanError, color = MaterialTheme.colorScheme.error)
                        ibanValid -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null,
                                modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Gültige SEPA-IBAN", color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        else -> {}
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    capitalization = KeyboardCapitalization.Characters,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            // BIC
            OutlinedTextField(
                value = bicInput,
                onValueChange = { bicInput = it.uppercase() },
                label = { Text("BIC *") },
                placeholder = { Text("SSKMDEMMXXX") },
                singleLine = true,
                isError = bicError != null,
                supportingText = {
                    when {
                        bicError != null -> Text(bicError, color = MaterialTheme.colorScheme.error)
                        bicValid -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null,
                                modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Gültige SEPA-BIC", color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        else -> {}
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    capitalization = KeyboardCapitalization.Characters,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(4.dp))
            HorizontalDivider()
            Spacer(Modifier.height(4.dp))

            // Mandatstext
            Text("SEPA-Lastschriftmandat", style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Ich ermächtige sags-mit-honig.de, Zahlungen von meinem Bankkonto mittels Lastschrift " +
                        "einzuziehen. Zugleich weise ich mein Kreditinstitut an, die von sags-mit-honig.de auf " +
                        "mein Konto gezogenen Lastschriften einzulösen.\n\n" +
                        "Hinweis: Ich kann innerhalb von acht Wochen, beginnend mit dem Belastungsdatum, die " +
                        "Erstattung des belasteten Betrages verlangen.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = mandatChecked,
                            enabled = ibanValid && bicValid,
                            onCheckedChange = { mandatChecked = it },
                        )
                        Text(
                            "Ich erteile das SEPA-Lastschriftmandat",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (!ibanValid || !bicValid) {
                        Text(
                            "Bitte zuerst gültige IBAN und BIC eintragen.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            errorMsg?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }

            Spacer(Modifier.height(8.dp))
            Button(
                enabled = canProceed,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    errorMsg = null
                    scope.launch {
                        busy = true
                        // 1. Bankdaten speichern
                        val saved = saveBankdaten(ibanNorm, bicNorm)
                        if (!saved) { errorMsg = "Bankdaten konnten nicht gespeichert werden."; busy = false; return@launch }
                        // 2. Mandat erteilen
                        val mandatOk = grantMandat()
                        if (!mandatOk) { errorMsg = "Mandat konnte nicht gespeichert werden."; busy = false; return@launch }
                        busy = false
                        onComplete()
                    }
                },
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary)
                else Text("Weiter zur Kasse")
            }
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Abbrechen")
            }
        }
    }
}
