package de.sags_mit_honig.shared.compat

import platform.Foundation.NSUserDefaults

actual fun sharedPreferences(name: String): SharedPreferences = UserDefaultsPreferences(name)

private class UserDefaultsPreferences(name: String) : SharedPreferences {
    private val d = NSUserDefaults(suiteName = name)

    override fun contains(key: String) = d.objectForKey(key) != null
    override fun getBoolean(key: String, defValue: Boolean) = if (contains(key)) d.boolForKey(key) else defValue
    override fun getString(key: String, defValue: String?) = d.stringForKey(key) ?: defValue
    override fun getInt(key: String, defValue: Int) = if (contains(key)) d.integerForKey(key).toInt() else defValue
    override fun getLong(key: String, defValue: Long) = if (contains(key)) d.integerForKey(key) else defValue

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        // Änderungen sammeln und erst bei apply()/commit() schreiben (wie Android)
        private val changes = mutableListOf<() -> Unit>()
        override fun putBoolean(key: String, value: Boolean) = apply { changes += { d.setBool(value, key) } }
        override fun putString(key: String, value: String?) = apply {
            changes += { if (value == null) d.removeObjectForKey(key) else d.setObject(value, key) }
        }
        override fun putInt(key: String, value: Int) = apply { changes += { d.setInteger(value.toLong(), key) } }
        override fun putLong(key: String, value: Long) = apply { changes += { d.setInteger(value, key) } }
        override fun remove(key: String) = apply { changes += { d.removeObjectForKey(key) } }
        override fun clear() = apply {
            changes += { d.dictionaryRepresentation().keys.forEach { k -> (k as? String)?.let(d::removeObjectForKey) } }
        }
        override fun apply() { changes.forEach { it() }; changes.clear() }
        override fun commit(): Boolean { apply(); return true }
    }
}
