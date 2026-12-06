//! Signal-Protokoll für das Web-Modul (Browser, WebAssembly).
//!
//! Gegenstück zu AndroidSignalEngine (libsignal-android) und SignalBridge.swift (LibSignalClient):
//! dieselben Funktionen der gemeinsamen SignalEngine-Schnittstelle, dazu die Krypto der
//! Chat-Sicherung. Der Schlüsselspeicher liegt im Speicher und lässt sich vollständig als JSON
//! ausgeben ([WebSignal::export_state]) – die Kotlin-Seite legt ihn im Browser ab.
//!
//! Binärdaten wandern als Base64-Text über die Sprachgrenze; Fehler werden als JS-Ausnahme geworfen.

use std::collections::HashMap;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use aes_gcm::aead::{Aead, KeyInit};
use aes_gcm::{Aes256Gcm, Nonce};
use async_trait::async_trait;
use base64::Engine as _;
use base64::engine::general_purpose::STANDARD as B64;
use futures::executor::block_on;
use libsignal_protocol::*;
use rand::rngs::OsRng;
use rand::{Rng, RngCore, TryRngCore as _};
use serde::{Deserialize, Serialize};
use wasm_bindgen::prelude::*;

type Res<T> = Result<T, JsValue>;

fn err(e: impl std::fmt::Display) -> JsValue { JsValue::from_str(&e.to_string()) }
fn b64(bytes: &[u8]) -> String { B64.encode(bytes) }
fn unb64(s: &str) -> Res<Vec<u8>> { B64.decode(s).map_err(err) }
fn now_ms() -> u64 { js_sys::Date::now() as u64 }
// SystemTime::now() gibt es im Browser nicht – Zeit kommt aus JavaScript
fn now() -> SystemTime { UNIX_EPOCH + Duration::from_millis(now_ms()) }
fn rng() -> impl rand::CryptoRng { OsRng.unwrap_err() }

fn address(user: u32, device: u32) -> Res<ProtocolAddress> {
    let device = DeviceId::try_from(device).map_err(|_| err("ungültige Geräte-ID"))?;
    Ok(ProtocolAddress::new(user.to_string(), device))
}

fn key(a: &ProtocolAddress) -> String { format!("{}.{}", a.name(), u32::from(a.device_id())) }

// ── Speicher (serialisierbar) ───────────────────────────────────────────────

#[derive(Default, Serialize, Deserialize)]
struct State {
    identity: Option<String>,               // IdentityKeyPair, Base64
    registration_id: u32,
    pre_keys: HashMap<u32, String>,
    signed_pre_keys: HashMap<u32, String>,
    kyber_pre_keys: HashMap<u32, String>,
    sessions: HashMap<String, String>,      // „user.gerät“ → SessionRecord
    identities: HashMap<String, String>,    // „user.gerät“ → IdentityKey
    sender_keys: HashMap<String, String>,   // „user.gerät.distributionId“ → SenderKeyRecord
}

fn get(map: &HashMap<String, String>, k: &str) -> Result<Option<Vec<u8>>, SignalProtocolError> {
    map.get(k).map(|v| B64.decode(v).map_err(|e| SignalProtocolError::InvalidState("speicher", e.to_string()))).transpose()
}
fn get_id(map: &HashMap<u32, String>, k: u32, what: &str) -> Result<Vec<u8>, SignalProtocolError> {
    let v = map.get(&k).ok_or_else(|| SignalProtocolError::InvalidState("speicher", format!("{what} {k} unbekannt")))?;
    B64.decode(v).map_err(|e| SignalProtocolError::InvalidState("speicher", e.to_string()))
}

// libsignal braucht für einen Aufruf mehrere Speicher gleichzeitig (veränderlich), daher je Bereich eine Hülle.
struct IdStore<'a>(&'a mut State);
struct PreStore<'a>(&'a mut HashMap<u32, String>);
struct SignedStore<'a>(&'a HashMap<u32, String>);
struct KyberStore<'a>(&'a mut HashMap<u32, String>);
struct SessStore<'a>(&'a mut HashMap<String, String>);
struct SenderStore<'a>(&'a mut HashMap<String, String>);

