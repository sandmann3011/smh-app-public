package de.sags_mit_honig.web

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.utils.UserSessionState
import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.net.SmhHttp
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import de.sags_mit_honig.shared.verein.*
import kotlinx.coroutines.launch
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

// ---------------------------------------------------------------------------
// Vereins-Dashboard (Web): großer Bereich Chat + Dateien, kleiner Bereich
// Kalender (Termine + Gerätereservierungen), Umfragen und Mitglieder.
// Aufbau nach dem Layoutmuster „SMH Web-Dashboard Verein“.
// ---------------------------------------------------------------------------

private val BookingBlue = Color(0xFF2F5D8A)

@Composable
fun VereinDashboard() {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 1000.dp
        val pageScroll = rememberScrollState()
        Column(
            Modifier.fillMaxSize().verticalScroll(pageScroll).padding(if (wide) 24.dp else 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.widthIn(max = 1400.dp).fillMaxWidth()) {
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Column(Modifier.weight(2f), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                            ChatPanel(); DateienPanel()
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                            KalenderPanel(); UmfragenPanel(); MitgliederPanel()
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        ChatPanel(); KalenderPanel(); DateienPanel(); UmfragenPanel(); MitgliederPanel()
                    }
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(pageScroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

// ── Bausteine ────────────────────────────────────────────────────────────────

@Composable
internal fun Panel(title: String, action: (@Composable RowScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(20.dp)) {
            // Kopf: Titel links, Zusatz rechts – bei wenig Platz rutscht der Zusatz in die nächste Zeile
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(end = 12.dp))
                if (action != null) Row(verticalAlignment = Alignment.CenterVertically) { action() }
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

/** Liste mit Höchsthöhe: scrollt darin selbst und zeigt dann eine eigene Scrollleiste. */
@Composable
private fun ScrollList(maxHeight: androidx.compose.ui.unit.Dp, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberScrollState()
    Box(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
        // Inneres Scrollen nur bei Überlauf – sonst fängt die Liste das Mausrad ab und die Seite scrollt nicht
        Column(Modifier.fillMaxWidth().verticalScroll(state, enabled = state.maxValue > 0).padding(end = 10.dp), content = content)
        // Nur bei Überlauf: die Scrollleiste würde den Block sonst auf die Höchsthöhe aufziehen
        if (state.maxValue > 0) {
            VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).matchParentSize().wrapContentWidth(Alignment.End))
        }
    }
}

@Composable
internal fun Loading() = Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
}

@Composable
internal fun Empty(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))

@Composable
private fun Initials(name: String, size: Int = 40) {
    val initials = name.split(' ', '.', '@').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) { Text(initials, fontWeight = FontWeight.Bold, fontSize = (size / 3).sp) }
}

private fun shortTime(ts: String): String {
    // „JJJJ-MM-TT HH:MM:SS“ → heute „HH:MM“, sonst „TT.MM.“
    val day = ts.take(10)
    return if (day == todayIso()) ts.drop(11).take(5) else deDate(day).take(6)
}

// ── Chat ─────────────────────────────────────────────────────────────────────

// Avatare je Adresse; null = kein Bild vorhanden (404) – wird nur für diese Sitzung gemerkt
private val avatarCache = mutableMapOf<String, ImageBitmap?>()

