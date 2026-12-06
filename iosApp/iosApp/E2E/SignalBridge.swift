import CryptoKit
import Foundation
import LibSignalClient
import Shared

// iOS-Umsetzung der gemeinsamen SignalEngine (Gegenstück zu AndroidSignalEngine) mit LibSignalClient.
// Kotlin ruft über die Brücke IosSignalBridge (shared/iosMain/.../e2e/IosSignalEngine.kt);
// Fehler werden hier abgefangen und als nil bzw. Fehlertext zurückgegeben.
final class SignalBridge: NSObject, IosSignalBridge {
    private static let kyberId: UInt32 = 1   // Last-Resort-Kyber-Key (wird nie verbraucht)

    private let userId: Int
    private let lock = NSRecursiveLock()
    private let ctx = NullContext()
    private var storeOrNil: SignalStore?
    private var error: String?

    init(userId: Int) {
        self.userId = userId
    }

    /** Beim App-Start aufrufen: meldet die Engine im gemeinsamen Code an. */
    static func install() {
        IosSignalEngineKt.installIosSignalEngine(
            factory: { userId in SignalBridge(userId: Int(userId.int32Value)) },
            aesGcm: AesGcm())
    }

    private func store() throws -> SignalStore {
        if let s = storeOrNil { return s }
        let s = try SignalStore(userId: userId)
        storeOrNil = s
        return s
    }

    /// Führt [block] unter Sperre aus; Fehler landen in lastError().
    private func run<T>(_ block: (SignalStore) throws -> T) -> T? {
        lock.lock(); defer { lock.unlock() }
        do { return try block(store()) } catch {
            self.error = "\(error)"
            NSLog("E2E_IOS: %@", "\(error)")
            return nil
        }
    }

    /// Wie run, für Operationen ohne Ergebnis: nil = Erfolg, sonst Fehlertext.
    private func runUnit(_ block: (SignalStore) throws -> Void) -> String? {
        run(block) == nil ? (error ?? "unbekannter Fehler") : nil
    }

    private func address(_ userId: Int32, _ deviceId: Int32) throws -> ProtocolAddress {
        try ProtocolAddress(name: String(userId), deviceId: UInt32(deviceId))
    }

    private func uuid(_ s: String) throws -> UUID {
        guard let u = UUID(uuidString: s) else { throw SignalError.invalidArgument("ungültige distributionId") }
        return u
    }

    func lastError() -> String? { error }

    // MARK: Eigene Schlüssel

    func hasIdentity() -> Bool { run { $0.hasIdentityKeyPair() } ?? false }

    func createIdentity() -> String? {
        runUnit { s in
            let identity = IdentityKeyPair.generate()
            try s.saveIdentityKeyPair(identity, registrationId: UInt32.random(in: 1...16380))
            _ = try self.makeSignedPreKey(s)
            let kyber = KEMKeyPair.generate()
            let sig = identity.privateKey.generateSignature(message: kyber.publicKey.serialize())
            try s.storeKyberPreKey(
                KyberPreKeyRecord(id: Self.kyberId, timestamp: Self.nowMillis, keyPair: kyber, signature: sig),
                id: Self.kyberId, context: self.ctx)
        }
    }

    func registrationId() -> Int32 { run { Int32(try $0.localRegistrationId(context: self.ctx)) } ?? -1 }

    func identityPublicKey() -> Data? {
        run { try $0.identityKeyPair(context: self.ctx).publicKey.serialize() }
    }

    func currentSignedPreKey() -> IosSignedPreKey? {
        run { s -> IosSignedPreKey? in
            guard let r = try s.allSignedPreKeys().max(by: { $0.timestamp < $1.timestamp }) else { return nil }
            return try Self.toKotlin(r)
        } ?? nil
    }

    func rotateSignedPreKey() -> IosSignedPreKey? {
        run { s in try Self.toKotlin(self.makeSignedPreKey(s)) }
    }

    func kyberPreKey() -> IosKyberPreKey? {
        run { s in
            let r = try s.loadKyberPreKey(id: Self.kyberId, context: self.ctx)
            return IosKyberPreKey(id: Int32(r.id), publicKey: try r.publicKey().serialize(), signature: r.signature)
        }
    }