#[async_trait(?Send)]
impl IdentityKeyStore for IdStore<'_> {
    async fn get_identity_key_pair(&self) -> Result<IdentityKeyPair, SignalProtocolError> {
        let s = self.0.identity.as_ref().ok_or(SignalProtocolError::InvalidState("speicher", "keine Identität".into()))?;
        IdentityKeyPair::try_from(B64.decode(s).map_err(|e| SignalProtocolError::InvalidState("speicher", e.to_string()))?.as_slice())
    }
    async fn get_local_registration_id(&self) -> Result<u32, SignalProtocolError> { Ok(self.0.registration_id) }
    async fn save_identity(&mut self, address: &ProtocolAddress, identity: &IdentityKey) -> Result<IdentityChange, SignalProtocolError> {
        let old = self.0.identities.insert(key(address), b64(&identity.serialize()));
        Ok(IdentityChange::from_changed(old.is_some_and(|o| o != b64(&identity.serialize()))))
    }
    // Trust-on-first-use wie auf Android/iOS: auch geänderte Identitäten (Neuinstallation) akzeptieren
    async fn is_trusted_identity(&self, _: &ProtocolAddress, _: &IdentityKey, _: Direction) -> Result<bool, SignalProtocolError> { Ok(true) }
    async fn get_identity(&self, address: &ProtocolAddress) -> Result<Option<IdentityKey>, SignalProtocolError> {
        get(&self.0.identities, &key(address))?.map(|b| IdentityKey::decode(&b)).transpose()
    }
}

#[async_trait(?Send)]
impl PreKeyStore for PreStore<'_> {
    async fn get_pre_key(&self, id: PreKeyId) -> Result<PreKeyRecord, SignalProtocolError> {
        PreKeyRecord::deserialize(&get_id(self.0, id.into(), "PreKey")?)
    }
    async fn save_pre_key(&mut self, id: PreKeyId, record: &PreKeyRecord) -> Result<(), SignalProtocolError> {
        self.0.insert(id.into(), b64(&record.serialize()?)); Ok(())
    }
    async fn remove_pre_key(&mut self, id: PreKeyId) -> Result<(), SignalProtocolError> { self.0.remove(&id.into()); Ok(()) }
}

#[async_trait(?Send)]
impl SignedPreKeyStore for SignedStore<'_> {
    async fn get_signed_pre_key(&self, id: SignedPreKeyId) -> Result<SignedPreKeyRecord, SignalProtocolError> {
        SignedPreKeyRecord::deserialize(&get_id(self.0, id.into(), "Signed-PreKey")?)
    }
    async fn save_signed_pre_key(&mut self, _: SignedPreKeyId, _: &SignedPreKeyRecord) -> Result<(), SignalProtocolError> {
        Err(SignalProtocolError::InvalidState("speicher", "nur lesend".into()))
    }
}

#[async_trait(?Send)]
impl KyberPreKeyStore for KyberStore<'_> {
    async fn get_kyber_pre_key(&self, id: KyberPreKeyId) -> Result<KyberPreKeyRecord, SignalProtocolError> {
        KyberPreKeyRecord::deserialize(&get_id(self.0, id.into(), "Kyber-PreKey")?)
    }
    async fn save_kyber_pre_key(&mut self, id: KyberPreKeyId, record: &KyberPreKeyRecord) -> Result<(), SignalProtocolError> {
        self.0.insert(id.into(), b64(&record.serialize()?)); Ok(())
    }
    // Last-Resort-Key: wird nie verbraucht (wie auf Android/iOS)
    async fn mark_kyber_pre_key_used(&mut self, _: KyberPreKeyId, _: SignedPreKeyId, _: &PublicKey) -> Result<(), SignalProtocolError> { Ok(()) }
}

