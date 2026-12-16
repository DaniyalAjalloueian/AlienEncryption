//! Text messages.
//!
//! * Passphrase / hex key: the raw envelope from [`crate::aead::seal_b`].
//! * Key pair: UTF-8 JSON `{"k": base64(RSA-OAEP(key)), "d": base64(envelope)}`.

use crate::aead::{open_b, random, seal_b};
use crate::codec::{b64, unb64};
use crate::error::{CoreError, Result};
use crate::kdf::{derive_key, hex_key};
use crate::rsa_keys::{unwrap_key, wrap_key};
use rsa::{RsaPrivateKey, RsaPublicKey};
use serde::{Deserialize, Serialize};

#[derive(Serialize, Deserialize)]
struct RsaEnvelope {
    k: String,
    d: String,
}

pub fn encrypt_with_secret(plain: &[u8], secret: &str) -> Result<Vec<u8>> {
    if let Some(key) = hex_key(secret) {
        seal_b(plain, &key, None)
    } else {
        let salt: [u8; 16] = random();
        seal_b(plain, &derive_key(secret, &salt), Some(&salt))
    }
}

pub fn decrypt_with_secret(data: &[u8], secret: &str) -> Result<Vec<u8>> {
    open_b(data, |salt| match salt {
        Some(s) => Ok(derive_key(secret, s)),
        None => hex_key(secret).ok_or(CoreError::Legacy),
    })
}

pub fn encrypt_text_aes(text: &str, secret: &str) -> Result<Vec<u8>> {
    encrypt_with_secret(text.as_bytes(), secret)
}

pub fn decrypt_text_aes(data: &[u8], secret: &str) -> Result<String> {
    Ok(String::from_utf8_lossy(&decrypt_with_secret(data, secret)?).into_owned())
}

pub fn encrypt_text_rsa(text: &str, public: &RsaPublicKey) -> Result<Vec<u8>> {
    let key: [u8; 32] = random();
    let wrapped = wrap_key(public, &key)?;
    let env = RsaEnvelope { k: b64(&wrapped), d: b64(&seal_b(text.as_bytes(), &key, None)?) };
    serde_json::to_vec(&env).map_err(|e| CoreError::Internal(e.to_string()))
}

pub fn decrypt_text_rsa(data: &[u8], private: &RsaPrivateKey) -> Result<String> {
    let env: RsaEnvelope = match serde_json::from_slice(data) {
        Ok(e) => e,
        Err(_) => {
            return Err(if data.first().is_some_and(|b| *b <= 3) { CoreError::AesMessage } else { CoreError::Format })
        }
    };
    let key = unwrap_key(private, &unb64(&env.k)?)?;
    let inner = unb64(&env.d)?;
    let plain = open_b(&inner, |_| Ok(key))?;
    Ok(String::from_utf8_lossy(&plain).into_owned())
}
