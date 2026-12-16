//! Decrypts data produced by the web app's own JavaScript (see tests/interop/gen_vectors.js).

use encryption_core::codec::{unb64, unpack};
use encryption_core::files::{decrypt_any, DecKey};
use encryption_core::{glyph, message, rsa_keys, CoreError};
use serde_json::Value;

fn fixture() -> Value {
    serde_json::from_str(include_str!("fixtures/web_vectors.json")).unwrap()
}
fn s<'a>(v: &'a Value, k: &str) -> &'a str {
    v[k].as_str().unwrap()
}

#[test]
fn glyph_encoding_matches_web() {
    let f = fixture();
    let bytes = unb64(s(&f["glyph"], "bytes")).unwrap();
    assert_eq!(glyph::encode(&bytes), s(&f["glyph"], "text"));
    assert_eq!(glyph::decode(s(&f["glyph"], "text")), bytes);
}

#[test]
fn web_passphrase_and_hex_messages_decrypt() {
    let f = fixture();
    let a = &f["aes"];
    for key in ["passB64", "passGlyph"] {
        let raw = unpack(s(a, key)).unwrap();
        assert_eq!(message::decrypt_text_aes(&raw, s(a, "pass")).unwrap(), s(a, "msg"));
    }
    let raw = unpack(s(a, "hexB64")).unwrap();
    assert_eq!(message::decrypt_text_aes(&raw, s(a, "hexKey")).unwrap(), s(a, "msg"));
    assert_eq!(message::decrypt_text_aes(&raw, "00".repeat(32).as_str()), Err(CoreError::Wrong));
}

#[test]
fn web_rsa_message_decrypts_and_pem_roundtrips() {
    let f = fixture();
    let r = &f["rsa"];
    let private = rsa_keys::parse_private(s(r, "privPem")).unwrap().unwrap();
    let public = rsa_keys::parse_public(s(r, "pubPem")).unwrap().unwrap();
    assert_eq!(rsa_keys::fingerprint(&public).unwrap(), s(r, "fingerprint"));
    let raw = unpack(s(r, "cipherB64")).unwrap();
    assert_eq!(message::decrypt_text_rsa(&raw, &private).unwrap(), s(r, "msg"));
    // Our own output re-imports byte-for-byte.
    assert_eq!(rsa_keys::private_to_pem(&private).unwrap().trim(), s(r, "privPem").trim());
    assert_eq!(rsa_keys::public_to_pem(&public).unwrap().trim(), s(r, "pubPem").trim());
    // And a message we encrypt opens with the same key.
    let ours = message::encrypt_text_rsa("rust → web", &public).unwrap();
    assert_eq!(message::decrypt_text_rsa(&ours, &private).unwrap(), "rust → web");
}

fn open_file(b: Vec<u8>, key: DecKey) -> Result<(String, Vec<u8>), CoreError> {
    let mut out = Vec::new();
    let name = decrypt_any(&b[..], key, |_| Ok(&mut out))?;
    Ok((name, out))
}

#[test]
fn web_alf2_files_decrypt() {
    let f = fixture();
    let fl = &f["files"];
    let n = fl["expectedLen"].as_u64().unwrap() as usize;
    let pass = s(fl, "pass");
    let private = rsa_keys::parse_private(s(&f["rsa"], "privPem")).unwrap().unwrap();
    let cases: [(&str, DecKey, &str); 4] = [
        ("passZip", DecKey::Secret(pass), "notes ünï.txt"),
        ("passPlain", DecKey::Secret(pass), "plain.bin"),
        ("hexPlain", DecKey::Secret(s(fl, "hexKey")), "hex.bin"),
        ("rsaZip", DecKey::Rsa(&private), "rsa.txt"),
    ];
    for (k, key, want) in cases {
        let (name, data) = open_file(unb64(s(fl, k)).unwrap(), key).unwrap_or_else(|e| panic!("{k}: {e:?}"));
        assert_eq!(name, want, "{k}");
        assert_eq!(data, "file body ".repeat(5000).as_bytes(), "{k}");
        assert_eq!(data.len(), n);
    }
    let (name, data) = open_file(unb64(s(fl, "empty")).unwrap(), DecKey::Secret(pass)).unwrap();
    assert_eq!((name.as_str(), data.len()), ("empty", 0));
    // glyph (.enc.alien) text
    let (name, data) = open_file(s(fl, "alien").as_bytes().to_vec(), DecKey::Secret(pass)).unwrap();
    assert_eq!(name, "alien.txt");
    assert_eq!(data.len(), 2000);
}

#[test]
fn wrong_mode_and_wrong_key_are_reported() {
    let f = fixture();
    let fl = &f["files"];
    let private = rsa_keys::parse_private(s(&f["rsa"], "privPem")).unwrap().unwrap();
    let b = unb64(s(fl, "passPlain")).unwrap();
    assert_eq!(open_file(b.clone(), DecKey::Rsa(&private)).unwrap_err(), CoreError::AesMessage);
    assert_eq!(open_file(b, DecKey::Secret("nope")).unwrap_err(), CoreError::Wrong);
    let r = unb64(s(fl, "rsaZip")).unwrap();
    assert_eq!(open_file(r, DecKey::Secret("x")).unwrap_err(), CoreError::RsaMessage);
}