@Composable
private fun ChatAvatar(chat: PortalChat) {
    val url = chat.pictureUrl
    val bitmap by produceState(initialValue = url?.let { avatarCache[it] }, url) {
        if (url != null && !avatarCache.containsKey(url)) {
            value = try {
                SmhHttp.detached {
                    // Ohne Weiterleitung: eine Umleitung auf die absolute Server-Adresse wäre im Browser ein fremder Ursprung
                    val r = SmhHttp.client.get(url)
                    if (r.status.value == 200) r.readRawBytes() else null
                }?.decodeImageBitmap()
            } catch (_: Exception) { null }
            avatarCache[url] = value
        }
    }
    val bmp = bitmap
    when {
        bmp != null -> Image(bmp, null, Modifier.size(40.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        chat.type == "direct" -> Initials(chat.title)
        else -> Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center) { Icon(Icons.Default.Groups, null, Modifier.size(22.dp)) }
    }
}

@Composable
private fun ChatPanel() {
    var chats by remember { mutableStateOf<List<PortalChat>?>(null) }
    var selected by remember { mutableStateOf<PortalChat?>(null) }
    var menu by remember { mutableStateOf(false) }
    var neuDirekt by remember { mutableStateOf(false) }
    var neueGruppe by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { chats = VereinPortalRepository.loadChats().also { selected = it.firstOrNull() } }

    /** Nach dem Anlegen: Liste neu laden und den neuen Chat öffnen. */
    fun oeffne(chatId: Int) {
        neuDirekt = false; neueGruppe = false
        scope.launch {
            val neu = VereinPortalRepository.loadChats()
            chats = neu
            selected = neu.find { it.id == chatId } ?: selected
        }
    }

    de.sags_mit_honig.shared.ui.SicherungsKennwortAbfrage(UserSessionState.chatUserId)

    Panel("Vereinschat", action = {
        Icon(Icons.Default.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        Text("Ende-zu-Ende verschlüsselt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Box {
            Button(onClick = { menu = true }) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Neu")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Direktnachricht") }, leadingIcon = { Icon(Icons.Default.Person, null) },
                    onClick = { menu = false; neuDirekt = true })
                DropdownMenuItem(text = { Text("Gruppe erstellen") }, leadingIcon = { Icon(Icons.Default.Groups, null) },
                    onClick = { menu = false; neueGruppe = true })
            }
        }
    }) {
        if (neuDirekt) NeuerDirektchatDialog(onStarted = ::oeffne, onDismiss = { neuDirekt = false })
        if (neueGruppe) NeueGruppeDialog(onCreated = ::oeffne, onDismiss = { neueGruppe = false })
        val list = chats
        when {
            list == null -> Loading()
            list.isEmpty() -> Empty("Noch keine Chats.")
            else -> BoxWithConstraints {
                val side = maxWidth >= 640.dp
                val listPart = @Composable {
                    ScrollList(420.dp) {
                        list.forEach { chat -> ChatRow(chat, chat.id == selected?.id) { selected = chat } }
                    }
                }
                if (side) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 360.dp)) {
                        Box(Modifier.weight(1f)) { listPart() }
                        VerticalDivider()
                        Box(Modifier.weight(1.6f).padding(start = 16.dp)) { selected?.let { WebChatPane(it) } }
                    }
                } else {
                    // Schmal: Liste, darunter der gewählte Chat
                    Column {
                        listPart()
                        selected?.let { HorizontalDivider(Modifier.padding(vertical = 12.dp)); WebChatPane(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatRow(chat: PortalChat, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ChatAvatar(chat)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(shortTime(chat.lastMessageAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val preview = if (chat.lastMessage == "[Verschlüsselt]") "verschlüsselte Nachricht" else chat.lastMessage
                Text(
                    listOf(chat.lastSenderName, preview).filter { it.isNotBlank() }.joinToString(": "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                if (chat.unreadCount > 0) {
                    Badge(containerColor = MaterialTheme.colorScheme.error) { Text("${chat.unreadCount}") }
                }
            }
        }
    }
}

// ── Dateien ──────────────────────────────────────────────────────────────────

@Composable
private fun DateienPanel() {
    val vorstand = UserSessionState.isVorstand
    var tab by remember { mutableStateOf("gemeinsam") }
    var ordner by remember(tab) { mutableStateOf<PortalOrdner?>(null) }   // null = oberste Ebene
    var data by remember(tab, ordner) { mutableStateOf<PortalDateien?>(null) }
    var reload by remember { mutableStateOf(0) }
    var uploading by remember { mutableStateOf(false) }
    var neuerOrdner by remember { mutableStateOf(false) }
    var loeschen by remember { mutableStateOf<PortalDatei?>(null) }
    var meldung by remember { mutableStateOf<String?>(null) }
    // Rechte stehen nur in der Antwort der obersten Ebene zuverlässig drin
    var canCreateFolder by remember(tab) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(tab, ordner, reload) {
        val d = VereinPortalRepository.loadDateien(tab, ordner?.id)
        if (ordner == null) canCreateFolder = d.canCreateFolder
        data = d
    }

    fun hochladen() {
        val ziel = ordner
        pickBinaryFile { name, base64 ->
            uploading = true; meldung = null
            scope.launch {
                @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
                val bytes = kotlin.io.encoding.Base64.decode(base64)
                val ok = if (bytes.size > 20 * 1024 * 1024) false else VereinPortalRepository.uploadDatei(tab, name, bytes, ziel?.id)
                meldung = when {
                    bytes.size > 20 * 1024 * 1024 -> "„$name“ ist zu groß (höchstens 20 MB)."
                    ok -> "„$name“ hochgeladen" + (ziel?.let { " in „${it.name}“." } ?: ".")
                    else -> "„$name“ konnte nicht hochgeladen werden."
                }
                uploading = false
                if (ok) reload++
            }
        }
    }

    Panel("Dateien", action = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (ordner == null && canCreateFolder) IconButton(onClick = { neuerOrdner = true }) {
                Icon(Icons.Default.CreateNewFolder, "Neuer Ordner")
            }
            if (data?.canUpload == true || ordner != null) {
                if (uploading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Button(onClick = ::hochladen) {
                    Icon(Icons.Default.Upload, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Hochladen")
                }
            }
        }
    }) {
        if (vorstand) {
            TabRow(selectedTabIndex = if (tab == "gemeinsam") 0 else 1, containerColor = Color.Transparent) {
                Tab(selected = tab == "gemeinsam", onClick = { tab = "gemeinsam"; meldung = null }, text = { Text("Verein") })
                Tab(selected = tab == "vorstand", onClick = { tab = "vorstand"; meldung = null }, text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, null, Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)); Text("Vorstand")
                    }
                })
            }
            Spacer(Modifier.height(8.dp))
        }
        // Pfadleiste im Ordner: zurück zur obersten Ebene
        ordner?.let { o ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
                IconButton(onClick = { ordner = null; meldung = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                Text(if (tab == "vorstand") "Vorstand" else "Verein", color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { ordner = null; meldung = null }.padding(4.dp))
                Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(o.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val d = data
        when {
            d == null -> Loading()
            d.dateien.isEmpty() && d.ordner.isEmpty() -> Empty(if (ordner != null) "Dieser Ordner ist leer." else "Noch keine Dateien.")
            else -> ScrollList(360.dp) {
                d.ordner.forEach { o -> OrdnerRow(o) { ordner = o; meldung = null } }
                // Löschen bietet das Web nur dem Vorstand an
                d.dateien.forEach { datei -> DateiRow(datei, onDelete = if (vorstand && datei.canDelete) ({ loeschen = datei }) else null) }
            }
        }
        meldung?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp)) }
    }

    loeschen?.let { datei ->
        DateiLoeschenDialog(datei,
            onDelete = { VereinPortalRepository.deleteDatei(datei.id).also { if (it == null) { reload++; meldung = "„${datei.name}“ gelöscht." } } },
            onDismiss = { loeschen = null })
    }
    if (neuerOrdner) NeuerOrdnerDialog(
        onCreate = { name -> VereinPortalRepository.createOrdner(tab, name).also { if (it == null) { reload++; meldung = "Ordner „$name“ angelegt." } } },
        onDismiss = { neuerOrdner = false },
    )
}

@Composable
private fun OrdnerRow(o: PortalOrdner, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpen).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(o.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (o.dateiCount == 1) "1 Datei" else "${o.dateiCount} Dateien",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** [onCreate] liefert null bei Erfolg, sonst den Fehlertext. */
@Composable
private fun NeuerOrdnerDialog(onCreate: suspend (String) -> String?, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Neuer Ordner") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Ordnername") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = name.isNotBlank() && !busy, onClick = {
                busy = true; fehler = null
                scope.launch {
                    fehler = onCreate(name.trim())
                    busy = false
                    if (fehler == null) onDismiss()
                }
            }) { Text("Anlegen") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Abbrechen") } },
    )
}

@Composable
private fun DateiRow(d: PortalDatei, onDelete: (() -> Unit)? = null) {
    val ext = d.name.substringAfterLast('.', "").uppercase().take(4)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .clickable { openServerUrl(VereinPortalRepository.dateiUrl(d.id)) }.padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center) { Text(ext.ifBlank { "?" }, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
        Column(Modifier.weight(1f)) {
            Text(d.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${d.uploadedBy} · ${deDate(d.createdAt)}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(formatSize(d.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onDelete != null) IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Delete, "Löschen", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
        }
    }
}

/** Rückfrage vor dem Löschen; [onDelete] liefert null bei Erfolg, sonst den Fehlertext. */
@Composable
private fun DateiLoeschenDialog(datei: PortalDatei, onDelete: suspend () -> String?, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Datei löschen?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("„${datei.name}“ wird endgültig gelöscht. Die Löschung wird protokolliert.")
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error), onClick = {
                busy = true; fehler = null
                scope.launch {
                    fehler = onDelete()
                    busy = false
                    if (fehler == null) onDismiss()
                }
            }) { Text("Löschen") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Abbrechen") } },
    )
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000 -> "${(bytes / 100_000) / 10.0} MB".replace('.', ',')
    bytes >= 1_000 -> "${bytes / 1_000} KB"
    else -> "$bytes B"
}

// ── Kalender ─────────────────────────────────────────────────────────────────

private val MONATE = listOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August",
    "September", "Oktober", "November", "Dezember")

