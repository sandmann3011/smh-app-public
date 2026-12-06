package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.CustomerLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

@Composable
fun CustomerCreateNativeScreen(
    onBack: () -> Unit,
    onCustomerCreated: () -> Unit,
) {
    var firstname    by remember { mutableStateOf("") }
    var lastname     by remember { mutableStateOf("") }
    var email        by remember { mutableStateOf("") }
    var username     by remember { mutableStateOf("") }
    var street       by remember { mutableStateOf("") }
    var streetnumber by remember { mutableStateOf("") }
    var zipcode      by remember { mutableStateOf("") }
    var city         by remember { mutableStateOf("") }
    var telefon      by remember { mutableStateOf("") }
    var infomail     by remember { mutableStateOf(false) }

    var isSaving  by remember { mutableStateOf(false) }
    var errors    by remember { mutableStateOf<List<String>>(emptyList()) }
    var successMsg by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    fun save() {
        scope.launch {
            isSaving = true
            errors = emptyList()
            successMsg = null
            try {
                val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                val body = JSONObject().apply {
                    put("firstname",    firstname.trim())
                    put("lastname",     lastname.trim())
                    put("email",        email.trim())
                    put("username",     username.trim())
                    put("street",       street.trim())
                    put("streetnumber", streetnumber.trim())
                    put("zipcode",      zipcode.trim())
                    put("city",         city.trim())
                    put("telefon",      telefon.trim())
                    put("infomail",     infomail)
                }.toString().toByteArray()

                val conn = withContext(Dispatchers.IO) {
                    URL("https://www.sags-mit-honig.de/index.php/smh-app/customer/create")
                        .openConnection() as HttpURLConnection
                }
                conn.apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                    if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                }
                val responseText = withContext(Dispatchers.IO) {
                    conn.outputStream.write(body)
                    val code = conn.responseCode
                    val text = if (code == 200) conn.inputStream.bufferedReader().readText()
                    else conn.errorStream?.bufferedReader()?.readText() ?: ""
                    conn.disconnect()
                    text
                }

                val json = JSONObject(responseText)
                if (json.optBoolean("success")) {
                    val customerId = json.optInt("customerId")
                    val ok = CustomerLoader.loadById(customerId)
                    if (ok) onCustomerCreated()
                    else successMsg = "Kunde angelegt (ID $customerId), konnte aber nicht geladen werden."
                } else {
                    val arr = json.optJSONArray("errors")
                    val list = mutableListOf<String>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) list.add(arr.getString(i))
                    } else {
                        list.add(json.optString("error", "Unbekannter Fehler"))
                    }
                    errors = list
                }
            } catch (e: Exception) {
                errors = listOf("Verbindungsfehler: ${e.message}")
            }
            isSaving = false
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title           = "Kunden anlegen",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (errors.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        errors.forEach { Text(it, color = MaterialTheme.colorScheme.onErrorContainer) }
                    }
                }
            }
            successMsg?.let {
                Text(it, color = MaterialTheme.colorScheme.primary)
            }

            Text("Pflichtfelder", style = MaterialTheme.typography.labelMedium)

            OutlinedTextField(
                value = lastname, onValueChange = { lastname = it },
                label = { Text("Nachname *") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = firstname, onValueChange = { firstname = it },
                label = { Text("Vorname *") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text("Kontakt", style = MaterialTheme.typography.labelMedium)

            OutlinedTextField(
                value = email, onValueChange = { email = it },
                label = { Text("E-Mail") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = telefon, onValueChange = { telefon = it },
                label = { Text("Telefon") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text("Adresse", style = MaterialTheme.typography.labelMedium)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = street, onValueChange = { street = it },
                    label = { Text("Straße") },
                    modifier = Modifier.weight(3f), singleLine = true,
                )
                OutlinedTextField(
                    value = streetnumber, onValueChange = { streetnumber = it },
                    label = { Text("Nr.") },
                    modifier = Modifier.weight(1f), singleLine = true,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = zipcode, onValueChange = { zipcode = it },
                    label = { Text("PLZ") },
                    modifier = Modifier.weight(1f), singleLine = true,
                )
                OutlinedTextField(
                    value = city, onValueChange = { city = it },
                    label = { Text("Ort") },
                    modifier = Modifier.weight(2f), singleLine = true,
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text("Erweitert", style = MaterialTheme.typography.labelMedium)

            OutlinedTextField(
                value = username, onValueChange = { username = it },
                label = { Text("Benutzername (leer = autom.)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )

            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(checked = infomail, onCheckedChange = { infomail = it })
                Text("Aktivierungsmail senden", modifier = Modifier.padding(start = 4.dp))
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick  = { save() },
                enabled  = !isSaving && lastname.isNotBlank() && firstname.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("Kunden anlegen")
            }
        }
    }
}
