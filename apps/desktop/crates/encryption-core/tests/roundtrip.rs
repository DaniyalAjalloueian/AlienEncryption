use encryption_core::files::{decrypt_any, encrypt_stream, DecKey, EncKey, CHUNK};
use encryption_core::vault::{self, PasswordVault};
use encryption_core::{codec, message, CoreError};

fn data(n: usize) -> Vec<u8> {
    (0..n).map(|i| (i.wrapping_mul(31).wrapping_add(7) & 255) as u8).collect()
}

fn roundtrip(n: usize, compress: bool, secret: &str) {
    let plain = data(n);
    let mut enc = Vec::new();
    encrypt_stream("big file.bin", &plain[..], &mut enc, EncKey::Secret(secret), compress).unwrap();
    let mut out = Vec::new();
    let name = decrypt_any(&enc[..], DecKey::Secret(secret), |_| Ok(&mut out)).unwrap();
    assert_eq!(name, "big file.bin");
    assert!(out == plain, "mismatch for n={n} compress={compress}");
}

#[test]
fn multi_chunk_roundtrips() {
    let hex = "ab".repeat(32);
    for (n, z) in [(0, false), (1, true), (CHUNK, false), (CHUNK + 1, false), (2 * CHUNK + 5, false), (3 * CHUNK, true)] {
        roundtrip(n, z, &hex); // hex key => no PBKDF2, fast
    }
}

#[test]
fn passphrase_file_roundtrip_and_tamper() {
    let mut enc = Vec::new();
    encrypt_stream("a.txt", &b"secret"[..], &mut enc, EncKey::Secret("pw"), false).unwrap();
    let n = enc.len();
    enc[n - 1] ^= 1;
    let mut out = Vec::new();
    assert_eq!(decrypt_any(&enc[..], DecKey::Secret("pw"), |_| Ok(&mut out)).unwrap_err(), CoreError::Wrong);
    // truncated frame list
    assert!(decrypt_any(&enc[..10], DecKey::Secret("pw"), |_| Ok(Vec::new())).is_err());
}

#[test]
fn message_roundtrips() {
    let raw = message::encrypt_text_aes("héllo", "pass phrase").unwrap();
    assert_eq!(message::decrypt_text_aes(&raw, "pass phrase").unwrap(), "héllo");
    assert_eq!(message::decrypt_text_aes(&raw, "other").unwrap_err(), CoreError::Wrong);
    let alien = codec::pack(&raw, true);
    assert_eq!(codec::unpack(&alien).unwrap(), raw);
    assert_eq!(codec::unpack("not base64 !!!").unwrap_err(), CoreError::Format);
}

#[test]
fn vaults_roundtrip() {
    let mut v = PasswordVault::create("hunter2hunter2");
    v.entries.push(vault::Entry { id: vault::new_id(), l: "x".into(), t: "pass".into(), v: "y".into(), n: "".into() });
    let blob = v.to_blob().unwrap();
    assert_eq!(PasswordVault::unlock(&blob, "hunter2hunter2").unwrap().entries, v.entries);
    assert!(PasswordVault::unlock(&blob, "wrong").is_err());
    let (k, meta) = vault::media_create("pw-pw-pw-pw").unwrap();
    assert_eq!(vault::media_unlock(&meta, "pw-pw-pw-pw").unwrap().0, k.0);
    let sealed = vault::media_seal(&k, b"photo").unwrap();
    assert_eq!(vault::media_open(&k, &sealed).unwrap(), b"photo");
}
