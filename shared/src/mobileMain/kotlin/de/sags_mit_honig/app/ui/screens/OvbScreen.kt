package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.media.rememberFileOpener
import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.navigation.MenuItem
import de.sags_mit_honig.app.navigation.NavTabs
import de.sags_mit_honig.app.ui.components.MenuList
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.app.utils.VereinInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private suspend fun setActiveVerein(antragId: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = JSONObject().apply { put("antragId", antragId) }.toString().toByteArray()
        val conn = URL("$BASE_URL/smh-app/verein/set-active").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        JSONObject(raw).optBoolean("success", false)
    } catch (_: Exception) { false }
}

private suspend fun sendKommunikationFreischalten(): Pair<Boolean, String?> =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
            val body = de.sags_mit_honig.shared.json.JSONObject().apply { put("kommunikation", true) }
                .toString().toByteArray()
            val conn = URL("$BASE_URL/smh-app/verein/kommunikation-freischalten")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 15_000; readTimeout = 15_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                if (cookies.isNotEmpty()) setRequestProperty("Cookie", cookies)
                outputStream.write(body)
            }
            val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val j = de.sags_mit_honig.shared.json.JSONObject(raw)
            if (j.optBoolean("success", false)) Pair(true, null)
            else Pair(false, j.optString("error", "Unbekannter Fehler"))
        } catch (e: Exception) { Pair(false, "Verbindungsfehler: ${e.message}") }
    }

private suspend fun loadKuendigungsStatus(): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("$BASE_URL/smh-app/verein/kuendigung").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 10_000; readTimeout = 10_000; setRequestProperty("Cookie", cookies) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val j = JSONObject(raw)
        if (!j.optBoolean("success", false)) return@withContext Pair(false, null)
        val isGekuendigt = j.optString("status") == "kuendigung" || !j.isNull("gekuendigtAm")
        val vertragsende = j.optString("vertragsende").takeIf { it.isNotBlank() && it != "null" }
        Pair(isGekuendigt, vertragsende)
    } catch (_: Exception) { Pair(false, null) }
}

private suspend fun sendKuendigungRueckgaengig(): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("$BASE_URL/smh-app/verein/kuendigung-rueckgaengig").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Cookie", cookies)
            outputStream.write("{}".toByteArray())
        }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val j = JSONObject(raw)
        if (j.optBoolean("success", false)) Pair(true, null)
        else Pair(false, j.optString("error", "Unbekannter Fehler"))
    } catch (e: Exception) { Pair(false, "Verbindungsfehler: ${e.message}") }
}

private suspend fun sendKuendigung(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("$BASE_URL/smh-app/verein/kuendigung")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 15_000; readTimeout = 15_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (cookies.isNotEmpty()) setRequestProperty("Cookie", cookies)
            outputStream.write("{}".toByteArray())
        }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val j = de.sags_mit_honig.shared.json.JSONObject(raw)
        if (j.optBoolean("success", false))
            Pair(true, j.optString("vertragsendeDE", ""))
        else
            Pair(false, j.optString("error", "Unbekannter Fehler"))
    } catch (e: Exception) { Pair(false, "Verbindungsfehler: ${e.message}") }
}

