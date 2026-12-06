package de.sags_mit_honig.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.media.BildAusschnitt
import de.sags_mit_honig.shared.net.SmhHttp
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Vorschau eines Honigglases mit Etikett: Das Kundenbild sitzt im Bildfenster des Etiketts,
// das Etikett liegt um das Glas (vorne sichtbar, zu den Seiten hin gestaucht).

/** Etikett-Maße in Millimetern; Fenster = Bildausschnitt, gemessen von links oben. */
data class Etikett(
    val breite: Float, val hoehe: Float,
    val fensterX: Float, val fensterY: Float,
    val fensterBreite: Float, val fensterHoehe: Float,
    /** Eigene Vorlage des Imkers (Bild im Etikettformat) oder null = neutrales Etikett. */
    val vorlageUrl: String? = null,
    /** Ist das Bildfenster der Vorlage durchsichtig? Dann liegt das Kundenbild darunter, sonst darüber. */
    val fensterDurchsichtig: Boolean = false,
    /** Standard-Vorlage des Shops (Design „Apfelblüte“), solange der Imker keine eigene hochgeladen hat. */
    val vorlageStandard: Boolean = false,
    /** Standard-Vorlage nur mit Texten (durchsichtig) – für einen eigenen Hintergrund des Kunden. */
    val ebenenUrl: String? = null,
    /** Grundfarbe der Standard-Vorlage (Hex) für die Abschwächung des eigenen Hintergrunds. */
    val grund: String = "FFFFFF",
) {
    val fensterVerhaeltnis: Float get() = fensterBreite / fensterHoehe
    fun text(): String = "Etikett ${mm(breite)} × ${mm(hoehe)} mm · Bild ${mm(fensterBreite)} × ${mm(fensterHoehe)} mm"

    companion object {
        /** Startwerte: typische Honigglas-Etiketten von Bienen Ruck (wie auf dem Server). */
        fun standard(groesse: String): Etikett =
            if (groesse == "2") Etikett(125f, 42f, 42.5f, 4f, 40f, 34f)
            else Etikett(145f, 55f, 47.5f, 5f, 50f, 45f)
    }
}

private fun mm(v: Float): String =
    if (v == v.roundToInt().toFloat()) v.roundToInt().toString() else ((v * 10).roundToInt() / 10f).toString().replace('.', ',')

/** Ungefähre Maße der DIB-Gläser in mm: Durchmesser, Körperhöhe, Deckeldurchmesser, Deckelhöhe. */
private class Glas(val durchmesser: Float, val hoehe: Float, val deckel: Float, val deckelHoehe: Float)
private val GLAS_500 = Glas(82f, 102f, 70f, 13f)
private val GLAS_250 = Glas(66f, 84f, 58f, 12f)

/** Imker-Angaben für den Eindruck unten rechts auf dem neutralen Etikett. */
data class EtikettEindruck(val name: String, val strasse: String, val ort: String) {
    val zeilen: List<String> get() = listOf(name, strasse, ort).filter { it.isNotBlank() }
}

private val PAPIER = Color(0xFFFFF7E6)
private val GOLD = Color(0xFFB8860B)

