package de.sags_mit_honig.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.media.BildAusschnitt
import de.sags_mit_honig.shared.media.PickedImage
import de.sags_mit_honig.shared.media.editImageBytes
import de.sags_mit_honig.shared.media.prepareForUpload
import de.sags_mit_honig.shared.media.rotateImageBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

// Bild drehen und zuschneiden: Der Rahmen hat das Format, in dem das Bild später in der App erscheint;
// außerhalb ist abgedunkelt. Zoomen (zwei Finger oder Regler) und Verschieben legt den sichtbaren Teil fest.

/** Zielformat des Zuschnitts; [verhaeltnis] = Breite/Höhe, null = Format des Originals. */
data class Bildformat(val name: String, val verhaeltnis: Float?, val rund: Boolean = false)

object Bildformate {
    private val BREIT   = Bildformat("Breit", 16f / 9f)
    private val WEBSITE = Bildformat("5:4", 5f / 4f)   // Format der Produkt-/Standbilder auf der Website
    private val QUADRAT = Bildformat("Quadrat", 1f)
    private val ORIGINAL = Bildformat("Original", null)

    /** Profilbild: rund (quadratisch zugeschnitten). */
    val PROFIL = listOf(Bildformat("Rund", 1f, rund = true))
    /** Stand-, Stock-, Produkt- und Materialbilder: breit wie die Bildkarten in der App. */
    val KARTE = listOf(BREIT, WEBSITE, QUADRAT, ORIGINAL)
    /** Fotos zur Dokumentation: zunächst das ganze Bild. */
    val DOKU = listOf(ORIGINAL, BREIT, WEBSITE, QUADRAT)
}

@Stable
class BildBearbeitung(val formate: List<Bildformat>) {
    var drehung by mutableStateOf(0); private set
    var format by mutableStateOf(formate.first()); private set
    var zoom by mutableStateOf(1f)
    /** Bildmitte relativ zur Rahmenmitte, in Anteilen der angezeigten Bildgröße. */
    var verschiebung by mutableStateOf(Offset.Zero)
    /** Das gedrehte Bild, wie es der Editor zeigt (für Vorschauen außerhalb des Editors). */
    var bild by mutableStateOf<ImageBitmap?>(null); internal set
    /** Aktueller Ausschnitt im gedrehten Bild (vom Editor gesetzt). */
    var ausschnitt by mutableStateOf<BildAusschnitt?>(null); internal set

    /** Hat der Nutzer schon gedreht, gezoomt, verschoben oder ein Format gewählt? */
    var bearbeitet by mutableStateOf(false); internal set

    /** Gibt es etwas zu speichern? Ein vorhandenes Bild wird nur nach einer Bearbeitung neu gespeichert. */
    val geaendert: Boolean get() = bearbeitet && (drehung != 0 || ausschnitt?.istGanz == false)

    fun drehen(grad: Int) { drehung = ((drehung + grad) % 360 + 360) % 360; ansichtZuruecksetzen(); bearbeitet = true }
    fun formatWaehlen(f: Bildformat) { format = f; ansichtZuruecksetzen(); bearbeitet = true }
    fun ansichtZuruecksetzen() { zoom = 1f; verschiebung = Offset.Zero }
    /** Für ein neu gewähltes Bild: alles zurück auf Anfang. */
    fun neuesBild() { drehung = 0; format = formate.first(); ansichtZuruecksetzen(); ausschnitt = null; bild = null; bearbeitet = false }

    fun anwenden(bytes: ByteArray): ByteArray = editImageBytes(bytes, drehung, ausschnitt)
    fun anwenden(image: PickedImage): PickedImage = image.prepareForUpload(drehung, ausschnitt)
}

@Composable
fun rememberBildBearbeitung(formate: List<Bildformat> = Bildformate.KARTE): BildBearbeitung =
    remember { BildBearbeitung(formate) }

private const val MAX_ZOOM = 6f

