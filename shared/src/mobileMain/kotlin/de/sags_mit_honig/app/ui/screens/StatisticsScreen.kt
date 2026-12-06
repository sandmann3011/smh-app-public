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

// â"€â"€â"€ Data â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€

private data class StatisticsData(
    val labels: List<String>,
    val values: List<Float>,
    val total: Float,
    val unit: String,
)

private val chartColors = listOf(
    Color(0xFF4CAF50), Color(0xFF2196F3), Color(0xFFFF9800), Color(0xFFE91E63),
    Color(0xFF9C27B0), Color(0xFF00BCD4), Color(0xFFFF5722), Color(0xFF607D8B),
    Color(0xFF8BC34A), Color(0xFFFFC107), Color(0xFF3F51B5), Color(0xFF009688),
    Color(0xFF795548), Color(0xFF9E9E9E), Color(0xFFCDDC39), Color(0xFF00E5FF),
)

// â"€â"€â"€ Repository â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€

private suspend fun loadStatistics(wert: String, von: String, bis: String, excludeCanceled: Boolean): StatisticsData =
    withContext(Dispatchers.IO) {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = "wert=${URLEncoder.encode(wert, "UTF-8")}&von=$von&bis=$bis&excludeCanceled=${if (excludeCanceled) "1" else "0"}"
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/statistics")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 12000
            readTimeout = 12000
            setRequestProperty("Cookie", cookies)
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            outputStream.write(body.toByteArray())
        }
        val json = JSONObject(conn.inputStream.bufferedReader().readText())
        conn.disconnect()
        val labelsArr = json.getJSONArray("labels")
        val valuesArr = json.getJSONArray("values")
        StatisticsData(
            labels = (0 until labelsArr.length()).map { labelsArr.getString(it) },
            values = (0 until valuesArr.length()).map { valuesArr.getDouble(it).toFloat() },
            total  = json.getDouble("total").toFloat(),
            unit   = json.getString("unit"),
        )
    }

private suspend fun loadAdminErnteStatistics(gruppierung: String, von: String, bis: String): StatisticsData =
    withContext(Dispatchers.IO) {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: ""
        val body = "gruppierung=$gruppierung&von=$von&bis=$bis&admin=1"
        val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/ernte/statistics")
            .openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 12000
            readTimeout = 12000
            setRequestProperty("Cookie", cookies)
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            outputStream.write(body.toByteArray())
        }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val json = try { JSONObject(raw) } catch (e: Exception) { throw Exception("Server: ${raw.take(300)}") }
        val labelsArr = json.getJSONArray("labels")
        val valuesArr = json.getJSONArray("values")
        StatisticsData(
            labels = (0 until labelsArr.length()).map { labelsArr.getString(it) },
            values = (0 until valuesArr.length()).map { valuesArr.getDouble(it).toFloat() },
            total  = json.getDouble("total").toFloat(),
            unit   = json.getString("unit"),
        )
    }

