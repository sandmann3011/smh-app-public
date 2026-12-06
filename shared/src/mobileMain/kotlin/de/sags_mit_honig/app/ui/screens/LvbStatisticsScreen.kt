package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private data class LvbStatData(
    val labels: List<String>,
    val values: List<Float>,
    val total: Float,
    val unit: String,
)

private suspend fun loadLvbStat(
    type: String, von: String, bis: String, lvbAntragId: Int = 0, stichtag: String = "",
): LvbStatData = withContext(Dispatchers.IO) {
    val cookies = CookieManager.getInstance()
        .getCookie("https://www.sags-mit-honig.de") ?: ""
    val sb = StringBuilder()
    sb.append("type=${URLEncoder.encode(type, "UTF-8")}")
    sb.append("&von=$von&bis=$bis")
    sb.append("&lvbAntragId=$lvbAntragId")
    if (stichtag.isNotEmpty()) sb.append("&stichtag=$stichtag")
    val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/lvb/statistiken")
        .openConnection() as HttpURLConnection
    conn.apply {
        requestMethod = "POST"; doOutput = true
        connectTimeout = 15000; readTimeout = 15000
        setRequestProperty("Cookie", cookies)
        setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        outputStream.write(sb.toString().toByteArray())
    }
    val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
        ?.bufferedReader()?.readText() ?: ""
    conn.disconnect()
    val json = try { JSONObject(raw) } catch (e: Exception) { throw Exception("Server: ${raw.take(200)}") }
    val la = json.getJSONArray("labels")
    val va = json.getJSONArray("values")
    LvbStatData(
        labels = (0 until la.length()).map { la.getString(it) },
        values = (0 until va.length()).map { va.getDouble(it).toFloat() },
        total  = json.getDouble("total").toFloat(),
        unit   = json.getString("unit"),
    )
}

// Steuerung der Datumseingabe je Statistik-Typ
private enum class DateMode { RANGE, STICHTAG, NONE }

private val lvbStatTypes = listOf(
    // Völkerzahlen
    "voelker_stichtag"          to "Völker – Stichtag",
    "voelker_klassen"           to "Völker – Größenklassen",
    "voelker_jahresentwicklung" to "Völker – Jahresentwicklung",
    // Bienenstände
    "staende_stichtag"          to "Stände – Stichtag",
    "staende_klassen"           to "Stände – Größenklassen",
    "staende_jahresentwicklung" to "Stände – Jahresentwicklung",
    // Imker
    "imker"                     to "Imker – Top 20 Völkerzahl",
    "rassen"                    to "Rassenverteilung",
    // Mitglieder
    "mitglieder"                to "App-Mitglieder (aktive App-Nutzer)",
    "website_mitglieder"        to "Website-Mitglieder (aktive Website-Nutzer)",
    "nachwuchs"                 to "Nachwuchsimker",
    // Ernte
    "ernte"                     to "Honigernte (je Imker)",
    "ernte_jahresvergleich"     to "Honigernte – Jahresvergleich",
    "wasser"                    to "Wassergehalt-Analyse",
    "trachten"                  to "Trachten & Honigsorten",
    // Varroa & Verluste
    "varroa"                    to "Varroabehandlungen",
    "varroa_jahresvergleich"    to "Varroa – Jahresvergleich",
    "winterverluste"            to "Winterverluste",
    "winterverluste_jahresvergleich" to "Winterverluste – Jahresvergleich",
    // Schwärme
    "schwaerme"                 to "Schwarmgeschehen",
    "schwaerme_jahresvergleich" to "Schwärme – Jahresvergleich",
)

private val lvbDefaultChart = mapOf(
    "voelker_stichtag"               to "bar",
    "voelker_klassen"                to "horizontalBar",
    "voelker_jahresentwicklung"      to "bar",
    "staende_stichtag"               to "bar",
    "staende_klassen"                to "horizontalBar",
    "staende_jahresentwicklung"      to "bar",
    "imker"                          to "horizontalBar",
    "rassen"                         to "doughnut",
    "mitglieder"                     to "bar",
    "website_mitglieder"             to "bar",
    "nachwuchs"                      to "bar",
    "ernte"                          to "horizontalBar",
    "ernte_jahresvergleich"          to "bar",
    "wasser"                         to "bar",
    "trachten"                       to "pie",
    "varroa"                         to "pie",
    "varroa_jahresvergleich"         to "bar",
    "winterverluste"                 to "bar",
    "winterverluste_jahresvergleich" to "bar",
    "schwaerme"                      to "bar",
    "schwaerme_jahresvergleich"      to "bar",
)

