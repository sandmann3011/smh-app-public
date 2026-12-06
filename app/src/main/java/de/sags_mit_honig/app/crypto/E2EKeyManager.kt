package de.sags_mit_honig.app.crypto

import android.content.Context

/**
 * Hält die lokalen Signal-Schlüsselspeicher pro Konto (einer pro userId).
 * Registrierung, Geräteverwaltung und Chat-Logik liegen gemeinsam für Android/iOS im
 * shared-Modul (E2EKeys, E2EChat, ChatTransport); die Kryptografie in AndroidSignalEngine.
 */
object E2EKeyManager {
    private val stores = mutableMapOf<Int, SmhSignalProtocolStore>()

    fun getStore(context: Context, userId: Int): SmhSignalProtocolStore =
        stores[userId] ?: synchronized(this) {
            stores[userId] ?: SmhSignalProtocolStore(context.applicationContext, userId).also { stores[userId] = it }
        }
}
