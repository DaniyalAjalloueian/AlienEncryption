//! RSA-2048 key pairs: PEM (SPKI / PKCS#8) import & export, fingerprints, OAEP wrapping.
//! Compatible with WebCrypto `RSA-OAEP` / SHA-256 (MGF1-SHA-256, empty label).

use crate::codec::{b64, unb64};
use crate::error::{CoreError, Result};
use rsa::pkcs8::{DecodePrivateKey, DecodePublicKey, EncodePrivateKey, EncodePublicKey, LineEnding};
use rsa::{Oaep, RsaPrivateKey, RsaPublicKey};
use sha2::{Digest, Sha256};

pub use rsa::{RsaPrivateKey as PrivateKey, RsaPublicKey as PublicKey};

pub struct KeyPair {
    pub public: RsaPublicKey,
    pub private: RsaPrivateKey,
}

/// Generates a 2048-bit key pair (slow in debug builds; use `--release`).
pub fn generate() -> Result<KeyPair> {
    let private = RsaPrivateKey::new(&mut rand::rngs::OsRng, 2048)
        .map_err(|e| CoreError::Internal(e.to_string()))?;
    Ok(KeyPair { public: RsaPublicKey::from(&private), private })
}

pub fn public_to_pem(k: &RsaPublicKey) -> Result<String> {
    k.to_public_key_pem(LineEnding::LF).map_err(|e| CoreError::Internal(e.to_string()))
}

pub fn private_to_pem(k: &RsaPrivateKey) -> Result<String> {
    k.to_pkcs8_pem(LineEnding::LF)
        .map(|z| z.to_string())
        .map_err(|e| CoreError::Internal(e.to_string()))
}

/// Extracts the Base64 body between `-----BEGIN <label>-----` and `-----END <label>-----`.
fn unpem(text: &str, label: &str) -> Option<Vec<u8>> {
    let begin = format!("-----BEGIN {label}-----");
    let end = format!("-----END {label}-----");
    let s = text.find(&begin)? + begin.len();
    let e = text[s..].find(&end)? + s;
    unb64(&text[s..e]).ok()
}

/// Returns the PEM block of `label` found anywhere in `text` (for importing a .pem with both keys).
pub fn extract_pem_block(text: &str, label: &str) -> Option<String> {
    let begin = format!("-----BEGIN {label}-----");
    let end = format!("-----END {label}-----");
    let s = text.find(&begin)?;
    let e = text[s..].find(&end)? + s + end.len();
    Some(text[s..e].to_string())
}

pub fn parse_public(text: &str) -> Result<Option<RsaPublicKey>> {
    let t = text.trim();
    if t.is_empty() {
        return Ok(None);
    }
    let der = unpem(t, "PUBLIC KEY").ok_or(CoreError::NotPublicKey)?;
    RsaPublicKey::from_public_key_der(&der).map(Some).map_err(|_| CoreError::InvalidKey)
}

pub fn parse_private(text: &str) -> Result<Option<RsaPrivateKey>> {
    let t = text.trim();
    if t.is_empty() {
        return Ok(None);
    }
    let der = match unpem(t, "PRIVATE KEY") {
        Some(d) => d,
        None => {
            return Err(if t.contains("RSA PRIVATE") { CoreError::ConvertPkcs8 } else { CoreError::NotPrivateKey })
        }
    };
    RsaPrivateKey::from_pkcs8_der(&der).map(Some).map_err(|_| CoreError::InvalidKey)
}

/// `SHA-256(SPKI DER)`, first 32 hex chars in groups of four ("ab12 cd34 ...").
pub fn fingerprint(k: &RsaPublicKey) -> Result<String> {
    let der = k.to_public_key_der().map_err(|e| CoreError::Internal(e.to_string()))?;
    let h = hex::encode(Sha256::digest(der.as_bytes()));
    Ok(h[..32].as_bytes().chunks(4).map(|c| std::str::from_utf8(c).unwrap()).collect::<Vec<_>>().join(" "))
}

pub fn wrap_key(public: &RsaPublicKey, key: &[u8; 32]) -> Result<Vec<u8>> {
    public
        .encrypt(&mut rand::rngs::OsRng, Oaep::new::<Sha256>(), key)
        .map_err(|e| CoreError::Internal(e.to_string()))
}

pub fn unwrap_key(private: &RsaPrivateKey, wrapped: &[u8]) -> Result<[u8; 32]> {
    let v = private.decrypt(Oaep::new::<Sha256>(), wrapped).map_err(|_| CoreError::WrongRsa)?;
    v.try_into().map_err(|_| CoreError::WrongRsa)
}

#[allow(dead_code)]
pub(crate) fn b64_of(b: &[u8]) -> String {
    b64(b)
}