/** Das flache Etikett als Bild ([pxProMm] Pixel je Millimeter). */
private fun etikettBild(
    etikett: Etikett, bild: ImageBitmap?, aus: BildAusschnitt?, pxProMm: Float,
    vorlage: ImageBitmap?, eindruck: EtikettEindruck?, textMesser: TextMeasurer,
    hintergrund: ImageBitmap? = null, ebenen: ImageBitmap? = null, hgAb: Float = 0.6f,
): ImageBitmap {
    val w = (etikett.breite * pxProMm).roundToInt().coerceAtLeast(1)
    val h = (etikett.hoehe * pxProMm).roundToInt().coerceAtLeast(1)
    val ziel = ImageBitmap(w, h)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(ziel), Size(w.toFloat(), h.toFloat())) {
        val fx = etikett.fensterX * pxProMm; val fy = etikett.fensterY * pxProMm
        val fw = etikett.fensterBreite * pxProMm; val fh = etikett.fensterHoehe * pxProMm
        fun kundenbild() {
            if (bild != null && aus != null) {
                val (sx, sy, sw, sh) = aus.inPixeln(bild.width, bild.height)
                drawImage(bild, IntOffset(sx, sy), IntSize(sw, sh),
                    IntOffset(fx.roundToInt(), fy.roundToInt()), IntSize(fw.roundToInt(), fh.roundToInt()),
                    filterQuality = FilterQuality.Medium)
            } else drawRect(Color(0xFFEDE3CC), Offset(fx, fy), Size(fw, fh))
        }
        if (vorlage != null && etikett.vorlageStandard) {
            // Standard-Vorlage (Apfelblüte): Hintergrund, darauf Imker-Eindruck und Kundenbild mit weißem Rahmen.
            // Eigener Hintergrund: Kundenbild randlos, darüber die Grundfarbe als Abschwächung, darüber nur die Texte.
            if (hintergrund != null && ebenen != null) {
                drawImage(hintergrund, IntOffset.Zero, IntSize(hintergrund.width, hintergrund.height), IntOffset.Zero, IntSize(w, h),
                    filterQuality = FilterQuality.Medium)
                val g = etikett.grund.trim('#').toLongOrNull(16) ?: 0xFFFFFF
                drawRect(Color((0xFF000000 or g).toInt()).copy(alpha = hgAb.coerceIn(0f, 0.9f)))
                drawImage(ebenen, IntOffset.Zero, IntSize(ebenen.width, ebenen.height), IntOffset.Zero, IntSize(w, h),
                    filterQuality = FilterQuality.Medium)
            } else drawImage(vorlage, IntOffset.Zero, IntSize(vorlage.width, vorlage.height), IntOffset.Zero, IntSize(w, h),
                filterQuality = FilterQuality.Medium)
            eindruck?.zeilen?.let { zeilen ->
                var y = h - 4f * pxProMm
                zeilen.asReversed().forEachIndexed { i, zeile ->
                    val stil = TextStyle(color = Color(0xFF2C2A33), fontSize = (2.4f * pxProMm).sp,
                        fontWeight = if (i == zeilen.lastIndex) FontWeight.SemiBold else FontWeight.Normal)
                    val gemessen = textMesser.measure(zeile, stil, density = Density(1f))
                    y -= gemessen.size.height
                    drawText(gemessen, topLeft = Offset(w - 4.5f * pxProMm - gemessen.size.width, y))
                }
            }
            val r = 1.2f * pxProMm
            drawRect(Color.Black.copy(alpha = 0.22f), Offset(fx - r + 0.3f * pxProMm, fy - r + 0.6f * pxProMm), Size(fw + 2 * r, fh + 2 * r))
            drawRect(Color.White, Offset(fx - r, fy - r), Size(fw + 2 * r, fh + 2 * r))
            kundenbild()
            return@draw
        }
        if (vorlage != null) {
            // Eigene Vorlage: Kundenbild unter das durchsichtige Fenster legen, sonst darüber
            if (etikett.fensterDurchsichtig) kundenbild()
            drawImage(vorlage, IntOffset.Zero, IntSize(vorlage.width, vorlage.height), IntOffset.Zero, IntSize(w, h),
                filterQuality = FilterQuality.Medium)
            if (!etikett.fensterDurchsichtig && bild != null) kundenbild()
            return@draw
        }
        drawRect(PAPIER)
        val rand = 1.2f * pxProMm
        drawRect(GOLD, Offset(rand, rand), Size(w - 2 * rand, h - 2 * rand), style = Stroke(0.5f * pxProMm))
        // Imker-Eindruck unten rechts
        eindruck?.zeilen?.let { zeilen ->
            var y = h - 4f * pxProMm
            zeilen.asReversed().forEachIndexed { i, zeile ->
                val stil = TextStyle(color = Color(0xFF3B2A12), fontSize = (2.6f * pxProMm).sp,
                    fontWeight = if (i == zeilen.lastIndex) FontWeight.SemiBold else FontWeight.Normal)
                val gemessen = textMesser.measure(zeile, stil, density = Density(1f))   // 1 sp = 1 Pixel im Etikettbild
                y -= gemessen.size.height
                drawText(gemessen, topLeft = Offset(w - 4f * pxProMm - gemessen.size.width, y))
            }
        }
        if (bild != null && aus != null) {
            kundenbild()
        } else {
            drawRect(Color(0xFFEDE3CC), Offset(fx, fy), Size(fw, fh))
            drawRect(GOLD.copy(alpha = 0.6f), Offset(fx, fy), Size(fw, fh), style = Stroke(0.4f * pxProMm,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * pxProMm, 1.5f * pxProMm))))
        }
    }
    return ziel
}