#[async_trait(?Send)]
impl SessionStore for SessStore<'_> {
    async fn load_session(&self, address: &ProtocolAddress) -> Result<Option<SessionRecord>, SignalProtocolError> {
        get(self.0, &key(address))?.map(|b| SessionRecord::deserialize(&b)).transpose()
    }
    async fn store_session(&mut self, address: &ProtocolAddress, record: &SessionRecord) -> Result<(), SignalProtocolError> {
        self.0.insert(key(address), b64(&record.serialize()?)); Ok(())
    }
}

#[async_trait(?Send)]
impl SenderKeyStore for SenderStore<'_> {
    async fn store_sender_key(&mut self, sender: &ProtocolAddress, dist: uuid::Uuid, record: &SenderKeyRecord) -> Result<(), SignalProtocolError> {
        self.0.insert(format!("{}.{}", key(sender), dist), b64(&record.serialize()?)); Ok(())
    }
    async fn load_sender_key(&mut self, sender: &ProtocolAddress, dist: uuid::Uuid) -> Result<Option<SenderKeyRecord>, SignalProtocolError> {
        get(self.0, &format!("{}.{}", key(sender), dist))?.map(|b| SenderKeyRecord::deserialize(&b)).transpose()
    }
}

// ── Engine ──────────────────────────────────────────────────────────────────

const KYBER_ID: u32 = 1;   // Last-Resort-Kyber-Key

#[derive(Serialize)]
struct PreKeyJson { id: u32, #[serde(rename = "publicKey")] public_key: String, signature: String, timestamp: u64 }

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct BundleJson {
    user_id: u32, device_id: u32, registration_id: u32, identity_key: String,
    signed_pre_key_id: u32, signed_pre_key: String, signed_pre_key_signature: String,
    kyber_pre_key_id: u32, kyber_pre_key: String, kyber_pre_key_signature: String,
    one_time_pre_key_id: Option<u32>, one_time_pre_key: Option<String>,
}

/// Ein Konto auf diesem Gerät (Browser).
#[wasm_bindgen]
pub struct WebSignal { s: State }

#[wasm_bindgen]
impl WebSignal {
    /// Aus gespeichertem Zustand (leer = neu).
    #[wasm_bindgen(constructor)]
    pub fn new(state_json: &str) -> Res<WebSignal> {
        let s = if state_json.trim().is_empty() { State::default() } else { serde_json::from_str(state_json).map_err(err)? };
        Ok(WebSignal { s })
    }

    /// Vollständiger Zustand als JSON (zum Speichern nach jeder Änderung).
    pub fn export_state(&self) -> Res<String> { serde_json::to_string(&self.s).map_err(err) }

    pub fn has_identity(&self) -> bool { self.s.identity.is_some() }

    pub fn create_identity(&mut self) -> Res<()> {
        let mut r = rng();
        let identity = IdentityKeyPair::generate(&mut r);
        self.s = State { identity: Some(b64(&identity.serialize())), registration_id: r.random_range(1..16381), ..State::default() };
        self.rotate_signed_pre_key()?;
        let kyber = kem::KeyPair::generate(kem::KeyType::Kyber1024, &mut r);
        let sig = identity.private_key().calculate_signature(&kyber.public_key.serialize(), &mut r).map_err(err)?;
        let record = KyberPreKeyRecord::new(KYBER_ID.into(), Timestamp::from_epoch_millis(now_ms()), &kyber, &sig);
        self.s.kyber_pre_keys.insert(KYBER_ID, b64(&record.serialize().map_err(err)?));
        Ok(())
    }

    pub fn registration_id(&self) -> u32 { self.s.registration_id }

    fn identity(&self) -> Res<IdentityKeyPair> { block_on(IdStore(&mut State::clone_identity(&self.s)).get_identity_key_pair()).map_err(err) }