    func generateOneTimePreKeys(count: Int32) -> [IosOneTimePreKey]? {
        run { s in
            let start = try s.maxPreKeyId() + 1
            return try (start..<start + UInt32(count)).map { id in
                let key = PrivateKey.generate()
                try s.storePreKey(PreKeyRecord(id: id, privateKey: key), id: id, context: self.ctx)
                return IosOneTimePreKey(id: Int32(id), publicKey: key.publicKey.serialize())
            }
        }
    }

    private func makeSignedPreKey(_ s: SignalStore) throws -> SignedPreKeyRecord {
        let identity = try s.identityKeyPair(context: ctx)
        let id = (try s.allSignedPreKeys().map(\.id).max() ?? 0) + 1
        let key = PrivateKey.generate()
        let sig = identity.privateKey.generateSignature(message: key.publicKey.serialize())
        let record = try SignedPreKeyRecord(id: id, timestamp: Self.nowMillis, privateKey: key, signature: sig)
        try s.storeSignedPreKey(record, id: id, context: ctx)
        return record
    }

    private static func toKotlin(_ r: SignedPreKeyRecord) throws -> IosSignedPreKey {
        IosSignedPreKey(id: Int32(r.id), publicKey: try r.publicKey().serialize(), signature: r.signature,
                        timestamp: Int64(r.timestamp))
    }

    private static var nowMillis: UInt64 { UInt64(Date().timeIntervalSince1970 * 1000) }

    // MARK: 1:1-Sitzungen

    func hasSession(userId: Int32, deviceId: Int32) -> Bool {
        run { s in try s.loadSession(for: self.address(userId, deviceId), context: self.ctx)?.hasCurrentState ?? false } ?? false
    }

    func remoteIdentity(userId: Int32, deviceId: Int32) -> Data? {
        run { s in try s.identity(for: self.address(userId, deviceId), context: self.ctx)?.serialize() } ?? nil
    }

    func deleteSession(userId: Int32, deviceId: Int32) {
        _ = run { s in s.deleteSession(for: try self.address(userId, deviceId)) }
    }

    func processBundle(userId: Int32, deviceId: Int32, registrationId: Int32, identityKey: Data,
                       signedPreKeyId: Int32, signedPreKey: Data, signedPreKeySignature: Data,
                       kyberPreKeyId: Int32, kyberPreKey: Data, kyberPreKeySignature: Data,
                       oneTimePreKeyId: Int32, oneTimePreKey: Data?) -> String? {
        runUnit { s in
            let identity = try IdentityKey(bytes: identityKey)
            let bundle: PreKeyBundle
            if oneTimePreKeyId >= 0, let oneTimePreKey {
                bundle = try PreKeyBundle(
                    registrationId: UInt32(registrationId), deviceId: UInt32(deviceId),
                    prekeyId: UInt32(oneTimePreKeyId), prekey: PublicKey(oneTimePreKey),
                    signedPrekeyId: UInt32(signedPreKeyId), signedPrekey: PublicKey(signedPreKey),
                    signedPrekeySignature: signedPreKeySignature, identity: identity,
                    kyberPrekeyId: UInt32(kyberPreKeyId), kyberPrekey: KEMPublicKey(kyberPreKey),
                    kyberPrekeySignature: kyberPreKeySignature)
            } else {
                bundle = try PreKeyBundle(
                    registrationId: UInt32(registrationId), deviceId: UInt32(deviceId),
                    signedPrekeyId: UInt32(signedPreKeyId), signedPrekey: PublicKey(signedPreKey),
                    signedPrekeySignature: signedPreKeySignature, identity: identity,
                    kyberPrekeyId: UInt32(kyberPreKeyId), kyberPrekey: KEMPublicKey(kyberPreKey),
                    kyberPrekeySignature: kyberPreKeySignature)
            }
            try processPreKeyBundle(bundle, for: self.address(userId, deviceId), sessionStore: s,
                                    identityStore: s, context: self.ctx, usePqRatchet: true)
        }
    }

    func encrypt(userId: Int32, deviceId: Int32, plaintext: Data) -> IosCipherMessage? {
        run { s in
            let msg = try signalEncrypt(message: plaintext, for: self.address(userId, deviceId),
                                        sessionStore: s, identityStore: s, context: self.ctx)
            return IosCipherMessage(type: Int32(msg.messageType.rawValue), body: msg.serialize())
        }
    }

