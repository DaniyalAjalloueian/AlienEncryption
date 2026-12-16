//! Password vault (labelled secrets in one encrypted blob) and the media-vault key wrapper.

use crate::aead::{open_b, random, seal_b};
use crate::codec::{b64, unb64};
use crate::error::{CoreError, Result};
use crate::kdf::derive_key;
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq, Eq)]
pub struct Entry {
    pub id: String,
    /// label
    pub l: String,
    /// "pass" | "key" | "rsa"
    pub t: String,
    /// value
    pub v: String,
    /// notes
    pub n: String,
}

pub fn new_id() -> String {
    hex::encode(random::<8>())
}

/// Unlocked password vault. Persist [`PasswordVault::to_blob`] (Base64 text).
pub struct PasswordVault {
    key: [u8; 32],
    salt: [u8; 16],
    pub entries: Vec<Entry>,
}

impl PasswordVault {
    pub fn create(password: &str) -> Self {
        let salt: [u8; 16] = random();
        PasswordVault { key: derive_key(password, &salt), salt, entries: vec![] }
    }

    pub fn unlock(blob: &str, password: &str) -> Result<Self> {
        let data = unb64(blob.trim())?;
        let mut salt = [0u8; 16];
        let mut key = [0u8; 32];
        let plain = open_b(&data, |s| {
            let s = s.ok_or(CoreError::Format)?;
            salt.copy_from_slice(s);
            key = derive_key(password, s);
            Ok(key)
        })?;
        let entries = serde_json::from_slice(&plain).map_err(|_| CoreError::Format)?;
        Ok(PasswordVault { key, salt, entries })
    }

    pub fn to_blob(&self) -> Result<String> {
        let json = serde_json::to_vec(&self.entries).map_err(|e| CoreError::Internal(e.to_string()))?;
        Ok(b64(&seal_b(&json, &self.key, Some(&self.salt))?))
    }

    pub fn change_password(&mut self, password: &str) {
        self.salt = random();
        self.key = derive_key(password, &self.salt);
    }
}

/// Media vault: a random 256-bit data key wrapped by the password-derived key.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct MediaMeta {
    /// salt, Base64
    pub s: String,
    /// wrapped data key (envelope), Base64
    pub w: String,
}

pub struct MediaKey(pub [u8; 32]);

pub fn media_create(password: &str) -> Result<(MediaKey, MediaMeta)> {
    let data_key: [u8; 32] = random();
    let meta = media_wrap(&data_key, password)?;
    Ok((MediaKey(data_key), meta))
}

pub fn media_wrap(data_key: &[u8; 32], password: &str) -> Result<MediaMeta> {
    let salt: [u8; 16] = random();
    let w = seal_b(data_key, &derive_key(password, &salt), None)?;
    Ok(MediaMeta { s: b64(&salt), w: b64(&w) })
}

pub fn media_unlock(meta: &MediaMeta, password: &str) -> Result<MediaKey> {
    let k = derive_key(password, &unb64(&meta.s)?);
    let plain = open_b(&unb64(&meta.w)?, |_| Ok(k))?;
    Ok(MediaKey(plain.try_into().map_err(|_| CoreError::Format)?))
}

pub fn media_seal(key: &MediaKey, data: &[u8]) -> Result<Vec<u8>> {
    seal_b(data, &key.0, None)
}

pub fn media_open(key: &MediaKey, data: &[u8]) -> Result<Vec<u8>> {
    open_b(data, |_| Ok(key.0))
}
