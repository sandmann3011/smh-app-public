package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

private data class MyStatisticsData(
    val labels: List<String>,
    val values: List<Float>,
    val total: Float,
    val unit: String,
)

private suspend fun loadMyStatistics(wert: String, von: String, bis: String, includeCanceled: Boolean, gruppierung: String = "gesamt"): MyStatisticsData =
    withContext(Dispatchers.IO) {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = "wert=${URLEncoder.encode(wert, "UTF-8")}&von=$von&bis=$bis&includeCanceled=${if (includeCanceled) "1" else "0"}&gruppierung=$gruppierung"
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/mystatistics")
            .openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 12000
        conn.readTimeout = 12000
        conn.setRequestProperty("Cookie", cookies)
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        conn.outputStream.write(body.toByteArray())
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val jsonStart = raw.indexOf("{\"")
        val jsonStr = if (jsonStart >= 0) raw.substring(jsonStart) else raw
        val json = try {
            JSONObject(jsonStr)
        } catch (e: Exception) {
            throw Exception("Server: ${raw.take(300)}")
        }
        val labelsArr = json.getJSONArray("labels")
        val valuesArr = json.getJSONArray("values")
        MyStatisticsData(
            labels = (0 until labelsArr.length()).map { labelsArr.getString(it) },
            values = (0 until valuesArr.length()).map { valuesArr.getDouble(it).toFloat() },
            total  = json.getDouble("total").toFloat(),
            unit   = json.getString("unit"),
        )
    }

