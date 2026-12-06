package de.sags_mit_honig.app.ui.screens

import de.sags_mit_honig.shared.compat.*
import de.sags_mit_honig.shared.decodeImageBitmap
import de.sags_mit_honig.shared.media.PickedImage
import de.sags_mit_honig.shared.media.rememberImagePicker
import de.sags_mit_honig.shared.media.rotateImageBytes
import de.sags_mit_honig.shared.ui.LocalAppActions
import de.sags_mit_honig.shared.web.LocalPlatformScreens
import kotlinx.coroutines.IO
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.ui.components.NetworkImage
import de.sags_mit_honig.app.ui.components.SmhTopBar
import de.sags_mit_honig.app.ui.components.clearProfilePictureCache
import de.sags_mit_honig.app.utils.SepaValidator
import de.sags_mit_honig.app.utils.UserDetailRepository
import de.sags_mit_honig.app.utils.UserDetailResult
import de.sags_mit_honig.app.utils.UserSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val BASE = "https://www.sags-mit-honig.de/index.php"

private suspend fun loadPortalParams(vararg keys: String): Map<String, String> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
        val ks = keys.joinToString(",")
        val conn = URL("$BASE/smh-app/portal/params?keys=$ks").openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 8_000; readTimeout = 8_000; setRequestProperty("Cookie", cookies) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val obj = de.sags_mit_honig.shared.json.JSONObject(raw).optJSONObject("params") ?: return@withContext emptyMap()
        keys.associateWith { obj.optString(it, "") }
    } catch (e: Exception) { emptyMap() }
}

private suspend fun postForm(path: String, params: Map<String, String>): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val body = params.entries.joinToString("&") { "${URLEncoder.encode(it.key,"UTF-8")}=${URLEncoder.encode(it.value,"UTF-8")}" }
        val conn = URL("$BASE$path").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body.toByteArray()) }
        val code = conn.responseCode; conn.disconnect()
        code in 200..399
    } catch (e: Exception) { false }
}

private suspend fun postJson(path: String, body: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val conn = URL("$BASE$path").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        conn.outputStream.use { it.write(body.toByteArray()) }
        val code = conn.responseCode; conn.disconnect()
        code in 200..399
    } catch (e: Exception) { false }
}

private suspend fun hideDeliveryAddress(id: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val conn = URL("$BASE/smh-app/deliveryAddress/delete/$id").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"; instanceFollowRedirects = false
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        val code = conn.responseCode; conn.disconnect()
        code == 200
    } catch (e: Exception) { false }
}

// ── Mein Konto ──────────────────────────────────────────────────────────────

