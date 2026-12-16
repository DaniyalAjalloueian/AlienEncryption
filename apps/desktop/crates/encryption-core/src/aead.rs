//! The AES-256-GCM envelope shared by messages, vaults and file formats.
//!
//! Layout: `[flags][salt 16, only if flags & 2][iv 12][ciphertext + 16-byte tag]`.
//! `flags`: 2 = the key was derived from a passphrase with the stored salt (bit 1 was a
//! one-time flag in old versions and is ignored).

use crate::error::{CoreError, Result};
use aes_gcm::aead::{Aead, KeyInit, Payload};
use aes_gcm::{Aes256Gcm, Nonce};
use rand::RngCore;

pub fn random<const N: usize>() -> [u8; N] {
    let mut b = [0u8; N];
    rand::rngs::OsRng.fill_bytes(&mut b);
    b
}

fn cipher(key: &[u8; 32]) -> Aes256Gcm {
    Aes256Gcm::new_from_slice(key).expect("32-byte key")
}

/// Encrypts one AES-GCM record with explicit nonce and associated data (used by chunked files).
pub fn encrypt_raw(key: &[u8; 32], iv: &[u8; 12], aad: &[u8], plain: &[u8]) -> Result<Vec<u8>> {
    cipher(key)
        .encrypt(Nonce::from_slice(iv), Payload { msg: plain, aad })
        .map_err(|_| CoreError::Internal("encryption failed".into()))
}

pub fn decrypt_raw(key: &[u8; 32], iv: &[u8], aad: &[u8], data: &[u8]) -> Result<Vec<u8>> {
    if iv.len() != 12 {
        return Err(CoreError::Format);
    }
    cipher(key)
        .decrypt(Nonce::from_slice(iv), Payload { msg: data, aad })
        .map_err(|_| CoreError::Wrong)
}

pub fn seal_b(plain: &[u8], key: &[u8; 32], salt: Option<&[u8; 16]>) -> Result<Vec<u8>> {
    let iv: [u8; 12] = random();
    let ct = encrypt_raw(key, &iv, &[], plain)?;
    let mut out = Vec::with_capacity(1 + 16 + 12 + ct.len());
    out.push(if salt.is_some() { 2 } else { 0 });
    if let Some(s) = salt {
        out.extend_from_slice(s);
    }
    out.extend_from_slice(&iv);
    out.extend_from_slice(&ct);
    Ok(out)
}

/// Opens an envelope. `key_for` receives the salt (if the envelope has one) and returns the key.
pub fn open_b(data: &[u8], key_for: impl FnOnce(Option<&[u8]>) -> Result<[u8; 32]>) -> Result<Vec<u8>> {
    let f = *data.first().unwrap_or(&255);
    if data.len() < 29 || f > 3 {
        // 123 == '{' : this is the JSON wrapper of a key-pair message.
        return Err(if f == 123 { CoreError::RsaMessage } else { CoreError::Format });
    }
    let (salt, p) = if f & 2 != 0 { (Some(&data[1..17]), 17) } else { (None, 1) };
    let iv = &data[p..p + 12];
    let key = key_for(salt)?;
    decrypt_raw(&key, iv, &[], &data[p + 12..])
}
