package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import de.sags_mit_honig.shared.web.PlatformPdfScreen
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.navigation.BASE_URL
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

// ── Datenmodell ──────────────────────────────────────────────────────────────

internal data class VereinRechnung(
    val id: Int,
    val rechnungsnummer: String,
    val betragCent: Int,
    val zeitraumVon: String,
    val zeitraumBis: String,
    val erstelltAm: String,
    val hasPdf: Boolean,
)

internal data class RechnungenResult(
    val rechnungen: List<VereinRechnung>,
    val testzeitraumBis: String?,
    val letzteRechnungBis: String?,
)

// ── API ───────────────────────────────────────────────────────────────────────

private fun cookies() = CookieManager.getInstance()
    .getCookie("https://www.sags-mit-honig.de") ?: ""

internal suspend fun loadRechnungen(): RechnungenResult = withContext(Dispatchers.IO) {
    try {
        val conn = URL("$BASE_URL/smh-app/verein/rechnungen").openConnection() as HttpURLConnection
        conn.apply { connectTimeout = 10_000; readTimeout = 10_000; setRequestProperty("Cookie", cookies()) }
        val raw = try { conn.inputStream } catch (_: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = JSONObject(raw)
        val arr  = json.optJSONArray("rechnungen") ?: return@withContext RechnungenResult(emptyList(), null, null)
        val list = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            VereinRechnung(
                id              = o.optInt("id"),
                rechnungsnummer = o.optString("rechnungsnummer"),
                betragCent      = o.optInt("betragCent"),
                zeitraumVon     = o.optString("zeitraumVon"),
                zeitraumBis     = o.optString("zeitraumBis"),
                erstelltAm      = o.optString("erstelltAm"),
                hasPdf          = o.optBoolean("hasPdf"),
            )
        }
        RechnungenResult(
            rechnungen        = list,
            testzeitraumBis   = json.optString("testzeitraumBis").takeIf { it.isNotBlank() && it != "null" },
            letzteRechnungBis = json.optString("letzteRechnungBis").takeIf { it.isNotBlank() && it != "null" },
        )
    } catch (_: Exception) { RechnungenResult(emptyList(), null, null) }
}

// ── Screen ────────────────────────────────────────────────────────────────────

@Composable
fun VereinRechnungenScreen(onBack: () -> Unit) {
    var result  by remember { mutableStateOf<RechnungenResult?>(null) }
    var query   by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var pdfUrl  by remember { mutableStateOf<String?>(null) }
    var pdfTitle by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        loading = true
        result  = loadRechnungen()
        loading = false
    }

    if (pdfUrl != null) {
        PlatformPdfScreen(
            title  = pdfTitle,
            url    = pdfUrl!!,
            onBack = { pdfUrl = null },
        )
        return
    }

    val rechnungen = result?.rechnungen ?: emptyList()

    val filtered = remember(rechnungen, query) {
        if (query.isBlank()) rechnungen
        else {
            val q = query.trim().lowercase()
            rechnungen.filter { r ->
                r.rechnungsnummer.lowercase().contains(q) ||
                r.zeitraumVon.contains(q) ||
                r.zeitraumBis.contains(q) ||
                r.erstelltAm.contains(q) ||
                formatBetragV(r.betragCent).contains(q)
            }
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Abrechnungen",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value         = query,
                onValueChange = { query = it },
                label         = { Text("Suche") },
                leadingIcon   = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))

            when {
                loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                filtered.isEmpty() && query.isBlank() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Noch keine Rechnungen vorhanden.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                filtered.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Keine Treffer für \"$query\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(filtered, key = { it.id }) { rechnung ->
                            RechnungCardV(
                                rechnung = rechnung,
                                onTap    = if (rechnung.hasPdf) {
                                    {
                                        pdfTitle = rechnung.rechnungsnummer
                                        pdfUrl   = "$BASE_URL/smh-app/verein/rechnungen/pdf?id=${rechnung.id}"
                                    }
                                } else null,
                            )
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }
}

// ── Karte ─────────────────────────────────────────────────────────────────────

@Composable
private fun RechnungCardV(rechnung: VereinRechnung, onTap: (() -> Unit)?) {
    Card(
        modifier  = Modifier
            .fillMaxWidth()
            .then(if (onTap != null) Modifier.clickable(onClick = onTap) else Modifier),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(
            modifier              = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment     = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Description,
                contentDescription = null,
                tint     = if (onTap != null) MaterialTheme.colorScheme.primary
                           else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    rechnung.rechnungsnummer,
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Zeitraum: ${formatDateV(rechnung.zeitraumVon)} – ${formatDateV(rechnung.zeitraumBis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Erstellt: ${formatDateV(rechnung.erstelltAm)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!rechnung.hasPdf) {
                    Text(
                        "PDF wird erstellt …",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                formatBetragV(rechnung.betragCent),
                style      = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color      = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

// ── Hilfsfunktionen ───────────────────────────────────────────────────────────

// formatBetragV / formatDateV: siehe shared (VereinFormat.kt)

/** Liefert Lizenzhinweis-Text für OvbScreen. Null = kein Hinweis anzuzeigen. */
fun vereinLizenzHinweis(testzeitraumBis: String?, letzteRechnungBis: String?): String? {
    if (letzteRechnungBis != null) {
        return "Lizenz bezahlt bis ${formatDateV(letzteRechnungBis)}"
    }
    if (testzeitraumBis != null) {
        return "Kostenlose Lizenz bis zum ${formatDateV(testzeitraumBis)}"
    }
    return null
}
