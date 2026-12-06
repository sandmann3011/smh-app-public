package de.sags_mit_honig.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.utils.LocationFilter
import de.sags_mit_honig.shared.location.rememberLocationProvider
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationFilterSheet(
    current: LocationFilter?,
    userDefaultPlz: String,
    onApply: (LocationFilter?) -> Unit,
    onDismiss: () -> Unit,
) {
    val locationProvider = rememberLocationProvider()
    val scope = rememberCoroutineScope()

    var plz by remember { mutableStateOf(current?.plz ?: userDefaultPlz) }
    var selectedRadius by remember { mutableIntStateOf(current?.radiusKm ?: 10) }
    var gpsLat by remember { mutableStateOf(current?.lat) }
    var gpsLng by remember { mutableStateOf(current?.lng) }
    var gpsLabel by remember { mutableStateOf(if (current?.lat != null) "Standort ermittelt" else "") }
    var gpsLoading by remember { mutableStateOf(false) }

    fun requestGps() {
        gpsLoading = true
        scope.launch {
            locationProvider.currentLocation()?.let { (lat, lng) ->
                gpsLat = lat; gpsLng = lng; gpsLabel = "Standort ermittelt"; plz = ""
            }
            gpsLoading = false
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Umkreisfilter für Barzahlung", style = MaterialTheme.typography.titleMedium)
            Text(
                "Barzahlung wird nur angeboten, wenn der Imker im gewählten Umkreis liegt.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = plz,
                onValueChange = { plz = it.filter { c -> c.isDigit() }.take(5); gpsLat = null; gpsLng = null; gpsLabel = "" },
                label = { Text("Postleitzahl") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("oder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(
                    onClick = ::requestGps,
                    enabled = !gpsLoading,
                    modifier = Modifier.weight(1f),
                ) {
                    if (gpsLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Outlined.GpsFixed, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (gpsLabel.isNotEmpty()) gpsLabel else "Aktuellen Standort verwenden")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Umkreis", style = MaterialTheme.typography.labelMedium)
                Text("$selectedRadius km", style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            }
            Slider(
                value = selectedRadius.toFloat(),
                onValueChange = { selectedRadius = it.toInt() },
                valueRange = 0f..25f,
                steps = 24,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (current != null) {
                    OutlinedButton(
                        onClick = { onApply(null) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Filter aufheben") }
                }
                Button(
                    onClick = {
                        val filter = when {
                            gpsLat != null && gpsLng != null ->
                                LocationFilter(lat = gpsLat, lng = gpsLng, radiusKm = selectedRadius)
                            plz.length == 5 ->
                                LocationFilter(plz = plz, radiusKm = selectedRadius)
                            else -> null
                        }
                        onApply(filter)
                    },
                    enabled = plz.length == 5 || (gpsLat != null && gpsLng != null),
                    modifier = Modifier.weight(1f),
                ) { Text("Anwenden") }
            }
        }
    }
}