    pub fn identity_public_key(&self) -> Res<String> { Ok(b64(&self.identity()?.identity_key().serialize())) }

    /// Neuester Signed-PreKey als JSON {id, publicKey, signature, timestamp} oder "".
    pub fn current_signed_pre_key(&self) -> Res<String> {
        let mut best: Option<SignedPreKeyRecord> = None;
        for v in self.s.signed_pre_keys.values() {
            let r = SignedPreKeyRecord::deserialize(&unb64(v)?).map_err(err)?;
            if best.as_ref().is_none_or(|b| r.timestamp().ok() > b.timestamp().ok()) { best = Some(r) }
        }
        match best { Some(r) => Self::signed_json(&r), None => Ok(String::new()) }
    }

    pub fn rotate_signed_pre_key(&mut self) -> Res<String> {
        let mut r = rng();
        let identity = self.identity()?;
        let id = self.s.signed_pre_keys.keys().max().copied().unwrap_or(0) + 1;
        let pair = KeyPair::generate(&mut r);
        let sig = identity.private_key().calculate_signature(&pair.public_key.serialize(), &mut r).map_err(err)?;
        let record = SignedPreKeyRecord::new(id.into(), Timestamp::from_epoch_millis(now_ms()), &pair, &sig);
        self.s.signed_pre_keys.insert(id, b64(&record.serialize().map_err(err)?));
        Self::signed_json(&record)
    }

    fn signed_json(r: &SignedPreKeyRecord) -> Res<String> {
        serde_json::to_string(&PreKeyJson {
            id: r.id().map_err(err)?.into(),
            public_key: b64(&r.public_key().map_err(err)?.serialize()),
            signature: b64(&r.signature().map_err(err)?),
            timestamp: r.timestamp().map_err(err)?.epoch_millis(),
        }).map_err(err)
    }

    /// Kyber-PreKey als JSON {id, publicKey, signature, timestamp}.
    pub fn kyber_pre_key(&self) -> Res<String> {
        let r = KyberPreKeyRecord::deserialize(&unb64(self.s.kyber_pre_keys.get(&KYBER_ID).ok_or(err("kein Kyber-Key"))?)?).map_err(err)?;
        serde_json::to_string(&PreKeyJson {
            id: KYBER_ID,
            public_key: b64(&r.public_key().map_err(err)?.serialize()),
            signature: b64(&r.signature().map_err(err)?),
            timestamp: 0,
        }).map_err(err)
    }

    /// Erzeugt [count] One-Time-PreKeys; JSON-Liste [{id, publicKey}].
    pub fn generate_one_time_pre_keys(&mut self, count: u32) -> Res<String> {
        let mut r = rng();
        let start = self.s.pre_keys.keys().max().copied().unwrap_or(0) + 1;
        let mut out = Vec::new();
        for id in start..start + count {
            let pair = KeyPair::generate(&mut r);
            self.s.pre_keys.insert(id, b64(&PreKeyRecord::new(id.into(), &pair).serialize().map_err(err)?));
            out.push(serde_json::json!({ "id": id, "publicKey": b64(&pair.public_key.serialize()) }));
        }
        serde_json::to_string(&out).map_err(err)
    }

    // ── 1:1-Sitzungen ──

    pub fn has_session(&self, user: u32, device: u32) -> Res<bool> {
        let a = address(user, device)?;
        Ok(match get(&self.s.sessions, &key(&a)).map_err(err)? {
            Some(b) => SessionRecord::deserialize(&b).map_err(err)?.has_usable_sender_chain(now(), SessionUsabilityRequirements::NotStale).unwrap_or(false),
            None => false,
        })
    }

    /// Gespeicherte Identität des Gegenübers (Base64) oder "".
    pub fn remote_identity(&self, user: u32, device: u32) -> Res<String> {
        Ok(self.s.identities.get(&key(&address(user, device)?)).cloned().unwrap_or_default())
    }