@Composable
fun MyAccountNativeScreen(
    onBack: () -> Unit,
    onLogout: () -> Unit = {},
    onChangeEmail: () -> Unit = {},
    onChangePassword: () -> Unit = {},
    onDeleteAccount: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var userId by remember { mutableStateOf(0) }
    var reloadKey by remember { mutableStateOf(0) }

    var firstname by remember { mutableStateOf("") }
    var lastname by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var telefon by remember { mutableStateOf("") }
    var street by remember { mutableStateOf("") }
    var streetnumber by remember { mutableStateOf("") }
    var zipcode by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var userRights by remember { mutableStateOf("") }
    var steuerID by remember { mutableStateOf("") }
    var iban by remember { mutableStateOf("") }
    var bic by remember { mutableStateOf("") }
    var paypal by remember { mutableStateOf("") }
    var contactEmail by remember { mutableStateOf("") }

    var showChangeName by remember { mutableStateOf(false) }
    var showKundendaten by remember { mutableStateOf(false) }

    if (showKundendaten) { KundendatenNativeScreen(onBack = { showKundendaten = false; reloadKey++ }, onLogout = onLogout); return }

    LaunchedEffect(reloadKey) {
        isLoading = true
        val me = withContext(Dispatchers.IO) {
            try {
                val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                val conn = URL("$BASE/smh-app/user/me").openConnection() as HttpURLConnection
                conn.apply { instanceFollowRedirects = false; connectTimeout = 5000; readTimeout = 5000
                    setRequestProperty("Accept","application/json"); setRequestProperty("User-Agent","Mozilla/5.0 (Android; SagsMitHonig)")
                    if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies) }
                if (conn.responseCode != 200) { conn.disconnect(); return@withContext null }
                val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
                de.sags_mit_honig.shared.json.JSONObject(body)
            } catch (e: Exception) { null }
        }
        if (me != null) {
            userId = me.optInt("id", 0)
            firstname = me.optString("firstname", "")
            lastname = me.optString("lastname", "")
            username = me.optString("username", "")
            email = me.optString("email", "")
            telefon = me.optString("telefon", "")
            street = me.optString("street", "")
            streetnumber = me.optString("streetnumber", "")
            zipcode = me.optString("zipcode", "")
            city = me.optString("city", "")
            userRights = me.optString("userRights", "")
            steuerID = me.optString("Steuer_ID", "")
            iban = me.optString("IBAN", "")
            bic = me.optString("BIC", "")
            paypal = me.optString("paypal", "")
            contactEmail = me.optString("contact_email", "")
        }
        isLoading = false
    }

    AccountFormScreen("Mein Konto", onBack, isLoading, saving, msg) {
        // Profilbild + Username
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                NetworkImage(
                    url = "$BASE/smh-app/profilePicture?r=$reloadKey",
                    contentDescription = "Profilbild",
                    modifier = Modifier.size(64.dp).clip(androidx.compose.foundation.shape.CircleShape),
                )
                Column {
                    Text(username, style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                    Text(email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Account-Inhaber
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Account-Inhaber", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                if (showChangeName) {
                    OutlinedTextField(firstname, { firstname = it }, label = { Text("Vorname") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(lastname, { lastname = it }, label = { Text("Nachname") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            scope.launch {
                                saving = true; msg = null
                                val ok = postForm("/changeName", mapOf("firstname" to firstname, "lastname" to lastname))
                                saving = false; showChangeName = false
                                msg = if (ok) "Name geändert" else "Fehler"; if (ok) reloadKey++
                            }
                        }, enabled = !saving) { Text("Speichern") }
                        OutlinedButton(onClick = { showChangeName = false; reloadKey++ }) { Text("Abbrechen") }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("$firstname $lastname", style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { showChangeName = true }) { Text("ändern") }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // E-Mail
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("E-Mail-Adresse", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(email, style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = onChangeEmail) { Text("ändern") }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Passwort
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Passwort", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("*******", style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = onChangePassword) { Text("ändern") }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Kundendaten
        Card(onClick = { showKundendaten = true }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Meine Kundendaten", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("ändern", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(6.dp))
                if (street.isNotBlank()) {
                    Text("$street $streetnumber, $zipcode $city", style = MaterialTheme.typography.bodySmall)
                }
                if (telefon.isNotBlank()) Text("Tel: $telefon", style = MaterialTheme.typography.bodySmall)
                if (contactEmail.isNotBlank()) Text("Kontakt: $contactEmail", style = MaterialTheme.typography.bodySmall)
                if (steuerID.isNotBlank()) Text("Steuer-ID: $steuerID", style = MaterialTheme.typography.bodySmall)
                if (paypal.isNotBlank()) Text("PayPal: $paypal", style = MaterialTheme.typography.bodySmall)
                if (iban.isNotBlank()) Text("IBAN: ${iban.take(iban.length - 3)}xxx", style = MaterialTheme.typography.bodySmall)
                if (bic.isNotBlank()) Text("BIC: $bic", style = MaterialTheme.typography.bodySmall)
                if (street.isBlank() && iban.isBlank()) {
                    Text("Noch keine Kundendaten hinterlegt.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Benutzerkonto löschen (am Ende, deutlich abgesetzt)
        Spacer(Modifier.height(24.dp))
        OutlinedButton(
            onClick  = onDeleteAccount,
            colors   = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            border   = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Benutzerkonto löschen") }
    }
}

// ── Passwort ändern ─────────────────────────────────────────────────────────

/** Antwort von /smh-app/konto/…: null bei Erfolg, sonst der Fehlertext des Servers. */
private suspend fun kontoAendern(pfad: String, json: de.sags_mit_honig.shared.json.JSONObject): String? = try {
    val r = de.sags_mit_honig.shared.net.SmhApi.postJson("$BASE/smh-app/konto/$pfad", json.toString(), timeoutMs = 15_000)
    val j = de.sags_mit_honig.shared.json.JSONObject(r.body)
    if (j.optBoolean("success")) null else j.optString("error").ifBlank { "Das hat nicht geklappt." }
} catch (e: Exception) { "Keine Verbindung zum Server." }

@Composable
fun ChangePasswordNativeScreen(
    onBack: () -> Unit,
    /** Plattform-Nacharbeit (Android: SessionManager + Chat-Sicherung, iOS: Schlüsselbund). */
    onPasswordChanged: (altesPasswort: String, neuesPasswort: String) -> Unit = { _, _ -> },
) {
    val scope   = rememberCoroutineScope()
    var oldPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var newPw2 by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    // Über Google/Apple angelegte Konten haben noch kein Passwort: dann ohne bisheriges
    var hatPasswort by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        hatPasswort = try {
            de.sags_mit_honig.shared.json.JSONObject(
                de.sags_mit_honig.shared.net.SmhApi.get("$BASE/smh-app/konto/passwort", timeoutMs = 10_000).body
            ).optBoolean("hasPassword", true)
        } catch (e: Exception) { true }
    }
    val mitAltem = hatPasswort != false

    AccountFormScreen(if (mitAltem) "Passwort ändern" else "Passwort festlegen", onBack, hatPasswort == null, saving, msg) {
        if (mitAltem) {
            OutlinedTextField(oldPw, { oldPw = it }, label = { Text("Bisheriges Passwort") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        } else {
            Text("Du meldest dich bisher mit Google oder Apple an. Mit einem eigenen Passwort kannst du dich zusätzlich mit E-Mail und Passwort anmelden.",
                style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
        }
        OutlinedTextField(newPw, { newPw = it }, label = { Text("Neues Passwort") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            supportingText = { Text("Mindestens 8 Zeichen") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(newPw2, { newPw2 = it }, label = { Text("Neues Passwort wiederholen") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            if (newPw.length < 8) { msg = "Das neue Passwort muss mindestens 8 Zeichen haben."; return@Button }
            if (newPw != newPw2) { msg = "Die neuen Passwörter stimmen nicht überein."; return@Button }
            scope.launch {
                saving = true; msg = null
                val altes = oldPw
                val fehler = kontoAendern("passwort", de.sags_mit_honig.shared.json.JSONObject()
                    .put("current", altes).put("new", newPw).put("new2", newPw2))
                saving = false
                if (fehler == null) {
                    // Gespeichertes Passwort (Biometrie-Login) und ggf. Chat-Sicherung nachziehen
                    onPasswordChanged(altes, newPw)
                    msg = if (mitAltem) "Passwort geändert" else "Passwort festgelegt"
                    hatPasswort = true
                    oldPw = ""; newPw = ""; newPw2 = ""
                } else msg = fehler
            }
        }, enabled = !saving && (!mitAltem || oldPw.isNotBlank()) && newPw.isNotBlank() && newPw2.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Text(if (mitAltem) "Passwort ändern" else "Passwort festlegen")
        }
    }
}

// ── Chat-Sicherung ──────────────────────────────────────────────────────────

@Composable
fun BezirkNativeScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var loading  by remember { mutableStateOf(true) }
    var saving   by remember { mutableStateOf(false) }
    var msg      by remember { mutableStateOf<String?>(null) }
    var bezirke  by remember { mutableStateOf<List<String>>(emptyList()) }
    var selected by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        loading = true
        val result = withContext(Dispatchers.IO) {
            try {
                val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                val conn = URL("$BASE/smh-app/user/bezirk").openConnection() as HttpURLConnection
                conn.apply {
                    requestMethod = "GET"; instanceFollowRedirects = false
                    connectTimeout = 10_000; readTimeout = 10_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                    if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                }
                if (conn.responseCode != 200) { conn.disconnect(); return@withContext null }
                val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
                de.sags_mit_honig.shared.json.JSONObject(body)
            } catch (e: Exception) { null }
        }
        if (result != null) {
            selected = result.optString("bezirk", "")
            val arr = result.optJSONArray("bezirke")
            if (arr != null) bezirke = (0 until arr.length()).map { arr.getString(it) }
        }
        loading = false
    }

    AccountFormScreen("Mein Bezirk", onBack, loading, saving, msg) {
        Text(
            "Der Regierungsbezirk ordnet deinen Ortsverein einem Bezirksverband zu, damit dieser dich gezielt erreichen kann (Nachrichten, Veranstaltungen). Nur relevant, falls dein Bundesland überhaupt Regierungsbezirke hat (Baden-Württemberg, Bayern, Hessen, Nordrhein-Westfalen).",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(16.dp))
        bezirke.forEach { bezirk ->
            val isSelected = bezirk == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = isSelected, onClick = {
                        if (saving) return@selectable
                        val previous = selected
                        selected = bezirk
                        scope.launch {
                            saving = true
                            val ok = postJson("/smh-app/user/bezirk", """{"bezirk":${de.sags_mit_honig.shared.json.JSONObject.quote(bezirk)}}""")
                            saving = false
                            if (!ok) { selected = previous; msg = "Fehler beim Speichern" }
                            else msg = "Bezirk gespeichert"
                        }
                    })
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = isSelected, onClick = null, enabled = !saving)
                Spacer(Modifier.width(12.dp))
                Text(bezirk, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (!loading && bezirke.isEmpty()) {
            Text("Keine Bezirke verfügbar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── Mein Landesverband (für BVB: Voraussetzung für den Landesverband-Chat) ──

@Composable
fun LandesverbandNativeScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var loading  by remember { mutableStateOf(true) }
    var saving   by remember { mutableStateOf(false) }
    var msg      by remember { mutableStateOf<String?>(null) }
    var lvbs     by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var selected by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        loading = true
        val result = withContext(Dispatchers.IO) {
            try {
                val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                val conn = URL("$BASE/smh-app/user/landesverband").openConnection() as HttpURLConnection
                conn.apply {
                    requestMethod = "GET"; instanceFollowRedirects = false
                    connectTimeout = 10_000; readTimeout = 10_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                    if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                }
                if (conn.responseCode != 200) { conn.disconnect(); return@withContext null }
                val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
                de.sags_mit_honig.shared.json.JSONObject(body)
            } catch (e: Exception) { null }
        }
        if (result != null) {
            selected = result.optInt("landesverband_id", 0)
            val arr = result.optJSONArray("lvbs")
            if (arr != null) lvbs = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i); Pair(o.getInt("id"), o.getString("name"))
            }
        }
        loading = false
    }

    AccountFormScreen("Mein Landesverband", onBack, loading, saving, msg) {
        Text(
            "Der Landesverband, dem dein Bezirksverband angehört. Damit können Nachrichten zwischen dir, deinem Landesverband und den anderen Bezirksverbänden desselben Landes ausgetauscht werden.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(16.dp))
        lvbs.forEach { (id, name) ->
            val isSelected = id == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = isSelected, onClick = {
                        if (saving) return@selectable
                        val previous = selected
                        selected = id
                        scope.launch {
                            saving = true
                            val ok = postJson("/smh-app/user/landesverband", """{"landesverband_id":$id}""")
                            saving = false
                            if (!ok) { selected = previous; msg = "Fehler beim Speichern" }
                            else msg = "Landesverband gespeichert"
                        }
                    })
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = isSelected, onClick = null, enabled = !saving)
                Spacer(Modifier.width(12.dp))
                Text(name, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (!loading && lvbs.isEmpty()) {
            Text("Noch kein Landesverband in der Plattform registriert.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── E-Mail ändern ───────────────────────────────────────────────────────────

@Composable
fun ChangeEmailNativeScreen(onBack: () -> Unit, onEmailChanged: (String) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var newEmail by remember { mutableStateOf("") }
    var newEmail2 by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    AccountFormScreen("E-Mail ändern", onBack, false, saving, msg) {
        Text("Mit der neuen Adresse meldest du dich danach an.", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(newEmail, { newEmail = it.trim() }, label = { Text("Neue E-Mail-Adresse") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(newEmail2, { newEmail2 = it.trim() }, label = { Text("Neue E-Mail-Adresse wiederholen") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(password, { password = it }, label = { Text("Dein Passwort zur Bestätigung") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            if (!newEmail.equals(newEmail2, ignoreCase = true)) { msg = "Die E-Mail-Adressen stimmen nicht überein."; return@Button }
            scope.launch {
                saving = true; msg = null
                val neu = newEmail.lowercase()
                val fehler = kontoAendern("email", de.sags_mit_honig.shared.json.JSONObject()
                    .put("email", neu).put("email2", newEmail2.lowercase()).put("password", password))
                saving = false
                if (fehler == null) {
                    onEmailChanged(neu)
                    msg = "E-Mail-Adresse geändert"
                    newEmail = ""; newEmail2 = ""; password = ""
                } else msg = fehler
            }
        }, enabled = !saving && newEmail.isNotBlank() && newEmail2.isNotBlank() && password.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Jetzt ändern")
        }
    }
}

// ── Profilbild ──────────────────────────────────────────────────────────────

@Composable
fun ProfilePictureNativeScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<PickedImage?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    val bearbeitung = de.sags_mit_honig.app.ui.components.rememberBildBearbeitung(
        de.sags_mit_honig.app.ui.components.Bildformate.PROFIL)
    // Galerie / Kamera (Android: System-Auswahl, iOS: Fotos/Kamera)
    val imagePicker = rememberImagePicker { selected = it }

    LaunchedEffect(selected) { bearbeitung.neuesBild() }

    AccountFormScreen("Profilbild", onBack, false, uploading, msg) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                NetworkImage(
                    url = "$BASE/smh-app/profilePicture",
                    contentDescription = "Profilbild",
                    modifier = Modifier.size(150.dp),
                    cacheKey = "profile-$reloadKey",
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { imagePicker.pickFromGallery() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Photo, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Galerie")
                    }
                    OutlinedButton(onClick = { imagePicker.takePhoto() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.CameraAlt, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Kamera")
                    }
                }
                selected?.let { image ->
                    Spacer(Modifier.height(12.dp))
                    de.sags_mit_honig.app.ui.components.BildEditor(image.bytes, bearbeitung)
                }
            }
        }
        if (selected != null) {
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                scope.launch {
                    uploading = true; msg = null
                    val ok = withContext(Dispatchers.IO) {
                        try {
                            val image = selected ?: return@withContext false
                            // Gedrehte/zugeschnittene Bilder werden als JPEG neu kodiert
                            val prepared = bearbeitung.anwenden(image)
                            val bytes = prepared.bytes
                            val mime = prepared.mimeType
                            val fileName = prepared.fileName
                            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                            val boundary = "----Upload${System.currentTimeMillis()}"
                            val conn = URL("$BASE/profile/picture").openConnection() as HttpURLConnection
                            conn.apply {
                                requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
                                connectTimeout = 15_000; readTimeout = 15_000
                                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                            }
                            conn.outputStream.use { out ->
                                val w = out.bufferedWriter()
                                w.write("--$boundary\r\nContent-Disposition: form-data; name=\"picture[]\"; filename=\"$fileName\"\r\nContent-Type: $mime\r\n\r\n"); w.flush()
                                out.write(bytes); out.write("\r\n".toByteArray())
                                w.write("--$boundary--\r\n"); w.flush()
                            }
                            val code = conn.responseCode; conn.disconnect()
                            code in 200..399
                        } catch (e: Exception) { false }
                    }
                    uploading = false
                    if (ok) { clearProfilePictureCache(); reloadKey++; selected = null; msg = "Profilbild aktualisiert" }
                    else msg = "Upload fehlgeschlagen"
                }
            }, enabled = !uploading, modifier = Modifier.fillMaxWidth()) {
                if (uploading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Hochladen")
            }
        }
    }
}

// ── Lieferadressen ──────────────────────────────────────────────────────────

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun MyDeliveryAddressesNativeScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var addresses by remember { mutableStateOf<List<de.sags_mit_honig.app.utils.DeliveryAddress>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var showAdd by remember { mutableStateOf(false) }
    var reloadTrigger by remember { mutableStateOf(0) }
    // contact data from user profile (for first-address pre-fill)
    var contactFirstname by remember { mutableStateOf("") }
    var contactLastname  by remember { mutableStateOf("") }
    var contactStreet    by remember { mutableStateOf("") }
    var contactStreetNr  by remember { mutableStateOf("") }
    var contactZip       by remember { mutableStateOf("") }
    var contactCity      by remember { mutableStateOf("") }
    // navigation state: null = list, address = detail/edit
    var selectedAddr     by remember { mutableStateOf<de.sags_mit_honig.app.utils.DeliveryAddress?>(null) }
    var showEditFor      by remember { mutableStateOf<de.sags_mit_honig.app.utils.DeliveryAddress?>(null) }

    if (showAdd) { AddDeliveryAddressNativeScreen(onBack = { showAdd = false; reloadTrigger++ }); return }
    if (showEditFor != null) {
        EditDeliveryAddressNativeScreen(
            address = showEditFor!!,
            onBack  = { showEditFor = null; selectedAddr = null; reloadTrigger++ }
        ); return
    }
    if (selectedAddr != null) {
        val isFirst = addresses.firstOrNull()?.id == selectedAddr!!.id
        DeliveryAddressDetailScreen(
            address    = selectedAddr!!,
            isFirst    = isFirst,
            onEdit     = { showEditFor = selectedAddr },
            onBack     = { selectedAddr = null }
        ); return
    }

    LaunchedEffect(reloadTrigger) {
        isLoading = true
        val me = withContext(Dispatchers.IO) {
            try {
                val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                val conn = URL("$BASE/smh-app/user/me").openConnection() as HttpURLConnection
                conn.apply { instanceFollowRedirects = false; connectTimeout = 5000; readTimeout = 5000
                    setRequestProperty("Accept","application/json"); setRequestProperty("User-Agent","Mozilla/5.0 (Android; SagsMitHonig)")
                    if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies) }
                if (conn.responseCode != 200) { conn.disconnect(); return@withContext null }
                val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
                de.sags_mit_honig.shared.json.JSONObject(body)
            } catch (e: Exception) { null }
        }
        if (me != null) {
            contactFirstname = me.optString("firstname", "")
            contactLastname  = me.optString("lastname", "")
            contactStreet    = me.optString("street", "")
            contactStreetNr  = me.optString("streetnumber", "")
            contactZip       = me.optString("zipcode", "")
            contactCity      = me.optString("city", "")
            val arr = me.optJSONArray("deliveryAddresses") ?: de.sags_mit_honig.shared.json.JSONArray()
            val list = mutableListOf<de.sags_mit_honig.app.utils.DeliveryAddress>()
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                list += de.sags_mit_honig.app.utils.DeliveryAddress(
                    id           = a.optInt("id"),
                    recipient    = a.optString("recipient", ""),
                    street       = a.optString("street", ""),
                    streetNumber = a.optString("streetNumber", ""),
                    zipCode      = a.optString("zipCode", ""),
                    city         = a.optString("city", ""),
                )
            }
            // if no addresses exist yet, auto-create first address from contact data
            if (list.isEmpty() && contactFirstname.isNotBlank() && contactStreet.isNotBlank() && contactZip.isNotBlank()) {
                val body = de.sags_mit_honig.shared.json.JSONObject().apply {
                    put("recipient",    "$contactFirstname $contactLastname".trim())
                    put("street",       contactStreet)
                    put("streetNumber", contactStreetNr)
                    put("zipcode",      contactZip)
                    put("city",         contactCity)
                }.toString()
                postJson("/smh-app/deliveryAddress/add", body)
                // reload after auto-create
                reloadTrigger++
            } else {
                addresses = list
            }
        }
        isLoading = false
    }

    Scaffold(topBar = { SmhTopBar(title = "Lieferadressen", canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (isLoading) { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            else {
                if (addresses.isNotEmpty()) {
                    Text(
                        "Tippe zum Öffnen · nach links wischen zum Ausblenden",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                addresses.forEachIndexed { idx, a ->
                    val isFirst = idx == 0
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { it == SwipeToDismissBoxValue.EndToStart },
                    )
                    LaunchedEffect(dismissState.currentValue) {
                        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                            hideDeliveryAddress(a.id)
                            reloadTrigger++
                        }
                    }
                    SwipeToDismissBox(
                        state                       = dismissState,
                        enableDismissFromStartToEnd = false,
                        enableDismissFromEndToStart = true,
                        backgroundContent = {
                            Box(
                                modifier         = Modifier
                                    .fillMaxSize()
                                    .background(
                                        MaterialTheme.colorScheme.errorContainer,
                                        MaterialTheme.shapes.medium,
                                    )
                                    .padding(end = 20.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = "Löschen",
                                        tint     = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        "Löschen",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        },
                    ) {
                        Card(
                            onClick  = { selectedAddr = a },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    if (isFirst) Text("Hauptadresse", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(a.recipient, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                                    Text("${a.street} ${a.streetNumber}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("${a.zipCode} ${a.city}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { showEditFor = a }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Bearbeiten", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
                if (addresses.isEmpty()) Text("Keine Lieferadressen vorhanden.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) { Text("Neue Lieferadresse") }
                Spacer(Modifier.height(88.dp))
            }
        }
    }
}

// ── Lieferadresse Detail ─────────────────────────────────────────────────────

@Composable
fun DeliveryAddressDetailScreen(
    address: de.sags_mit_honig.app.utils.DeliveryAddress,
    isFirst: Boolean,
    onEdit:  () -> Unit,
    onBack:  () -> Unit,
) {
    Scaffold(
        topBar = {
            SmhTopBar(
                title = if (isFirst) "Hauptadresse" else "Lieferadresse",
                canNavigateBack = true,
                onNavigateBack = onBack,
                actions = {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Bearbeiten")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isFirst) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Text(
                        "Diese Adresse entspricht deinen Kontaktdaten und wird automatisch als erste Lieferadresse verwendet.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            DetailRow(label = "Name", value = address.recipient)
            DetailRow(label = "Straße",    value = "${address.street} ${address.streetNumber}")
            DetailRow(label = "PLZ",        value = address.zipCode)
            DetailRow(label = "Ort",        value = address.city)
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Bearbeiten")
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
        HorizontalDivider(Modifier.padding(top = 8.dp))
    }
}

// ── Lieferadresse bearbeiten ─────────────────────────────────────────────────

@Composable
fun EditDeliveryAddressNativeScreen(
    address: de.sags_mit_honig.app.utils.DeliveryAddress,
    onBack:  () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var recipient by remember { mutableStateOf(address.recipient) }
    var street    by remember { mutableStateOf(address.street) }
    var streetNr  by remember { mutableStateOf(address.streetNumber) }
    var zip       by remember { mutableStateOf(address.zipCode) }
    var city      by remember { mutableStateOf(address.city) }
    var saving    by remember { mutableStateOf(false) }
    var msg       by remember { mutableStateOf<String?>(null) }

    AccountFormScreen("Lieferadresse bearbeiten", onBack, false, saving, msg) {
        OutlinedTextField(recipient, { recipient = it }, label = { Text("Name (Vor- und Nachname)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(street, { street = it }, label = { Text("Straße") }, singleLine = true, modifier = Modifier.weight(3f))
            OutlinedTextField(streetNr, { streetNr = it }, label = { Text("Nr.") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(zip, { zip = it }, label = { Text("PLZ") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            OutlinedTextField(city, { city = it }, label = { Text("Ort") }, singleLine = true, modifier = Modifier.weight(3f))
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                scope.launch {
                    saving = true; msg = null
                    val ok = de.sags_mit_honig.app.utils.DeliveryAddressRepository.updateAddress(
                        id           = address.id,
                        recipient    = recipient.trim(),
                        street       = street.trim(),
                        streetNumber = streetNr.trim(),
                        zipcode      = zip.trim(),
                        city         = city.trim(),
                    )
                    saving = false
                    if (ok) onBack() else msg = "Fehler beim Speichern"
                }
            },
            enabled = !saving && recipient.isNotBlank() && street.isNotBlank() && zip.isNotBlank() && city.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Speichern")
        }
    }
}

// ── Lieferadresse hinzufügen ────────────────────────────────────────────────

@Composable
fun AddDeliveryAddressNativeScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var recipient by remember { mutableStateOf("") }
    var street by remember { mutableStateOf("") }
    var streetNr by remember { mutableStateOf("") }
    var zip by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    AccountFormScreen("Lieferadresse hinzufügen", onBack, false, saving, msg) {
        OutlinedTextField(recipient, { recipient = it }, label = { Text("Name (Vor- und Nachname)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(street, { street = it }, label = { Text("Straße") }, singleLine = true, modifier = Modifier.weight(3f))
            OutlinedTextField(streetNr, { streetNr = it }, label = { Text("Nr.") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(zip, { zip = it }, label = { Text("PLZ") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            OutlinedTextField(city, { city = it }, label = { Text("Ort") }, singleLine = true, modifier = Modifier.weight(3f))
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            scope.launch {
                saving = true; msg = null
                val body = de.sags_mit_honig.shared.json.JSONObject().apply {
                    put("recipient",    recipient.trim())
                    put("street",       street.trim())
                    put("streetNumber", streetNr.trim())
                    put("zipcode",      zip.trim())
                    put("city",         city.trim())
                }.toString()
                val ok = postJson("/smh-app/deliveryAddress/add", body)
                saving = false
                if (ok) onBack() else msg = "Fehler beim Speichern"
            }
        }, enabled = !saving && recipient.isNotBlank() && street.isNotBlank() && zip.isNotBlank() && city.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Speichern")
        }
    }
}

// ── Newsletter ──────────────────────────────────────────────────────────────

private suspend fun loadNewsletterStatus(): Boolean? = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val conn = URL("$BASE/smh-app/newsletter/status").openConnection() as HttpURLConnection
        conn.apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 8_000; readTimeout = 8_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
        }
        if (conn.responseCode != 200) { conn.disconnect(); return@withContext null }
        val body = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        de.sags_mit_honig.shared.json.JSONObject(body).optBoolean("subscribed", false)
    } catch (e: Exception) { null }
}

@Composable
fun NewsletterNativeScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var saving      by remember { mutableStateOf(false) }
    var msg         by remember { mutableStateOf<String?>(null) }
    var subscribed  by remember { mutableStateOf<Boolean?>(null) }
    var statusLoading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        subscribed    = loadNewsletterStatus()
        statusLoading = false
    }

    AccountFormScreen("Newsletter", onBack, false, saving, msg) {
        Text("E-Mail-Benachrichtigungen verwalten", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))

        // Status-Badge
        when {
            statusLoading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            subscribed == true -> Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text("Newsletter aktiv", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
            else -> Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.NotificationsOff, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Newsletter nicht abonniert", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        if (subscribed != true) {
            Button(onClick = {
                scope.launch {
                    saving = true
                    val ok = postForm("/smh-app/newsletter/subscribe", emptyMap())
                    if (ok) { subscribed = true; msg = "Newsletter erfolgreich abonniert" }
                    else msg = "Fehler beim Abonnieren"
                    saving = false
                }
            }, enabled = !saving && !statusLoading, modifier = Modifier.fillMaxWidth()) {
                Text("Newsletter abonnieren")
            }
        } else {
            OutlinedButton(onClick = {
                scope.launch {
                    saving = true
                    val ok = postForm("/smh-app/newsletter/unsubscribe", emptyMap())
                    if (ok) { subscribed = false; msg = "Newsletter abbestellt" }
                    else msg = "Fehler beim Abbestellen"
                    saving = false
                }
            }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                Text("Newsletter abbestellen")
            }
        }
    }
}

// ── Kundendaten ─────────────────────────────────────────────────────────────

private suspend fun loadMyData(): de.sags_mit_honig.shared.json.JSONObject? = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
        val conn = URL("$BASE/smh-app/user/me").openConnection() as HttpURLConnection
        conn.apply { instanceFollowRedirects = false; connectTimeout = 5000; readTimeout = 5000
            setRequestProperty("Accept","application/json"); setRequestProperty("User-Agent","Mozilla/5.0 (Android; SagsMitHonig)")
            if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies) }
        if (conn.responseCode != 200) { conn.disconnect(); return@withContext null }
        val body = conn.inputStream.bufferedReader().readText(); conn.disconnect()
        de.sags_mit_honig.shared.json.JSONObject(body)
    } catch (e: Exception) { null }
}

@Composable
fun KundendatenNativeScreen(onBack: () -> Unit, onLogout: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    var firstname by remember { mutableStateOf("") }
    var lastname  by remember { mutableStateOf("") }
    var street by remember { mutableStateOf("") }
    var streetNumber by remember { mutableStateOf("") }
    var zipcode by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var telefon by remember { mutableStateOf("") }
    var contactEmail by remember { mutableStateOf("") }
    var steuerID by remember { mutableStateOf("") }
    var paypal by remember { mutableStateOf("") }
    var iban by remember { mutableStateOf("") }
    var bic by remember { mutableStateOf("") }
    var mandatErteilt    by remember { mutableStateOf(false) }
    var mandatId         by remember { mutableStateOf("") }
    var userRights       by remember { mutableStateOf("") }
    var showRevokeDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val me = loadMyData()
        if (me != null) {
            firstname = me.optString("firstname", "")
            lastname  = me.optString("lastname", "")
            street = me.optString("street", "")
            streetNumber = me.optString("streetnumber", "")
            zipcode = me.optString("zipcode", "")
            city = me.optString("city", "")
            telefon = me.optString("telefon", "")
            val savedContactEmail = me.optString("contact_email", "")
            contactEmail = savedContactEmail.ifBlank { me.optString("email", "") }
            steuerID = me.optString("Steuer_ID", "")
            paypal = me.optString("paypal", "")
            iban = me.optString("IBAN", "")
            bic = me.optString("BIC", "")
            mandatErteilt = me.optBoolean("mandatErteilt", false)
            if (mandatErteilt) mandatId = me.optString("activeMandatId", "")
            userRights    = me.optString("userRights", "")
        }
        isLoading = false
    }

    val isDealer   = userRights == "DEALER" || userRights == "ADMIN"
    val ibanMasked = if (iban.length > 6) "${iban.take(2)}............${iban.takeLast(4)}" else iban

    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeDialog = false },
            title = { Text("Händlerzugang wird beendet") },
            text  = { Text("Bei Widerruf des Lastschriftmandats wird Ihr Händlerzugang sofort beendet. Sie werden automatisch abgemeldet und müssen sich neu anmelden. Fortfahren?") },
            confirmButton = {
                Button(
                    onClick = {
                        showRevokeDialog = false
                        mandatErteilt = false
                        scope.launch {
                            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                            val body = """{"mandatErteilt":false,"screen":"Meine Kundendaten"}""".toByteArray()
                            try {
                                val dealerRevoked = withContext(Dispatchers.IO) {
                                    val conn = URL("$BASE/smh-app/user/mandat").openConnection() as HttpURLConnection
                                    conn.apply {
                                        requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
                                        connectTimeout = 10_000; readTimeout = 10_000
                                        setRequestProperty("Content-Type", "application/json")
                                        setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                                        if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                                        outputStream.write(body)
                                    }
                                    val json = de.sags_mit_honig.shared.json.JSONObject(conn.inputStream.bufferedReader().readText())
                                    conn.disconnect()
                                    json.optBoolean("dealerRevoked", false)
                                }
                                if (dealerRevoked) {
                                    try {
                                        withContext(Dispatchers.IO) {
                                            val lc = URL("$BASE/logout").openConnection() as HttpURLConnection
                                            lc.apply { requestMethod = "GET"; instanceFollowRedirects = false
                                                connectTimeout = 5_000; readTimeout = 5_000
                                                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                                                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies) }
                                            lc.responseCode; lc.disconnect()
                                        }
                                    } catch (_: Exception) {}
                                    onLogout()
                                }
                            } catch (_: Exception) { mandatErteilt = true }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Ja, widerrufen & abmelden") }
            },
            dismissButton = { OutlinedButton(onClick = { showRevokeDialog = false }) { Text("Abbrechen") } },
        )
    }

    AccountFormScreen("Meine Kundendaten", onBack, isLoading, saving, msg) {
        Text("Adresse", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(street, { street = it }, label = { Text("Straße *") }, singleLine = true, modifier = Modifier.weight(3f))
            OutlinedTextField(streetNumber, { streetNumber = it }, label = { Text("Nr. *") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(zipcode, { zipcode = it }, label = { Text("PLZ *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            OutlinedTextField(city, { city = it }, label = { Text("Ort *") }, singleLine = true, modifier = Modifier.weight(3f))
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))
        Text("Kontakt", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(telefon, { telefon = it }, label = { Text("Telefon *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(contactEmail, { contactEmail = it }, label = { Text("Kontakt-E-Mail *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())

        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))
        Text("Steuer & Zahlung", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(steuerID, { steuerID = it }, label = { Text("Steuer-ID (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            supportingText = { Text("Wenn angegeben, wird diese auf Ihren Rechnungen mit angedruckt.") })
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(paypal, { paypal = it }, label = { Text("PayPal-E-Mail (optional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth(),
            supportingText = { Text("Wenn angegeben, können Ihre Kunden per PayPal an Sie überweisen.") })
        Spacer(Modifier.height(8.dp))
        run {
            val ibanNorm   = SepaValidator.normalizeIban(iban)
            val ibanResult = if (ibanNorm.length >= 5) SepaValidator.validateIban(ibanNorm) else null
            val ibanError  = (ibanResult as? SepaValidator.IbanResult.Invalid)?.reason
            val ibanOk     = ibanResult is SepaValidator.IbanResult.Valid
            OutlinedTextField(
                value = iban,
                onValueChange = { iban = it.uppercase() },
                label = { Text("IBAN") },
                singleLine = true,
                isError = ibanError != null,
                supportingText = {
                    when {
                        ibanError != null -> Text(ibanError, color = MaterialTheme.colorScheme.error)
                        ibanOk -> Text("Gültige SEPA-IBAN", color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall)
                        else -> {}
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(4.dp))
        run {
            val bicNorm   = SepaValidator.normalizeBic(bic)
            val bicResult = if (bicNorm.length >= 4) SepaValidator.validateBic(bicNorm) else null
            val bicError  = (bicResult as? SepaValidator.BicResult.Invalid)?.reason
            val bicOk     = bicResult is SepaValidator.BicResult.Valid
            OutlinedTextField(
                value = bic,
                onValueChange = { bic = it.uppercase() },
                label = { Text("BIC") },
                singleLine = true,
                isError = bicError != null,
                supportingText = {
                    when {
                        bicError != null -> Text(bicError, color = MaterialTheme.colorScheme.error)
                        bicOk -> Text("Gültige SEPA-BIC", color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall)
                        else -> {}
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SEPA-Lastschriftmandat", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    "Ich ermächtige sags-mit-honig.de, Zahlungen von meinem Bankkonto mittels Lastschrift einzuziehen. " +
                    "Zugleich weise ich mein Kreditinstitut an, die von sags-mit-honig.de auf mein Konto gezogenen Lastschriften einzulösen.\n\n" +
                    "Hinweis: Ich kann innerhalb von acht Wochen, beginnend mit dem Belastungsdatum, die Erstattung des belasteten Betrages verlangen. " +
                    "Es gelten dabei die mit meinem Kreditinstitut vereinbarten Bedingungen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()
                Text("Kontoinhaber: $firstname $lastname", style = MaterialTheme.typography.bodySmall)
                if (street.isNotBlank()) Text("Adresse: $street $streetNumber, $zipcode $city", style = MaterialTheme.typography.bodySmall)
                if (ibanMasked.isNotBlank()) Text("IBAN: $ibanMasked", style = MaterialTheme.typography.bodySmall)
                Text("Zahlungsart: Wiederkehrende Zahlungen", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                Text(
                    "Gläubiger: www.sags-mit-honig.de / Alexander Seeger (DE45ZZZ00002577710)\nvon-Eisenberg-Straße 5, 89356 Haldenwang",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()
                val canGrantMandat = iban.isNotBlank() && bic.isNotBlank()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (mandatErteilt) "Lastschriftmandat erteilt" else "Lastschriftmandat erteilen", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(
                        checked = mandatErteilt,
                        enabled = mandatErteilt || canGrantMandat,
                        onCheckedChange = { newValue ->
                            if (!newValue && isDealer) {
                                showRevokeDialog = true

                            } else {
                                mandatErteilt = newValue
                                scope.launch {
                                    val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                                    val body = """{"mandatErteilt":$newValue,"screen":"Meine Kundendaten"}""".toByteArray()
                                    try {
                                        val resp = withContext(Dispatchers.IO) {
                                            val conn = URL("$BASE/smh-app/user/mandat").openConnection() as HttpURLConnection
                                            conn.apply {
                                                requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
                                                connectTimeout = 10_000; readTimeout = 10_000
                                                setRequestProperty("Content-Type", "application/json")
                                                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                                                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                                                outputStream.write(body)
                                            }
                                            val code = conn.responseCode
                                            val text = conn.inputStream.bufferedReader().readText()
                                            conn.disconnect()
                                            code to text
                                        }
                                        if (resp.first != 200) mandatErteilt = !newValue
                                        else if (newValue) {
                                            val mid = de.sags_mit_honig.shared.json.JSONObject(resp.second).optString("mandatId", "")
                                            if (mid.isNotBlank()) mandatId = mid
                                        }
                                    } catch (_: Exception) { mandatErteilt = !newValue }
                                }
                            }
                        },
                    )
                }
                if (!canGrantMandat && !mandatErteilt) {
                    Text(
                        text  = "Bitte zuerst IBAN und BIC eintragen.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (mandatErteilt && mandatId.isNotBlank()) {
                    Text(
                        text  = "Mandat-ID: $mandatId",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Button(onClick = {
            scope.launch {
                saving = true; msg = null
                // Validierung vor dem Speichern
                val ibanTrim = SepaValidator.normalizeIban(iban)
                val bicTrim  = SepaValidator.normalizeBic(bic)
                if (ibanTrim.isNotEmpty()) {
                    val r = SepaValidator.validateIban(ibanTrim)
                    if (r is SepaValidator.IbanResult.Invalid) {
                        saving = false; msg = "IBAN: ${r.reason}"; return@launch
                    }
                }
                if (bicTrim.isNotEmpty()) {
                    val r = SepaValidator.validateBic(bicTrim)
                    if (r is SepaValidator.BicResult.Invalid) {
                        saving = false; msg = "BIC: ${r.reason}"; return@launch
                    }
                }
                val body = de.sags_mit_honig.shared.json.JSONObject().apply {
                    put("street",       street.trim())
                    put("streetNumber", streetNumber.trim())
                    put("zipcode",      zipcode.trim())
                    put("city",         city.trim())
                    put("telefon",      telefon.trim())
                    put("contactEmail", contactEmail.trim())
                    put("steuerID",     steuerID.trim())
                    put("paypal",       paypal.trim())
                    put("IBAN",         ibanTrim)
                    put("BIC",          bicTrim)
                }.toString()
                // Antwort des Servers auswerten (bisher zählte nur der HTTP-Status – Fehler wie eine
                // ungültige IBAN wurden als „gespeichert“ gemeldet)
                val fehler = try {
                    val b = de.sags_mit_honig.shared.net.SmhApi.postJson("$BASE/smh-app/kundendaten/update", body, timeoutMs = 15_000).body
                    val j = de.sags_mit_honig.shared.json.JSONObject(b.substring(b.indexOf('{').coerceAtLeast(0)))
                    if (j.optBoolean("success")) null else j.optString("error").ifBlank { "Fehler beim Speichern" }
                } catch (e: Exception) { "Keine Verbindung zum Server" }
                saving = false; msg = fehler ?: "Kundendaten gespeichert"
            }
        }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
            if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Speichern")
        }
    }
}

// ── Händlerzugang beantragen ────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BusinessAccountNativeScreen(onBack: () -> Unit, onLogout: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var userId by remember { mutableStateOf(0) }
    var firstname by remember { mutableStateOf("") }
    var lastname by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var street by remember { mutableStateOf("") }
    var streetnumber by remember { mutableStateOf("") }
    var zipcode by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var contactEmail by remember { mutableStateOf("") }
    var telefon by remember { mutableStateOf("") }
    var iban by remember { mutableStateOf("") }
    var bic by remember { mutableStateOf("") }
    var userRights by remember { mutableStateOf("") }
    var steuerID by remember { mutableStateOf("") }
    var deliveryRange by remember { mutableStateOf("0") }
    var deliveryOption by remember { mutableStateOf("0") }
    var deliveryCosts by remember { mutableStateOf("6") }
    var abholung by remember { mutableStateOf("0") }
    var kleinunternehmer by remember { mutableStateOf(true) }
    var durchschnittssteuer by remember { mutableStateOf(false) }
    var mandatErteilt    by remember { mutableStateOf(false) }
    var mandatId         by remember { mutableStateOf("") }
    var showRevokeDialog by remember { mutableStateOf(false) }
    var mindestpreisImker  by remember { mutableStateOf("") }
    var prozentpreisImker  by remember { mutableStateOf("") }
    // Absprung zu „Meine Kundendaten“, wenn für den Antrag Angaben fehlen; danach neu laden
    var zeigeKundendaten   by remember { mutableStateOf(false) }
    var neuLaden           by remember { mutableStateOf(0) }
    // Verpackungsgesetz: LUCID-Registrierungsnummer oder Erklärung „keine verpackte Ware an Privatkunden“
    var lucid              by remember { mutableStateOf("") }
    var lucidKeinePflicht  by remember { mutableStateOf(false) }

    if (zeigeKundendaten) {
        KundendatenNativeScreen(onBack = { zeigeKundendaten = false; neuLaden++ }, onLogout = onLogout)
        return
    }

    LaunchedEffect(neuLaden) {
        isLoading = true
        val p = loadPortalParams("MindestpreisImker", "ProzentpreisImker")
        mindestpreisImker = p["MindestpreisImker"] ?: ""
        prozentpreisImker = p["ProzentpreisImker"] ?: ""
        val me = loadMyData()
        if (me != null) {
            userId = me.optInt("id", 0)
            firstname = me.optString("firstname", ""); lastname = me.optString("lastname", "")
            username = me.optString("username", ""); street = me.optString("street", "")
            streetnumber = me.optString("streetnumber", ""); zipcode = me.optString("zipcode", "")
            city = me.optString("city", ""); contactEmail = me.optString("contact_email", "")
            telefon = me.optString("telefon", ""); iban = me.optString("IBAN", "")
            bic = me.optString("BIC", "")
            userRights = me.optString("userRights", ""); steuerID = me.optString("Steuer_ID", "")
            deliveryRange = me.optInt("deliveryRange", 0).toString()
            deliveryOption = me.optInt("deliveryOption", 0).toString()
            deliveryCosts = me.optInt("deliveryCosts", 6).toString()
            abholung = me.optInt("Abholung", 0).toString()
            kleinunternehmer = me.optString("kleinunternehmer", "on") == "on"
            durchschnittssteuer = me.optString("durchschnittssteuer", "") == "on"
            mandatErteilt = me.optBoolean("mandatErteilt", false)
            if (mandatErteilt) mandatId = me.optString("activeMandatId", "")
            me.optJSONObject("verpackung")?.let { v ->
                lucid = v.optString("lucid", "").takeIf { it != "null" } ?: ""
                lucidKeinePflicht = v.optBoolean("keinePflicht", false)
            }
        }
        isLoading = false
    }

    // Verbandsrollen (OVB/KVB/BVB/LVB/DIB) behalten ihre Rolle beim Händlerantrag (siehe
    // businessAccount.get.php) – für sie zeigt IBAN + erteiltes Mandat den Abschluss an,
    // statt eines Rollenwechsels auf DEALER.
    val isVerbandRole = userRights in listOf("OVB", "KVB", "BVB", "LVB", "DIB")
    val alreadyDealer = userRights == "DEALER" || userRights == "ADMIN" ||
        (isVerbandRole && mandatErteilt && iban.isNotBlank())
    val ibanMasked = if (iban.length > 6) "${iban.take(2)}............${iban.takeLast(4)}" else iban

    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeDialog = false },
            title = { Text("Mandat widerrufen?") },
            text  = { Text("Das Lastschriftmandat ist Voraussetzung für den Händlerzugang. Bei Widerruf wird Ihr Händlerzugang sofort beendet und Sie werden automatisch abgemeldet. Fortfahren?") },
            confirmButton = {
                Button(
                    onClick = {
                        showRevokeDialog = false
                        mandatErteilt = false
                        scope.launch {
                            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                            val body = """{"mandatErteilt":false,"screen":"Händlerzugang"}""".toByteArray()
                            try {
                                val dealerRevoked = withContext(Dispatchers.IO) {
                                    val conn = URL("$BASE/smh-app/user/mandat").openConnection() as HttpURLConnection
                                    conn.apply {
                                        requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
                                        connectTimeout = 10_000; readTimeout = 10_000
                                        setRequestProperty("Content-Type", "application/json")
                                        setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                                        if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                                        outputStream.write(body)
                                    }
                                    val json = de.sags_mit_honig.shared.json.JSONObject(conn.inputStream.bufferedReader().readText())
                                    conn.disconnect()
                                    json.optBoolean("dealerRevoked", false)
                                }
                                if (dealerRevoked) {
                                    try {
                                        withContext(Dispatchers.IO) {
                                            val lc = URL("$BASE/logout").openConnection() as HttpURLConnection
                                            lc.apply { requestMethod = "GET"; instanceFollowRedirects = false
                                                connectTimeout = 5_000; readTimeout = 5_000
                                                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                                                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies) }
                                            lc.responseCode; lc.disconnect()
                                        }
                                    } catch (_: Exception) {}
                                    onLogout()
                                }
                            } catch (_: Exception) { mandatErteilt = true }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Ja, widerrufen") }
            },
            dismissButton = { OutlinedButton(onClick = { showRevokeDialog = false }) { Text("Abbrechen") } },
        )
    }
    val missingFields = buildList {
        if (street.isBlank() || streetnumber.isBlank() || zipcode.isBlank() || city.isBlank()) add("vollständige Adresse")
        if (telefon.isBlank()) add("Telefonnummer")
        if (iban.isBlank()) add("IBAN")
        if (bic.isBlank()) add("BIC")
    }
    val dataMissing = missingFields.isNotEmpty()

    AccountFormScreen("Händlerzugang", onBack, isLoading, saving, msg) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Händlerbezeichnung", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(username, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                Spacer(Modifier.height(8.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp))
                Text("Adressdaten", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("$firstname $lastname", style = MaterialTheme.typography.bodySmall)
                Text("$street $streetnumber, $zipcode $city", style = MaterialTheme.typography.bodySmall)
                Text(contactEmail, style = MaterialTheme.typography.bodySmall)
                Text(telefon, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp))
                Text("IBAN", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(ibanMasked.ifBlank { "–" }, style = MaterialTheme.typography.bodySmall)
                if (steuerID.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Steuer-ID", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(steuerID, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Entgelt: 2% der Bestellsumme, mind. 0,50 € je Bestellung.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (dataMissing && !alreadyDealer) {
            Spacer(Modifier.height(12.dp))
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Kundendaten unvollständig", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(
                        "Bitte zunächst folgende Felder unter 'Meine Kundendaten' ergänzen: ${missingFields.joinToString(", ")}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { zeigeKundendaten = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Kundendaten jetzt ergänzen")
                    }
                }
            }
        }

        if (alreadyDealer) {
            Spacer(Modifier.height(12.dp))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Zustelloptionen", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text("Kostenloser Lieferservice im Umkreis", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SingleChoiceRow(deliveryRange, listOf("0" to "Kein Service", "10" to "10 km", "25" to "25 km")) { deliveryRange = it }
                    Text("Versand", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SingleChoiceRow(deliveryOption, listOf("0" to "Kein Versand", "1" to "Versand möglich")) { deliveryOption = it }
                    Text("Versandkosten (Pauschale)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SingleChoiceRow(deliveryCosts, listOf("0" to "Keine", "5" to "5 €", "6" to "6 €", "10" to "10 €")) { deliveryCosts = it }
                    Text("Abholung", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SingleChoiceRow(abholung, listOf("0" to "Nicht möglich", "1" to "Möglich")) { abholung = it }
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                scope.launch {
                    saving = true; msg = null
                    val ok = postForm("/deliveryRange/change/$userId", mapOf("deliveryRange" to deliveryRange, "deliveryOption" to deliveryOption, "deliveryCosts" to deliveryCosts, "Abholung" to abholung))
                    saving = false; msg = if (ok) "Zustelloptionen gespeichert" else "Fehler beim Speichern"
                }
            }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Zustelloptionen speichern")
            }
            Spacer(Modifier.height(12.dp))
            VerpackungCard(lucid, { lucid = it }, lucidKeinePflicht, { lucidKeinePflicht = it })
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                scope.launch {
                    saving = true; msg = null
                    msg = try {
                        val body = de.sags_mit_honig.shared.json.JSONObject().apply {
                            put("lucid", lucid.trim()); put("lucidKeinePflicht", lucidKeinePflicht)
                        }.toString()
                        val j = de.sags_mit_honig.shared.json.JSONObject(
                            de.sags_mit_honig.shared.net.SmhApi.postJson("$BASE/smh-app/user/verpackung", body, timeoutMs = 15_000).body)
                        if (j.optBoolean("success")) "Angaben zum Verpackungsgesetz gespeichert"
                        else j.optString("error").ifBlank { "Fehler beim Speichern" }
                    } catch (e: Exception) { "Keine Verbindung zum Server." }
                    saving = false
                }
            }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Verpackungsangaben speichern")
            }
            Spacer(Modifier.height(12.dp))
            // Steuerregelung (Dealer)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Steuerregelung für deine über die App verkauften Produkte", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Kleinunternehmerregelung", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (kleinunternehmer) "Aktiv — keine MwSt. auf Rechnungen (§ 19 UStG)" else "Inaktiv — MwSt. wird ausgewiesen",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = kleinunternehmer,
                            onCheckedChange = { ku ->
                                kleinunternehmer = ku
                                if (!ku) durchschnittssteuer = true
                            },
                        )
                    }
                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Durchschnittssatzbesteuerung",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (!kleinunternehmer) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            )
                            Text(
                                when {
                                    kleinunternehmer -> "Nicht verfügbar bei Kleinunternehmerregelung"
                                    durchschnittssteuer -> "Aktiv (§ 24 UStG)"
                                    else -> "Inaktiv"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = if (!kleinunternehmer) 1f else 0.38f
                                ),
                            )
                        }
                        Switch(
                            checked = durchschnittssteuer && !kleinunternehmer,
                            onCheckedChange = { if (!kleinunternehmer) durchschnittssteuer = it },
                            enabled = !kleinunternehmer,
                        )
                    }
                    HorizontalDivider()
                    Text(
                        when {
                            kleinunternehmer -> "Kein Ausweis von Umsatzsteuer auf Ihren Rechnungen. Hinweis gemäß § 19 UStG wird auf der Rechnung ausgewiesen."
                            durchschnittssteuer -> "Es wird der jeweils gültige landwirtschaftliche Durchschnittssteuersatz gemäß § 24 UStG auf Ihren Rechnungen ausgewiesen. Dieser beträgt aktuell 7,8 %."
                            else -> "Es wird die normale Umsatzsteuer in Deutschland auf Ihren Rechnungen ausgewiesen. Diese beträgt in Abhängigkeit der Produktkategorie aktuell 7 % oder 19 %."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                scope.launch {
                    saving = true; msg = null
                    postJson("/smh-app/user/kleinunternehmer", """{"kleinunternehmer":$kleinunternehmer}""")
                    postJson("/smh-app/user/durchschnittssteuer", """{"durchschnittssteuer":$durchschnittssteuer}""")
                    saving = false; msg = "Steuerregelung gespeichert"
                }
            }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Steuerregelung speichern")
            }
            Spacer(Modifier.height(16.dp)); HorizontalDivider(); Spacer(Modifier.height(16.dp))
            // SEPA-Mandat (Dealer)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SEPA-Lastschriftmandat", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Ich ermächtige sags-mit-honig.de, Zahlungen von meinem Bankkonto mittels Lastschrift einzuziehen. " +
                        "Zugleich weise ich mein Kreditinstitut an, die von sags-mit-honig.de auf mein Konto gezogenen Lastschriften einzulösen.\n\n" +
                        "Hinweis: Ich kann innerhalb von acht Wochen, beginnend mit dem Belastungsdatum, die Erstattung des belasteten Betrages verlangen. " +
                        "Es gelten dabei die mit meinem Kreditinstitut vereinbarten Bedingungen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider()
                    Text("Kontoinhaber: $firstname $lastname", style = MaterialTheme.typography.bodySmall)
                    if (street.isNotBlank()) Text("Adresse: $street $streetnumber, $zipcode $city", style = MaterialTheme.typography.bodySmall)
                    if (ibanMasked.isNotBlank()) Text("IBAN: $ibanMasked", style = MaterialTheme.typography.bodySmall)
                    Text("Zahlungsart: Wiederkehrende Zahlungen", style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    Text(
                        "Gläubiger: www.sags-mit-honig.de / Alexander Seeger (DE45ZZZ00002577710)\nvon-Eisenberg-Straße 5, 89356 Haldenwang",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (mandatErteilt) "Lastschriftmandat erteilt" else "Lastschriftmandat erteilen", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(
                            checked = mandatErteilt,
                            onCheckedChange = { newValue ->
                                if (!newValue) {
                                    showRevokeDialog = true
                                } else {
                                    mandatErteilt = true
                                    scope.launch {
                                        val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                                        val body = """{"mandatErteilt":true,"screen":"Händlerzugang"}""".toByteArray()
                                        try {
                                            val resp = withContext(Dispatchers.IO) {
                                                val conn = URL("$BASE/smh-app/user/mandat").openConnection() as HttpURLConnection
                                                conn.apply {
                                                    requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
                                                    connectTimeout = 10_000; readTimeout = 10_000
                                                    setRequestProperty("Content-Type", "application/json")
                                                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                                                    if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                                                    outputStream.write(body)
                                                }
                                                val code = conn.responseCode
                                                val text = conn.inputStream.bufferedReader().readText()
                                                conn.disconnect()
                                                code to text
                                            }
                                            if (resp.first != 200) mandatErteilt = false
                                            else {
                                                val mid = de.sags_mit_honig.shared.json.JSONObject(resp.second).optString("mandatId", "")
                                                if (mid.isNotBlank()) mandatId = mid
                                            }
                                        } catch (_: Exception) { mandatErteilt = false }
                                    }
                                }
                            },
                        )
                    }
                    if (mandatErteilt && mandatId.isNotBlank()) {
                        Text(
                            text  = "Mandat-ID: $mandatId",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            // Der Kündigen-Endpunkt setzt userRights hart auf USER zurück – das ist für
            // Verbandsrollen falsch (würde z.B. den Ortsgruppen-Zugriff kosten) und wird
            // serverseitig auch abgelehnt (businessAccount.cancel.php prüft userRights ===
            // "DEALER"). Für Verbandsrollen ist "Mandat widerrufen" oben der korrekte Weg,
            // den Business-Zugang zu beenden.
            if (userRights == "DEALER" || userRights == "ADMIN") {
                Spacer(Modifier.height(16.dp)); HorizontalDivider(); Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = {
                    scope.launch {
                        saving = true; msg = null
                        val ok = postForm("/businessAccount/cancel/$userId", emptyMap())
                        saving = false; msg = if (ok) "Händlerzugang wurde gekündigt." else "Fehler bei der Kündigung"
                    }
                }, enabled = !saving, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text("Händlerzugang kündigen")
                }
            }
        }

        if (!alreadyDealer && !dataMissing) {
            Spacer(Modifier.height(16.dp))
            // Entgelt-Hinweis
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Entgelt & Abrechnung", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    if (mindestpreisImker.isNotBlank() || prozentpreisImker.isNotBlank()) {
                        if (prozentpreisImker.isNotBlank()) {
                            Text("Provision: $prozentpreisImker % auf den Verkaufspreis",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (mindestpreisImker.isNotBlank()) {
                            Text("Mindestentgelt: $mindestpreisImker € pro Abrechnung",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        "Das Entgelt wird auf Ihrem Händlerkonto gesammelt und jeweils zum 15. des Folgemonats per Lastschrift eingezogen. " +
                        "Über das bezahlte Entgelt wird Ihnen eine Rechnung ausgestellt.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            // Steuerregelung
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Steuerregelung für deine verkauften Produkte über die App", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("Kleinunternehmerregelung", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (kleinunternehmer) "Aktiv — keine MwSt. auf Rechnungen (§ 19 UStG)" else "Inaktiv — MwSt. wird ausgewiesen",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = kleinunternehmer,
                            onCheckedChange = { ku ->
                                kleinunternehmer = ku
                                if (!ku) durchschnittssteuer = true
                            },
                        )
                    }
                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Durchschnittssatzbesteuerung",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (!kleinunternehmer) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            )
                            Text(
                                when {
                                    kleinunternehmer -> "Nicht verfügbar bei Kleinunternehmerregelung"
                                    durchschnittssteuer -> "Aktiv (§ 24 UStG)"
                                    else -> "Inaktiv"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = if (!kleinunternehmer) 1f else 0.38f
                                ),
                            )
                        }
                        Switch(
                            checked = durchschnittssteuer && !kleinunternehmer,
                            onCheckedChange = { if (!kleinunternehmer) durchschnittssteuer = it },
                            enabled = !kleinunternehmer,
                        )
                    }
                    HorizontalDivider()
                    Text(
                        when {
                            kleinunternehmer -> "Kein Ausweis von Umsatzsteuer auf Ihren Rechnungen. Hinweis gemäß § 19 UStG wird auf der Rechnung ausgewiesen."
                            durchschnittssteuer -> "Es wird der jeweils gültige landwirtschaftliche Durchschnittssteuersatz gemäß § 24 UStG auf Ihren Rechnungen ausgewiesen. Dieser beträgt aktuell 7,8 %."
                            else -> "Es wird die normale Umsatzsteuer in Deutschland auf Ihren Rechnungen ausgewiesen. Diese beträgt in Abhängigkeit der Produktkategorie aktuell 7 % oder 19 %."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            VerpackungCard(lucid, { lucid = it }, lucidKeinePflicht, { lucidKeinePflicht = it })
            Spacer(Modifier.height(12.dp))
            // SEPA-Mandat (Beantragen)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SEPA-Lastschriftmandat", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Ich ermächtige sags-mit-honig.de, Zahlungen von meinem Bankkonto mittels Lastschrift einzuziehen. " +
                        "Zugleich weise ich mein Kreditinstitut an, die von sags-mit-honig.de auf mein Konto gezogenen Lastschriften einzulösen.\n\n" +
                        "Hinweis: Ich kann innerhalb von acht Wochen, beginnend mit dem Belastungsdatum, die Erstattung des belasteten Betrages verlangen. " +
                        "Es gelten dabei die mit meinem Kreditinstitut vereinbarten Bedingungen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider()
                    Text("Kontoinhaber: $firstname $lastname", style = MaterialTheme.typography.bodySmall)
                    if (street.isNotBlank()) Text("Adresse: $street $streetnumber, $zipcode $city", style = MaterialTheme.typography.bodySmall)
                    if (ibanMasked.isNotBlank()) Text("IBAN: $ibanMasked", style = MaterialTheme.typography.bodySmall)
                    Text("Zahlungsart: Wiederkehrende Zahlungen", style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    Text(
                        "Gläubiger: www.sags-mit-honig.de / Alexander Seeger (DE45ZZZ00002577710)\nvon-Eisenberg-Straße 5, 89356 Haldenwang",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (mandatErteilt) "Lastschriftmandat erteilt" else "Lastschriftmandat erteilen", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(
                            checked = mandatErteilt,
                            onCheckedChange = { newValue ->
                                mandatErteilt = newValue
                                scope.launch {
                                    val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de")
                                    val body = """{"mandatErteilt":$newValue,"screen":"Händlerzugang beantragen"}""".toByteArray()
                                    try {
                                        val resp = withContext(Dispatchers.IO) {
                                            val conn = URL("$BASE/smh-app/user/mandat").openConnection() as HttpURLConnection
                                            conn.apply {
                                                requestMethod = "POST"; doOutput = true; instanceFollowRedirects = false
                                                connectTimeout = 10_000; readTimeout = 10_000
                                                setRequestProperty("Content-Type", "application/json")
                                                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                                                if (!cookies.isNullOrEmpty()) setRequestProperty("Cookie", cookies)
                                                outputStream.write(body)
                                            }
                                            val code = conn.responseCode
                                            val text = conn.inputStream.bufferedReader().readText()
                                            conn.disconnect()
                                            code to text
                                        }
                                        if (resp.first != 200) mandatErteilt = !newValue
                                        else if (newValue) {
                                            val mid = de.sags_mit_honig.shared.json.JSONObject(resp.second).optString("mandatId", "")
                                            if (mid.isNotBlank()) mandatId = mid
                                        }
                                    } catch (_: Exception) { mandatErteilt = !newValue }
                                }
                            },
                        )
                    }
                    if (mandatErteilt && mandatId.isNotBlank()) {
                        Text(
                            text  = "Mandat-ID: $mandatId",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                scope.launch {
                    saving = true; msg = null
                    postJson("/smh-app/user/kleinunternehmer", """{"kleinunternehmer":$kleinunternehmer}""")
                    postJson("/smh-app/user/durchschnittssteuer", """{"durchschnittssteuer":$durchschnittssteuer}""")
                    // Eigene Schnittstelle: liefert den echten Fehler statt einer HTML-Seite
                    msg = try {
                        val j = de.sags_mit_honig.shared.json.JSONObject(
                            de.sags_mit_honig.shared.net.SmhApi.postJson("$BASE/smh-app/business/beantragen",
                                de.sags_mit_honig.shared.json.JSONObject().apply {
                                    put("lucid", lucid.trim()); put("lucidKeinePflicht", lucidKeinePflicht)
                                }.toString(), timeoutMs = 15_000).body)
                        if (j.optBoolean("success")) {
                            userRights = j.optString("userRights", "DEALER")
                            "Händlerzugang beantragt! Ab dem nächsten Login ist der Business-Shop verfügbar."
                        } else j.optString("error").ifBlank { "Fehler bei der Beantragung" }
                    } catch (e: Exception) { "Keine Verbindung zum Server." }
                    saving = false
                }
            }, enabled = !saving && mandatErteilt && (lucidKeinePflicht || lucid.isNotBlank()), modifier = Modifier.fillMaxWidth()) {
                if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Händlerzugang jetzt beantragen")
            }
        }
    }
}

/** Verpackungsgesetz: LUCID-Registrierungsnummer (Pflicht beim Händlerantrag) oder Erklärung, keine verpackte Ware abzugeben. */
@Composable
private fun VerpackungCard(lucid: String, onLucid: (String) -> Unit, keinePflicht: Boolean, onKeinePflicht: (Boolean) -> Unit) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Verpackungsgesetz", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Text(
                "Wer verpackte Ware (z. B. Honig im Glas, Versandkarton) an private Endkunden abgibt, muss im Verpackungsregister LUCID " +
                "registriert sein und seine Verpackungen bei einem dualen System beteiligen. Wir sind verpflichtet, das zu prüfen.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(lucid, onLucid, label = { Text("LUCID-Registrierungsnummer (DE…)") }, singleLine = true,
                enabled = !keinePflicht, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = keinePflicht, onCheckedChange = onKeinePflicht)
                Text("Ich gebe über die Plattform keine verpackte Ware an private Endkunden ab.", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { runCatching { uriHandler.openUri("https://lucid.verpackungsregister.org") } }) {
                Text("Zur Registrierung bei LUCID")
            }
        }
    }
}

@Composable
private fun SingleChoiceRow(selected: String, options: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (key, label) ->
            FilterChip(selected = selected == key, onClick = { onSelect(key) }, label = { Text(label, style = MaterialTheme.typography.labelSmall) })
        }
    }
}

// ── Info-Seiten (Datenschutz, Impressum, AGB) ───────────────────────────────

@Composable
fun InfoWebViewScreen(title: String, url: String, onBack: () -> Unit, onLogout: () -> Unit = {}) {
    LocalPlatformScreens.current.WebPage(title = title, url = url, onBack = onBack)
}

@Composable
fun InfoPageScreen(title: String, path: String, onBack: () -> Unit) {
    var text    by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    val scope   = rememberCoroutineScope()

    LaunchedEffect(path) {
        scope.launch {
            text = withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val cookies = CookieManager.getInstance()
                        .getCookie("https://www.sags-mit-honig.de") ?: ""
                    val conn = URL("https://www.sags-mit-honig.de/index.php$path")
                        .openConnection() as HttpURLConnection
                    conn.apply {
                        connectTimeout = 10000; readTimeout = 10000
                        setRequestProperty("Cookie", cookies)
                    }
                    val body = conn.inputStream.bufferedReader().readText()
                    conn.disconnect()
                    try { de.sags_mit_honig.shared.json.JSONObject(body).optString("text", body) } catch (_: Exception) { body }
                } catch (e: Exception) { "Fehler beim Laden: ${e.message}" }
            }
            loading = false
        }
    }

    Scaffold(topBar = { SmhTopBar(title = title, canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text  = text ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

// ── Wiederverwendbares Form-Layout ──────────────────────────────────────────

@Composable
fun AccountFormScreen(
    title: String, onBack: () -> Unit, isLoading: Boolean, saving: Boolean, msg: String?,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(topBar = { SmhTopBar(title = title, canNavigateBack = true, onNavigateBack = onBack) }) { padding ->
        if (isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                content()
                if (msg != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(msg, style = MaterialTheme.typography.bodySmall,
                        color = if (msg.contains("Fehler") || msg.contains("stimmen")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(88.dp))
            }
        }
    }
}

// ── Vereinszugang beantragen ─────────────────────────────────────────────────

private val landesverbaendeVerein = listOf(
    "Imkerverband Brandenburg e.V.",
    "Imkerverband Hessen e.V.",
    "Imkerverband Mecklenburg-Vorpommern e.V.",
    "Imkerverband Niedersachsen-Bremen e.V.",
    "Imkerverband Rheinland-Pfalz e.V.",
    "Imkerverband Sachsen-Anhalt e.V.",
    "Imkerverband Schleswig-Holstein e.V.",
    "Imkerverband Thüringen e.V.",
    "Landesverband Badischer Imker e.V.",
    "Landesverband Bayerischer Imker e.V.",
    "Landesverband Berlin der Imker e.V.",
    "Landesverband Bremer Imker e.V.",
    "Landesverband der Imker Hansestadt Hamburg e.V.",
    "Landesverband der Imker Nordbaden e.V.",
    "Landesverband Rheinischer Imker e.V.",
    "Landesverband Saarlaendischer Imker e.V.",
    "Landesverband Saechsischer Imker e.V.",
    "Landesverband Westfaelischer und Lippischer Imker e.V.",
    "Landesverband Wuerttembergischer Imker e.V.",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VereinsZugangNativeScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()

    var vereinsbezeichnung     by remember { mutableStateOf("") }
    var vereinstyp             by remember { mutableStateOf("") }
    var vereinstypExpanded     by remember { mutableStateOf(false) }
    var bezirk                 by remember { mutableStateOf("") }
    var bezirkExpanded         by remember { mutableStateOf(false) }
    var bezirkeListe           by remember { mutableStateOf<List<String>>(emptyList()) }
    var vorsitzenderBestaetigt by remember { mutableStateOf(false) }
    var kommunikation          by remember { mutableStateOf(false) }
    var lvMitglied             by remember { mutableStateOf(false) }
    var lvName                 by remember { mutableStateOf("") }
    var lvExpanded             by remember { mutableStateOf(false) }
    var kontaktEmail           by remember { mutableStateOf("") }

    var saving           by remember { mutableStateOf(false) }
    var success          by remember { mutableStateOf(false) }
    var vereinEmail      by remember { mutableStateOf("") }
    var msg              by remember { mutableStateOf<String?>(null) }
    var monatspreisVerein by remember { mutableStateOf("2,99") }
    var showLvbPicker    by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val p = loadPortalParams("MonatspreisVerein")
        if (p["MonatspreisVerein"]?.isNotBlank() == true) monatspreisVerein = p["MonatspreisVerein"]!!
        // User-E-Mail als Vorbelegung laden
        try {
            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
            val me = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val conn = URL("$BASE/user/me").openConnection() as HttpURLConnection
                conn.apply { requestMethod = "GET"; connectTimeout = 8_000; readTimeout = 8_000; setRequestProperty("Cookie", cookies) }
                val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }?.bufferedReader()?.readText() ?: ""
                conn.disconnect(); raw
            }
            val userEmail = de.sags_mit_honig.shared.json.JSONObject(me).optString("email", "")
            if (userEmail.isNotBlank()) kontaktEmail = userEmail
        } catch (_: Exception) {}
        // Liste der Regierungsbezirke laden (nur für Bezirksverband-Anträge benötigt)
        try {
            val cookies = CookieManager.getInstance().getCookie("https://www.sags-mit-honig.de") ?: ""
            val raw = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val conn = URL("$BASE/smh-app/user/bezirk").openConnection() as HttpURLConnection
                conn.apply { requestMethod = "GET"; connectTimeout = 8_000; readTimeout = 8_000; setRequestProperty("Cookie", cookies) }
                val body = try { conn.inputStream } catch (e: Exception) { conn.errorStream }?.bufferedReader()?.readText() ?: ""
                conn.disconnect(); body
            }
            val arr = de.sags_mit_honig.shared.json.JSONObject(raw).optJSONArray("bezirke")
            if (arr != null) bezirkeListe = (0 until arr.length()).map { arr.getString(it) }
        } catch (_: Exception) {}
    }

    val vereinstypOptionen = listOf(
        "OVB" to "Ortsverein",
        "KVB" to "Kreisverband",
        "BVB" to "Bezirksverband",
        "LVB" to "Landesverband",
        "DIB" to "Deutscher Imkerbund",
    )

    val canSubmit = vereinsbezeichnung.isNotBlank() && vereinstyp.isNotBlank() &&
        vorsitzenderBestaetigt && kontaktEmail.isNotBlank() && (!lvMitglied || lvName.isNotBlank()) &&
        (vereinstyp != "BVB" || bezirk.isNotBlank())

    AccountFormScreen("Vereinszugang beantragen", onBack, false, saving, null) {

        if (success) {
            Card(
                colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Antrag eingereicht", style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    Text(
                        "Dein Antrag wurde gespeichert. Nach Pruefung wird der Vereinszugang freigeschaltet. " +
                        "Die Zugangsdaten werden an deine hinterlegte E-Mail-Adresse gesendet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    if (vereinEmail.isNotBlank()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.3f))
                        Text("Vereins-E-Mail: $vereinEmail",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Zurueck zum Kontomenu") }
            return@AccountFormScreen
        }

        // Info-Karte
        Card(
            colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Separater Vereinszugang", style = MaterialTheme.typography.titleSmall,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Mit einem separaten Vereinszugang kann dein Imkerverein vereinseigenen Honig ueber sags-mit-honig.de anbieten. " +
                    "Der Verein erhaelt eigene Anmeldedaten fuer die sags-mit-honig-App.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Vereinsbezeichnung
        OutlinedTextField(
            value         = vereinsbezeichnung,
            onValueChange = { vereinsbezeichnung = it },
            label         = { Text("Vereinsbezeichnung *") },
            singleLine    = true,
            modifier      = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(12.dp))

        // Vereinstyp Dropdown
        ExposedDropdownMenuBox(
            expanded         = vereinstypExpanded,
            onExpandedChange = { vereinstypExpanded = it },
        ) {
            OutlinedTextField(
                value         = vereinstypOptionen.firstOrNull { it.first == vereinstyp }?.second ?: "",
                onValueChange = {},
                readOnly      = true,
                label         = { Text("Vereinstyp *") },
                placeholder   = { Text("Bitte auswaehlen") },
                trailingIcon  = {
                    Icon(
                        if (vereinstypExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                    )
                },
                modifier  = Modifier.menuAnchor().fillMaxWidth(),
                singleLine = true,
            )
            ExposedDropdownMenu(
                expanded         = vereinstypExpanded,
                onDismissRequest = { vereinstypExpanded = false },
            ) {
                vereinstypOptionen.forEach { (code, label) ->
                    DropdownMenuItem(
                        text    = { Text(label, style = MaterialTheme.typography.bodySmall) },
                        onClick = { vereinstyp = code; vereinstypExpanded = false; if (code != "BVB") bezirk = "" },
                    )
                }
            }
        }

        if (vereinstyp == "BVB") {
            Spacer(Modifier.height(12.dp))
            ExposedDropdownMenuBox(
                expanded         = bezirkExpanded,
                onExpandedChange = { bezirkExpanded = it },
            ) {
                OutlinedTextField(
                    value         = bezirk,
                    onValueChange = {},
                    readOnly      = true,
                    label         = { Text("Regierungsbezirk *") },
                    placeholder   = { Text("Bitte auswaehlen") },
                    trailingIcon  = {
                        Icon(
                            if (bezirkExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                        )
                    },
                    modifier  = Modifier.menuAnchor().fillMaxWidth(),
                    singleLine = true,
                )
                ExposedDropdownMenu(
                    expanded         = bezirkExpanded,
                    onDismissRequest = { bezirkExpanded = false },
                ) {
                    bezirkeListe.forEach { b ->
                        DropdownMenuItem(
                            text    = { Text(b, style = MaterialTheme.typography.bodySmall) },
                            onClick = { bezirk = b; bezirkExpanded = false },
                        )
                    }
                }
            }
            Text(
                "Der Regierungsbezirk, für den dieser Bezirksverband zuständig ist.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        Spacer(Modifier.height(16.dp))

        // Verwendungszweck (Info)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier          = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = true, onCheckedChange = null, enabled = false)
                    Text(
                        "Fuer die Vermittlung von vereinseigenem Honig",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier          = Modifier.fillMaxWidth().clickable { kommunikation = !kommunikation },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = kommunikation, onCheckedChange = { kommunikation = it })
                    Text(
                        "Kommunikation innerhalb des Vereins (optional)",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Vorsitzender-Bestaetigung
        Card(
            modifier = Modifier.fillMaxWidth().clickable { vorsitzenderBestaetigt = !vorsitzenderBestaetigt },
            colors   = CardDefaults.cardColors(
                containerColor = if (vorsitzenderBestaetigt) MaterialTheme.colorScheme.secondaryContainer
                                 else                        MaterialTheme.colorScheme.surface,
            ),
        ) {
            Row(
                modifier          = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Checkbox(
                    checked         = vorsitzenderBestaetigt,
                    onCheckedChange = { vorsitzenderBestaetigt = it },
                )
                Text(
                    "Ich bestatige, als verantwortlicher Vorsitzender des Vereins zu handeln.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value         = kontaktEmail,
            onValueChange = { kontaktEmail = it },
            label         = { Text("Kontakt-E-Mail des Vereins *") },
            singleLine    = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email),
            modifier      = Modifier.fillMaxWidth(),
        )
        Text(
            "An diese Adresse werden Bestellbestätigungen und Benachrichtigungen für den Verein weitergeleitet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))

        // Landesverband-Mitgliedschaft
        Text("Verbandsmitgliedschaft", style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth().clickable { lvMitglied = !lvMitglied; if (!lvMitglied) lvName = "" },
        ) {
            Row(
                modifier          = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Mitglied in einem Landesverband", style = MaterialTheme.typography.bodyMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                    Text("DIB-Mitgliedsverband", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = lvMitglied, onCheckedChange = { lvMitglied = it; if (!it) lvName = "" })
            }
        }

        if (lvMitglied) {
            Spacer(Modifier.height(12.dp))
            ExposedDropdownMenuBox(
                expanded         = lvExpanded,
                onExpandedChange = { lvExpanded = it },
            ) {
                OutlinedTextField(
                    value         = lvName.ifBlank { "" },
                    onValueChange = {},
                    readOnly      = true,
                    label         = { Text("Landesverband *") },
                    placeholder   = { Text("Bitte auswaehlen") },
                    trailingIcon  = {
                        Icon(
                            if (lvExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                        )
                    },
                    modifier  = Modifier.menuAnchor().fillMaxWidth(),
                    singleLine = true,
                )
                ExposedDropdownMenu(
                    expanded         = lvExpanded,
                    onDismissRequest = { lvExpanded = false },
                ) {
                    landesverbaendeVerein.forEach { lv ->
                        DropdownMenuItem(
                            text    = { Text(lv, style = MaterialTheme.typography.bodySmall) },
                            onClick = { lvName = lv; lvExpanded = false },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))

        // Preishinweis
        Card(
            colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint   = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp).padding(top = 2.dp),
                )
                Text(
                    "Die Nutzung als Verein ist in den ersten 12 Monaten kostenlos. " +
                    "Wenn die App danach weiter genutzt wird, fallen pro Monat $monatspreisVerein € an " +
                    "und wird jährlich im Voraus für 12 Monate abgerechnet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        msg?.let {
            Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp))
        }

        if (showLvbPicker) {
            androidx.compose.ui.window.Dialog(onDismissRequest = { showLvbPicker = false }) {
                androidx.compose.material3.Surface(
                    shape = MaterialTheme.shapes.large,
                    tonalElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Landesverband auswählen",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 8.dp))
                        Text("Bitte wähle den Landesverband aus der Liste, um eine einheitliche Bezeichnung sicherzustellen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 12.dp))
                        androidx.compose.foundation.lazy.LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)
                        ) {
                            items(landesverbaendeVerein.size) { i ->
                                val lv = landesverbaendeVerein[i]
                                ListItem(
                                    headlineContent = { Text(lv, style = MaterialTheme.typography.bodyMedium) },
                                    modifier = Modifier.clickable {
                                        vereinsbezeichnung = lv
                                        showLvbPicker = false
                                    },
                                )
                                HorizontalDivider()
                            }
                        }
                        TextButton(onClick = { showLvbPicker = false }, modifier = Modifier.align(Alignment.End)) {
                            Text("Abbrechen")
                        }
                    }
                }
            }
        }

        Button(
            onClick = {
                if (vereinstyp == "LVB" && !landesverbaendeVerein.contains(vereinsbezeichnung.trim())) {
                    showLvbPicker = true
                } else scope.launch {
                    saving = true; msg = null
                    try {
                        val cookies = CookieManager.getInstance()
                            .getCookie("https://www.sags-mit-honig.de") ?: ""
                        val bodyJson = de.sags_mit_honig.shared.json.JSONObject().apply {
                            put("vereinsbezeichnung",     vereinsbezeichnung.trim())
                            put("vereinstyp",             vereinstyp)
                            put("vorsitzenderBestaetigt", vorsitzenderBestaetigt)
                            put("kommunikation",          kommunikation)
                            put("lvMitglied",             lvMitglied)
                            put("lvName",                 lvName)
                            put("bezirk",                 bezirk)
                            put("kontaktEmail",           kontaktEmail.trim())
                        }.toString()
                        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val conn = URL("$BASE/smh-app/verein/antrag")
                                .openConnection() as HttpURLConnection
                            conn.apply {
                                requestMethod = "POST"; doOutput = true
                                connectTimeout = 12_000; readTimeout = 12_000
                                setRequestProperty("Content-Type", "application/json")
                                setRequestProperty("Cookie", cookies)
                            }
                            conn.outputStream.use { it.write(bodyJson.toByteArray()) }
                            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                                ?.bufferedReader()?.readText() ?: ""
                            conn.disconnect()
                            raw
                        }
                        val json = de.sags_mit_honig.shared.json.JSONObject(result)
                        if (json.optBoolean("success", false)) {
                            vereinEmail = json.optString("vereinEmail", "")
                            success = true
                        } else {
                            msg = json.optString("error", "Unbekannter Fehler")
                        }
                    } catch (e: Exception) {
                        msg = "Verbindungsfehler: ${e.javaClass.simpleName}"
                    }
                    saving = false
                }
            },
            enabled  = canSubmit && !saving,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Text("Vereinszugang beantragen")
        }

        Spacer(Modifier.height(88.dp))
    }
}

// ── Vereinsfunktionen Untermenü ──────────────────────────────────────────────

@Composable
fun VereinsFunktionenScreen(onBack: () -> Unit) {
    var showZugang        by remember { mutableStateOf(false) }
    var showNetzwerk      by remember { mutableStateOf(false) }
    var showAustritt      by remember { mutableStateOf(false) }
    var showVereinEinlad  by remember { mutableStateOf(false) }
    var showBeitritt      by remember { mutableStateOf(false) }
    // „Mitglied in einem Imkerverein werden“ nur, wenn der Portal-Parameter DIGBEITRITTLVB auf „ja“ steht
    var beitrittVerfuegbar by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { beitrittVerfuegbar = digitalerBeitrittVerfuegbar() }

    if (showBeitritt)     { DigitalerBeitrittScreen(onBack = { showBeitritt = false }); return }
    if (showZugang)       { VereinsZugangNativeScreen(onBack       = { showZugang       = false }); return }
    if (showNetzwerk)     { VereinsNetzwerkNativeScreen(onBack     = { showNetzwerk     = false }); return }
    if (showAustritt)     { VereinsAustrittNativeScreen(onBack     = { showAustritt     = false }); return }
    if (showVereinEinlad) { VereinEinladenNativeScreen(onBack      = { showVereinEinlad = false }); return }

    AccountFormScreen("Vereinsfunktionen", onBack, false, false, null) {
        if (beitrittVerfuegbar) {
            Card(
                onClick  = { showBeitritt = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Mitglied in einem Imkerverein werden",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                    Text("Digitaler Beitrittsantrag über deinen Landesverband – ohne Papier.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Card(
            onClick  = { showNetzwerk = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Ich bin bereits Mitglied in einem Verein",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text("Tretet einer bereits registrierten Ortsgruppe in der App bei.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(
            onClick  = { showAustritt = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Aus Vereinsgruppe austreten",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(4.dp))
                Text("Beendet die Mitgliedschaft in einer beigetretenen Ortsgruppe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))
        Card(
            onClick  = { showVereinEinlad = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Einen Verein einladen",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text("Lade einen Imkerverein ein, die sags-mit-honig App zu nutzen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(
            onClick  = { showZugang = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Vereinszugang beantragen",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text("Registriert euren Imkerverein und erhaltet eigene Anmeldedaten für die sags-mit-honig-App.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ── Einen Verein einladen ─────────────────────────────────────────────────────

private suspend fun sendVereinEinladung(email: String): Pair<Boolean, String?> =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val body = de.sags_mit_honig.shared.json.JSONObject().apply { put("email", email) }.toString().toByteArray()
            val conn = URL("$BASE/smh-app/verein/einladen/verein")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 12_000; readTimeout = 12_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                setRequestProperty("Cookie", cookies)
                outputStream.write(body)
            }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val j = de.sags_mit_honig.shared.json.JSONObject(raw)
            if (j.optBoolean("success", false)) Pair(true, null)
            else Pair(false, j.optString("error", "Unbekannter Fehler"))
        } catch (e: Exception) { Pair(false, "Verbindungsfehler: ${e.message}") }
    }

@Composable
fun VereinEinladenNativeScreen(onBack: () -> Unit) {
    val scope   = rememberCoroutineScope()
    var email   by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var success by remember { mutableStateOf(false) }
    var error   by remember { mutableStateOf<String?>(null) }

    AccountFormScreen("Einen Verein einladen", onBack, false, sending, null) {
        if (success) {
            Card(
                colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Einladung gesendet",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text("Die Einladungsmail wurde an $email gesendet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick  = { email = ""; success = false; error = null },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Weitere Einladung senden") }
            return@AccountFormScreen
        }

        Card(
            colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "Kennst du einen Imkerverein, der die App noch nicht nutzt? " +
                "Gib hier die E-Mail-Adresse ein und wir schicken eine Einladung.",
                modifier = Modifier.padding(14.dp),
                style    = MaterialTheme.typography.bodySmall,
                color    = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value         = email,
            onValueChange = { email = it; error = null },
            label         = { Text("E-Mail-Adresse des Vereins") },
            singleLine    = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Email,
                imeAction    = androidx.compose.ui.text.input.ImeAction.Send,
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                onSend = {
                    if (email.isNotBlank() && !sending) {
                        scope.launch {
                            sending = true
                            val (ok, err) = sendVereinEinladung(email.trim())
                            sending = false
                            if (ok) success = true else error = err
                        }
                    }
                }
            ),
            modifier = Modifier.fillMaxWidth(),
            enabled  = !sending,
        )
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                scope.launch {
                    sending = true; error = null
                    val (ok, err) = sendVereinEinladung(email.trim())
                    sending = false
                    if (ok) success = true else error = err
                }
            },
            enabled  = email.isNotBlank() && !sending,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (sending) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary)
            else Text("Einladung senden")
        }
        Spacer(Modifier.height(88.dp))
    }
}

// ── Vereinsaustritt ──────────────────────────────────────────────────────────

private data class BeigetreteneGruppe(
    val beitrittId: Int,
    val vereinAntragId: Int,
    val vereinName: String,
    val status: String,
)

private suspend fun loadBeigetreteneGruppen(): Pair<List<BeigetreteneGruppe>, String?> =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val conn = URL("$BASE/smh-app/verein/austritt")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "GET"; connectTimeout = 12_000; readTimeout = 12_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                setRequestProperty("Cookie", cookies)
            }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val json = de.sags_mit_honig.shared.json.JSONObject(raw)
            if (!json.optBoolean("success", false))
                return@withContext Pair(emptyList(), json.optString("error", "Fehler"))
            val arr = json.optJSONArray("gruppen") ?: return@withContext Pair(emptyList(), null)
            val list = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                BeigetreteneGruppe(
                    beitrittId     = o.optInt("beitrittId"),
                    vereinAntragId = o.optInt("vereinAntragId"),
                    vereinName     = o.optString("vereinName"),
                    status         = o.optString("status"),
                )
            }
            Pair(list, null)
        } catch (e: Exception) { Pair(emptyList(), "Verbindungsfehler: ${e.message}") }
    }

private suspend fun sendAustritt(vereinAntragId: Int): Pair<Boolean, String?> =
    withContext(Dispatchers.IO) {
        try {
            val cookies = CookieManager.getInstance()
                .getCookie("https://www.sags-mit-honig.de") ?: ""
            val body = de.sags_mit_honig.shared.json.JSONObject().apply { put("vereinAntragId", vereinAntragId) }
                .toString().toByteArray()
            val conn = URL("$BASE/smh-app/verein/austritt")
                .openConnection() as HttpURLConnection
            conn.apply {
                requestMethod = "POST"; doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 12_000; readTimeout = 12_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; SagsMitHonig)")
                setRequestProperty("Cookie", cookies)
                outputStream.write(body)
            }
            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            val json = de.sags_mit_honig.shared.json.JSONObject(raw)
            if (json.optBoolean("success", false)) Pair(true, null)
            else Pair(false, json.optString("error", "Unbekannter Fehler"))
        } catch (e: Exception) { Pair(false, "Verbindungsfehler: ${e.message}") }
    }

@Composable
fun VereinsAustrittNativeScreen(onBack: () -> Unit) {
    val scope         = rememberCoroutineScope()
    val appActions    = LocalAppActions.current
    var loading by remember { mutableStateOf(true) }
    var gruppen by remember { mutableStateOf<List<BeigetreteneGruppe>>(emptyList()) }
    var fehler  by remember { mutableStateOf<String?>(null) }

    // Sicherheitsdialog
    var confirmGruppe  by remember { mutableStateOf<BeigetreteneGruppe?>(null) }
    var actionLoading  by remember { mutableStateOf(false) }
    var actionMsg      by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            loading = true; fehler = null
            val (list, err) = loadBeigetreteneGruppen()
            gruppen = list; fehler = err; loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    // Bestätigungsdialog
    confirmGruppe?.let { gruppe ->
        AlertDialog(
            onDismissRequest = { if (!actionLoading) confirmGruppe = null },
            title = { Text("Aus Gruppe austreten?") },
            text  = {
                Text(
                    "Möchtest du wirklich aus \"${gruppe.vereinName}\" austreten? " +
                    "Der Ortsvorsitzende wird benachrichtigt. Diese Aktion kann nicht rückgängig gemacht werden.",
                )
            },
            confirmButton = {
                Button(
                    enabled = !actionLoading,
                    colors  = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        scope.launch {
                            actionLoading = true
                            val (ok, err) = sendAustritt(gruppe.vereinAntragId)
                            actionLoading = false
                            confirmGruppe = null
                            if (ok) {
                                // Sicherheitsrelevant: Nach einem Austritt darf das Ortsgruppenmenü
                                // nicht bis zum nächsten manuellen Logout sichtbar bleiben - daher
                                // hier verbindlich und sofort abmelden statt nur die Liste neu zu laden.
                                appActions.showMessage(
                                    "Du bist aus \"${gruppe.vereinName}\" ausgetreten. Du wirst zur Sicherheit abgemeldet.",
                                )
                                appActions.logout()
                            } else {
                                actionMsg = err ?: "Unbekannter Fehler"
                            }
                        }
                    },
                ) {
                    if (actionLoading)
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError)
                    else Text("Austreten")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmGruppe = null }, enabled = !actionLoading) {
                    Text("Abbrechen")
                }
            },
        )
    }

    AccountFormScreen("Aus Gruppe austreten", onBack, loading, false, null) {
        actionMsg?.let {
            Card(
                colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(it, modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
            Spacer(Modifier.height(12.dp))
        }

        fehler?.let {
            Card(
                colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(it, modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }

        if (!loading && gruppen.isEmpty() && fehler == null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Du bist aktuell keiner Vereinsgruppe beigetreten.",
                    modifier = Modifier.padding(14.dp),
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        gruppen.forEach { gruppe ->
            Card(
                onClick  = { confirmGruppe = gruppe },
                modifier = Modifier.fillMaxWidth(),
                colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(gruppe.vereinName, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(2.dp))
                        BeitrittStatusBadge(gruppe.status)
                    }
                    Icon(
                        imageVector        = androidx.compose.material.icons.Icons.Default.ExitToApp,
                        contentDescription = "Austreten",
                        tint               = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(88.dp))
    }
}

// ── Status-Badge für Beitritt ──────────────────────────────────────────────────

@Composable
private fun BeitrittStatusBadge(status: String) {
    val (label, color) = when (status) {
        "pending" -> Pair("Beantragt",   MaterialTheme.colorScheme.primary)
        "active"  -> Pair("Beigetreten", MaterialTheme.colorScheme.tertiary)
        else      -> Pair(status,         MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = color.copy(alpha = 0.14f),
    ) {
        Text(
            text     = label,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style    = MaterialTheme.typography.labelSmall,
            color    = color,
        )
    }
}

// ── Verein beitreten ─────────────────────────────────────────────────────────

private data class OrtsGruppe(val id: Int, val name: String)

private suspend fun loadBeitrittMap(): Map<Int, String> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("$BASE/smh-app/verein/mein-status")
            .openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Cookie", cookies) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val mapJson = de.sags_mit_honig.shared.json.JSONObject(raw).optJSONObject("beitrittMap")
            ?: return@withContext emptyMap()
        val result = mutableMapOf<Int, String>()
        mapJson.keys().forEach { key -> result[key.toIntOrNull() ?: return@forEach] = mapJson.getString(key) }
        result
    } catch (e: Exception) { emptyMap() }
}

private suspend fun loadOrtsgruppen(): List<OrtsGruppe> = withContext(Dispatchers.IO) {
    try {
        val cookies = CookieManager.getInstance()
            .getCookie("https://www.sags-mit-honig.de") ?: ""
        val conn = URL("$BASE/smh-app/verein/ortsgruppen")
            .openConnection() as HttpURLConnection
        conn.apply { requestMethod = "GET"; connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Cookie", cookies) }
        val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
            ?.bufferedReader()?.readText() ?: ""
        conn.disconnect()
        val arr = de.sags_mit_honig.shared.json.JSONObject(raw).optJSONArray("items") ?: return@withContext emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            OrtsGruppe(o.optInt("id"), o.optString("name"))
        }
    } catch (e: Exception) { emptyList() }
}

@Composable
fun VereinsNetzwerkNativeScreen(onBack: () -> Unit) {
    val scope        = rememberCoroutineScope()
    var loading      by remember { mutableStateOf(true) }
    var gruppen      by remember { mutableStateOf<List<OrtsGruppe>>(emptyList()) }
    var beitrittMap  by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var search       by remember { mutableStateOf("") }
    var selected     by remember { mutableStateOf<OrtsGruppe?>(null) }
    var saving       by remember { mutableStateOf(false) }
    var success      by remember { mutableStateOf(false) }
    var msg          by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        gruppen     = loadOrtsgruppen()
        beitrittMap = loadBeitrittMap()
        loading     = false
    }

    AccountFormScreen("Vereinsgruppe beitreten", onBack, loading, saving, null) {
        if (success) {
            Card(
                colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Antrag gesendet",
                        style      = MaterialTheme.typography.titleSmall,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        color      = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text("Dein Beitrittsantrag wurde an den Ortsvorsitzenden weitergeleitet. Nach dessen Freigabe wirst du automatisch in die Ortsgruppe in der App aufgenommen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
            return@AccountFormScreen
        }

        // Info-Box
        Card(
            colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Hinweis", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(
                    "Alle abgesendeten Formulare werden zunächst an den Ortsvorsitzenden gesendet. " +
                    "Nach dessen Freigabe erfolgt automatisch die Aufnahme in die Ortsgruppe in der App.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Ortsgruppe auswählen", style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value         = search,
            onValueChange = { search = it },
            label         = { Text("Suche") },
            leadingIcon   = { Icon(androidx.compose.material.icons.Icons.Default.Search, contentDescription = null) },
            trailingIcon  = if (search.isNotBlank()) ({
                IconButton(onClick = { search = "" }) {
                    Icon(androidx.compose.material.icons.Icons.Default.Clear, contentDescription = "Löschen")
                }
            }) else null,
            singleLine    = true,
            modifier      = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))

        val filtered = remember(gruppen, search) {
            if (search.isBlank()) gruppen
            else gruppen.filter { it.name.contains(search, ignoreCase = true) }
        }

        if (!loading && filtered.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (search.isNotBlank()) "Keine Ortsgruppe gefunden."
                    else "Wenn dein Verein noch nicht erscheint, wurde für diesen noch kein separater Vereinszugang beantragt.",
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp),
                )
            }
        } else {
            filtered.forEach { gruppe ->
                val isSelected = selected?.id == gruppe.id
                Card(
                    onClick  = { selected = gruppe },
                    modifier = Modifier.fillMaxWidth(),
                    colors   = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                         else            MaterialTheme.colorScheme.surface,
                    ),
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = isSelected, onClick = { selected = gruppe })
                        Spacer(Modifier.width(8.dp))
                        Text(gruppe.name, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f))
                        val bStatus = beitrittMap[gruppe.id]
                        if (bStatus != null) {
                            Spacer(Modifier.width(8.dp))
                            BeitrittStatusBadge(bStatus)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            // Hinweis wenn kein Verein sichtbar
            Spacer(Modifier.height(4.dp))
            Text(
                "Wenn dein Verein noch nicht erscheint, wurde für diesen noch kein separater Vereinszugang beantragt.",
                style    = MaterialTheme.typography.bodySmall,
                color    = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        Spacer(Modifier.height(16.dp))
        msg?.let {
            Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp))
        }

        Button(
            onClick = {
                scope.launch {
                    saving = true; msg = null
                    try {
                        val cookies = CookieManager.getInstance()
                            .getCookie("https://www.sags-mit-honig.de") ?: ""
                        val bodyJson = de.sags_mit_honig.shared.json.JSONObject().apply {
                            put("vereinAntragId", selected!!.id)
                        }.toString()
                        data class HttpResult(val code: Int, val body: String)
                        val result = withContext(Dispatchers.IO) {
                            val bodyBytes = bodyJson.toByteArray()
                            val conn = URL("$BASE/smh-app/verein/beitritt")
                                .openConnection() as HttpURLConnection
                            conn.apply {
                                requestMethod = "POST"; doOutput = true
                                instanceFollowRedirects = false
                                connectTimeout = 12_000; readTimeout = 12_000
                                setRequestProperty("Content-Type", "application/json")
                                setRequestProperty("Content-Length", bodyBytes.size.toString())
                                setRequestProperty("Cookie", cookies)
                            }
                            conn.outputStream.use { it.write(bodyBytes) }
                            val code = conn.responseCode
                            val raw = try { conn.inputStream } catch (e: Exception) { conn.errorStream }
                                ?.bufferedReader()?.readText() ?: ""
                            conn.disconnect()
                            HttpResult(code, raw)
                        }
                        if (result.body.trimStart().startsWith("{")) {
                            val json = de.sags_mit_honig.shared.json.JSONObject(result.body)
                            if (json.optBoolean("success", false)) {
                                success = true
                            } else {
                                msg = json.optString("error", "Unbekannter Fehler")
                            }
                        } else {
                            msg = "HTTP ${result.code}: ${result.body.take(120).ifBlank { "(leer)" }}"
                        }
                    } catch (e: Exception) {
                        msg = "Verbindungsfehler: ${e.message ?: e.javaClass.simpleName}"
                    }
                    saving = false
                }
            },
            enabled  = selected != null && !saving,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Text("Beitrittsantrag senden")
        }

        Spacer(Modifier.height(88.dp))
    }
}
