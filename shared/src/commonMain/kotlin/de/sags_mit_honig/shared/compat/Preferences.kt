package de.sags_mit_honig.shared.compat

/**
 * Nachbildung von android.content.SharedPreferences (Teilmenge).
 * Android: echte SharedPreferences mit gleichem Dateinamen (bestehende
 * Einstellungen bleiben erhalten). iOS: NSUserDefaults-Suite gleichen Namens.
 */
interface SharedPreferences {
    fun getBoolean(key: String, defValue: Boolean): Boolean
    fun getString(key: String, defValue: String?): String?
    fun getInt(key: String, defValue: Int): Int
    fun getLong(key: String, defValue: Long): Long
    fun contains(key: String): Boolean
    fun edit(): Editor

    interface Editor {
        fun putBoolean(key: String, value: Boolean): Editor
        fun putString(key: String, value: String?): Editor
        fun putInt(key: String, value: Int): Editor
        fun putLong(key: String, value: Long): Editor
        fun remove(key: String): Editor
        fun clear(): Editor
        fun apply()
        fun commit(): Boolean
    }
}

/** Ersatz für context.getSharedPreferences(name, Context.MODE_PRIVATE). */
expect fun sharedPreferences(name: String): SharedPreferences

/**
 * Platzhalter für android.content.Context im übernommenen Code: wird dort meist
 * nur durchgereicht, um an SharedPreferences zu kommen. Alles andere
 * (startActivity, contentResolver …) gibt es bewusst nicht – solche Stellen
 * müssen beim Umzug explizit plattformunabhängig gelöst werden.
 */
class Context internal constructor() {
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = sharedPreferences(name)

    companion object {
        const val MODE_PRIVATE = 0
    }
}

/** Ersatz für androidx.compose.ui.platform.LocalContext im übernommenen Code. */
val LocalContext = androidx.compose.runtime.staticCompositionLocalOf { Context() }