    pub fn delete_session(&mut self, user: u32, device: u32) -> Res<()> {
        self.s.sessions.remove(&key(&address(user, device)?)); Ok(())
    }

    pub fn process_bundle(&mut self, bundle_json: &str) -> Res<()> {
        let b: BundleJson = serde_json::from_str(bundle_json).map_err(err)?;
        let pre_key = match (b.one_time_pre_key_id, b.one_time_pre_key.as_deref()) {
            (Some(id), Some(k)) => Some((id.into(), PublicKey::deserialize(&unb64(k)?).map_err(err)?)),
            _ => None,
        };
        let bundle = PreKeyBundle::new(
            b.registration_id, DeviceId::try_from(b.device_id).map_err(|_| err("ungültige Geräte-ID"))?, pre_key,
            b.signed_pre_key_id.into(), PublicKey::deserialize(&unb64(&b.signed_pre_key)?).map_err(err)?, unb64(&b.signed_pre_key_signature)?,
            b.kyber_pre_key_id.into(), kem::PublicKey::deserialize(&unb64(&b.kyber_pre_key)?).map_err(err)?, unb64(&b.kyber_pre_key_signature)?,
            IdentityKey::decode(&unb64(&b.identity_key)?).map_err(err)?,
        ).map_err(err)?;
        let a = address(b.user_id, b.device_id)?;
        let s = &mut self.s;
        let mut idstate = State::clone_identity(s);
        let res = block_on(process_prekey_bundle(&a, &mut SessStore(&mut s.sessions), &mut IdStore(&mut idstate),
            &bundle, now(), &mut rng(), UsePQRatchet::Yes));
        s.identities.extend(idstate.identities.drain());
        res.map_err(err)
    }

    /// Verschlüsselt; JSON {type, body} (Typ 2 = Whisper, 3 = PreKey).
    pub fn encrypt(&mut self, user: u32, device: u32, plaintext_b64: &str) -> Res<String> {
        let a = address(user, device)?;
        let plain = unb64(plaintext_b64)?;
        let s = &mut self.s;
        let mut idstate = State::clone_identity(s);
        let msg = block_on(message_encrypt(&plain, &a, &mut SessStore(&mut s.sessions), &mut IdStore(&mut idstate),
            now(), &mut rng())).map_err(err)?;
        s.identities.extend(idstate.identities.drain());
        Ok(serde_json::json!({ "type": msg.message_type() as u8, "body": b64(msg.serialize()) }).to_string())
    }

    pub fn decrypt(&mut self, user: u32, device: u32, kind: u8, body_b64: &str) -> Res<String> {
        let a = address(user, device)?;
        let body = unb64(body_b64)?;
        let msg = match kind {
            3 => CiphertextMessage::PreKeySignalMessage(PreKeySignalMessage::try_from(body.as_slice()).map_err(err)?),
            2 => CiphertextMessage::SignalMessage(SignalMessage::try_from(body.as_slice()).map_err(err)?),
            _ => return Err(err(format!("unbekannter Nachrichtentyp {kind}"))),
        };
        let s = &mut self.s;
        let mut idstate = State::clone_identity(s);
        let plain = {
            let mut sess = SessStore(&mut s.sessions);
            let mut ids = IdStore(&mut idstate);
            let mut pre = PreStore(&mut s.pre_keys);
            let signed = SignedStore(&s.signed_pre_keys);
            let mut kyber = KyberStore(&mut s.kyber_pre_keys);
            block_on(message_decrypt(&msg, &a, &mut sess, &mut ids, &mut pre, &signed, &mut kyber, &mut rng(), UsePQRatchet::Yes))
        }.map_err(err)?;
        s.identities.extend(idstate.identities.drain());
        Ok(b64(&plain))
    }

    // ── Gruppen (Sender-Keys) ──

