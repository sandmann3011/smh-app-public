package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.format.deDate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.NetworkImage
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.IO
import de.sags_mit_honig.shared.logError
import de.sags_mit_honig.shared.net.SmhApi
import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONObject
import kotlin.math.abs

private const val TAG = "MyPatenschaftScreen"

private data class MeinePatenschaft(
    val id: Int,
    val title: String,
    val status: String,
    val startDatum: String,
    val endeDatum: String,
    val amount: Int,
    val patenvolk: Int?,
    val kontakte: List<PatenschaftBericht>,
)

data class PatenschaftBericht(
    val id: Int,
    val typ: String,
    val titel: String,
    val beschreibung: String,
    val dateipfad: String,
    val dateipfade: List<String> = emptyList(),
    val erstelltAm: String,
)

private fun formatCents(cents: Int): String {
    val euro = cents / 100
    val cent = abs(cents % 100)
    return "$euro,${cent.toString().padStart(2, '0')} €"
}

private fun formatDate(iso: String): String = deDate(iso, withTime = false)

@Composable
private fun statusColors(s: String): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val cs = MaterialTheme.colorScheme
    return when (s.lowercase()) {
        "aktiv"      -> cs.tertiaryContainer to cs.onTertiaryContainer
        "gekündigt"  -> cs.errorContainer to cs.onErrorContainer
        "canceled"   -> cs.errorContainer to cs.onErrorContainer
        "abgelaufen" -> cs.secondaryContainer to cs.onSecondaryContainer
        else         -> cs.secondaryContainer to cs.onSecondaryContainer
    }
}

private data class PatenschaftLoadResult(
    val data: List<MeinePatenschaft>? = null,
    val notLoggedIn: Boolean = false,
)

private suspend fun hidePatenschaft(patenschaftId: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val payload = JSONObject().put("patenschaftId", patenschaftId).toString()
        val body = SmhApi.postJson("https://www.sags-mit-honig.de/index.php/smh-app/patenschaft/hide", payload).body
        JSONObject(body).optBoolean("success", false)
    } catch (e: Exception) {
        logError(TAG, "hidePatenschaft failed", e)
        false
    }
}

private suspend fun loadMeinePatenschaften(): PatenschaftLoadResult = withContext(Dispatchers.IO) {
    try {
        val response = SmhApi.get("https://www.sags-mit-honig.de/index.php/smh-app/patenschaft/meine")
        val code = response.code
        val location = response.location ?: ""
        if (code != 200) {
            if (code in 300..399 || location.contains("login"))
                return@withContext PatenschaftLoadResult(notLoggedIn = true)
            return@withContext PatenschaftLoadResult()
        }
        val body = response.body

        val root = JSONObject(body)
        if (root.has("error")) return@withContext PatenschaftLoadResult()
        val arr = root.optJSONArray("patenschaften") ?: JSONArray()

        val result = mutableListOf<MeinePatenschaft>()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val kontakteArr = p.optJSONArray("kontakte") ?: JSONArray()
            val kontakte = mutableListOf<PatenschaftBericht>()
            for (j in 0 until kontakteArr.length()) {
                val k = kontakteArr.optJSONObject(j) ?: continue
                val dateipfadeArr = k.optJSONArray("dateipfade")
                val dateipfade = if (dateipfadeArr != null) {
                    (0 until dateipfadeArr.length()).mapNotNull { i ->
                        dateipfadeArr.optString(i).ifEmpty { null }
                    }
                } else {
                    val s = k.optString("dateipfad")
                    if (s.isNotEmpty()) listOf(s) else emptyList()
                }
                kontakte += PatenschaftBericht(
                    id           = k.optInt("id"),
                    typ          = k.optString("typ"),
                    titel        = k.optString("titel"),
                    beschreibung = k.optString("beschreibung"),
                    dateipfad    = k.optString("dateipfad"),
                    dateipfade   = dateipfade,
                    erstelltAm   = k.optString("erstelltAm"),
                )
            }
            result += MeinePatenschaft(
                id          = p.optInt("id"),
                title       = p.optString("title"),
                status      = p.optString("status"),
                startDatum  = p.optString("startDatum"),
                endeDatum   = p.optString("endeDatum"),
                amount      = p.optInt("amount"),
                patenvolk   = if (p.isNull("patenvolk")) null else p.optInt("patenvolk"),
                kontakte    = kontakte,
            )
        }
        PatenschaftLoadResult(data = result)
    } catch (e: Exception) {
        logError(TAG, "load failed", e)
        PatenschaftLoadResult()
    }
}