private suspend fun loadErnteStatistics(gruppierung: String, von: String, bis: String): MyStatisticsData =
    withContext(Dispatchers.IO) {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = "gruppierung=$gruppierung&von=$von&bis=$bis"
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/ernte/statistics")
            .openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 12000
        conn.readTimeout = 12000
        conn.setRequestProperty("Cookie", cookies)
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        conn.outputStream.write(body.toByteArray())
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = try { JSONObject(raw) } catch (e: Exception) { throw Exception("Server: ${raw.take(300)}") }
        val labelsArr = json.getJSONArray("labels")
        val valuesArr = json.getJSONArray("values")
        MyStatisticsData(
            labels = (0 until labelsArr.length()).map { labelsArr.getString(it) },
            values = (0 until valuesArr.length()).map { valuesArr.getDouble(it).toFloat() },
            total  = json.getDouble("total").toFloat(),
            unit   = json.getString("unit"),
        )
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyStatisticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()
    val today   = LocalDate.now()
    val isoFmt  = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    val dispFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    var chartType              by remember { mutableStateOf("bar") }
    var wert                   by remember { mutableStateOf("Bestellungen") }
    var von                    by remember { mutableStateOf(today.withDayOfYear(1)) }
    var bis                    by remember { mutableStateOf(today) }
    val includeCanceled        = false
    var loading                by remember { mutableStateOf(false) }
    var statsData              by remember { mutableStateOf<MyStatisticsData?>(null) }
    var error                  by remember { mutableStateOf<String?>(null) }
    var chartTypeExpanded      by remember { mutableStateOf(false) }
    var wertExpanded           by remember { mutableStateOf(false) }
    var ernteGruppierung         by remember { mutableStateOf("nach_stand") }
    var ernteGruppierungExpanded by remember { mutableStateOf(false) }
    var bestellGruppierung         by remember { mutableStateOf("gesamt") }
    var bestellGruppierungExpanded by remember { mutableStateOf(false) }

    val chartTypes = listOf("bar", "horizontalBar", "line", "pie", "doughnut")
    val wertTypes  = listOf("Bestellungen", "Umsätze", "Produkte", "Kunden", "Entwicklung", "Erntestatistik")
    val defaultChartForWert = mapOf(
        "Bestellungen"   to "bar",
        "Umsätze"        to "bar",
        "Produkte"       to "horizontalBar",
        "Kunden"         to "horizontalBar",
        "Entwicklung"    to "line",
        "Erntestatistik" to "horizontalBar",
    )
    val ernteGruppierungen = listOf("nach_stand", "nach_volk", "nach_wassergehalt", "nach_jahr", "nach_jahr_stand")
    val ernteGruppierungLabel = mapOf(
        "nach_stand"        to "nach Stand",
        "nach_volk"         to "nach Volk",
        "nach_wassergehalt" to "nach Wassergehalt",
        "nach_jahr"         to "nach Jahr",
        "nach_jahr_stand"   to "nach Jahr & Stand",
    )
    val bestellGruppierungen = listOf("gesamt", "nach_jahr", "nach_monat_aktuell", "monatsvgl_vorjahr")
    val bestellGruppierungLabel = mapOf(
        "gesamt"             to "Gesamt",
        "nach_jahr"          to "nach Jahr",
        "nach_monat_aktuell" to "Monate (aktuelles Jahr)",
        "monatsvgl_vorjahr"  to "Monatsvergleich mit Vorjahr",
    )

    fun load() {
        scope.launch {
            loading = true; error = null
            try {
                statsData = when (wert) {
                    "Erntestatistik" -> loadErnteStatistics(ernteGruppierung, isoFmt.format(von), isoFmt.format(bis))
                    "Bestellungen"   -> loadMyStatistics(wert, isoFmt.format(von), isoFmt.format(bis), includeCanceled, bestellGruppierung)
                    else             -> loadMyStatistics(wert, isoFmt.format(von), isoFmt.format(bis), includeCanceled)
                }
            } catch (e: Exception) { error = e.message }
            loading = false
        }
    }

    fun showDatePicker(initial: LocalDate, onPick: (LocalDate) -> Unit) {
        val cal = Calendar.getInstance().apply {
            set(initial.year, initial.monthValue - 1, initial.dayOfMonth)
        }
        DatePickerDialog(
            context,
            { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) },
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH),
        ).show()
    }

    LaunchedEffect(Unit) { load() }

    Scaffold(topBar = { SmhTopBar(title = "Meine Statistiken", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .fillMaxSize(),
        ) {
            // â"€â"€ Diagrammtyp + Inhalt â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    ExposedDropdownMenuBox(chartTypeExpanded, { chartTypeExpanded = it }) {
                        OutlinedTextField(
                            value = chartType, onValueChange = {}, readOnly = true,
                            label = { Text("Diagramm", fontSize = 11.sp) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(chartTypeExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            textStyle = LocalTextStyle.current.copy(fontSize = 13.sp), singleLine = true,
                        )
                        ExposedDropdownMenu(chartTypeExpanded, { chartTypeExpanded = false }) {
                            chartTypes.forEach { t ->
                                DropdownMenuItem(text = { Text(t) }, onClick = { chartType = t; chartTypeExpanded = false })
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    ExposedDropdownMenuBox(wertExpanded, { wertExpanded = it }) {
                        OutlinedTextField(
                            value = wert, onValueChange = {}, readOnly = true,
                            label = { Text("Inhalt", fontSize = 11.sp) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(wertExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            textStyle = LocalTextStyle.current.copy(fontSize = 13.sp), singleLine = true,
                        )
                        ExposedDropdownMenu(wertExpanded, { wertExpanded = false }) {
                            wertTypes.forEach { t ->
                                DropdownMenuItem(text = { Text(t) }, onClick = {
                                    wert = t; wertExpanded = false
                                    defaultChartForWert[t]?.let { chartType = it }
                                })
                            }
                        }
                    }
                }
            }

            if (wert == "Erntestatistik") {
                Spacer(Modifier.height(6.dp))
                ExposedDropdownMenuBox(ernteGruppierungExpanded, { ernteGruppierungExpanded = it }) {
                    OutlinedTextField(
                        value = ernteGruppierungLabel[ernteGruppierung] ?: ernteGruppierung,
                        onValueChange = {}, readOnly = true,
                        label = { Text("Gruppierung", fontSize = 11.sp) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(ernteGruppierungExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp), singleLine = true,
                    )
                    ExposedDropdownMenu(ernteGruppierungExpanded, { ernteGruppierungExpanded = false }) {
                        ernteGruppierungen.forEach { g ->
                            DropdownMenuItem(
                                text = { Text(ernteGruppierungLabel[g] ?: g) },
                                onClick = { ernteGruppierung = g; ernteGruppierungExpanded = false },
                            )
                        }
                    }
                }
            }

            if (wert == "Bestellungen") {
                Spacer(Modifier.height(6.dp))
                ExposedDropdownMenuBox(bestellGruppierungExpanded, { bestellGruppierungExpanded = it }) {
                    OutlinedTextField(
                        value = bestellGruppierungLabel[bestellGruppierung] ?: bestellGruppierung,
                        onValueChange = {}, readOnly = true,
                        label = { Text("Gruppierung", fontSize = 11.sp) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(bestellGruppierungExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp), singleLine = true,
                    )
                    ExposedDropdownMenu(bestellGruppierungExpanded, { bestellGruppierungExpanded = false }) {
                        bestellGruppierungen.forEach { g ->
                            DropdownMenuItem(
                                text = { Text(bestellGruppierungLabel[g] ?: g) },
                                onClick = { bestellGruppierung = g; bestellGruppierungExpanded = false; load() },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // â"€â"€ Von + Bis + Laden â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = dispFmt.format(von), onValueChange = {}, readOnly = true,
                        label = { Text("Von", fontSize = 11.sp) },
                        trailingIcon = { Icon(Icons.Default.CalendarToday, null, Modifier.size(14.dp)) },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp), singleLine = true, enabled = false,
                        colors = OutlinedTextFieldDefaults.colors(
                            disabledTextColor = MaterialTheme.colorScheme.onSurface,
                            disabledBorderColor = MaterialTheme.colorScheme.outline,
                            disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                    Box(Modifier.matchParentSize().clickable { showDatePicker(von) { von = it } })
                }
                Box(Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = dispFmt.format(bis), onValueChange = {}, readOnly = true,
                        label = { Text("Bis", fontSize = 11.sp) },
                        trailingIcon = { Icon(Icons.Default.CalendarToday, null, Modifier.size(14.dp)) },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp), singleLine = true, enabled = false,
                        colors = OutlinedTextFieldDefaults.colors(
                            disabledTextColor = MaterialTheme.colorScheme.onSurface,
                            disabledBorderColor = MaterialTheme.colorScheme.outline,
                            disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                    Box(Modifier.matchParentSize().clickable { showDatePicker(bis) { bis = it } })
                }
                IconButton(onClick = { load() }, enabled = !loading, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.Refresh, "Laden", Modifier.size(22.dp))
                }
            }

            // Summary
            statsData?.let { d ->
                val total = when (d.unit) {
                    "EUR" -> "${"%.2f".format(d.total)} EUR"
                    "kg"  -> "${"%.1f".format(d.total)} kg"
                    else  -> "${d.total.toInt()} ${d.unit}"
                }
                Text(
                    text = "Gesamt: $total  ·  ${d.labels.size} Einträge",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
            }

            // â"€â"€ Chart â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    loading    -> CircularProgressIndicator()
                    error != null -> Text("Fehler: $error", color = MaterialTheme.colorScheme.error)
                    statsData == null || statsData!!.labels.isEmpty() ->
                        Text("Keine Daten für diesen Zeitraum", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> when (chartType) {
                        "pie"           -> MyPieChart(statsData!!, isDoughnut = false, Modifier.fillMaxSize())
                        "doughnut"      -> MyPieChart(statsData!!, isDoughnut = true,  Modifier.fillMaxSize())
                        "horizontalBar" -> MyHorizontalBarChart(statsData!!, Modifier.fillMaxSize())
                        "line"          -> MyLineChart(statsData!!, Modifier.fillMaxSize())
                        else            -> MyBarChart(statsData!!, Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

// â"€â"€â"€ Chart-Composables (eigenständige Kopien ohne Namenskonflikt) â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€

private val myChartColors = listOf(
    Color(0xFF4CAF50), Color(0xFF2196F3), Color(0xFFFF9800), Color(0xFFE91E63),
    Color(0xFF9C27B0), Color(0xFF00BCD4), Color(0xFFFF5722), Color(0xFF607D8B),
    Color(0xFF8BC34A), Color(0xFFFFC107), Color(0xFF3F51B5), Color(0xFF009688),
    Color(0xFF795548), Color(0xFF9E9E9E), Color(0xFFCDDC39), Color(0xFF00E5FF),
)

@Composable
private fun rememberMyPaint(textSizePx: Float) = remember {
    Paint().apply { isAntiAlias = true; textSize = textSizePx; typeface = Typeface.DEFAULT }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMyGridAndYAxis(
    padL: Float, padT: Float, chartW: Float, chartH: Float, maxVal: Float, paint: Paint,
    textColor: Int,
) {
    for (i in 0..4) {
        val y = padT + chartH - chartH * i / 4
        drawLine(Color.LightGray, Offset(padL, y), Offset(padL + chartW, y), 1f)
        val label = "%.0f".format(maxVal * i / 4)
        paint.textAlign = Paint.Align.RIGHT
        paint.color = textColor
        drawNativeText(label, padL - 4f, y + 9f, paint)
    }
}

@Composable
private fun MyBarChart(data: MyStatisticsData, modifier: Modifier = Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val labelPaint = rememberMyPaint(28f)
    val valuePaint = rememberMyPaint(24f)
    Canvas(modifier) {
        val maxVal = data.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val padL = chartLeftPadding(maxVal, labelPaint.textSize); val padR = 8f; val padT = 12f; val padB = 52f
        val chartW = size.width - padL - padR
        val chartH = size.height - padT - padB
        val n = data.labels.size.coerceAtLeast(1)
        val slotW = chartW / n
        val labelStep = chartLabelStep(slotW, labelPaint.textSize)
        val barW  = slotW * 0.65f
        drawMyGridAndYAxis(padL, padT, chartW, chartH, maxVal, labelPaint, textColor)
        data.labels.forEachIndexed { i, label ->
            val v = data.values.getOrElse(i) { 0f }
            val barH = chartH * (v / maxVal)
            val x = padL + i * slotW + (slotW - barW) / 2
            val y = padT + chartH - barH
            drawRect(color = myChartColors[i % myChartColors.size], topLeft = Offset(x, y), size = Size(barW, barH))
            if (v > 0f) {
                valuePaint.textAlign = Paint.Align.CENTER
                valuePaint.color = textColor
                drawNativeText(
                    if (data.unit == "EUR") "%.0f".format(v) else "%.1f".format(v), x + barW / 2, y - 4f, valuePaint)
            }
            // x label – bei vielen Balken nur jede n-te, damit nichts überlappt
            if (i % labelStep == 0) {
                labelPaint.textAlign = Paint.Align.CENTER
                labelPaint.color = textColor
                val display = fitChartLabel(label, chartLabelWidth(slotW, labelStep, labelPaint.textSize), labelPaint.textSize)
                drawNativeText(display, x + barW / 2, padT + chartH + 38f, labelPaint)
            }
        }
        drawLine(Color.Gray, Offset(padL, padT), Offset(padL, padT + chartH), 2f)
        drawLine(Color.Gray, Offset(padL, padT + chartH), Offset(padL + chartW, padT + chartH), 2f)
    }
}

@Composable
private fun MyHorizontalBarChart(data: MyStatisticsData, modifier: Modifier = Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val labelPaint = rememberMyPaint(28f)
    Canvas(modifier) {
        val padR = 70f; val padT = 8f; val padB = 8f
        val chartW = size.width - padR
        val chartH = size.height - padT - padB
        val n = data.labels.size.coerceAtLeast(1)
        val maxVal = data.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val slotH = chartH / n
        val barH  = slotH * 0.6f
        val labelColW = size.width * 0.35f
        val rowStep = chartRowStep(slotH, labelPaint.textSize)
        data.labels.forEachIndexed { i, label ->
            val v = data.values.getOrElse(i) { 0f }
            val barW = (chartW - labelColW) * (v / maxVal)
            val x = labelColW
            val y = padT + i * slotH + (slotH - barH) / 2
            // Beschriftung (bei sehr vielen Zeilen nur jede n-te)
            val showText = i % rowStep == 0
            labelPaint.textAlign = Paint.Align.RIGHT
            labelPaint.color = textColor
            if (showText) drawNativeText(
                fitChartLabel(label, labelColW - 8f, labelPaint.textSize), x - 6f, y + barH / 2 + 10f, labelPaint)
            drawRect(color = myChartColors[i % myChartColors.size], topLeft = Offset(x, y), size = Size(barW, barH))
            labelPaint.textAlign = Paint.Align.LEFT
            val hValStr = when (data.unit) {
                "EUR" -> "%.0f".format(v)
                "kg"  -> "%.1f".format(v)
                else  -> "%.1f".format(v)
            }
            if (showText) drawNativeText(hValStr, x + barW + 4f, y + barH / 2 + 10f, labelPaint)
        }
    }
}

@Composable
private fun MyLineChart(data: MyStatisticsData, modifier: Modifier = Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val labelPaint = rememberMyPaint(26f)
    val lineColor  = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val maxVal = data.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val padL = chartLeftPadding(maxVal, labelPaint.textSize); val padR = 8f; val padT = 16f; val padB = 52f
        val chartW = size.width - padL - padR
        val chartH = size.height - padT - padB
        val n = data.labels.size.coerceAtLeast(1)
        val slotW = if (n > 1) chartW / (n - 1) else chartW
        val labelStep = chartLabelStep(slotW, labelPaint.textSize)
        drawMyGridAndYAxis(padL, padT, chartW, chartH, maxVal, labelPaint, textColor)
        val points = data.labels.indices.map { i ->
            val v = data.values.getOrElse(i) { 0f }
            Offset(padL + if (n == 1) chartW / 2 else i * chartW / (n - 1),
                   padT + chartH - chartH * (v / maxVal))
        }
        for (i in 0 until points.size - 1)
            drawLine(lineColor, points[i], points[i + 1], strokeWidth = 3f, cap = StrokeCap.Round)
        points.forEachIndexed { i, pt ->
            drawCircle(lineColor, radius = 6f, center = pt)
            drawCircle(Color.White, radius = 3f, center = pt)
            if (i % labelStep == 0) {
                labelPaint.textAlign = Paint.Align.CENTER
                labelPaint.color = textColor
                val display = fitChartLabel(data.labels[i], minOf(chartLabelWidth(slotW, labelStep, labelPaint.textSize), 8 * chartCharWidth(labelPaint.textSize)), labelPaint.textSize)
                drawNativeText(display, pt.x, padT + chartH + 38f, labelPaint)
            }
        }
        drawLine(Color.Gray, Offset(padL, padT), Offset(padL, padT + chartH), 2f)
        drawLine(Color.Gray, Offset(padL, padT + chartH), Offset(padL + chartW, padT + chartH), 2f)
    }
}

@Composable
private fun MyPieChart(data: MyStatisticsData, isDoughnut: Boolean, modifier: Modifier = Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val legendPaint = rememberMyPaint(26f)
    Canvas(modifier) {
        val total = data.values.sum().takeIf { it > 0f } ?: 1f
        val n = data.labels.size
        val legendW  = size.width * 0.38f
        val pieAreaW = size.width - legendW
        val diameter = minOf(pieAreaW, size.height) * 0.85f
        val cx = pieAreaW / 2; val cy = size.height / 2
        val outerR = diameter / 2
        val innerR = if (isDoughnut) outerR * 0.5f else 0f
        var startAngle = -90f
        data.values.forEachIndexed { i, v ->
            val sweep = 360f * v / total
            drawArc(
                color = myChartColors[i % myChartColors.size], startAngle = startAngle, sweepAngle = sweep,
                useCenter = !isDoughnut, topLeft = Offset(cx - outerR, cy - outerR), size = Size(outerR * 2, outerR * 2),
                style = if (isDoughnut) Stroke(width = outerR - innerR) else androidx.compose.ui.graphics.drawscope.Fill,
            )
            startAngle += sweep
        }
        val legendX = pieAreaW + 8f
        val rowH    = (size.height / (n + 1)).coerceAtMost(38f)
        val startY  = (size.height - rowH * n) / 2
        legendPaint.textAlign = Paint.Align.LEFT
        data.labels.forEachIndexed { i, label ->
            val y     = startY + i * rowH
            val v     = data.values.getOrElse(i) { 0f }
            val pct   = "%.0f%%".format(v / total * 100f)
            val color = myChartColors[i % myChartColors.size]
            val dotX  = legendX + 10f; val dotY = y + rowH / 2
            drawCircle(color, radius = 8f, center = Offset(dotX, dotY))
            legendPaint.color = textColor
            val maxC = ((legendW - 28f) / (legendPaint.textSize * 0.55f)).toInt().coerceAtLeast(3)
            drawNativeText(
                "${if (label.length > maxC) label.take(maxC - 1) + "…" else label} $pct", dotX + 14f, dotY + 9f, legendPaint)
        }
    }
}
