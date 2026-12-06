package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import kotlinx.coroutines.IO
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.utils.CustomerLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.sags_mit_honig.shared.json.JSONObject

data class CustomerSearchResult(
    val id: Int,
    val username: String,
    val email: String,
    val firstname: String,
    val lastname: String,
    val street: String,
    val streetnumber: String,
    val zipCode: String,
    val city: String,
    val telefon: String,
    val userRights: String,
    val customerNumber: String,
)

@Composable
fun CustomerSearchNativeScreen(
    onBack: () -> Unit,
    onCustomerLoaded: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<CustomerSearchResult>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loadingId by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        scope.launch {
            isLoading = true
            errorMsg = null
            results = emptyList()
            try {
                val encoded = URLEncoder.encode(q, "UTF-8")
                val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                val conn = URL("https://www.sags-mit-honig.de/index.php/smh-app/customer/search?q=$encoded")
                    .openConnection() as HttpURLConnection
                conn.apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                    if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                }
                val body = withContext(Dispatchers.IO) {
                    val code = conn.responseCode
                    val text = if (code == 200) conn.inputStream.bufferedReader().readText()
                    else conn.errorStream?.bufferedReader()?.readText() ?: ""
                    conn.disconnect()
                    text
                }
                val json = JSONObject(body)
                if (json.optBoolean("success")) {
                    val arr = json.getJSONArray("results")
                    val list = mutableListOf<CustomerSearchResult>()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        list.add(CustomerSearchResult(
                            id             = o.optInt("id"),
                            username       = o.optString("username"),
                            email          = o.optString("email"),
                            firstname      = o.optString("firstname"),
                            lastname       = o.optString("lastname"),
                            street         = o.optString("street"),
                            streetnumber   = o.optString("streetnumber"),
                            zipCode        = o.optString("zipCode"),
                            city           = o.optString("city"),
                            telefon        = o.optString("telefon"),
                            userRights     = o.optString("userRights"),
                            customerNumber = o.optString("customerNumber"),
                        ))
                    }
                    results = list
                    if (list.isEmpty()) errorMsg = "Keine Treffer"
                } else {
                    errorMsg = json.optString("error", "Fehler bei der Suche")
                }
            } catch (e: Exception) {
                errorMsg = "Verbindungsfehler: ${e.message}"
            }
            isLoading = false
        }
    }

    Scaffold(
        topBar = {
            SmhTopBar(
                title            = "Kunden suchen",
                canNavigateBack  = true,
                onNavigateBack   = onBack,
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
        ) {
            OutlinedTextField(
                value         = query,
                onValueChange = { query = it },
                label         = { Text("Name, E-Mail, PLZ, Telefon …") },
                modifier      = Modifier.fillMaxWidth(),
                singleLine    = true,
                trailingIcon  = {
                    IconButton(onClick = { search() }) {
                        Icon(Icons.Default.Search, contentDescription = "Suchen")
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
            )

            Spacer(Modifier.height(12.dp))

            if (isLoading) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            errorMsg?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(results, key = { it.id }) { r ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = loadingId == null) {
                                scope.launch {
                                    loadingId = r.id
                                    val ok = CustomerLoader.loadById(r.id)
                                    loadingId = null
                                    if (ok) onCustomerLoaded()
                                    else errorMsg = "Kunde konnte nicht geladen werden"
                                }
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = if (loadingId == r.id)
                                MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surface,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text       = "${r.lastname}, ${r.firstname}",
                                style      = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text  = r.customerNumber,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (r.email.isNotEmpty()) {
                                Text(r.email, style = MaterialTheme.typography.bodySmall)
                            }
                            val adresse = listOf(
                                r.street + " " + r.streetnumber,
                                r.zipCode + " " + r.city
                            ).filter { it.isNotBlank() }
                            if (adresse.isNotEmpty()) {
                                Text(adresse.joinToString(", "), style = MaterialTheme.typography.bodySmall)
                            }
                            if (r.telefon.isNotEmpty()) {
                                Text(r.telefon, style = MaterialTheme.typography.bodySmall)
                            }
                            if (r.userRights == "DEALER" || r.userRights == "ADMIN") {
                                Text(
                                    text  = r.userRights,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