    pub fn create_sender_key_distribution(&mut self, user: u32, device: u32, distribution_id: &str) -> Res<String> {
        let a = address(user, device)?;
        let dist = uuid::Uuid::parse_str(distribution_id).map_err(err)?;
        let skdm = block_on(create_sender_key_distribution_message(&a, dist, &mut SenderStore(&mut self.s.sender_keys), &mut rng())).map_err(err)?;
        Ok(b64(skdm.serialized()))
    }

    pub fn process_sender_key_distribution(&mut self, user: u32, device: u32, skdm_b64: &str) -> Res<()> {
        let a = address(user, device)?;
        let skdm = SenderKeyDistributionMessage::try_from(unb64(skdm_b64)?.as_slice()).map_err(err)?;
        block_on(process_sender_key_distribution_message(&a, &skdm, &mut SenderStore(&mut self.s.sender_keys))).map_err(err)
    }

    pub fn group_encrypt(&mut self, user: u32, device: u32, distribution_id: &str, plaintext_b64: &str) -> Res<String> {
        let a = address(user, device)?;
        let dist = uuid::Uuid::parse_str(distribution_id).map_err(err)?;
        let msg = block_on(group_encrypt(&mut SenderStore(&mut self.s.sender_keys), &a, dist, &unb64(plaintext_b64)?, &mut rng())).map_err(err)?;
        Ok(b64(msg.serialized()))
    }

    pub fn group_decrypt(&mut self, user: u32, device: u32, body_b64: &str) -> Res<String> {
        let a = address(user, device)?;
        let plain = block_on(group_decrypt(&unb64(body_b64)?, &mut SenderStore(&mut self.s.sender_keys), &a)).map_err(err)?;
        Ok(b64(&plain))
    }
}

impl State {
    /// Nur Identität und bekannte Identitäten – für Aufrufe, die Sitzungen und Identitäten gleichzeitig brauchen.
    fn clone_identity(s: &State) -> State {
        State { identity: s.identity.clone(), registration_id: s.registration_id, identities: s.identities.clone(), ..State::default() }
    }
}

// ── Krypto der Chat-Sicherung ───────────────────────────────────────────────

#[wasm_bindgen]
pub fn pbkdf2_sha256(password: &str, salt_b64: &str, iterations: u32, key_bytes: u32) -> Res<String> {
    let mut out = vec![0u8; key_bytes as usize];
    pbkdf2::pbkdf2_hmac::<sha2::Sha256>(password.as_bytes(), &unb64(salt_b64)?, iterations, &mut out);
    Ok(b64(&out))
}

/// AES-256-GCM; Ergebnis = Chiffretext + 16-Byte-Tag (wie javax.crypto / CryptoKit).
#[wasm_bindgen]
pub fn aes_gcm_encrypt(key_b64: &str, iv_b64: &str, plaintext_b64: &str) -> Res<String> {
    let cipher = Aes256Gcm::new_from_slice(&unb64(key_b64)?).map_err(err)?;
    let out = cipher.encrypt(Nonce::from_slice(&unb64(iv_b64)?), unb64(plaintext_b64)?.as_slice()).map_err(|_| err("Verschlüsselung fehlgeschlagen"))?;
    Ok(b64(&out))
}

#[wasm_bindgen]
pub fn aes_gcm_decrypt(key_b64: &str, iv_b64: &str, ciphertext_b64: &str) -> Res<String> {
    let cipher = Aes256Gcm::new_from_slice(&unb64(key_b64)?).map_err(err)?;
    let out = cipher.decrypt(Nonce::from_slice(&unb64(iv_b64)?), unb64(ciphertext_b64)?.as_slice()).map_err(|_| err("Entschlüsselung fehlgeschlagen"))?;
    Ok(b64(&out))
}

#[wasm_bindgen]
pub fn random_bytes(count: u32) -> String {
    let mut out = vec![0u8; count as usize];
    rng().fill_bytes(&mut out);
    b64(&out)
}