// â"€â"€â"€ Screen â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()
    val today   = LocalDate.now()
    val isoFmt  = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    val dispFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    var chartType                by remember { mutableStateOf("bar") }
    var wert                     by remember { mutableStateOf("Bestellungen") }
    var von                      by remember { mutableStateOf(today.withDayOfYear(1)) }
    var bis                      by remember { mutableStateOf(today) }
    var excludeCanceled          by remember { mutableStateOf(false) }
    var loading                  by remember { mutableStateOf(false) }
    var statsData                by remember { mutableStateOf<StatisticsData?>(null) }
    var error                    by remember { mutableStateOf<String?>(null) }
    var chartTypeExpanded        by remember { mutableStateOf(false) }
    var wertExpanded             by remember { mutableStateOf(false) }
    var ernteGruppierung         by remember { mutableStateOf("nach_imker") }
    var ernteGruppierungExpanded by remember { mutableStateOf(false) }

    val chartTypes = listOf("bar", "horizontalBar", "line", "pie", "doughnut")
    val wertTypes  = listOf(
        "Bestellungen", "Händlerumsätze", "Einzelprodukt", "Entwicklung",
        "App-Sessions", "Top Screens", "Aktive Nutzer", "Nutzung/Uhrzeit", "Top Aktionen",
        "Erntestatistik",
    )
    val wertKeyMap = mapOf(
        "App-Sessions"    to "app_sessions",
        "Top Screens"     to "app_top_screens",
        "Aktive Nutzer"   to "app_active_users",
        "Nutzung/Uhrzeit" to "app_by_hour",
        "Top Aktionen"    to "app_top_actions",
    )
    val defaultChartForWert = mapOf(
        "App-Sessions"    to "bar",
        "Top Screens"     to "horizontalBar",
        "Aktive Nutzer"   to "bar",
        "Nutzung/Uhrzeit" to "bar",
        "Top Aktionen"    to "horizontalBar",
        "Erntestatistik"  to "horizontalBar",
    )
    val ernteGruppierungen = listOf("nach_imker", "nach_stand", "nach_volk", "nach_wassergehalt")
    val ernteGruppierungLabel = mapOf(
        "nach_imker"        to "nach Imker",
        "nach_stand"        to "nach Stand",
        "nach_volk"         to "nach Volk",
        "nach_wassergehalt" to "nach Wassergehalt",
    )

    fun load() {
        scope.launch {
            loading = true; error = null
            try {
                statsData = if (wert == "Erntestatistik") {
                    loadAdminErnteStatistics(ernteGruppierung, isoFmt.format(von), isoFmt.format(bis))
                } else {
                    val key = wertKeyMap[wert] ?: wert
                    loadStatistics(key, isoFmt.format(von), isoFmt.format(bis), excludeCanceled)
                }
            } catch (e: Exception) {
                error = e.message
            }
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

    Scaffold(topBar = { SmhTopBar(title = "Statistiken", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .fillMaxSize(),
        ) {
            // â"€â"€ Row 1: Diagrammtyp + Inhalt â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    ExposedDropdownMenuBox(
                        expanded = chartTypeExpanded,
                        onExpandedChange = { chartTypeExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = chartType,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Diagramm", fontSize = 11.sp) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(chartTypeExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                            singleLine = true,
                        )
                        ExposedDropdownMenu(
                            expanded = chartTypeExpanded,
                            onDismissRequest = { chartTypeExpanded = false },
                        ) {
                            chartTypes.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t) },
                                    onClick = { chartType = t; chartTypeExpanded = false },
                                )
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    ExposedDropdownMenuBox(
                        expanded = wertExpanded,
                        onExpandedChange = { wertExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = wert,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Inhalt", fontSize = 11.sp) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(wertExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                            singleLine = true,
                        )
                        ExposedDropdownMenu(
                            expanded = wertExpanded,
                            onDismissRequest = { wertExpanded = false },
                        ) {
                            wertTypes.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t) },
                                    onClick = {
                                        wert = t
                                        wertExpanded = false
                                        defaultChartForWert[t]?.let { chartType = it }
                                    },
                                )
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
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                        singleLine = true,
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

            Spacer(Modifier.height(6.dp))

            // â"€â"€ Row 2: Von + Bis + Laden â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = dispFmt.format(von),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Von", fontSize = 11.sp) },
                        trailingIcon = {
                            Icon(Icons.Default.CalendarToday, null, Modifier.size(14.dp))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                        singleLine = true,
                        enabled = false,
                        colors = OutlinedTextFieldDefaults.colors(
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
                        value = dispFmt.format(bis),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Bis", fontSize = 11.sp) },
                        trailingIcon = {
                            Icon(Icons.Default.CalendarToday, null, Modifier.size(14.dp))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                        singleLine = true,
                        enabled = false,
                        colors = OutlinedTextFieldDefaults.colors(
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Checkbox(
                    checked         = excludeCanceled,
                    onCheckedChange = { excludeCanceled = it },
                )
                Text(
                    text  = "Stornierte Bestellungen ausschließen",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            // â"€â"€ Summary â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€
            statsData?.let { d ->
                val total = when (d.unit) {
                    "EUR" -> "${"%.2f".format(d.total)} EUR"
                    "kg"  -> "${"%.3f".format(d.total).trimEnd('0').trimEnd('.')} kg"
                    else  -> "${d.total.toInt()} ${d.unit}"
                }
                Text(
                    text  = "Gesamt: $total  ·  ${d.labels.size} Einträge",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
            }

            // â"€â"€ Chart â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    loading -> CircularProgressIndicator()
                    error != null -> Text("Fehler: $error", color = MaterialTheme.colorScheme.error)
                    statsData == null || statsData!!.labels.isEmpty() ->
                        Text("Keine Daten für diesen Zeitraum", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> when (chartType) {
                        "pie"           -> PieChart(statsData!!, isDoughnut = false, Modifier.fillMaxSize())
                        "doughnut"      -> PieChart(statsData!!, isDoughnut = true,  Modifier.fillMaxSize())
                        "horizontalBar" -> HorizontalBarChart(statsData!!, Modifier.fillMaxSize())
                        "line"          -> LineChart(statsData!!, Modifier.fillMaxSize())
                        else            -> BarChart(statsData!!, Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

// â"€â"€â"€ Bar Chart â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€

@Composable
private fun BarChart(data: StatisticsData, modifier: Modifier = Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val labelPaint = rememberPaint(28f)
    val valuePaint = rememberPaint(24f)
    Canvas(modifier) {
        val maxVal = data.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val padL = chartLeftPadding(maxVal, labelPaint.textSize); val padR = 8f; val padT = 12f; val padB = 52f
        val chartW = size.width - padL - padR
        val chartH = size.height - padT - padB
        val n = data.labels.size.coerceAtLeast(1)
        val slotW = chartW / n
        val labelStep = chartLabelStep(slotW, labelPaint.textSize)
        val barW  = slotW * 0.65f

        drawGridAndYAxis(padL, padT, chartW, chartH, maxVal, labelPaint, textColor)

        data.labels.forEachIndexed { i, label ->
            val v = data.values.getOrElse(i) { 0f }
            val barH = chartH * (v / maxVal)
            val x = padL + i * slotW + (slotW - barW) / 2
            val y = padT + chartH - barH
            drawRect(color = chartColors[i % chartColors.size], topLeft = Offset(x, y), size = Size(barW, barH))

            // value on top of bar
            if (v > 0f) {
                valuePaint.textAlign = Paint.Align.CENTER
                valuePaint.color = textColor
                val valLabel = if (data.unit == "EUR") "%.0f".format(v) else v.toInt().toString()
                drawNativeText(valLabel, x + barW / 2, y - 4f, valuePaint)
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

// â"€â"€â"€ Horizontal Bar Chart â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€

@Composable
private fun HorizontalBarChart(data: StatisticsData, modifier: Modifier = Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val labelPaint = rememberPaint(28f)
    Canvas(modifier) {
        val padL = 0f; val padR = 70f; val padT = 8f; val padB = 8f
        val chartW = size.width - padL - padR
        val chartH = size.height - padT - padB
        val n = data.labels.size.coerceAtLeast(1)
        val maxVal = data.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val slotH = chartH / n
        val barH  = slotH * 0.6f
        val rowStep = chartRowStep(slotH, labelPaint.textSize)

        // Label column width
        val labelColW = size.width * 0.35f

        data.labels.forEachIndexed { i, label ->
            val v = data.values.getOrElse(i) { 0f }
            val barW = (chartW - labelColW) * (v / maxVal)
            val x = labelColW
            val y = padT + i * slotH + (slotH - barH) / 2

            // label (bei sehr vielen Zeilen nur jede n-te)
            val showText = i % rowStep == 0
            labelPaint.textAlign = Paint.Align.RIGHT
            labelPaint.color = textColor
            if (showText) drawNativeText(fitChartLabel(label, labelColW - 8f, labelPaint.textSize), x - 6f, y + barH / 2 + 10f, labelPaint)

            // bar
            drawRect(color = chartColors[i % chartColors.size], topLeft = Offset(x, y), size = Size(barW, barH))

            // value
            labelPaint.textAlign = Paint.Align.LEFT
            val valStr = when (data.unit) {
                "EUR" -> "%.0f".format(v)
                "kg"  -> "%.2f".format(v).trimEnd('0').trimEnd('.')
                else  -> v.toInt().toString()
            }
            if (showText) drawNativeText(valStr, x + barW + 4f, y + barH / 2 + 10f, labelPaint)
        }
    }
}

// â"€â"€â"€ Line Chart â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€

@Composable
private fun LineChart(data: StatisticsData, modifier: Modifier = Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val labelPaint = rememberPaint(26f)
    val lineColor = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val maxVal = data.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val padL = chartLeftPadding(maxVal, labelPaint.textSize); val padR = 8f; val padT = 16f; val padB = 52f
        val chartW = size.width - padL - padR
        val chartH = size.height - padT - padB
        val n = data.labels.size.coerceAtLeast(1)
        val slotW = if (n > 1) chartW / (n - 1) else chartW
        val labelStep = chartLabelStep(slotW, labelPaint.textSize)

        drawGridAndYAxis(padL, padT, chartW, chartH, maxVal, labelPaint, textColor)

        val points = data.labels.indices.map { i ->
            val v = data.values.getOrElse(i) { 0f }
            val x = padL + if (n == 1) chartW / 2 else i * chartW / (n - 1)
            val y = padT + chartH - chartH * (v / maxVal)
            Offset(x, y)
        }

        // Lines
        for (i in 0 until points.size - 1) {
            drawLine(lineColor, points[i], points[i + 1], strokeWidth = 3f, cap = StrokeCap.Round)
        }

        // Dots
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

// â"€â"€â"€ Pie / Doughnut Chart â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€

@Composable
private fun PieChart(data: StatisticsData, isDoughnut: Boolean, modifier: Modifier = Modifier) {
    // Beschriftung in Textfarbe des Designs (lesbar in hell und dunkel)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val legendPaint = rememberPaint(26f)
    Canvas(modifier) {
        val total = data.values.sum().takeIf { it > 0f } ?: 1f
        val n = data.labels.size

        // Legend below chart; 2 columns when many entries
        val legendCols = if (n > 8) 2 else 1
        val legendRows = (n + legendCols - 1) / legendCols
        val legendAreaH = (size.height * 0.38f).coerceAtMost(legendRows * 34f + 8f)
        val pieAreaH = size.height - legendAreaH

        val diameter = minOf(size.width, pieAreaH) * 0.82f
        val cx = size.width / 2
        val cy = pieAreaH / 2
        val outerR = diameter / 2
        val innerR = if (isDoughnut) outerR * 0.5f else 0f

        var startAngle = -90f
        data.values.forEachIndexed { i, v ->
            val sweep = 360f * v / total
            val color = chartColors[i % chartColors.size]
            drawArc(
                color      = color,
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter  = !isDoughnut,
                topLeft    = Offset(cx - outerR, cy - outerR),
                size       = Size(outerR * 2, outerR * 2),
                style      = if (isDoughnut) Stroke(width = outerR - innerR) else androidx.compose.ui.graphics.drawscope.Fill,
            )
            startAngle += sweep
        }

        // Legend below pie
        val legendTop = pieAreaH + 4f
        val rowH = (legendAreaH / legendRows).coerceIn(18f, 36f)
        val fontSize = (rowH * 0.52f).coerceIn(16f, 26f)
        legendPaint.textSize = fontSize
        legendPaint.textAlign = Paint.Align.LEFT

        val colW = size.width / legendCols
        data.labels.forEachIndexed { i, label ->
            val col = i % legendCols
            val row = i / legendCols
            val x = col * colW + 8f
            val y = legendTop + row * rowH + rowH / 2

            val v     = data.values.getOrElse(i) { 0f }
            val pct   = "%.0f%%".format(v / total * 100f)
            val color = chartColors[i % chartColors.size]
            val dotR  = (fontSize * 0.38f).coerceAtLeast(5f)

            drawCircle(color, radius = dotR, center = Offset(x + dotR, y))

            legendPaint.color = textColor
            val textX    = x + dotR * 2f + 6f
            val maxChars = ((colW - textX + x) / (fontSize * 0.55f)).toInt().coerceAtLeast(3)
            val shortLabel = if (label.length > maxChars) label.take(maxChars - 1) + "…" else label
            drawNativeText(
                "$shortLabel $pct", textX, y + fontSize * 0.36f, legendPaint
            )
        }
    }
}

// â"€â"€â"€ Helpers â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€â"€

@Composable
private fun rememberPaint(textSizePx: Float) = remember {
    Paint().apply {
        isAntiAlias = true
        textSize    = textSizePx
        typeface    = Typeface.DEFAULT
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGridAndYAxis(
    padL: Float, padT: Float,
    chartW: Float, chartH: Float,
    maxVal: Float,
    paint: Paint,
    textColor: Int,
) {
    val lines = 4
    for (i in 0..lines) {
        val y = padT + chartH - chartH * i / lines
        drawLine(Color.LightGray, Offset(padL, y), Offset(padL + chartW, y), 1f)
        val label = "%.0f".format(maxVal * i / lines)
        paint.textAlign = Paint.Align.RIGHT
        paint.color = textColor
        drawNativeText(label, padL - 4f, y + 9f, paint)
    }
}