/**
 * Honigglas mit Etikett und darunter das Etikett flach mit Maßen.
 * [groesse] wie im Warenkorb: "3" = 500 g, "2" = 250 g.
 */
@Composable
fun HonigglasVorschau(
    etikett: Etikett,
    groesse: String,
    bild: ImageBitmap?,
    ausschnitt: BildAusschnitt?,
    modifier: Modifier = Modifier,
    mitFlachansicht: Boolean = true,
    eindruck: EtikettEindruck? = null,
    /** Eigener Hintergrund (schon im Etikettformat) und Abschwächung 0–0,9 – nur bei der Standard-Vorlage. */
    hintergrund: ImageBitmap? = null,
    hgAb: Float = 0.6f,
) {
    val glas = if (groesse == "2") GLAS_250 else GLAS_500
    val vorlage = rememberEtikettVorlage(etikett.vorlageUrl)
    val ebenen = rememberEtikettVorlage(if (hintergrund != null) etikett.ebenenUrl else null)
    val textMesser = rememberTextMeasurer()
    val flach = remember(etikett, bild, ausschnitt, vorlage, eindruck, hintergrund, ebenen, hgAb) {
        etikettBild(etikett, bild, ausschnitt, 6f, vorlage, eindruck, textMesser, hintergrund, ebenen, hgAb)
    }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(230.dp)) {
            val gesamtHoehe = glas.hoehe + glas.deckelHoehe + 4f
            val s = min(size.height / (gesamtHoehe * 1.04f), size.width / (glas.durchmesser * 1.6f))  // px je mm
            val cx = size.width / 2
            val unten = size.height - 2f
            val r = glas.durchmesser / 2 * s
            val koerperOben = unten - glas.hoehe * s
            val ecke = CornerRadius(9f * s, 9f * s)

            // Schatten
            drawOval(Color.Black.copy(alpha = 0.12f), Offset(cx - r * 1.05f, unten - 4f * s), Size(r * 2.1f, 7f * s))
            // Glaskörper mit Honig
            drawRoundRect(
                Brush.horizontalGradient(listOf(Color(0xFF9C5A00), Color(0xFFE9A12A), Color(0xFFF6C459), Color(0xFFE9A12A), Color(0xFF8A4F00)),
                    startX = cx - r, endX = cx + r),
                Offset(cx - r, koerperOben), Size(2 * r, glas.hoehe * s), ecke,
            )
            // Gewinde/Hals
            val hals = glas.deckel / 2 * s * 0.98f
            drawRect(Color(0xFFD99A2B), Offset(cx - hals, koerperOben - 3f * s), Size(2 * hals, 4f * s))

            // Etikett um das Glas: Streifen für Streifen auf die Rundung projiziert
            val labelH = etikett.hoehe * s
            val labelOben = koerperOben + (glas.hoehe * s - labelH) / 2
            val streifen = 120
            val pxProMmFlach = flach.width / etikett.breite
            for (i in 0 until streifen) {
                // Streifen des flachen Etiketts (mm) → Winkel auf dem Glas → sichtbare x-Position
                val q0 = etikett.breite * i / streifen
                val q1 = etikett.breite * (i + 1) / streifen
                val w0 = (q0 - etikett.breite / 2) * s / r
                val w1 = (q1 - etikett.breite / 2) * s / r
                if (w1 <= -PI.toFloat() / 2 || w0 >= PI.toFloat() / 2) continue   // auf der Rückseite
                val dx0 = cx + r * sin(w0.coerceIn(-PI.toFloat() / 2, PI.toFloat() / 2))
                val dx1 = cx + r * sin(w1.coerceIn(-PI.toFloat() / 2, PI.toFloat() / 2))
                val srcX = (q0 * pxProMmFlach).toInt().coerceIn(0, flach.width - 1)
                val srcW = ((q1 * pxProMmFlach).toInt() - srcX).coerceIn(1, flach.width - srcX)
                // Ganze Pixel ohne Fugen: jeder Streifen reicht bis zum Anfang des nächsten (+1 Überlappung)
                val ziel0 = dx0.roundToInt()
                val ziel1 = dx1.roundToInt()
                drawImage(flach, IntOffset(srcX, 0), IntSize(srcW, flach.height),
                    IntOffset(ziel0, labelOben.roundToInt()),
                    IntSize((ziel1 - ziel0 + 1).coerceAtLeast(1), labelH.roundToInt()),
                    filterQuality = FilterQuality.Medium)
            }
            // Rundung: Ränder dunkler, Glanzlicht
            drawRoundRect(
                Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.32f)),
                    startX = cx - r, endX = cx + r),
                Offset(cx - r, koerperOben), Size(2 * r, glas.hoehe * s), ecke,
            )
            drawRoundRect(Color.White.copy(alpha = 0.28f), Offset(cx - r * 0.62f, koerperOben + 6f * s),
                Size(r * 0.1f, glas.hoehe * s * 0.75f), CornerRadius(r * 0.05f))

            // Deckel
            val dr = glas.deckel / 2 * s
            val deckelOben = koerperOben - 3f * s - glas.deckelHoehe * s
            drawRoundRect(
                Brush.horizontalGradient(listOf(Color(0xFF8C6A12), Color(0xFFE8C766), Color(0xFFF7E3A1), Color(0xFFC9A227), Color(0xFF7A5C0E)),
                    startX = cx - dr, endX = cx + dr),
                Offset(cx - dr, deckelOben), Size(2 * dr, glas.deckelHoehe * s), CornerRadius(2.5f * s),
            )
            for (k in 1..5) {
                val y = deckelOben + glas.deckelHoehe * s * k / 6
                drawLine(Color.Black.copy(alpha = 0.10f), Offset(cx - dr, y), Offset(cx + dr, y), 1f)
            }
        }
        if (mitFlachansicht) {
            Canvas(Modifier.fillMaxWidth(0.9f).aspectRatio(etikett.breite / etikett.hoehe)) {
                drawImage(flach, IntOffset.Zero, IntSize(flach.width, flach.height), IntOffset.Zero,
                    IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)
                drawRect(Color.Black.copy(alpha = 0.15f), style = Stroke(1f))
            }
            Text(etikett.text(), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Lädt die Etikett-Vorlage (oder null, solange sie lädt bzw. keine da ist). */
@Composable
fun rememberEtikettVorlage(url: String?): ImageBitmap? {
    var bild by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        if (url.isNullOrBlank()) return@LaunchedEffect
        bild = try {
            val antwort = SmhHttp.detached { SmhHttp.redirectingClient.get(url) }
            if (antwort.status.isSuccess()) {
                val bytes = antwort.readRawBytes()
                withContext(Dispatchers.Default) { bytes.decodeImageBitmap() }
            } else null
        } catch (_: Exception) { null }
    }
    return bild
}
