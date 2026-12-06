package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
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
import de.sags_mit_honig.shared.json.JSONObject
import de.sags_mit_honig.shared.net.SmhApi
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

// Anfrage „Mietbienen für Firmen“ als natives Formular. Der Server schickt die Anfrage an
// info@sags-mit-honig.de und eine Kopie an den Absender.

private const val MIETBIENEN_TEXT =
    "Ich habe Interesse an Mietbienen auf unserem Firmengelände. Bitte kontaktieren Sie mich für ein unverbindliches Angebot."

@Composable
fun MietbienenAnfrageScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val geoeffnet = remember { TimeSource.Monotonic.markNow() }
    var firma     by remember { mutableStateOf("") }
    var name      by remember { mutableStateOf("") }
    var email     by remember { mutableStateOf("") }
    var telefon   by remember { mutableStateOf("") }
    var standort  by remember { mutableStateOf("") }
    var nachricht by remember { mutableStateOf(MIETBIENEN_TEXT) }
    var datenschutz by remember { mutableStateOf(false) }
    var sendet    by remember { mutableStateOf(false) }
    var fehler    by remember { mutableStateOf<String?>(null) }
    var gesendetAn by remember { mutableStateOf<String?>(null) }

    // Angemeldet: Kontaktdaten aus dem Konto vorausfüllen
    LaunchedEffect(Unit) {
        try {
            val me = JSONObject(SmhApi.get("$BASE_URL/smh-app/user/me", timeoutMs = 8_000).body)
            if (me.isNull("error") || me.optString("error").isBlank()) {
                if (name.isBlank()) name = "${me.optString("firstname")} ${me.optString("lastname")}".trim()
                if (email.isBlank()) email = me.optString("email")
                if (telefon.isBlank()) telefon = me.optString("telefon")
                if (standort.isBlank()) standort = "${me.optString("zipcode")} ${me.optString("city")}".trim()
            }
        } catch (_: Exception) { }
    }

    Scaffold(topBar = { SmhTopBar(title = "Mietbienen – Anfrage", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        val an = gesendetAn
        if (an != null) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Vielen Dank für deine Anfrage!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("Wir melden uns in Kürze. Eine Kopie deiner Angaben haben wir an $an geschickt.",
                    style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Zurück") }
            }
            return@Scaffold
        }

        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Unverbindlich anfragen", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Wir melden uns mit einem Angebot. Felder mit * sind Pflicht.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            OutlinedTextField(firma, { firma = it }, label = { Text("Firma *") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(name, { name = it }, label = { Text("Ansprechpartner *") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(email, { email = it.trim() }, label = { Text("E-Mail *") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(telefon, { telefon = it }, label = { Text("Telefon") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(standort, { standort = it }, label = { Text("Standort der Bienen (PLZ und Ort) *") }, singleLine = true,
                supportingText = { Text("Wir bieten Mietbienen im Umkreis von 70 km um 89356 Haldenwang an.") },
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(nachricht, { nachricht = it }, label = { Text("Nachricht") }, minLines = 4,
                modifier = Modifier.fillMaxWidth())

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(datenschutz, { datenschutz = it })
                Text("Ich bin einverstanden, dass meine Angaben zur Bearbeitung der Anfrage gespeichert und verwendet werden. Mehr dazu in der Datenschutzerklärung.",
                    style = MaterialTheme.typography.bodySmall)
            }

            fehler?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            val vollstaendig = firma.isNotBlank() && name.isNotBlank() && email.isNotBlank() && standort.isNotBlank() && datenschutz
            Button(
                enabled = vollstaendig && !sendet,
                onClick = {
                    sendet = true; fehler = null
                    scope.launch {
                        val body = JSONObject()
                            .put("firma", firma).put("name", name).put("email", email).put("telefon", telefon)
                            .put("standort", standort).put("nachricht", nachricht).put("datenschutz", datenschutz)
                            .put("website", "").put("dauer", geoeffnet.elapsedNow().inWholeSeconds)
                        fehler = try {
                            val j = JSONObject(SmhApi.postJson("$BASE_URL/smh-app/mietbienen/anfrage", body.toString(), timeoutMs = 30_000).body)
                            if (j.optBoolean("success")) { gesendetAn = email; null }
                            else j.optString("error").ifBlank { "Die Anfrage konnte nicht gesendet werden." }
                        } catch (e: Exception) { "Keine Verbindung zum Server." }
                        sendet = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (sendet) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Anfrage senden")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