@Composable
fun MyPatenschaftScreen(onBack: () -> Unit, onLoginRequired: (() -> Unit)? = null, onBuyPatenschaft: (() -> Unit)? = null) {
    val scope          = rememberCoroutineScope()
    var patenschaften  by remember { mutableStateOf<List<MeinePatenschaft>?>(null) }
    var errorMsg       by remember { mutableStateOf<String?>(null) }
    var isLoading      by remember { mutableStateOf(true) }
    var showLoginDialog by remember { mutableStateOf(false) }

    var selectedBericht by remember { mutableStateOf<PatenschaftBericht?>(null) }

    if (selectedBericht != null) {
        PatenschaftBerichtScreen(
            bericht = selectedBericht!!,
            onBack  = { selectedBericht = null },
        )
        return
    }

    LaunchedEffect(Unit) {
        val result = loadMeinePatenschaften()
        when {
            result.notLoggedIn -> showLoginDialog = true
            result.data != null -> patenschaften = result.data
            else -> showLoginDialog = true
        }
        isLoading = false
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Meine Patenschaften",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
        floatingActionButton = {
            if (!isLoading && patenschaften != null && patenschaften!!.isEmpty() && onBuyPatenschaft != null) {
                FloatingActionButton(onClick = onBuyPatenschaft) {
                    Icon(Icons.Default.Add, contentDescription = "Patenschaft kaufen")
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                errorMsg != null -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Patenschaften konnten nicht geladen werden.")
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }

                patenschaften != null && patenschaften!!.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Du hast noch keine Bienenpatenschaft.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                patenschaften != null -> LazyColumn(
                    contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    patenschaften!!.forEach { p ->
                        item(key = "header-${p.id}") {
                            if (p.status.lowercase() == "aktiv") {
                                PatenschaftHeader(p)
                            } else {
                                SwipeToHideItem(
                                    onHide = {
                                        val hidden = p
                                        patenschaften = patenschaften!!.filter { it.id != hidden.id }
                                        scope.launch {
                                            val ok = hidePatenschaft(hidden.id)
                                            if (!ok) patenschaften = (patenschaften ?: emptyList()) + hidden
                                        }
                                    }
                                ) {
                                    PatenschaftHeader(p)
                                }
                            }
                        }

                        val newsletters = p.kontakte.filter { it.typ == "newsletter" }
                        if (newsletters.isNotEmpty()) {
                            item(key = "title-${p.id}") {
                                Text("Monatsberichte (${newsletters.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp))
                            }
                            items(newsletters, key = { "nl-${it.id}" }) { nl ->
                                BerichtInlineCard(
                                    bericht  = nl,
                                    onDetail = { selectedBericht = nl },
                                )
                            }
                        } else {
                            item(key = "empty-${p.id}") {
                                Text("Noch keine Monatsberichte vorhanden.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp))
                            }
                        }
                    }
                }
            }

            if (showLoginDialog) {
                AlertDialog(
                    onDismissRequest = { showLoginDialog = false; onBack() },
                    title = { Text("Anmeldung erforderlich") },
                    text  = { Text("Um deine Patenschaften zu sehen, musst du dich anmelden.") },
                    confirmButton = {
                        TextButton(onClick = {
                            showLoginDialog = false
                            onLoginRequired?.invoke() ?: onBack()
                        }) { Text("Anmelden") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showLoginDialog = false; onBack() }) { Text("Abbrechen") }
                    },
                )
            }
        }
    }
}

@Composable
private fun PatenschaftHeader(p: MeinePatenschaft) {
    val (badgeBg, badgeFg) = statusColors(p.status)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(p.title.ifBlank { "Bienenpatenschaft" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium)
                Surface(shape = MaterialTheme.shapes.small, color = badgeBg) {
                    Text(p.status, color = badgeFg,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Laufzeit", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${formatDate(p.startDatum)} – ${formatDate(p.endeDatum)}",
                        style = MaterialTheme.typography.bodySmall)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Kosten", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatCents(p.amount),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium)
                }
            }

            if (p.patenvolk != null) {
                Spacer(Modifier.height(4.dp))
                Text("Patenvolk #${p.patenvolk}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private const val MEDIA_BASE = "https://www.sags-mit-honig.de/index.php/smh-app/patenschaft/media/"

private fun mediaUrl(dateipfad: String): String {
    val parts = dateipfad.removePrefix("Patenschaften/").split("/", limit = 2)
    return if (parts.size == 2) "$MEDIA_BASE${parts[0]}/${parts[1]}" else "${MEDIA_BASE}0/$dateipfad"
}
private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "gif", "webp")
private val VIDEO_EXTS = setOf("mp4", "webm", "mov")

@Composable
private fun BerichtInlineCard(bericht: PatenschaftBericht, onDetail: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), onClick = onDetail) {
        Column {
            if (bericht.dateipfad.isNotBlank()) {
                val ext = bericht.dateipfad.substringAfterLast('.', "").lowercase()
                when {
                    ext in IMAGE_EXTS -> {
                        NetworkImage(
                            url                = mediaUrl(bericht.dateipfad),
                            contentDescription = bericht.titel,
                            modifier           = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
                        )
                    }
                    ext in VIDEO_EXTS -> {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.PlayCircle, null,
                                    modifier = Modifier.size(48.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    ext == "pdf" -> {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Outlined.Description, null,
                                    modifier = Modifier.size(24.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("PDF-Dokument",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(bericht.titel,
                        style      = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        modifier   = Modifier.weight(1f))
                    Text(formatDate(bericht.erstelltAm),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                if (bericht.beschreibung.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(bericht.beschreibung,
                        style    = MaterialTheme.typography.bodySmall,
                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