private val lvbDateMode = mapOf(
    "voelker_stichtag"               to DateMode.STICHTAG,
    "voelker_klassen"                to DateMode.NONE,
    "voelker_jahresentwicklung"      to DateMode.NONE,
    "staende_stichtag"               to DateMode.STICHTAG,
    "staende_klassen"                to DateMode.NONE,
    "staende_jahresentwicklung"      to DateMode.NONE,
    "imker"                          to DateMode.NONE,
    "rassen"                         to DateMode.NONE,
    "ernte_jahresvergleich"          to DateMode.NONE,
    "varroa_jahresvergleich"         to DateMode.NONE,
    "winterverluste_jahresvergleich" to DateMode.NONE,
    "schwaerme_jahresvergleich"      to DateMode.NONE,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LvbStatisticsScreen(initialType: String = "voelker_stichtag", lvbAntragId: Int = 0, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()
    val today   = LocalDate.now()
    val isoFmt  = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    val dispFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    var statType      by remember { mutableStateOf(initialType) }
    var chartType     by remember { mutableStateOf(lvbDefaultChart[initialType] ?: "bar") }
    var von           by remember { mutableStateOf(today.withDayOfYear(1)) }
    var bis           by remember { mutableStateOf(today) }
    var stichtag      by remember { mutableStateOf(today) }
    var loading       by remember { mutableStateOf(false) }
    var data          by remember { mutableStateOf<LvbStatData?>(null) }
    var error         by remember { mutableStateOf<String?>(null) }
    var statExpanded  by remember { mutableStateOf(false) }
    var chartExpanded by remember { mutableStateOf(false) }

    val chartTypes   = listOf("bar", "horizontalBar", "line", "pie", "doughnut")
    val currentLabel = lvbStatTypes.firstOrNull { it.first == statType }?.second ?: statType
    val dateMode     = lvbDateMode[statType] ?: DateMode.RANGE

    fun load() {
        scope.launch {
            loading = true; error = null
            try {
                data = loadLvbStat(
                    type        = statType,
                    von         = isoFmt.format(von),
                    bis         = isoFmt.format(bis),
                    lvbAntragId = lvbAntragId,
                    stichtag    = if (dateMode == DateMode.STICHTAG) isoFmt.format(stichtag) else "",
                )
            } catch (e: Exception) { error = e.message }
            loading = false
        }
    }

    fun showDatePicker(initial: LocalDate, onPick: (LocalDate) -> Unit) {
        val cal = Calendar.getInstance().apply { set(initial.year, initial.monthValue - 1, initial.dayOfMonth) }
        DatePickerDialog(context, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) },
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    LaunchedEffect(Unit) { load() }

    Scaffold(topBar = { SmhTopBar(title = "Verbandsstatistiken", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(horizontal = 10.dp, vertical = 6.dp).fillMaxSize(),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1.4f)) {
                    ExposedDropdownMenuBox(statExpanded, { statExpanded = it }) {
                        OutlinedTextField(
                            value         = currentLabel,
                            onValueChange = {},
                            readOnly      = true,
                            label         = { Text("Statistik", fontSize = 11.sp) },
                            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(statExpanded) },
                            modifier      = Modifier.menuAnchor().fillMaxWidth(),
                            textStyle     = LocalTextStyle.current.copy(fontSize = 12.sp),
                            singleLine    = true,
                        )
                        ExposedDropdownMenu(statExpanded, { statExpanded = false }) {
                            lvbStatTypes.forEach { (k, v) ->
                                DropdownMenuItem(text = { Text(v) }, onClick = {
                                    statType = k; statExpanded = false
                                    chartType = lvbDefaultChart[k] ?: "bar"
                                    load()
                                })
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    ExposedDropdownMenuBox(chartExpanded, { chartExpanded = it }) {
                        OutlinedTextField(
                            value         = chartType,
                            onValueChange = {},
                            readOnly      = true,
                            label         = { Text("Diagramm", fontSize = 11.sp) },
                            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(chartExpanded) },
                            modifier      = Modifier.menuAnchor().fillMaxWidth(),
                            textStyle     = LocalTextStyle.current.copy(fontSize = 12.sp),
                            singleLine    = true,
                        )
                        ExposedDropdownMenu(chartExpanded, { chartExpanded = false }) {
                            chartTypes.forEach { t ->
                                DropdownMenuItem(text = { Text(t) }, onClick = { chartType = t; chartExpanded = false })
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))

            // Datumseingabe je nach Modus
            when (dateMode) {
                DateMode.STICHTAG -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            OutlinedTextField(
                                value         = dispFmt.format(stichtag),
                                onValueChange = {},
                                readOnly      = true,
                                enabled       = false,
                                label         = { Text("Stichtag", fontSize = 11.sp) },
                                trailingIcon  = { Icon(Icons.Default.CalendarToday, null, Modifier.size(14.dp)) },
                                modifier      = Modifier.fillMaxWidth(),
                                textStyle     = LocalTextStyle.current.copy(fontSize = 13.sp),
                                singleLine    = true,
                                colors        = OutlinedTextFieldDefaults.colors(
                                    disabledTextColor         = MaterialTheme.colorScheme.onSurface,
                                    disabledBorderColor       = MaterialTheme.colorScheme.outline,
                                    disabledLabelColor        = MaterialTheme.colorScheme.onSurfaceVariant,
                                    disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                            Box(Modifier.matchParentSize().clickable { showDatePicker(stichtag) { stichtag = it; load() } })
                        }
                        IconButton(onClick = { load() }, enabled = !loading, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.Refresh, "Laden", Modifier.size(22.dp))
                        }
                    }
                }
                DateMode.RANGE -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            OutlinedTextField(
                                value         = dispFmt.format(von),
                                onValueChange = {},
                                readOnly      = true,
                                enabled       = false,
                                label         = { Text("Von", fontSize = 11.sp) },
                                trailingIcon  = { Icon(Icons.Default.CalendarToday, null, Modifier.size(14.dp)) },
                                modifier      = Modifier.fillMaxWidth(),
                                textStyle     = LocalTextStyle.current.copy(fontSize = 13.sp),
                                singleLine    = true,
                                colors        = OutlinedTextFieldDefaults.colors(
                                    disabledTextColor         = MaterialTheme.colorScheme.onSurface,
                                    disabledBorderColor       = MaterialTheme.colorScheme.outline,
                                    disabledLabelColor        = MaterialTheme.colorScheme.onSurfaceVariant,
                                    disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                            Box(Modifier.matchParentSize().clickable { showDatePicker(von) { von = it } })
                        }
                        Box(Modifier.weight(1f)) {
                            OutlinedTextField(
                                value         = dispFmt.format(bis),
                                onValueChange = {},
                                readOnly      = true,
                                enabled       = false,
                                label         = { Text("Bis", fontSize = 11.sp) },
                                trailingIcon  = { Icon(Icons.Default.CalendarToday, null, Modifier.size(14.dp)) },
                                modifier      = Modifier.fillMaxWidth(),
                                textStyle     = LocalTextStyle.current.copy(fontSize = 13.sp),
                                singleLine    = true,
                                colors        = OutlinedTextFieldDefaults.colors(
                                    disabledTextColor         = MaterialTheme.colorScheme.onSurface,
                                    disabledBorderColor       = MaterialTheme.colorScheme.outline,
                                    disabledLabelColor        = MaterialTheme.colorScheme.onSurfaceVariant,
                                    disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                            Box(Modifier.matchParentSize().clickable { showDatePicker(bis) { bis = it } })
                        }
                        IconButton(onClick = { load() }, enabled = !loading, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.Refresh, "Laden", Modifier.size(22.dp))
                        }
                    }
                }
                DateMode.NONE -> {
                    // Kein Datumfilter – nur Refresh-Button
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton(onClick = { load() }, enabled = !loading, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.Refresh, "Laden", Modifier.size(22.dp))
                        }
                    }
                }
            }
            data?.let { d ->
                val totalStr = when (d.unit) {
                    "kg" -> "${"%.2f".format(d.total).trimEnd('0').trimEnd('.')} kg"
                    else -> "${d.total.toInt()} ${d.unit}"
                }
                Text(
                    "Gesamt: $totalStr  ·  ${d.labels.size} Einträge",
                    style      = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color      = MaterialTheme.colorScheme.primary,
                    modifier   = Modifier.padding(vertical = 4.dp),
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    loading       -> CircularProgressIndicator()
                    error != null -> Text("Fehler: $error", color = MaterialTheme.colorScheme.error)
                    data == null || data!!.labels.isEmpty() ->
                        Text("Keine Daten für diesen Zeitraum", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> when (chartType) {
                        "pie"           -> LvbPieChart(data!!, false, Modifier.fillMaxSize())
                        "doughnut"      -> LvbPieChart(data!!, true,  Modifier.fillMaxSize())
                        "horizontalBar" -> LvbHorizontalBarChart(data!!, Modifier.fillMaxSize())
                        "line"          -> LvbLineChart(data!!, Modifier.fillMaxSize())
                        else            -> LvbBarChart(data!!, Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

private val lvbChartColors = listOf(
    Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF3B82F6), Color(0xFFEF4444),
    Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFF14B8A6), Color(0xFFF97316),
    Color(0xFF06B6D4), Color(0xFF84CC16), Color(0xFF6366F1), Color(0xFFD97706),
    Color(0xFF059669), Color(0xFFDC2626), Color(0xFF7C3AED), Color(0xFFDB2777),
)

@Composable
private fun rememberLvbPaint(sz: Float) = remember { Paint().apply { isAntiAlias = true; textSize = sz; typeface = Typeface.DEFAULT } }

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLvbGrid(
    padL: Float, padT: Float, w: Float, h: Float, maxVal: Float, paint: Paint,
    textColor: Int,
) {
    for (i in 0..4) {
        val y = padT + h - h * i / 4
        drawLine(Color.LightGray, Offset(padL, y), Offset(padL + w, y), 1f)
        paint.textAlign = Paint.Align.RIGHT; paint.color = textColor
        drawNativeText("%.0f".format(maxVal * i / 4), padL - 4f, y + 9f, paint)
    }
}

@Composable
private fun LvbBarChart(data: LvbStatData, modifier: Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val lp = rememberLvbPaint(28f); val vp = rememberLvbPaint(24f)
    Canvas(modifier) {
        val mx = data.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val pL = chartLeftPadding(mx, lp.textSize); val pR = 8f; val pT = 12f; val pB = 52f
        val cW = size.width - pL - pR; val cH = size.height - pT - pB
        val n = data.labels.size.coerceAtLeast(1)
        val sW = cW / n; val bW = sW * 0.65f
        val step = chartLabelStep(sW, lp.textSize)
        drawLvbGrid(pL, pT, cW, cH, mx, lp, textColor)
        data.labels.forEachIndexed { i, lbl ->
            val v = data.values.getOrElse(i) { 0f }; val bH = cH * (v / mx)
            val x = pL + i * sW + (sW - bW) / 2; val y = pT + cH - bH
            drawRect(lvbChartColors[i % lvbChartColors.size], topLeft = Offset(x, y), size = Size(bW, bH))
            vp.textAlign = Paint.Align.CENTER; vp.color = textColor
            if (v > 0f) drawNativeText(v.toInt().toString(), x + bW / 2, y - 4f, vp)
            // x label – bei vielen Balken nur jede n-te, damit nichts überlappt
            if (i % step == 0) {
                lp.textAlign = Paint.Align.CENTER; lp.color = textColor
                drawNativeText(fitChartLabel(lbl, chartLabelWidth(sW, step, lp.textSize), lp.textSize), x + bW / 2, pT + cH + 38f, lp)
            }
        }
        drawLine(Color.Gray, Offset(pL, pT), Offset(pL, pT + cH), 2f)
        drawLine(Color.Gray, Offset(pL, pT + cH), Offset(pL + cW, pT + cH), 2f)
    }
}

@Composable
private fun LvbHorizontalBarChart(data: LvbStatData, modifier: Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val lp = rememberLvbPaint(28f)
    Canvas(modifier) {
        val pR = 70f; val pT = 8f; val pB = 8f
        val cW = size.width - pR; val cH = size.height - pT - pB
        val n = data.labels.size.coerceAtLeast(1)
        val mx = data.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val sH = cH / n; val bH = sH * 0.6f; val lCW = size.width * 0.35f
        val rowStep = chartRowStep(sH, lp.textSize)
        data.labels.forEachIndexed { i, lbl ->
            val v = data.values.getOrElse(i) { 0f }; val bW = (cW - lCW) * (v / mx)
            val x = lCW; val y = pT + i * sH + (sH - bH) / 2
            // Beschriftung (bei sehr vielen Zeilen nur jede n-te)
            val showText = i % rowStep == 0
            lp.textAlign = Paint.Align.RIGHT; lp.color = textColor
            if (showText) drawNativeText(fitChartLabel(lbl, lCW - 8f, lp.textSize), x - 6f, y + bH / 2 + 10f, lp)
            drawRect(lvbChartColors[i % lvbChartColors.size], topLeft = Offset(x, y), size = Size(bW, bH))
            lp.textAlign = Paint.Align.LEFT
            val s = when (data.unit) { "kg" -> "%.1f".format(v).trimEnd('0').trimEnd('.'); else -> v.toInt().toString() }
            if (showText) drawNativeText(s, x + bW + 4f, y + bH / 2 + 10f, lp)
        }
    }
}

@Composable
private fun LvbLineChart(data: LvbStatData, modifier: Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val lp = rememberLvbPaint(26f); val lc = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val mx = data.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val pL = chartLeftPadding(mx, lp.textSize); val pR = 8f; val pT = 16f; val pB = 52f
        val cW = size.width - pL - pR; val cH = size.height - pT - pB
        val n = data.labels.size.coerceAtLeast(1)
        val sW = if (n > 1) cW / (n - 1) else cW
        val step = chartLabelStep(sW, lp.textSize)
        drawLvbGrid(pL, pT, cW, cH, mx, lp, textColor)
        val pts = data.labels.indices.map { i ->
            val v = data.values.getOrElse(i) { 0f }
            Offset(pL + if (n == 1) cW / 2 else i * cW / (n - 1), pT + cH - cH * (v / mx))
        }
        for (i in 0 until pts.size - 1) drawLine(lc, pts[i], pts[i + 1], strokeWidth = 3f, cap = StrokeCap.Round)
        pts.forEachIndexed { i, pt ->
            drawCircle(lc, 6f, pt); drawCircle(Color.White, 3f, pt)
            if (i % step == 0) {
                lp.textAlign = Paint.Align.CENTER; lp.color = textColor
                val lbl = fitChartLabel(data.labels[i], minOf(chartLabelWidth(sW, step, lp.textSize), 8 * chartCharWidth(lp.textSize)), lp.textSize)
                drawNativeText(lbl, pt.x, pT + cH + 38f, lp)
            }
        }
        drawLine(Color.Gray, Offset(pL, pT), Offset(pL, pT + cH), 2f)
        drawLine(Color.Gray, Offset(pL, pT + cH), Offset(pL + cW, pT + cH), 2f)
    }
}

@Composable
private fun LvbPieChart(data: LvbStatData, isDoughnut: Boolean, modifier: Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val lp = rememberLvbPaint(26f)
    Canvas(modifier) {
        val total = data.values.sum().takeIf { it > 0f } ?: 1f; val n = data.labels.size
        val lW = size.width * 0.38f; val pAW = size.width - lW
        val diam = minOf(pAW, size.height) * 0.85f
        val cx = pAW / 2; val cy = size.height / 2; val oR = diam / 2; val iR = if (isDoughnut) oR * 0.5f else 0f
        var start = -90f
        data.values.forEachIndexed { i, v ->
            val sweep = 360f * v / total
            drawArc(
                color      = lvbChartColors[i % lvbChartColors.size],
                startAngle = start, sweepAngle = sweep,
                useCenter  = !isDoughnut,
                topLeft    = Offset(cx - oR, cy - oR), size = Size(oR * 2, oR * 2),
                style      = if (isDoughnut) Stroke(width = oR - iR) else Fill,
            )
            start += sweep
        }
        val lX = pAW + 8f; val rH = (size.height / (n + 1)).coerceAtMost(38f); val sY = (size.height - rH * n) / 2
        lp.textAlign = Paint.Align.LEFT
        data.labels.forEachIndexed { i, lbl ->
            val y = sY + i * rH; val v = data.values.getOrElse(i) { 0f }
            val pct = "%.0f%%".format(v / total * 100f); val col = lvbChartColors[i % lvbChartColors.size]
            val dX = lX + 10f; val dY = y + rH / 2
            drawCircle(col, 8f, Offset(dX, dY))
            lp.color = textColor
            val mC = ((lW - 28f) / (lp.textSize * 0.55f)).toInt().coerceAtLeast(3)
            drawNativeText("${if (lbl.length > mC) lbl.take(mC - 1) + "…" else lbl} $pct", dX + 14f, dY + 9f, lp)
        }
    }
}
