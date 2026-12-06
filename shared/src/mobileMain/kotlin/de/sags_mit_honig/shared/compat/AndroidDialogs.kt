package de.sags_mit_honig.shared.compat

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog as M3DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Nachbildung von android.app.DatePickerDialog: show() öffnet den Material3-
 * Datumsdialog über [CompatDialogHost]. Wie bei Android ist [month] 0-basiert.
 */
class DatePickerDialog(
    context: Context?,
    private val listener: (view: Any?, year: Int, month: Int, dayOfMonth: Int) -> Unit,
    private val year: Int,
    private val month: Int,
    private val dayOfMonth: Int,
) {
    fun show() { CompatDialogs.pendingDate = this }

    internal val initialMillis: Long get() = LocalDate.of(year, month + 1, dayOfMonth).toPickerMillis()
    internal fun deliver(y: Int, m0: Int, d: Int) = listener(null, y, m0, d)
}

internal object CompatDialogs {
    var pendingDate by mutableStateOf<DatePickerDialog?>(null)
}

/** Muss einmal an der Wurzel der App eingebunden sein (Android: MainActivity, iOS: SmhApp). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalTime::class)
@Composable
fun CompatDialogHost() {
    val dialog = CompatDialogs.pendingDate ?: return
    val state = rememberDatePickerState(initialSelectedDateMillis = dialog.initialMillis)
    M3DatePickerDialog(
        onDismissRequest = { CompatDialogs.pendingDate = null },
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { ms ->
                    val date = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.UTC).date
                    dialog.deliver(date.year, date.month.number - 1, date.day)
                }
                CompatDialogs.pendingDate = null
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { CompatDialogs.pendingDate = null }) { Text("Abbrechen") } },
    ) { DatePicker(state = state) }
}