@Composable
private fun KalenderPanel() {
    val today = remember { todayIso() }
    var year by remember { mutableStateOf(today.take(4).toInt()) }
    var month by remember { mutableStateOf(today.substring(5, 7).toInt()) }
    var kalender by remember(year, month) { mutableStateOf<PortalKalender?>(null) }
    var buchungen by remember { mutableStateOf<List<PortalReservierung>>(emptyList()) }
    var geraete by remember { mutableStateOf<List<PortalGeraet>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    var neuerTermin by remember { mutableStateOf(false) }
    var reservieren by remember { mutableStateOf(false) }
    LaunchedEffect(year, month, reload) { kalender = VereinPortalRepository.loadTermine(year, month) }
    LaunchedEffect(reload) { buchungen = VereinPortalRepository.loadReservierungen() }
    LaunchedEffect(Unit) { geraete = VereinPortalRepository.loadGeraete() }
    val termine = kalender?.termine

    fun shift(delta: Int) {
        val m = year * 12 + (month - 1) + delta
        year = m / 12; month = m % 12 + 1
    }

    Panel("Kalender", action = {
        IconButton(onClick = { shift(-1) }) { Icon(Icons.Default.ChevronLeft, "Vorheriger Monat") }
        Text("${MONATE[month - 1]} $year", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        IconButton(onClick = { shift(1) }) { Icon(Icons.Default.ChevronRight, "Nächster Monat") }
    }) {
        val first = LocalDate(year, month, 1)
        val offset = first.dayOfWeek.ordinal   // Montag = 0
        val days = when (month) { 2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
            4, 6, 9, 11 -> 30; else -> 31 }
        val prefix = "$year-${month.toString().padStart(2, '0')}-"
        // Mehrtägige Termine markieren alle ihre Tage
        fun hasEvent(day: String) = termine.orEmpty().any { day >= it.datum && day <= it.endDatum }
        fun booked(day: String) = buchungen.any { day >= it.von && day <= it.bis }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row { listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEach {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            } }
            (0 until (offset + days + 6) / 7).forEach { week ->
                Row {
                    (0 until 7).forEach { col ->
                        val day = week * 7 + col - offset + 1
                        val iso = prefix + day.toString().padStart(2, '0')
                        MitDetails(Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(8.dp)),
                            details = if (day in 1..days) tagesDetails(iso, termine.orEmpty(), buchungen, BookingBlue) else null) {
                            if (day in 1..days) {
                                val isToday = iso == today
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(26.dp).clip(CircleShape)
                                        .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent),
                                        contentAlignment = Alignment.Center) {
                                        Text("$day", style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        if (hasEvent(iso)) Box(Modifier.size(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                                        if (booked(iso)) Box(Modifier.size(5.dp).clip(RoundedCornerShape(1.dp)).background(BookingBlue))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 4.dp)) {
                Legend(MaterialTheme.colorScheme.primary, "Termin"); Legend(BookingBlue, "Gerätereservierung")
            }
        }

        Spacer(Modifier.height(12.dp))
        // Eintrag der Liste: Datum, Titel, Unterzeile und Inhalt der Detailkarte
        class Eintrag(val datum: String, val titel: String, val sub: String, val details: @Composable ColumnScope.() -> Unit)
        val upcoming = buildList {
            termine.orEmpty().filter { it.endDatum >= today }.forEach { t ->
                add(Eintrag(maxOf(t.datum, today), t.titel,
                    listOfNotNull(
                        if (t.endDatum != t.datum) "bis ${deDate(t.endDatum)}" else null,
                        t.vonUhrzeit?.let { u -> "$u Uhr" }, t.ort.ifBlank { null },
                    ).joinToString(" · ")) { TerminDetails(t) })
            }
            // Reservierungen, die diesen Monat berühren und noch nicht vorbei sind
            buchungen.filter { it.bis >= today && it.von <= prefix + "31" && it.bis >= prefix + "01" }
                .forEach { r -> add(Eintrag(maxOf(r.von, today), "${r.geraet} reserviert", "${r.userName} · ${deDate(r.von).take(6)}–${deDate(r.bis)}") {
                    ReservierungDetails(r, BookingBlue) }) }
        }.distinctBy { Triple(it.datum, it.titel, it.sub) }.sortedBy { it.datum }.take(4)
        when {
            termine == null -> Loading()
            upcoming.isEmpty() -> Empty("Keine anstehenden Termine in diesem Monat.")
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                upcoming.forEach { e ->
                    val datum = e.datum; val titel = e.titel; val sub = e.sub
                    MitDetails(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)), details = e.details) {
                    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(40.dp)) {
                            Text(weekdayShort(datum), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(datum.takeLast(2), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(titel, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    }
                }
            }
        }

        // Neuer Termin / Gerät reservieren
        if (kalender?.canCreate == true || geraete.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (kalender?.canCreate == true) OutlinedButton(onClick = { neuerTermin = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Event, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Termin anlegen")
                }
                if (geraete.isNotEmpty()) OutlinedButton(onClick = { reservieren = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.EventAvailable, null, Modifier.size(18.dp), tint = BookingBlue)
                    Spacer(Modifier.width(6.dp)); Text("Gerät reservieren", color = BookingBlue)
                }
            }
        }
    }
    if (neuerTermin) TerminDialog(onDone = { neuerTermin = false; reload++ }, onDismiss = { neuerTermin = false })
    if (reservieren) ReservierenDialog(geraete, onDone = { reservieren = false; reload++ }, onDismiss = { reservieren = false })
}

/** „TT.MM.JJJJ“ → „JJJJ-MM-TT“ oder null. */
internal fun parseDeDate(text: String): String? {
    val m = Regex("""^\s*(\d{1,2})\.(\d{1,2})\.(\d{4})\s*$""").find(text) ?: return null
    val (d, mo, y) = m.destructured
    return try { LocalDate(y.toInt(), mo.toInt(), d.toInt()).toString() } catch (_: Exception) { null }
}

/** „HH:MM“ (oder leer) → Uhrzeit bzw. null; ungültig → "" (Fehler). */
private fun parseTime(text: String): String? {
    if (text.isBlank()) return null
    val m = Regex("""^\s*(\d{1,2}):(\d{2})\s*$""").find(text) ?: return ""
    val (h, mi) = m.destructured
    return if (h.toInt() in 0..23 && mi.toInt() in 0..59) "${h.padStart(2, '0')}:$mi" else ""
}

/** Datumsfeld (TT.MM.JJJJ) mit Kalender-Auswahl; eintippen geht weiterhin. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, modifier = modifier,
        placeholder = { Text("TT.MM.JJJJ") },
        trailingIcon = { IconButton(onClick = { open = true }) { Icon(Icons.Default.CalendarMonth, "Datum wählen") } })
    if (open) {
        // DatePicker rechnet in UTC-Millisekunden (Tagesbeginn)
        val initial = parseDeDate(value)?.let { LocalDate.parse(it).toEpochDays() * 86_400_000L }
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(deDate(LocalDate.fromEpochDays((it / 86_400_000L).toInt()).toString())) }
                    open = false
                }) { Text("Übernehmen") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Abbrechen") } },
        ) { DatePicker(state, showModeToggle = false) }
    }
}

/** Uhrzeitfeld (HH:MM) mit Uhr-Auswahl; eintippen geht weiterhin. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, modifier = modifier,
        placeholder = { Text("HH:MM") },
        trailingIcon = { IconButton(onClick = { open = true }) { Icon(Icons.Default.Schedule, "Uhrzeit wählen") } })
    if (open) {
        val parts = parseTime(value)?.takeIf { it.isNotEmpty() }?.split(":")
        val state = rememberTimePickerState(
            initialHour = parts?.get(0)?.toInt() ?: 19, initialMinute = parts?.get(1)?.toInt() ?: 0, is24Hour = true)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Uhrzeit $label") },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    onChange("${state.hour.toString().padStart(2, '0')}:${state.minute.toString().padStart(2, '0')}")
                    open = false
                }) { Text("Übernehmen") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun TerminDialog(onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var titel by remember { mutableStateOf("") }
    var datum by remember { mutableStateOf(deDate(todayIso())) }
    var von by remember { mutableStateOf("") }
    var bis by remember { mutableStateOf("") }
    var ort by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Termin anlegen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = 520.dp)) {
                OutlinedTextField(titel, { titel = it }, label = { Text("Titel") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DateField("Datum", datum, { datum = it }, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeField("von", von, { von = it }, Modifier.weight(1f))
                    TimeField("bis", bis, { bis = it }, Modifier.weight(1f))
                }
                OutlinedTextField(ort, { ort = it }, label = { Text("Ort") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(text, { text = it }, label = { Text("Beschreibung") }, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
                Text("Alle Mitglieder werden über den neuen Termin benachrichtigt.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = titel.isNotBlank() && !busy, onClick = {
                val iso = parseDeDate(datum)
                val v = parseTime(von); val b = parseTime(bis)
                fehler = when {
                    iso == null -> "Bitte ein Datum wie 07.11.2026 eingeben."
                    v == "" || b == "" -> "Bitte Uhrzeiten wie 19:30 eingeben."
                    else -> null
                }
                if (fehler == null) {
                    busy = true
                    scope.launch {
                        fehler = VereinPortalRepository.createTermin(titel.trim(), text.trim(), iso!!, v, b, ort.trim())
                        busy = false
                        if (fehler == null) onDone()
                    }
                }
            }) { Text("Anlegen") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Abbrechen") } },
    )
}

@Composable
private fun ReservierenDialog(geraete: List<PortalGeraet>, onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var geraet by remember { mutableStateOf(geraete.first()) }
    var von by remember { mutableStateOf(deDate(todayIso())) }
    var bis by remember { mutableStateOf(deDate(todayIso())) }
    var notiz by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Gerät reservieren") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = 520.dp)) {
                Text("Gerät", style = MaterialTheme.typography.labelLarge)
                geraete.forEach { g ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { geraet = g },
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = g.id == geraet.id, onClick = { geraet = g })
                        Text(g.name)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateField("von", von, { von = it }, Modifier.weight(1f))
                    DateField("bis", bis, { bis = it }, Modifier.weight(1f))
                }
                OutlinedTextField(notiz, { notiz = it }, label = { Text("Notiz (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                val v = parseDeDate(von); val b = parseDeDate(bis)
                fehler = when {
                    v == null || b == null -> "Bitte Daten wie 07.11.2026 eingeben."
                    b < v -> "Das Ende liegt vor dem Beginn."
                    else -> null
                }
                if (fehler == null) {
                    busy = true
                    scope.launch {
                        fehler = VereinPortalRepository.reservieren(geraet.id, v!!, b!!, notiz.trim())
                        busy = false
                        if (fehler == null) onDone()
                    }
                }
            }) { Text("Reservieren") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Abbrechen") } },
    )
}

internal fun weekdayShort(iso: String): String = try {
    val d = LocalDate.parse(iso)
    listOf("MO", "DI", "MI", "DO", "FR", "SA", "SO")[d.dayOfWeek.ordinal]
} catch (_: Exception) { "" }

@Composable
private fun Legend(color: Color, label: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(6.dp))
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ── Umfragen ─────────────────────────────────────────────────────────────────

@Composable
private fun UmfragenPanel() {
    var umfragen by remember { mutableStateOf<List<PortalUmfrage>?>(null) }
    var reload by remember { mutableStateOf(0) }
    var offen by remember { mutableStateOf<PortalUmfrage?>(null) }
    var neu by remember { mutableStateOf(false) }
    LaunchedEffect(reload) { umfragen = VereinPortalRepository.loadUmfragen() }
    Panel("Umfragen & Abstimmungen", action = {
        Button(onClick = { neu = true }) {
            Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Neu")
        }
    }) {
        val list = umfragen
        when {
            list == null -> Loading()
            list.isEmpty() -> Empty("Keine Umfragen.")
            else -> ScrollList(360.dp) {
                list.forEach { u ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .clickable { offen = u }.padding(12.dp)) {
                        Text("Seit ${deDate(u.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(u.title, fontWeight = FontWeight.Bold)
                        if (u.question.isNotBlank()) Text(u.question, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${u.responseCount} ${if (u.responseCount == 1) "Antwort" else "Antworten"}", Modifier.weight(1f),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Text("Öffnen", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
    offen?.let { UmfrageDialog(it, onChanged = { reload++ }, onDismiss = { offen = null }) }
    if (neu) NeueUmfrageDialog(onDone = { neu = false; reload++ }, onDismiss = { neu = false })
}

// ── Mitglieder ───────────────────────────────────────────────────────────────

@Composable
private fun MitgliederPanel() {
    var data by remember { mutableStateOf<PortalMitglieder?>(null) }
    var inviting by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { data = VereinPortalRepository.loadMitglieder() }

    Panel("Mitglieder") {
        val d = data
        if (d == null) { Loading(); return@Panel }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Kennzahl(Modifier.weight(1f), "${d.members.count { it.status == "active" }}", "Mitglieder")
            Kennzahl(Modifier.weight(1f), "${d.pendingCount}", "Anträge offen")
        }
        Spacer(Modifier.height(8.dp))
        ScrollList(300.dp) { d.members.forEach { m ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Initials(m.name, 34)
                Column(Modifier.weight(1f)) {
                    Text(m.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Mitglied seit ${deDate(m.createdAt)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } }
        if (UserSessionState.isVorstand) {
            Spacer(Modifier.height(12.dp))
            Button(onClick = { inviting = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.PersonAdd, null); Spacer(Modifier.width(8.dp)); Text("Mitglieder einladen")
            }
        }
    }
    if (inviting) EinladenDialog(onDismiss = { inviting = false })
}

@Composable
private fun Kennzahl(modifier: Modifier, value: String, label: String) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(12.dp)) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val EMAIL_RE = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

/** Einzeln per E-Mail oder mehrere aus einer Adressliste (CSV/TXT) einladen. */
@Composable
private fun EinladenDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var liste by remember { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var ergebnis by remember { mutableStateOf<String?>(null) }

    fun senden(adressen: List<String>) {
        busy = true; ergebnis = null
        scope.launch {
            val fehler = mutableListOf<String>()
            adressen.forEach { a -> VereinPortalRepository.einladen(a)?.let { fehler += "$a: $it" } }
            val ok = adressen.size - fehler.size
            ergebnis = buildString {
                append(if (ok == 1) "1 Einladung verschickt." else "$ok Einladungen verschickt.")
                if (fehler.isNotEmpty()) append("\nNicht verschickt:\n" + fehler.joinToString("\n"))
            }
            busy = false; email = ""; liste = emptyList()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Mitglieder einladen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.widthIn(max = 520.dp)) {
                OutlinedTextField(value = email, onValueChange = { email = it.trim() }, singleLine = true,
                    label = { Text("E-Mail-Adresse") }, modifier = Modifier.fillMaxWidth(), enabled = !busy)
                OutlinedButton(onClick = {
                    pickTextFile(".csv,.txt,text/csv,text/plain") { text ->
                        liste = EMAIL_RE.findAll(text).map { it.value.lowercase() }.distinct().toList()
                    }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.UploadFile, null); Spacer(Modifier.width(8.dp)); Text("Adressliste hochladen (CSV)")
                }
                if (liste.isNotEmpty()) Text("${liste.size} E-Mail-Adressen erkannt: " + liste.take(3).joinToString(", ") +
                    if (liste.size > 3) " …" else "", style = MaterialTheme.typography.bodySmall)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                ergebnis?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            val adressen = if (liste.isNotEmpty()) liste else listOfNotNull(email.takeIf { EMAIL_RE.matches(it) })
            Button(onClick = { senden(adressen) }, enabled = !busy && adressen.isNotEmpty()) {
                Text(if (adressen.size > 1) "${adressen.size} Einladungen senden" else "Einladen")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Schließen") } },
    )
}