@Composable
fun OvbScreen(onLogout: () -> Unit) {
    val vereinName         = UserSessionState.vereinName
    val isMemberOnly       = UserSessionState.isVereinsMitglied && !UserSessionState.hasVereinsZugang
    val isVereinUser       = UserSessionState.hasVereinsZugang
    val hasKommunikation   = UserSessionState.vereinKommunikation
    val pending            = VereinAntraegeState.pendingCount
    val unreadChats        = VereinAntraegeState.unreadChatCount
    val scope              = rememberCoroutineScope()
    val alleVereine        = UserSessionState.alleVereine

    // Auswahlscreen wenn mehrere Ortsgruppen vorhanden – einmal pro Kompositionslebenszyklus,
    // aber erst wenn alleVereine geladen ist (async), nicht beim ersten Render mit leerer Liste.
    var showVereinPicker  by remember { mutableStateOf(false) }
    var pickerShownOnce   by remember { mutableStateOf(false) }
    LaunchedEffect(alleVereine) {
        if (alleVereine.size > 1 && !pickerShownOnce) {
            showVereinPicker = true
            pickerShownOnce  = true
        }
    }

    // Lizenz- und Kündigungsstatus
    var lizenzHinweis       by remember { mutableStateOf<String?>(null) }
    var isGekuendigt        by remember { mutableStateOf(false) }
    var vertragsende        by remember { mutableStateOf<String?>(null) }
    var rueckgaengigLoading by remember { mutableStateOf(false) }
    var rueckgaengigMsg     by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(isVereinUser, isMemberOnly) {
        if (isVereinUser) {
            val r = loadRechnungen()
            lizenzHinweis = vereinLizenzHinweis(r.testzeitraumBis, r.letzteRechnungBis)
            val (gek, ve) = loadKuendigungsStatus()
            isGekuendigt = gek
            vertragsende = ve
        } else if (isMemberOnly) {
            val (gek, ve) = loadKuendigungsStatus()
            isGekuendigt = gek
            vertragsende = ve
        }
    }

    val kommunikationItems = setOf(
        "native://ovb/kommunikation",
        "native://ovb/kalender",
        "native://ovb/geraete",
        "native://ovb/umfragen",
    )

    val isVorstand       = UserSessionState.isVorstand
    val vereinUnread     = SupportState.vereinUnreadCount
    val menuItems = remember(pending, unreadChats, hasKommunikation, isVereinUser, isVorstand, vereinUnread) {
        NavTabs.ovb
            .filter { item -> hasKommunikation || item.url !in kommunikationItems }
            // Vorstandsverwaltung: nur OVB sichtbar
            .filter { item -> item.url != "native://ovb/vorstandverwaltung" || isVereinUser }
            // Vorstandsdateien: OVB oder Vorstandsmitglied
            .filter { item -> item.url != "native://ovb/vorstanddateien" || isVereinUser || isVorstand }
            // Abrechnungen + Support: nur OVB sichtbar
            .filter { item -> item.url != "native://ovb/rechnungen" || isVereinUser }
            .filter { item -> item.url != "native://ovb/support"    || isVereinUser }
            // Mein Bezirk: nur der Vereinsuser (OVB), nicht für Mitglieder
            .filter { item -> item.url != "native://ovb/bezirk"     || isVereinUser }
            // Öffentliche Veranstaltungen erfassen: nur der Vereinsuser (OVB), nicht für Mitglieder
            .filter { item -> item.url != "native://ovb/veranstaltungen" || isVereinUser }
            // Digitale Beitrittsanträge: nur der Vereinsuser (OVB) entscheidet
            .filter { item -> item.url != "native://ovb/beitrittsantraege" || isVereinUser }
            .filter { item -> item.url != "native://ovb/push" || isVereinUser }
            // WebDAV-Zugangsdaten: nur das Vereinskonto
            .filter { item -> item.url != "native://ovb/webdav" || isVereinUser }
            .map { item ->
                when (item.url) {
                    "native://ovb/mitglieder"    -> item.copy(badge = pending)
                    "native://ovb/kommunikation" -> item.copy(badge = unreadChats)
                    "native://ovb/support"       -> item.copy(badge = vereinUnread)
                    else -> item
                }
            }
    }

    val pendingChatId          = UserSessionState.pendingChatId
    val pendingDateiId         = UserSessionState.pendingDateiId
    val pendingKalenderEventId = UserSessionState.pendingKalenderEventId
    val context                = LocalContext.current
    var activeItem by remember { mutableStateOf<MenuItem?>(null) }

    LaunchedEffect(pendingChatId) {
        if (pendingChatId != null) {
            activeItem = menuItems.find { it.url == "native://ovb/kommunikation" }
                ?: MenuItem(url = "native://ovb/kommunikation", label = "Nachrichten")
        }
    }

    LaunchedEffect(pendingKalenderEventId) {
        if (pendingKalenderEventId != null) {
            activeItem = menuItems.find { it.url == "native://ovb/kalender" }
                ?: MenuItem(url = "native://ovb/kalender", label = "Kalender")
        }
    }

    // Datei-Deeplink: sofort herunterladen und öffnen
    val openFileWith = rememberFileOpener()
    LaunchedEffect(pendingDateiId) {
        val id = pendingDateiId ?: return@LaunchedEffect
        UserSessionState.pendingDateiId = null
        scope.launch {
            val bytes = downloadDatei(id)
            if (bytes != null) openFileWith("datei_$id", "application/octet-stream", bytes)
        }
    }

    // Kommunikation-Freischaltung (nur für Verein-User ohne aktive Kommunikation)
    var showKommFreischaltDialog  by remember { mutableStateOf(false) }
    var kommFreischaltLoading     by remember { mutableStateOf(false) }
    var kommFreischaltMsg         by remember { mutableStateOf<String?>(null) }

    if (showKommFreischaltDialog) {
        AlertDialog(
            onDismissRequest = { if (!kommFreischaltLoading) showKommFreischaltDialog = false },
            title = { Text("Kommunikation freischalten") },
            text  = {
                Text(
                    "Möchtest du die Vereinskommunikation (Nachrichten, Kalender, Geräte, Umfragen) " +
                    "für deinen Verein freischalten? Mitglieder können danach über die App beitreten.",
                )
            },
            confirmButton = {
                Button(
                    enabled = !kommFreischaltLoading,
                    onClick = {
                        scope.launch {
                            kommFreischaltLoading = true
                            val (ok, err) = sendKommunikationFreischalten()
                            kommFreischaltLoading = false
                            showKommFreischaltDialog = false
                            if (ok) {
                                UserSessionState.vereinKommunikation = true
                                kommFreischaltMsg = null
                            } else {
                                kommFreischaltMsg = err
                            }
                        }
                    },
                ) {
                    if (kommFreischaltLoading)
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary)
                    else Text("Freischalten")
                }
            },
            dismissButton = {
                TextButton(onClick = { showKommFreischaltDialog = false }, enabled = !kommFreischaltLoading) {
                    Text("Abbrechen")
                }
            },
        )
    }

    // Kündigungsdialog-Zustände
    var showKuendigungDialog   by remember { mutableStateOf(false) }
    var kuendigungBestaetigung by remember { mutableStateOf("") }
    var kuendigungLoading      by remember { mutableStateOf(false) }
    var kuendigungErgebnis     by remember { mutableStateOf<String?>(null) } // null = kein Ergebnis-Dialog
    var kuendigungErfolgreich  by remember { mutableStateOf(false) }

    if (showKuendigungDialog) {
        AlertDialog(
            onDismissRequest = { if (!kuendigungLoading) showKuendigungDialog = false },
            title = { Text("Vereinszugang kündigen") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Die Kündigung beendet den Vereinszugang zum Vertragsende (Antragsdatum + 12 Monate). " +
                        "Bis dahin bleibt alles nutzbar.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Bitte tippe zur Bestätigung KÜNDIGEN ein:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value         = kuendigungBestaetigung,
                        onValueChange = { kuendigungBestaetigung = it },
                        singleLine    = true,
                        placeholder   = { Text("KÜNDIGEN") },
                        modifier      = Modifier.fillMaxWidth(),
                        enabled       = !kuendigungLoading,
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = kuendigungBestaetigung.trim() == "KÜNDIGEN" && !kuendigungLoading,
                    colors  = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        scope.launch {
                            kuendigungLoading = true
                            val (ok, msg) = sendKuendigung()
                            kuendigungLoading     = false
                            kuendigungErfolgreich = ok
                            kuendigungErgebnis    = if (ok)
                                "Kündigung eingereicht. Vertragsende: $msg\n\nEine Bestätigungsmail wurde an die Kontaktadresse gesendet."
                            else msg
                            if (ok) {
                                isGekuendigt = true
                                val (_, ve) = loadKuendigungsStatus()
                                vertragsende = ve
                            }
                            showKuendigungDialog   = false
                            kuendigungBestaetigung = ""
                        }
                    },
                ) {
                    if (kuendigungLoading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onError)
                    else Text("Jetzt kündigen")
                }
            },
            dismissButton = {
                TextButton(onClick = { showKuendigungDialog = false }, enabled = !kuendigungLoading) {
                    Text("Abbrechen")
                }
            },
        )
    }

    kuendigungErgebnis?.let { msg ->
        AlertDialog(
            onDismissRequest = { kuendigungErgebnis = null },
            title = { Text(if (kuendigungErfolgreich) "Kündigung bestätigt" else "Fehler") },
            text  = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { kuendigungErgebnis = null }) { Text("OK") }
            },
        )
    }

    // Ortsgruppen-Auswahl wenn mehrere vorhanden
    if (showVereinPicker) {
        VereinPickerScreen(
            vereine  = alleVereine,
            current  = UserSessionState.vereinAntragId,
            onSelect = { verein ->
                scope.launch {
                    val ok = setActiveVerein(verein.id)
                    if (ok) {
                        UserSessionState.vereinAntragId      = verein.id
                        UserSessionState.vereinName          = verein.name
                        UserSessionState.vereinKommunikation = verein.kommunikation
                    }
                    showVereinPicker = false
                }
            },
        )
        return
    }

    if (activeItem != null) {
        val isAdmin = !isMemberOnly
        when (activeItem!!.url) {
            "native://ovb/mitglieder"    ->
                VereinMitgliederScreen(
                    onBack         = { activeItem = null },
                    isAdminView    = isAdmin,
                    showBackButton = true,
                )
            "native://ovb/kommunikation" ->
                VereinNachrichtenScreen(
                    onBack        = { activeItem = null },
                    initialChatId = pendingChatId.also { UserSessionState.pendingChatId = null },
                )
            "native://ovb/einladen"  ->
                VereinEinladenScreen(onBack = { activeItem = null })
            "native://ovb/push" ->
                PushMitteilungScreen(onBack = { activeItem = null })
            "native://ovb/beitrittsantraege" ->
                OvbBeitrittsantraegeScreen(onBack = { activeItem = null })
            "native://ovb/umfragen" ->
                VereinUmfragenScreen(onBack = { activeItem = null })
            "native://ovb/kalender" ->
                VereinKalenderScreen(
                    onBack              = { activeItem = null },
                    initialEventId      = pendingKalenderEventId.also { UserSessionState.pendingKalenderEventId = null },
                )
            "native://ovb/geraete" ->
                VereinGeraeteScreen(onBack = { activeItem = null })
            "native://ovb/daten" ->
                VereinDateienScreen(type = "gemeinsam", onBack = { activeItem = null })
            "native://ovb/vorstanddateien" ->
                VereinDateienScreen(type = "vorstand", onBack = { activeItem = null })
            "native://ovb/webdav" ->
                VereinWebdavScreen(onBack = { activeItem = null })
            "native://ovb/vorstandverwaltung" ->
                VereinVorstandVerwaltungScreen(onBack = { activeItem = null })
            "native://ovb/rechnungen" ->
                VereinRechnungenScreen(onBack = { activeItem = null })
            "native://ovb/support" ->
                VereinSupportScreen(onBack = { activeItem = null; scope.launch { refreshVereinSupportUnread() } })
            "native://ovb/bezirk" ->
                BezirkNativeScreen(onBack = { activeItem = null })
            "native://ovb/veranstaltungen" ->
                OvbVeranstaltungenScreen(onBack = { activeItem = null })
            else ->
                OvbPlaceholderScreen(title = activeItem!!.label, onBack = { activeItem = null })
        }
        return
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title    = "Ortsgruppe",
                subtitle = vereinName.ifBlank { null },
                canNavigateBack = false,
                actions = {
                    if (alleVereine.size > 1) {
                        IconButton(onClick = { showVereinPicker = true }) {
                            Icon(Icons.Default.Groups, contentDescription = "Ortsgruppe wechseln")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            // Freischalt-Karte wenn Kommunikation noch nicht aktiv (nur für Vereins-User/OVB)
            if (!hasKommunikation && isVereinUser) {
                Card(
                    onClick  = { showKommFreischaltDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "App für Kommunikation freischalten",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Schalte Nachrichten, Kalender, Geräte und Umfragen für deinen Verein frei.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                }
                kommFreischaltMsg?.let { msg ->
                    Text(
                        msg,
                        color    = MaterialTheme.colorScheme.error,
                        style    = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            MenuList(
                items       = menuItems,
                onItemClick = { activeItem = it },
                modifier    = Modifier.weight(1f),
            )
            val showHinweisBereich = isVereinUser || (isMemberOnly && (lizenzHinweis != null || isGekuendigt))
            if (showHinweisBereich) {
                HorizontalDivider()
                // Lizenzhinweis für alle sichtbar
                lizenzHinweis?.let { hinweis ->
                    Text(
                        text     = if (isGekuendigt && vertragsende != null)
                                       "Vereinszugang endet am ${formatDateV(vertragsende!!)}"
                                   else hinweis,
                        style    = MaterialTheme.typography.bodySmall,
                        color    = if (isGekuendigt) MaterialTheme.colorScheme.error
                                   else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
                // Buttons nur für Vereinsuser (OVB)
                if (isVereinUser) {
                    if (isGekuendigt) {
                        if (lizenzHinweis == null && vertragsende != null) {
                            Text(
                                text     = "Vereinszugang endet am ${formatDateV(vertragsende!!)}",
                                style    = MaterialTheme.typography.bodySmall,
                                color    = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                            )
                        }
                        rueckgaengigMsg?.let { msg ->
                            Text(
                                text     = msg,
                                style    = MaterialTheme.typography.bodySmall,
                                color    = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                        TextButton(
                            onClick  = {
                                scope.launch {
                                    rueckgaengigLoading = true
                                    rueckgaengigMsg     = null
                                    val (ok, err) = sendKuendigungRueckgaengig()
                                    rueckgaengigLoading = false
                                    if (ok) { isGekuendigt = false; vertragsende = null }
                                    else rueckgaengigMsg = err
                                }
                            },
                            enabled  = !rueckgaengigLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                        ) {
                            if (rueckgaengigLoading)
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            else
                                Text("Kündigung rückgängig machen",
                                    style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        TextButton(
                            onClick  = { showKuendigungDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                        ) {
                            Text("Vereinszugang kündigen", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OvbPlaceholderScreen(title: String, onBack: () -> Unit) {
    Scaffold(
        topBar = { SmhTopBar(title = title, canNavigateBack = true, onNavigateBack = onBack) },
    ) { padding ->
        Column(
            modifier              = Modifier.fillMaxSize().padding(padding).padding(32.dp),
            horizontalAlignment   = Alignment.CenterHorizontally,
            verticalArrangement   = Arrangement.Center,
        ) {
            Icon(
                imageVector        = Icons.Filled.Construction,
                contentDescription = null,
                modifier           = Modifier.size(56.dp),
                tint               = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Text(title, fontSize = 18.sp, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            Text(
                "Dieser Bereich wird gerade aufgebaut.",
                fontSize  = 13.sp,
                textAlign = TextAlign.Center,
                color     = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun VereinPickerScreen(
    vereine: List<VereinInfo>,
    current: Int,
    onSelect: (VereinInfo) -> Unit,
) {
    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Ortsgruppe wählen",
                canNavigateBack = false,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier        = Modifier.fillMaxSize().padding(padding),
            contentPadding  = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "Du bist Mitglied in mehreren Ortsgruppen. Bitte wähle, für welche du die App nutzen möchtest.",
                    style  = MaterialTheme.typography.bodyMedium,
                    color  = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            items(vereine) { verein ->
                val isSelected = verein.id == current
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(verein) },
                    colors = if (isSelected)
                        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    else
                        CardDefaults.cardColors(),
                ) {
                    Row(
                        modifier          = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Default.Groups,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                   else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text       = verein.name,
                                style      = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color      = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                             else MaterialTheme.colorScheme.onSurface,
                            )
                            if (verein.kommunikation) {
                                Text(
                                    "Kommunikation aktiv",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (isSelected) {
                            Text(
                                "Aktiv",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}
