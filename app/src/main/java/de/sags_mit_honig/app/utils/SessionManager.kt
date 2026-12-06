package de.sags_mit_honig.app.utils

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SessionManager(private val context: Context) {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs: SharedPreferences = try {
        EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    } catch (e: Exception) {
        Log.e("SessionManager", "EncryptedSharedPreferences korrupt, lösche und erstelle neu", e)
        context.deleteSharedPreferences(PREFS_NAME)
        EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    var savedEmail: String
        get() = prefs.getString(KEY_EMAIL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_EMAIL, value).apply()

    var savedPassword: String
        get() = prefs.getString(KEY_PASSWORD, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PASSWORD, value).apply()

    /** Sicherungs-Kennwort der Chat-Sicherung für Konten ohne Passwort (Google/Apple). */
    fun sicherungsKennwort(userId: Int): String? = prefs.getString("backup_secret_$userId", null)
    fun sicherungsKennwort(userId: Int, kennwort: String) = prefs.edit().putString("backup_secret_$userId", kennwort).apply()

    var isLoggedIn: Boolean
        get() = prefs.getBoolean(KEY_LOGGED_IN, false)
        set(value) = prefs.edit().putBoolean(KEY_LOGGED_IN, value).apply()

    var biometricEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC, false)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRIC, value).apply()

    var savedRole: String
        get() = prefs.getString(KEY_ROLE, "GUEST") ?: "GUEST"
        set(value) = prefs.edit().putString(KEY_ROLE, value).apply()

    fun hasCredentials(): Boolean =
        savedEmail.isNotEmpty() && savedPassword.isNotEmpty()

    // Multi-account support
    private var accountsList: List<String>
        get() = (prefs.getString(KEY_ACCOUNTS_LIST, "") ?: "")
            .split(",").map { it.trim() }.filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString(KEY_ACCOUNTS_LIST, value.joinToString(",")).apply()

    fun getSavedAccounts(): List<String> {
        // Bestehenden Legacy-Account (savedEmail) einmalig in die Liste migrieren
        val list = accountsList.toMutableList()
        val legacy = savedEmail
        if (legacy.isNotEmpty() && !list.contains(legacy)) {
            list.add(legacy)
            accountsList = list
            if (savedPassword.isNotEmpty()) {
                prefs.edit().putString("$KEY_ACCOUNT_PW_PREFIX$legacy", savedPassword).apply()
            }
        }
        return list
    }

    fun saveAccountCredentials(email: String, password: String) {
        val current = accountsList.toMutableList()
        if (!current.contains(email)) current.add(email)
        accountsList = current
        prefs.edit()
            .putString("$KEY_ACCOUNT_PW_PREFIX$email", password)
            .apply()
    }

    fun getAccountPassword(email: String): String =
        prefs.getString("$KEY_ACCOUNT_PW_PREFIX$email", "") ?: ""

    fun removeAccount(email: String) {
        val updated = accountsList.filter { it != email }
        accountsList = updated
        prefs.edit().remove("$KEY_ACCOUNT_PW_PREFIX$email").apply()
    }

    fun clearSession() {
        // Nur Session-Status löschen — Credentials und biometricEnabled bleiben erhalten,
        // damit Fingerprint-Login nach Abmelden / App-Neustart weiter möglich ist.
        prefs.edit()
            .remove(KEY_LOGGED_IN)
            .remove(KEY_ROLE)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME     = "smh_secure_prefs"
        private const val KEY_EMAIL      = "email"
        private const val KEY_PASSWORD   = "password"
        private const val KEY_LOGGED_IN  = "logged_in"
        private const val KEY_BIOMETRIC  = "biometric_enabled"
        private const val KEY_ROLE              = "user_role"
        private const val KEY_ACCOUNTS_LIST     = "accounts_list"
        private const val KEY_ACCOUNT_PW_PREFIX = "account_pw_"
    }
}
