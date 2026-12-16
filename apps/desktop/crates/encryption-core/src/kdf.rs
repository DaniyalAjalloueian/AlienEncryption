use pbkdf2::pbkdf2_hmac;
use sha2::Sha256;

/// PBKDF2-HMAC-SHA256, 600 000 rounds, 256-bit output.
pub const PBKDF2_ROUNDS: u32 = 600_000;

pub fn derive_key(passphrase: &str, salt: &[u8]) -> [u8; 32] {
    let mut out = [0u8; 32];
    pbkdf2_hmac::<Sha256>(passphrase.as_bytes(), salt, PBKDF2_ROUNDS, &mut out);
    out
}

/// A 64-character hex string is used directly as a 256-bit key.
pub fn is_hex_key(s: &str) -> bool {
    s.len() == 64 && s.bytes().all(|b| b.is_ascii_hexdigit())
}

pub fn hex_key(s: &str) -> Option<[u8; 32]> {
    if !is_hex_key(s) {
        return None;
    }
    let v = hex::decode(s).ok()?;
    v.try_into().ok()
}
