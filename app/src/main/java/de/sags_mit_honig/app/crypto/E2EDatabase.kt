package de.sags_mit_honig.app.crypto

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * SQLite-Backing-Store für Signal Protocol State.
 * Privates App-Verzeichnis – kein Root-Zugriff nötig.
 * Für Identity-KeyPair wird zusätzlich EncryptedSharedPreferences genutzt.
 */
class E2EDatabase(context: Context, userId: Int) :
    SQLiteOpenHelper(context, "smh_e2e_$userId.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS prekeys (
                prekey_id INTEGER PRIMARY KEY,
                record    BLOB NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS signed_prekeys (
                prekey_id INTEGER PRIMARY KEY,
                record    BLOB NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS sessions (
                address   TEXT NOT NULL,
                device_id INTEGER NOT NULL,
                record    BLOB NOT NULL,
                PRIMARY KEY (address, device_id)
            )
        """)
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS sender_keys (
                address         TEXT NOT NULL,
                device_id       INTEGER NOT NULL,
                distribution_id TEXT NOT NULL,
                record          BLOB NOT NULL,
                PRIMARY KEY (address, device_id, distribution_id)
            )
        """)
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS identities (
                address   TEXT NOT NULL,
                device_id INTEGER NOT NULL,
                key_data  BLOB NOT NULL,
                PRIMARY KEY (address, device_id)
            )
        """)
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS plaintext_cache (
                message_id INTEGER PRIMARY KEY,
                plaintext  TEXT NOT NULL
            )
        """)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 3) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS plaintext_cache (
                    message_id INTEGER PRIMARY KEY,
                    plaintext  TEXT NOT NULL
                )
            """)
        }
        if (oldVersion < 2) {
            for (t in listOf("prekeys","signed_prekeys","sessions","sender_keys","identities"))
                db.execSQL("DROP TABLE IF EXISTS $t")
            onCreate(db)
        }
    }
}
