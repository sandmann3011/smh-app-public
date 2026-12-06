package de.sags_mit_honig.shared.compat

import kotlinx.browser.localStorage

/** Browser: localStorage, Schlüssel mit dem Namen der „Datei“ vorangestellt. */
actual fun sharedPreferences(name: String): SharedPreferences = LocalStoragePreferences("$name.")

private class LocalStoragePreferences(private val prefix: String) : SharedPreferences {
    private fun raw(key: String): String? = localStorage.getItem(prefix + key)

    override fun getBoolean(key: String, defValue: Boolean) = raw(key)?.toBooleanStrictOrNull() ?: defValue
    override fun getString(key: String, defValue: String?) = raw(key) ?: defValue
    override fun getInt(key: String, defValue: Int) = raw(key)?.toIntOrNull() ?: defValue
    override fun getLong(key: String, defValue: Long) = raw(key)?.toLongOrNull() ?: defValue
    override fun contains(key: String) = raw(key) != null

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val changes = mutableListOf<() -> Unit>()
        private fun put(key: String, value: String?) = apply {
            changes += { if (value == null) localStorage.removeItem(prefix + key) else localStorage.setItem(prefix + key, value) }
        }
        override fun putBoolean(key: String, value: Boolean) = put(key, value.toString())
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putInt(key: String, value: Int) = put(key, value.toString())
        override fun putLong(key: String, value: Long) = put(key, value.toString())
        override fun remove(key: String) = put(key, null)
        override fun clear() = apply {
            changes += {
                val keys = (0 until localStorage.length).mapNotNull { localStorage.key(it) }.filter { it.startsWith(prefix) }
                keys.forEach { localStorage.removeItem(it) }
            }
        }
        override fun apply() { changes.forEach { it() }; changes.clear() }
        override fun commit(): Boolean { apply(); return true }
    }
}
