package de.sags_mit_honig.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import de.sags_mit_honig.app.utils.RegisterClient
import de.sags_mit_honig.app.utils.RegisterData
import de.sags_mit_honig.shared.ui.LocalAppActions
import kotlinx.coroutines.launch

private fun generateStrongPassword(): String {
    val upper   = ('A'..'Z').toList()
    val lower   = ('a'..'z').toList()
    val digits  = ('0'..'9').toList()
    val special = listOf('!', '@', '#', '$', '%', '&', '*', '-', '+', '?')
    val chars   = (upper.shuffled().take(3) +
                   lower.shuffled().take(4) +
                   digits.shuffled().take(3) +
                   special.shuffled().take(2)).shuffled()
    return chars.joinToString("")
}

@Composable
fun RegisterScreen(
    onBack: () -> Unit,
    onRegisterSuccess: (email: String, password: String) -> Unit,
    onNavigateToLogin: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val appActions = LocalAppActions.current

    var firstname by remember { mutableStateOf("") }
    var lastname by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var email2 by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var password2 by remember { mutableStateOf("") }
    var street by remember { mutableStateOf("") }
    var streetnumber by remember { mutableStateOf("") }
    var zipcode by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }

    var passwordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var registrationDone by remember { mutableStateOf(false) }

    if (registrationDone) {
        Scaffold(
            topBar = {
                de.sags_mit_honig.app.ui.components.SmhTopBar(
                    title           = "Registrierung",
                    canNavigateBack = true,
                    onNavigateBack  = onBack,
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.MarkEmailRead,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text  = "Fast geschafft!",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text  = "Wir haben dir eine Bestätigungs-E-Mail an $email gesendet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text  = "Bitte klicke auf den Link in der E-Mail, um deine Registrierung abzuschließen. Erst danach kannst du dich anmelden.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(32.dp))
                Button(
                    onClick  = { (onNavigateToLogin ?: onBack).invoke() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Zur Anmeldung")
                }
            }
        }
        return
    }

    Scaffold(
        topBar = {
            de.sags_mit_honig.app.ui.components.SmhTopBar(
                title           = "Registrierung",
                canNavigateBack = true,
                onNavigateBack  = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text("Pflichtangaben", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = firstname, onValueChange = { firstname = it },
                label = { Text("Vorname") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = lastname, onValueChange = { lastname = it },
                label = { Text("Nachname") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = email, onValueChange = { email = it },
                label = { Text("E-Mail") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = password, onValueChange = { password = it },
                label = { Text("Passwort") }, singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (passwordVisible) "Passwort verbergen" else "Passwort anzeigen",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = password2, onValueChange = { password2 = it },
                label = { Text("Passwort wiederholen") }, singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (passwordVisible) "Passwort verbergen" else "Passwort anzeigen",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(4.dp))
            TextButton(
                onClick = {
                    val generated = generateStrongPassword()
                    password = generated
                    password2 = generated
                    passwordVisible = true
                },
                modifier = Modifier.align(Alignment.End),
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Starkes Passwort vorschlagen")
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(16.dp))
            Text("Optional", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = street, onValueChange = { street = it },
                    label = { Text("Straße") }, singleLine = true,
                    modifier = Modifier.weight(3f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedTextField(
                    value = streetnumber, onValueChange = { streetnumber = it },
                    label = { Text("Nr") }, singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = zipcode, onValueChange = { zipcode = it },
                    label = { Text("PLZ") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedTextField(
                    value = city, onValueChange = { city = it },
                    label = { Text("Ort") }, singleLine = true,
                    modifier = Modifier.weight(3f),
                )
            }

            if (errorMessage.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text  = errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    errorMessage = when {
                        firstname.isBlank() || lastname.isBlank() ->
                            "Bitte Vor- und Nachname angeben."
                        email.isBlank() ->
                            "Bitte E-Mail-Adresse angeben."
password.isBlank() || password != password2 ->
                            "Passwörter stimmen nicht überein."
                        else -> ""
                    }
                    if (errorMessage.isEmpty()) {
                        scope.launch {
                            isLoading = true
                            val err = RegisterClient.register(
                                RegisterData(
                                    firstname    = firstname,
                                    lastname     = lastname,
                                    email        = email,
                                    email2       = email,
                                    password     = password,
                                    password2    = password2,
                                    street       = street,
                                    streetnumber = streetnumber,
                                    zipcode      = zipcode,
                                    city         = city,
                                )
                            )
                            isLoading = false
                            if (err == null) {
                                appActions.saveCredentials(email, password)
                                registrationDone = true
                            } else {
                                errorMessage = err
                            }
                        }
                    }
                },
                enabled  = !isLoading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier    = Modifier.size(20.dp),
                        color       = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text("Account anlegen")
                }
            }
        }
    }
}