@Composable
fun BildEditor(
    bytes: ByteArray,
    zustand: BildBearbeitung,
    modifier: Modifier = Modifier,
    hoehe: Dp = 260.dp,
) {
    var bild by remember(bytes) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(bytes, zustand, zustand.drehung) {
        val grad = zustand.drehung
        bild = withContext(Dispatchers.Default) {
            try { rotateImageBytes(bytes, grad).decodeImageBitmap() } catch (_: Throwable) { null }
        }
        zustand.bild = bild
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(hoehe).clip(RoundedCornerShape(12.dp)).background(Color(0xFF1E1E1E)),
            contentAlignment = Alignment.Center,
        ) {
            val img = bild
            if (img == null) { CircularProgressIndicator(); return@BoxWithConstraints }
            val rand = with(LocalDensity.current) { 16.dp.toPx() }
            val boxW = constraints.maxWidth.toFloat()
            val boxH = constraints.maxHeight.toFloat()
            val iw = img.width.toFloat()
            val ih = img.height.toFloat()
            val rund = zustand.format.rund
            val verh = zustand.format.verhaeltnis ?: (iw / ih)
            val maxW = boxW - 2 * rand
            val maxH = boxH - 2 * rand
            val fw = if (maxW / maxH > verh) maxH * verh else maxW
            val fh = fw / verh
            // Bei Zoom 1 füllt das Bild den Rahmen gerade aus
            val basis = max(fw / iw, fh / ih)

            fun grenzen(z: Float): Offset {
                val dw = iw * basis * z; val dh = ih * basis * z
                return Offset(((1 - fw / dw) / 2).coerceAtLeast(0f), ((1 - fh / dh) / 2).coerceAtLeast(0f))
            }

            val zoom = zustand.zoom
            val dw = iw * basis * zoom
            val dh = ih * basis * zoom
            val g = grenzen(zoom)
            val ox = zustand.verschiebung.x.coerceIn(-g.x, g.x)
            val oy = zustand.verschiebung.y.coerceIn(-g.y, g.y)
            val aus = BildAusschnitt(
                links = (g.x - ox).coerceIn(0f, 1f), oben = (g.y - oy).coerceIn(0f, 1f),
                rechts = (g.x - ox + fw / dw).coerceIn(0f, 1f), unten = (g.y - oy + fh / dh).coerceIn(0f, 1f),
            )
            SideEffect { zustand.ausschnitt = aus }

            val cx = boxW / 2; val cy = boxH / 2
            val imgLeft = cx - dw / 2 + ox * dw
            val imgTop = cy - dh / 2 + oy * dh
            val rahmen = Rect(cx - fw / 2, cy - fh / 2, cx + fw / 2, cy + fh / 2)

            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(img, zustand.format, boxW, boxH) {
                        detectTransformGestures { _, pan, z, _ ->
                            val nz = (zustand.zoom * z).coerceIn(1f, MAX_ZOOM)
                            val ng = grenzen(nz)
                            val v = zustand.verschiebung
                            zustand.zoom = nz
                            zustand.bearbeitet = true
                            zustand.verschiebung = Offset(
                                (v.x.coerceIn(-ng.x, ng.x) + pan.x / (iw * basis * nz)).coerceIn(-ng.x, ng.x),
                                (v.y.coerceIn(-ng.y, ng.y) + pan.y / (ih * basis * nz)).coerceIn(-ng.y, ng.y),
                            )
                        }
                    }
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zustand.ansichtZuruecksetzen() }) }
            ) {
                drawImage(
                    img,
                    dstOffset = IntOffset(imgLeft.roundToInt(), imgTop.roundToInt()),
                    dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
                // Außerhalb des sichtbaren Teils abdunkeln
                val loch = Path().apply { if (rund) addOval(rahmen) else addRect(rahmen) }
                val alles = Path().apply { addRect(Rect(Offset.Zero, size)) }
                drawPath(Path().apply { op(alles, loch, PathOperation.Difference) }, Color.Black.copy(alpha = 0.6f))
                // Rahmen und Drittel-Linien
                val linie = Color.White.copy(alpha = 0.35f)
                val d = 1.dp.toPx()
                for (i in 1..2) {
                    val x = rahmen.left + rahmen.width * i / 3
                    val y = rahmen.top + rahmen.height * i / 3
                    drawLine(linie, Offset(x, rahmen.top), Offset(x, rahmen.bottom), d)
                    drawLine(linie, Offset(rahmen.left, y), Offset(rahmen.right, y), d)
                }
                val stift = Stroke(2.dp.toPx())
                if (rund) drawOval(Color.White, rahmen.topLeft, rahmen.size, style = stift)
                else drawRect(Color.White, rahmen.topLeft, rahmen.size, style = stift)
            }
        }

        // Drehen und Zoom
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { zustand.drehen(-90) }) { Icon(Icons.Default.RotateLeft, "Links drehen") }
            IconButton(onClick = { zustand.drehen(90) }) { Icon(Icons.Default.RotateRight, "Rechts drehen") }
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Default.ZoomOut, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = zustand.zoom,
                onValueChange = { zustand.zoom = it; zustand.bearbeitet = true },
                valueRange = 1f..MAX_ZOOM,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            Icon(Icons.Default.ZoomIn, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // Format wählen
        if (zustand.formate.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                zustand.formate.forEach { f ->
                    FilterChip(
                        selected = f == zustand.format,
                        onClick = { zustand.formatWaehlen(f) },
                        label = { Text(f.name) },
                    )
                }
            }
        }
        // Vorschau des sichtbaren Teils und Hinweis
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Vorschau(bild, zustand)
            Text(
                "So erscheint das Bild. Zoomen (zwei Finger oder Regler) und verschieben – " +
                    "nur der helle Bereich bleibt. Doppeltippen setzt zurück.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Kleine Vorschau des Ausschnitts in der Form, in der er später erscheint. */
@Composable
private fun Vorschau(bild: ImageBitmap?, zustand: BildBearbeitung) {
    val aus = zustand.ausschnitt
    val img = bild ?: return
    if (aus == null) return
    val iw = img.width; val ih = img.height
    val (x, y, w, h) = aus.inPixeln(iw, ih)
    // Breite begrenzen, ohne zu stauchen: bei breiten Formaten (Etikett) wird die Vorschau flacher
    val verhaeltnis = w.toFloat() / h
    val breite = (48.dp * verhaeltnis).coerceIn(32.dp, 96.dp)
    val hoehe = minOf(48.dp, breite / verhaeltnis)
    val form = if (zustand.format.rund) CircleShape else RoundedCornerShape(8.dp)
    Canvas(Modifier.size(breite, hoehe).clip(form).background(MaterialTheme.colorScheme.surfaceVariant)) {
        drawImage(
            img,
            srcOffset = IntOffset(x, y), srcSize = IntSize(w, h),
            dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
}