    func decrypt(userId: Int32, deviceId: Int32, type: Int32, body: Data) -> Data? {
        run { s in
            let addr = try self.address(userId, deviceId)
            switch UInt8(type) {
            case CiphertextMessage.MessageType.preKey.rawValue:
                return try signalDecryptPreKey(
                    message: PreKeySignalMessage(bytes: body), from: addr, sessionStore: s, identityStore: s,
                    preKeyStore: s, signedPreKeyStore: s, kyberPreKeyStore: s, context: self.ctx, usePqRatchet: true)
            case CiphertextMessage.MessageType.whisper.rawValue:
                return try signalDecrypt(message: SignalMessage(bytes: body), from: addr,
                                         sessionStore: s, identityStore: s, context: self.ctx)
            default:
                throw SignalError.invalidArgument("Unbekannter Nachrichtentyp \(type)")
            }
        }
    }

    // MARK: Gruppen (Sender-Keys)

    func createSenderKeyDistribution(myUserId: Int32, myDeviceId: Int32, distributionId: String) -> Data? {
        run { s in
            try SenderKeyDistributionMessage(from: self.address(myUserId, myDeviceId),
                                             distributionId: self.uuid(distributionId), store: s, context: self.ctx)
                .serialize()
        }
    }

    func processSenderKeyDistribution(senderUserId: Int32, senderDeviceId: Int32, skdm: Data) -> String? {
        runUnit { s in
            try processSenderKeyDistributionMessage(SenderKeyDistributionMessage(bytes: skdm),
                                                    from: self.address(senderUserId, senderDeviceId),
                                                    store: s, context: self.ctx)
        }
    }

    func groupEncrypt(myUserId: Int32, myDeviceId: Int32, distributionId: String, plaintext: Data) -> Data? {
        run { s in
            try LibSignalClient.groupEncrypt(plaintext, from: self.address(myUserId, myDeviceId),
                                             distributionId: self.uuid(distributionId), store: s, context: self.ctx)
                .serialize()
        }
    }

    func groupDecrypt(senderUserId: Int32, senderDeviceId: Int32, body: Data) -> Data? {
        run { s in
            try LibSignalClient.groupDecrypt(body, from: self.address(senderUserId, senderDeviceId),
                                             store: s, context: self.ctx)
        }
    }

    // MARK: Klartext-Cache

    func cachedPlaintext(messageId: Int32) -> String? {
        run { $0.cachedPlaintext(messageId: Int(messageId)) } ?? nil
    }

    func putCachedPlaintext(messageId: Int32, plaintext: String) {
        _ = run { $0.putCachedPlaintext(messageId: Int(messageId), plaintext: plaintext) }
    }

    func allCachedPlaintexts() -> [IosPlaintext] {
        run { s in try s.allCachedPlaintexts().map { IosPlaintext(messageId: Int32($0.0), text: $0.1) } } ?? []
    }

    func putCachedPlaintexts(entries: [IosPlaintext]) {
        _ = run { s in try s.putCachedPlaintexts(entries.map { (Int($0.messageId), $0.text) }) }
    }

    func hasCachedPlaintexts() -> Bool {
        run { s in try s.hasCachedPlaintexts() } ?? false
    }
}

// AES-256-GCM für die Chat-Sicherung (gleiches Format wie javax.crypto auf Android: Chiffretext + Tag)
final class AesGcm: NSObject, IosAesGcm {
    func seal(key: Data, iv: Data, plaintext: Data) -> Data? {
        guard let nonce = try? AES.GCM.Nonce(data: iv),
              let box = try? AES.GCM.seal(plaintext, using: SymmetricKey(data: key), nonce: nonce) else { return nil }
        return box.ciphertext + box.tag
    }

    func open(key: Data, iv: Data, ciphertext: Data) -> Data? {
        guard ciphertext.count >= 16, let nonce = try? AES.GCM.Nonce(data: iv),
              let box = try? AES.GCM.SealedBox(nonce: nonce, ciphertext: ciphertext.dropLast(16),
                                               tag: ciphertext.suffix(16)) else { return nil }
        return try? AES.GCM.open(box, using: SymmetricKey(data: key))
    }
}
