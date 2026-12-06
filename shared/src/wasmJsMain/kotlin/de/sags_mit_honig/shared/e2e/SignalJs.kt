package de.sags_mit_honig.shared.e2e

// JS-Brücken zur Rust-Engine (web-signal, geladen in index.html als window.SmhSignal).
// Binärdaten als Base64-Text; Fehler kommen als JS-Ausnahme an.

@JsFun("() => !!window.SmhSignal")
internal external fun signalReady(): Boolean

@JsFun("(state) => new window.SmhSignal.WebSignal(state)")
internal external fun jsNewEngine(state: String): JsAny

@JsFun("(e) => e.export_state()") internal external fun jsExportState(e: JsAny): String
@JsFun("(e) => e.has_identity()") internal external fun jsHasIdentity(e: JsAny): Boolean
@JsFun("(e) => e.create_identity()") internal external fun jsCreateIdentity(e: JsAny)
@JsFun("(e) => e.registration_id()") internal external fun jsRegistrationId(e: JsAny): Int
@JsFun("(e) => e.identity_public_key()") internal external fun jsIdentityPublicKey(e: JsAny): String
@JsFun("(e) => e.current_signed_pre_key()") internal external fun jsCurrentSignedPreKey(e: JsAny): String
@JsFun("(e) => e.rotate_signed_pre_key()") internal external fun jsRotateSignedPreKey(e: JsAny): String
@JsFun("(e) => e.kyber_pre_key()") internal external fun jsKyberPreKey(e: JsAny): String
@JsFun("(e, n) => e.generate_one_time_pre_keys(n)") internal external fun jsGenerateOneTimePreKeys(e: JsAny, n: Int): String
@JsFun("(e, u, d) => e.has_session(u, d)") internal external fun jsHasSession(e: JsAny, u: Int, d: Int): Boolean
@JsFun("(e, u, d) => e.remote_identity(u, d)") internal external fun jsRemoteIdentity(e: JsAny, u: Int, d: Int): String
@JsFun("(e, u, d) => e.delete_session(u, d)") internal external fun jsDeleteSession(e: JsAny, u: Int, d: Int)
@JsFun("(e, b) => e.process_bundle(b)") internal external fun jsProcessBundle(e: JsAny, bundleJson: String)
@JsFun("(e, u, d, p) => e.encrypt(u, d, p)") internal external fun jsEncrypt(e: JsAny, u: Int, d: Int, plainB64: String): String
@JsFun("(e, u, d, t, b) => e.decrypt(u, d, t, b)") internal external fun jsDecrypt(e: JsAny, u: Int, d: Int, type: Int, bodyB64: String): String
@JsFun("(e, u, d, id) => e.create_sender_key_distribution(u, d, id)") internal external fun jsCreateSkdm(e: JsAny, u: Int, d: Int, dist: String): String
@JsFun("(e, u, d, b) => e.process_sender_key_distribution(u, d, b)") internal external fun jsProcessSkdm(e: JsAny, u: Int, d: Int, skdmB64: String)
@JsFun("(e, u, d, id, p) => e.group_encrypt(u, d, id, p)") internal external fun jsGroupEncrypt(e: JsAny, u: Int, d: Int, dist: String, plainB64: String): String
@JsFun("(e, u, d, b) => e.group_decrypt(u, d, b)") internal external fun jsGroupDecrypt(e: JsAny, u: Int, d: Int, bodyB64: String): String

@JsFun("(p, s, i, n) => window.SmhSignal.pbkdf2_sha256(p, s, i, n)") internal external fun jsPbkdf2(pw: String, saltB64: String, iter: Int, n: Int): String
@JsFun("(k, iv, p) => window.SmhSignal.aes_gcm_encrypt(k, iv, p)") internal external fun jsAesGcmEncrypt(k: String, iv: String, p: String): String
@JsFun("(k, iv, c) => window.SmhSignal.aes_gcm_decrypt(k, iv, c)") internal external fun jsAesGcmDecrypt(k: String, iv: String, c: String): String
@JsFun("(n) => window.SmhSignal.random_bytes(n)") internal external fun jsRandomBytes(n: Int): String

@JsFun("() => navigator.userAgent") internal external fun jsUserAgent(): String
