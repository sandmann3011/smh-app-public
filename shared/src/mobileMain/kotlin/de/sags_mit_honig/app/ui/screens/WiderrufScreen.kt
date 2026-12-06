package de.sags_mit_honig.app.ui.screens

import io.ktor.http.encodeURLParameter
import de.sags_mit_honig.shared.compat.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar

private val DE_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@Composable
fun WiderrufScreen(onBack: () -> Unit) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current

    var vorname       by remember { mutableStateOf("") }
    var nachname      by remember { mutableStateOf("") }
    var strasse       by remember { mutableStateOf("") }
    var hausnummer    by remember { mutableStateOf("") }
    var plz           by remember { mutableStateOf("") }
    var ort           by remember { mutableStateOf("") }
    var email         by remember { mutableStateOf("") }
    var bestelldatum  by remember { mutableStateOf("") }
    var erhaltsdatum  by remember { mutableStateOf("") }
    var bestellnummer by remember { mutableStateOf("") }
    var betrag        by remember { mutableStateOf("") }
    var ware          by remember { mutableStateOf("") }
    var bestaetigt    by remember { mutableStateOf(false) }
    var showErrors    by remember { mutableStateOf(false) }

    val heuteDatum = remember { LocalDate.now().format(DE_DATE) }

    fun isValid() =
        vorname.isNotBlank() && nachname.isNotBlank() &&
        strasse.isNotBlank() && hausnummer.isNotBlank() &&
        plz.isNotBlank() && ort.isNotBlank() &&
        email.isNotBlank() && bestelldatum.isNotBlank() &&
        betrag.isNotBlank() && bestaetigt

    fun submit() {
        if (!isValid()) { showErrors = true; return }

        val text = """
An:
sags mit honig – Alexander Seeger
von-Eisenberg-Straße 5, 89356 Haldenwang
E-Mail: info@sags-mit-honig.de

Hiermit widerrufe ich den von mir abgeschlossenen Vertrag über den Kauf der folgenden Waren:

Ware / Beschreibung: ${ware.ifBlank { "–" }}
Bestellnummer: ${bestellnummer.ifBlank { "–" }}
Betrag: $betrag €
Bestellt am: $bestelldatum
Erhalten am: ${erhaltsdatum.ifBlank { "–" }}

Name: $vorname $nachname
Adresse: $strasse $hausnummer, $plz $ort
E-Mail: $email

Datum des Widerrufs: $heuteDatum

(Widerruf gemäß §§ 355, 356 BGB)
        """.trimIndent()

        // E-Mail-Programm mit vorausgefülltem Widerruf öffnen
        val subject = "Online-Widerruf – Bestellung vom $bestelldatum"
        uriHandler.openUri(
            "mailto:info@sags-mit-honig.de?subject=${subject.encodeURLParameter()}&body=${text.encodeURLParameter()}"
        )
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Online-Widerruf",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ),
            ) {
                Text(
                    text = "Widerrufsformular gemäß §356 BGB\n\n" +
                           "Sie haben das Recht, binnen 14 Tagen ohne Angabe von Gründen " +
                           "diesen Vertrag zu widerrufen. Füllen Sie dieses Formular aus " +
                           "und senden Sie es ab.",
                    style    = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }

            // ── Persönliche Daten ──────────────────────────────────────────
            SectionHeader("Persönliche Daten")

            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value         = vorname,
                    onValueChange = { vorname = it },
                    label         = { Text("Vorname *") },
                    singleLine    = true,
                    isError       = showErrors && vorname.isBlank(),
                    modifier      = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value         = nachname,
                    onValueChange = { nachname = it },
                    label         = { Text("Nachname *") },
                    singleLine    = true,
                    isError       = showErrors && nachname.isBlank(),
                    modifier      = Modifier.weight(1f),
                )
            }

            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value         = strasse,
                    onValueChange = { strasse = it },
                    label         = { Text("Straße *") },
                    singleLine    = true,
                    isError       = showErrors && strasse.isBlank(),
                    modifier      = Modifier.weight(3f),
                )
                OutlinedTextField(
                    value         = hausnummer,
                    onValueChange = { hausnummer = it },
                    label         = { Text("Nr. *") },
                    singleLine    = true,
                    isError       = showErrors && hausnummer.isBlank(),
                    modifier      = Modifier.weight(1f),
                )
            }

            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value           = plz,
                    onValueChange   = { plz = it },
                    label           = { Text("PLZ *") },
                    singleLine      = true,
                    isError         = showErrors && plz.isBlank(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier        = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value         = ort,
                    onValueChange = { ort = it },
                    label         = { Text("Ort *") },
                    singleLine    = true,
                    isError       = showErrors && ort.isBlank(),
                    modifier      = Modifier.weight(3f),
                )
            }

            OutlinedTextField(
                value           = email,
                onValueChange   = { email = it },
                label           = { Text("E-Mail *") },
                singleLine      = true,
                isError         = showErrors && email.isBlank(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier        = Modifier.fillMaxWidth(),
            )

            // ── Bestelldetails ─────────────────────────────────────────────
            SectionHeader("Bestelldetails")

            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value           = bestelldatum,
                    onValueChange   = { bestelldatum = it },
                    label           = { Text("Bestelldatum *") },
                    placeholder     = { Text("TT.MM.JJJJ") },
                    singleLine      = true,
                    isError         = showErrors && bestelldatum.isBlank(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier        = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value           = erhaltsdatum,
                    onValueChange   = { erhaltsdatum = it },
                    label           = { Text("Erhalten am") },
                    placeholder     = { Text("TT.MM.JJJJ") },
                    singleLine      = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier        = Modifier.weight(1f),
                )
            }

            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value         = bestellnummer,
                    onValueChange = { bestellnummer = it },
                    label         = { Text("Bestellnummer") },
                    singleLine    = true,
                    modifier      = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value           = betrag,
                    onValueChange   = { betrag = it },
                    label           = { Text("Betrag in € *") },
                    singleLine      = true,
                    isError         = showErrors && betrag.isBlank(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier        = Modifier.weight(1f),
                )
            }

            OutlinedTextField(
                value         = ware,
                onValueChange = { ware = it },
                label         = { Text("Bezeichnung der Ware") },
                placeholder   = { Text("z.B. Blütenhonig 500g") },
                minLines      = 2,
                maxLines      = 4,
                modifier      = Modifier.fillMaxWidth(),
            )

            // ── Widerrufsdatum (automatisch heute) ────────────────────────
            SectionHeader("Widerrufsdatum")

            OutlinedTextField(
                value         = heuteDatum,
                onValueChange = {},
                label         = { Text("Datum des Widerrufs") },
                singleLine    = true,
                enabled       = false,
                modifier      = Modifier.fillMaxWidth(),
            )

            // ── Bestätigung ────────────────────────────────────────────────
            SectionHeader("Bestätigung")

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Checkbox(
                    checked         = bestaetigt,
                    onCheckedChange = { bestaetigt = it },
                    colors          = if (showErrors && !bestaetigt)
                        CheckboxDefaults.colors(uncheckedColor = MaterialTheme.colorScheme.error)
                    else CheckboxDefaults.colors(),
                )
                Text(
                    text     = "Hiermit erkläre ich/erklären wir (*), den Widerruf meines/unseres (*) " +
                               "Vertrags über den Kauf der oben genannten Waren.",
                    style    = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
            }

            if (showErrors && !isValid()) {
                Text(
                    text  = "Bitte alle Pflichtfelder (*) ausfüllen und die Erklärung bestätigen.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick  = { submit() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Widerruf jetzt absenden")
            }

            Text(
                text  = "(*) Nichtzutreffendes streichen",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text     = title,
        style    = MaterialTheme.typography.titleSmall,
        color    = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp),
    )
    HorizontalDivider()
}
