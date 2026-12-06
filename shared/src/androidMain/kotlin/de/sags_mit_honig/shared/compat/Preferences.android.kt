package de.sags_mit_honig.shared.compat

import android.content.Context
import android.content.SharedPreferences as AndroidPrefs

/** Muss beim App-Start gesetzt werden (MainActivity), damit shared-Code auf Android-Dienste zugreifen kann. */
object AndroidPlatform {
    lateinit var appContext: Context
        private set

    fun init(context: Context) { appContext = context.applicationContext }
}

actual fun sharedPreferences(name: String): SharedPreferences =
    AndroidSharedPreferences(AndroidPlatform.appContext.getSharedPreferences(name, Context.MODE_PRIVATE))

private class AndroidSharedPreferences(private val p: AndroidPrefs) : SharedPreferences {
    override fun getBoolean(key: String, defValue: Boolean) = p.getBoolean(key, defValue)
    override fun getString(key: String, defValue: String?) = p.getString(key, defValue)
    override fun getInt(key: String, defValue: Int) = p.getInt(key, defValue)
    override fun getLong(key: String, defValue: Long) = p.getLong(key, defValue)
    override fun contains(key: String) = p.contains(key)
    override fun edit(): SharedPreferences.Editor = Editor(p.edit())

    private class Editor(private val e: AndroidPrefs.Editor) : SharedPreferences.Editor {
        override fun putBoolean(key: String, value: Boolean) = apply { e.putBoolean(key, value) }
        override fun putString(key: String, value: String?) = apply { e.putString(key, value) }
        override fun putInt(key: String, value: Int) = apply { e.putInt(key, value) }
        override fun putLong(key: String, value: Long) = apply { e.putLong(key, value) }
        override fun remove(key: String) = apply { e.remove(key) }
        override fun clear() = apply { e.clear() }
        override fun apply() = e.apply()
        override fun commit() = e.commit()
    }
}
