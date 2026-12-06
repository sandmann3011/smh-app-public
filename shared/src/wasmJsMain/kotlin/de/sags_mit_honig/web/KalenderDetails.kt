package de.sags_mit_honig.web

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import de.sags_mit_honig.shared.format.deDate
import de.sags_mit_honig.shared.verein.PortalReservierung
import de.sags_mit_honig.shared.verein.PortalTermin

// ---------------------------------------------------------------------------
// Kalender im Web: Details eines Tages bzw. Termins beim Überfahren mit der Maus
// (Rollover). Ein Klick heftet die Details an, ein Klick daneben schließt sie.
// ---------------------------------------------------------------------------

/** Unter dem Element, waagrecht mittig; passt es unten nicht hin, darüber. Bleibt immer im Fenster. */
private object UnterOderUeber : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val abstand = 6
        val x = (anchorBounds.center.x - popupContentSize.width / 2)
            .coerceIn(8, (windowSize.width - popupContentSize.width - 8).coerceAtLeast(8))
        val unten = anchorBounds.bottom + abstand
        val y = if (unten + popupContentSize.height <= windowSize.height - 8) unten
        else (anchorBounds.top - abstand - popupContentSize.height).coerceAtLeast(8)
        return IntOffset(x, y)
    }
}

/**
 * Umschließt [content] und zeigt [details] als schwebende Karte, solange die Maus darüber ist.
 * Ohne Details (null) verhält sich das Element ganz normal.
 */
@Composable
internal fun MitDetails(
    modifier: Modifier = Modifier,
    details: (@Composable ColumnScope.() -> Unit)?,
    content: @Composable BoxScope.() -> Unit,
) {
    var ueber by remember { mutableStateOf(false) }
    var angeheftet by remember { mutableStateOf(false) }
    val m = if (details == null) modifier else modifier
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent()
                    when (e.type) {
                        PointerEventType.Enter -> ueber = true
                        PointerEventType.Exit -> ueber = false
                    }
                }
            }
        }
        .clickable { angeheftet = !angeheftet }
    Box(m, contentAlignment = Alignment.Center) {
        content()
        if (details != null && (ueber || angeheftet)) {
            Popup(
                popupPositionProvider = UnterOderUeber,
                onDismissRequest = { angeheftet = false; ueber = false },
                properties = PopupProperties(focusable = false, dismissOnClickOutside = angeheftet),
            ) {
                Surface(
                    modifier = Modifier.widthIn(min = 220.dp, max = 340.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    shadowElevation = 8.dp,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { details() }
                }
            }
        }
    }
}

/** „Mi, 3.12.2026“ bzw. Zeitraum bei mehrtägigen Terminen, mit Uhrzeit. */
private fun zeitraum(t: PortalTermin): String {
    val tage = if (t.endDatum != t.datum) "${weekdayShort(t.datum)}, ${deDate(t.datum)} – ${weekdayShort(t.endDatum)}, ${deDate(t.endDatum)}"
    else "${weekdayShort(t.datum)}, ${deDate(t.datum)}"
    val zeit = when {
        t.vonUhrzeit != null && t.bisUhrzeit != null -> "${t.vonUhrzeit}–${t.bisUhrzeit} Uhr"
        t.vonUhrzeit != null -> "ab ${t.vonUhrzeit} Uhr"
        else -> null
    }
    return listOfNotNull(tage, zeit).joinToString(" · ")
}

@Composable
private fun DetailZeile(icon: ImageVector, text: String, maxLines: Int = 3, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.size(15.dp).padding(top = 2.dp), tint = tint)
        Text(text, style = MaterialTheme.typography.bodySmall, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** Alle Angaben eines Termins für die schwebende Karte. */
@Composable
internal fun TerminDetails(t: PortalTermin) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t.titel, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false))
            if (t.entwurf) Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                Text("Entwurf", Modifier.padding(horizontal = 5.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall)
            }
        }
        DetailZeile(Icons.Default.Schedule, zeitraum(t))
        val ort = listOf(t.ort, t.ortAdresse).filter { it.isNotBlank() }.distinct().joinToString(", ")
        if (ort.isNotBlank()) DetailZeile(Icons.Default.Place, ort)
        if (t.beschreibung.isNotBlank()) Text(t.beschreibung.trim(), style = MaterialTheme.typography.bodySmall,
            maxLines = 8, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        if (t.anhaenge.isNotEmpty()) DetailZeile(Icons.Default.AttachFile, t.anhaenge.joinToString(", "), maxLines = 2)
        if (t.zusagen + t.absagen + t.vielleicht > 0)
            DetailZeile(Icons.Default.Groups, "${t.zusagen} Zusagen · ${t.vielleicht} vielleicht · ${t.absagen} Absagen")
        if (t.erstelltVon.isNotBlank()) Text("Eingetragen von ${t.erstelltVon}", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ReservierungDetails(r: PortalReservierung, farbe: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("${r.geraet} reserviert", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, color = farbe)
        DetailZeile(Icons.Default.Person, r.userName)
        DetailZeile(Icons.Default.Schedule, if (r.von == r.bis) deDate(r.von) else "${deDate(r.von)} – ${deDate(r.bis)}")
    }
}

/** Inhalt der Karte für einen Kalendertag; null, wenn an dem Tag nichts ist. */
internal fun tagesDetails(
    iso: String, termine: List<PortalTermin>, buchungen: List<PortalReservierung>, buchungsFarbe: Color,
): (@Composable ColumnScope.() -> Unit)? {
    val t = termine.filter { iso >= it.datum && iso <= it.endDatum }
    val b = buchungen.filter { iso >= it.von && iso <= it.bis }
    if (t.isEmpty() && b.isEmpty()) return null
    return {
        Text("${weekdayShort(iso)}, ${deDate(iso)}", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        t.forEachIndexed { i, termin -> if (i > 0) HorizontalDivider(); TerminDetails(termin) }
        if (t.isNotEmpty() && b.isNotEmpty()) HorizontalDivider()
        b.forEach { ReservierungDetails(it, buchungsFarbe) }
    }
}
