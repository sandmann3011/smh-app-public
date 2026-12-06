import Foundation
import LibSignalClient
import Security
import SQLite3

// Lokaler Signal-Schlüsselspeicher eines Kontos (Gegenstück zu SmhSignalProtocolStore auf Android).
// Identität und Registrierungs-ID liegen in der Keychain (nur dieses Gerät), Sitzungen, PreKeys,
// Sender-Keys, fremde Identitäten und der Klartext-Cache in einer SQLite-Datei mit Dateischutz.
final class SignalStore: IdentityKeyStore, PreKeyStore, SignedPreKeyStore, KyberPreKeyStore,
    SessionStore, SenderKeyStore
{
    private let userId: Int
    private let db: SqliteDb

    init(userId: Int) throws {
        self.userId = userId
        let dir = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                              appropriateFor: nil, create: true)
            .appendingPathComponent("e2e", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let file = dir.appendingPathComponent("smh_e2e_\(userId).sqlite")
        let isNew = !FileManager.default.fileExists(atPath: file.path)
        // Keychain-Einträge überleben eine Neuinstallation, die Datenbank nicht: ohne Datenbank
        // auch die alte Identität verwerfen, sonst fehlen PreKeys und Sitzungen dazu.
        if isNew {
            Keychain.delete(account: "identity_\(userId)")
            Keychain.delete(account: "regid_\(userId)")
        }
        db = try SqliteDb(path: file.path)
        try? FileManager.default.setAttributes(
            [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication], ofItemAtPath: file.path)
        try db.exec("""
            CREATE TABLE IF NOT EXISTS prekeys (id INTEGER PRIMARY KEY, record BLOB NOT NULL);
            CREATE TABLE IF NOT EXISTS signed_prekeys (id INTEGER PRIMARY KEY, record BLOB NOT NULL);
            CREATE TABLE IF NOT EXISTS kyber_prekeys (id INTEGER PRIMARY KEY, record BLOB NOT NULL);
            CREATE TABLE IF NOT EXISTS sessions (name TEXT NOT NULL, device_id INTEGER NOT NULL,
                record BLOB NOT NULL, PRIMARY KEY (name, device_id));
            CREATE TABLE IF NOT EXISTS sender_keys (name TEXT NOT NULL, device_id INTEGER NOT NULL,
                distribution_id TEXT NOT NULL, record BLOB NOT NULL, PRIMARY KEY (name, device_id, distribution_id));
            CREATE TABLE IF NOT EXISTS identities (name TEXT NOT NULL, device_id INTEGER NOT NULL,
                key_data BLOB NOT NULL, PRIMARY KEY (name, device_id));
            CREATE TABLE IF NOT EXISTS plaintext_cache (message_id INTEGER PRIMARY KEY, plaintext TEXT NOT NULL);
            """)
    }

    // MARK: Eigene Identität

    func hasIdentityKeyPair() -> Bool { Keychain.read(account: "identity_\(userId)") != nil }

    func saveIdentityKeyPair(_ pair: IdentityKeyPair, registrationId: UInt32) throws {
        try Keychain.write(pair.serialize(), account: "identity_\(userId)")
        try Keychain.write(withUnsafeBytes(of: registrationId.littleEndian) { Data($0) }, account: "regid_\(userId)")
    }

    func identityKeyPair(context: StoreContext) throws -> IdentityKeyPair {
        guard let data = Keychain.read(account: "identity_\(userId)") else {
            throw SignalError.invalidState("keine eigene Identität")
        }
        return try IdentityKeyPair(bytes: data)
    }

    func localRegistrationId(context: StoreContext) throws -> UInt32 {
        guard let data = Keychain.read(account: "regid_\(userId)"), data.count == 4 else {
            throw SignalError.invalidState("keine Registrierungs-ID")
        }
        return UInt32(littleEndian: data.withUnsafeBytes { $0.loadUnaligned(as: UInt32.self) })
    }

    // MARK: Fremde Identitäten (Trust-on-first-use wie auf Android)

    func saveIdentity(_ identity: IdentityKey, for address: ProtocolAddress, context: StoreContext) throws -> IdentityChange {
        let existing = try self.identity(for: address, context: context)
        try db.run("INSERT OR REPLACE INTO identities (name, device_id, key_data) VALUES (?,?,?)",
                   address.name, Int(address.deviceId), identity.serialize())
        if let existing, existing != identity {
            deleteSession(for: address)
            return .replacedExisting
        }
        return .newOrUnchanged
    }

    func isTrustedIdentity(_ identity: IdentityKey, for address: ProtocolAddress, direction: Direction,
                           context: StoreContext) throws -> Bool {
        // Bekannte Identitäten auch bei Änderung akzeptieren (Neuinstallation des Gegenübers);
        // saveIdentity() verwirft dann die alte Sitzung.
        true
    }

    func identity(for address: ProtocolAddress, context: StoreContext) throws -> IdentityKey? {
        guard let data = try db.blob("SELECT key_data FROM identities WHERE name=? AND device_id=?",
                                     address.name, Int(address.deviceId)) else { return nil }
        return try IdentityKey(bytes: data)
    }

    // MARK: PreKeys

    func loadPreKey(id: UInt32, context: StoreContext) throws -> PreKeyRecord {
        guard let data = try db.blob("SELECT record FROM prekeys WHERE id=?", Int(id)) else {
            throw SignalError.invalidKeyIdentifier("PreKey \(id) unbekannt")
        }
        return try PreKeyRecord(bytes: data)
    }

    func storePreKey(_ record: PreKeyRecord, id: UInt32, context: StoreContext) throws {
        try db.run("INSERT OR REPLACE INTO prekeys (id, record) VALUES (?,?)", Int(id), record.serialize())
    }

    func removePreKey(id: UInt32, context: StoreContext) throws {
        try db.run("DELETE FROM prekeys WHERE id=?", Int(id))
    }

    func maxPreKeyId() throws -> UInt32 { UInt32(try db.int("SELECT IFNULL(MAX(id), 0) FROM prekeys") ?? 0) }

    func loadSignedPreKey(id: UInt32, context: StoreContext) throws -> SignedPreKeyRecord {
        guard let data = try db.blob("SELECT record FROM signed_prekeys WHERE id=?", Int(id)) else {
            throw SignalError.invalidKeyIdentifier("Signed-PreKey \(id) unbekannt")
        }
        return try SignedPreKeyRecord(bytes: data)
    }

    func storeSignedPreKey(_ record: SignedPreKeyRecord, id: UInt32, context: StoreContext) throws {
        try db.run("INSERT OR REPLACE INTO signed_prekeys (id, record) VALUES (?,?)", Int(id), record.serialize())
    }

    func allSignedPreKeys() throws -> [SignedPreKeyRecord] {
        try db.blobs("SELECT record FROM signed_prekeys").map { try SignedPreKeyRecord(bytes: $0) }
    }

    func loadKyberPreKey(id: UInt32, context: StoreContext) throws -> KyberPreKeyRecord {
        guard let data = try db.blob("SELECT record FROM kyber_prekeys WHERE id=?", Int(id)) else {
            throw SignalError.invalidKeyIdentifier("Kyber-PreKey \(id) unbekannt")
        }
        return try KyberPreKeyRecord(bytes: data)
    }

    func storeKyberPreKey(_ record: KyberPreKeyRecord, id: UInt32, context: StoreContext) throws {
        try db.run("INSERT OR REPLACE INTO kyber_prekeys (id, record) VALUES (?,?)", Int(id), record.serialize())
    }

    // Der Kyber-Key ist ein Last-Resort-Key und wird nie verbraucht (wie auf Android).
    func markKyberPreKeyUsed(id: UInt32, signedPreKeyId: UInt32, baseKey: PublicKey, context: StoreContext) throws {}

    // MARK: Sitzungen

    func loadSession(for address: ProtocolAddress, context: StoreContext) throws -> SessionRecord? {
        guard let data = try db.blob("SELECT record FROM sessions WHERE name=? AND device_id=?",
                                     address.name, Int(address.deviceId)) else { return nil }
        return try SessionRecord(bytes: data)
    }

    func loadExistingSessions(for addresses: [ProtocolAddress], context: StoreContext) throws -> [SessionRecord] {
        try addresses.map { address in
            guard let session = try loadSession(for: address, context: context) else {
                throw SignalError.sessionNotFound("\(address)")
            }
            return session
        }
    }

    func storeSession(_ record: SessionRecord, for address: ProtocolAddress, context: StoreContext) throws {
        try db.run("INSERT OR REPLACE INTO sessions (name, device_id, record) VALUES (?,?,?)",
                   address.name, Int(address.deviceId), record.serialize())
    }

    func deleteSession(for address: ProtocolAddress) {
        try? db.run("DELETE FROM sessions WHERE name=? AND device_id=?", address.name, Int(address.deviceId))
    }

    // MARK: Sender-Keys

    func storeSenderKey(from sender: ProtocolAddress, distributionId: UUID, record: SenderKeyRecord,
                        context: StoreContext) throws {
        try db.run("INSERT OR REPLACE INTO sender_keys (name, device_id, distribution_id, record) VALUES (?,?,?,?)",
                   sender.name, Int(sender.deviceId), distributionId.uuidString.lowercased(), record.serialize())
    }

    func loadSenderKey(from sender: ProtocolAddress, distributionId: UUID, context: StoreContext) throws -> SenderKeyRecord? {
        guard let data = try db.blob(
            "SELECT record FROM sender_keys WHERE name=? AND device_id=? AND distribution_id=?",
            sender.name, Int(sender.deviceId), distributionId.uuidString.lowercased()) else { return nil }
        return try SenderKeyRecord(bytes: data)
    }

    // MARK: Klartext-Cache

    func cachedPlaintext(messageId: Int) -> String? {
        try? db.text("SELECT plaintext FROM plaintext_cache WHERE message_id=?", messageId)
    }

    func putCachedPlaintext(messageId: Int, plaintext: String) {
        try? db.run("INSERT OR REPLACE INTO plaintext_cache (message_id, plaintext) VALUES (?,?)", messageId, plaintext)
    }

    func allCachedPlaintexts() throws -> [(Int, String)] {
        try db.rows("SELECT message_id, plaintext FROM plaintext_cache")
    }

    func putCachedPlaintexts(_ entries: [(Int, String)]) throws {
        try db.exec("BEGIN")
        do {
            for (id, text) in entries {
                try db.run("INSERT OR REPLACE INTO plaintext_cache (message_id, plaintext) VALUES (?,?)", id, text)
            }
            try db.exec("COMMIT")
        } catch {
            try? db.exec("ROLLBACK")
            throw error
        }
    }

    func hasCachedPlaintexts() throws -> Bool {
        try db.int("SELECT 1 FROM plaintext_cache LIMIT 1") != nil
    }
}

// MARK: - Keychain (nur dieses Gerät, verfügbar nach dem ersten Entsperren)

enum Keychain {
    private static let service = "de.sags-mit-honig.e2e"

    private static func query(_ account: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: service,
         kSecAttrAccount as String: account]
    }

    static func read(account: String) -> Data? {
        var q = query(account)
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: AnyObject?
        return SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess ? out as? Data : nil
    }

    static func write(_ data: Data, account: String) throws {
        delete(account: account)
        var q = query(account)
        q[kSecValueData as String] = data
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        let status = SecItemAdd(q as CFDictionary, nil)
        guard status == errSecSuccess else { throw SignalError.invalidState("Keychain-Fehler \(status)") }
    }

    static func delete(account: String) {
        SecItemDelete(query(account) as CFDictionary)
    }
}

// MARK: - Schlanker SQLite-Zugriff

final class SqliteDb {
    private var handle: OpaquePointer?
    private static let transient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)

    init(path: String) throws {
        guard sqlite3_open_v2(path, &handle, SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE | SQLITE_OPEN_FULLMUTEX, nil)
            == SQLITE_OK else { throw SignalError.invalidState("Datenbank lässt sich nicht öffnen") }
    }

    deinit { sqlite3_close(handle) }

    private var message: String { String(cString: sqlite3_errmsg(handle)) }

    func exec(_ sql: String) throws {
        guard sqlite3_exec(handle, sql, nil, nil, nil) == SQLITE_OK else { throw SignalError.invalidState(message) }
    }

    private func prepare(_ sql: String, _ args: [Any]) throws -> OpaquePointer {
        var stmt: OpaquePointer?
        guard sqlite3_prepare_v2(handle, sql, -1, &stmt, nil) == SQLITE_OK, let stmt else {
            throw SignalError.invalidState(message)
        }
        for (i, arg) in args.enumerated() {
            let idx = Int32(i + 1)
            switch arg {
            case let v as Int: sqlite3_bind_int64(stmt, idx, Int64(v))
            case let v as String: sqlite3_bind_text(stmt, idx, v, -1, Self.transient)
            case let v as Data:
                _ = v.withUnsafeBytes { sqlite3_bind_blob(stmt, idx, $0.baseAddress, Int32(v.count), Self.transient) }
            default: sqlite3_bind_null(stmt, idx)
            }
        }
        return stmt
    }

    func run(_ sql: String, _ args: Any...) throws {
        let stmt = try prepare(sql, args)
        defer { sqlite3_finalize(stmt) }
        guard sqlite3_step(stmt) == SQLITE_DONE else { throw SignalError.invalidState(message) }
    }

    private func column(_ stmt: OpaquePointer) -> Data {
        guard let p = sqlite3_column_blob(stmt, 0) else { return Data() }
        return Data(bytes: p, count: Int(sqlite3_column_bytes(stmt, 0)))
    }

    func blob(_ sql: String, _ args: Any...) throws -> Data? {
        let stmt = try prepare(sql, args)
        defer { sqlite3_finalize(stmt) }
        return sqlite3_step(stmt) == SQLITE_ROW ? column(stmt) : nil
    }

    func blobs(_ sql: String, _ args: Any...) throws -> [Data] {
        let stmt = try prepare(sql, args)
        defer { sqlite3_finalize(stmt) }
        var rows: [Data] = []
        while sqlite3_step(stmt) == SQLITE_ROW { rows.append(column(stmt)) }
        return rows
    }

    func int(_ sql: String, _ args: Any...) throws -> Int? {
        let stmt = try prepare(sql, args)
        defer { sqlite3_finalize(stmt) }
        return sqlite3_step(stmt) == SQLITE_ROW ? Int(sqlite3_column_int64(stmt, 0)) : nil
    }

    /// Zeilen aus (Ganzzahl, Text) – für den Klartext-Cache.
    func rows(_ sql: String) throws -> [(Int, String)] {
        let stmt = try prepare(sql, [])
        defer { sqlite3_finalize(stmt) }
        var out: [(Int, String)] = []
        while sqlite3_step(stmt) == SQLITE_ROW {
            let text = sqlite3_column_text(stmt, 1).map { String(cString: $0) } ?? ""
            out.append((Int(sqlite3_column_int64(stmt, 0)), text))
        }
        return out
    }

    func text(_ sql: String, _ args: Any...) throws -> String? {
        let stmt = try prepare(sql, args)
        defer { sqlite3_finalize(stmt) }
        guard sqlite3_step(stmt) == SQLITE_ROW, let p = sqlite3_column_text(stmt, 0) else { return nil }
        return String(cString: p)
    }
}
