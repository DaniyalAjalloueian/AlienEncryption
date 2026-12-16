//! Serverless key exchange: ECDH P-256, optionally combined with ML-KEM-768 (post-quantum).
//!
//! offer  = `A1|A2` || P-256 point (65) [|| ML-KEM-768 encapsulation key (1184)]   -> 66 / 1250 bytes
//! reply  = `B1|B2` || P-256 point (65) [|| ML-KEM-768 ciphertext (1088)]          -> 66 / 1154 bytes
//! secret = HKDF-SHA256(salt = 32 zero bytes, ikm = ecdh || kem_secret,
//!                      info = "alien-key" || offer || reply)

use crate::error::{CoreError, Result};
use hkdf::Hkdf;
use ml_kem::kem::{Decapsulate, DecapsulationKey, Encapsulate, EncapsulationKey};
use ml_kem::{Ciphertext, Encoded, EncodedSizeUser, KemCore, MlKem768, MlKem768Params};
use p256::ecdh::EphemeralSecret;
use p256::elliptic_curve::sec1::ToEncodedPoint;
use p256::PublicKey;
use sha2::Sha256;

const EC_LEN: usize = 65;
const OFFER_HYBRID: usize = 1 + EC_LEN + 1184;
const REPLY_HYBRID: usize = 1 + EC_LEN + 1088;
const CLASSIC: usize = 1 + EC_LEN;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Protocol {
    Hybrid,
    Classic,
}

/// The initiator's state between "make offer" and "finish".
pub struct PendingOffer {
    pub bytes: Vec<u8>,
    ec: EphemeralSecret,
    kem: Option<DecapsulationKey<MlKem768Params>>,
}

pub struct SharedSecret {
    pub key: [u8; 32],
    /// First 6 bytes of an independent derivation, to be read aloud by both parties.
    pub check: [u8; 6],
    pub hybrid: bool,
}

impl SharedSecret {
    /// "AB12 CD34 EF56"
    pub fn check_code(&self) -> String {
        hex::encode_upper(self.check)
            .as_bytes()
            .chunks(4)
            .map(|c| std::str::from_utf8(c).unwrap())
            .collect::<Vec<_>>()
            .join(" ")
    }
}

fn kdf(parts: &[&[u8]], info: &[u8]) -> [u8; 32] {
    let ikm: Vec<u8> = parts.concat();
    let hk = Hkdf::<Sha256>::new(Some(&[0u8; 32]), &ikm);
    let mut out = [0u8; 32];
    hk.expand(info, &mut out).expect("32 bytes is a valid HKDF output length");
    out
}

fn finish_secret(ec: &[u8], ss: &[u8], transcript: &[u8]) -> SharedSecret {
    let info = |label: &[u8]| [label, transcript].concat();
    let key = kdf(&[ec, ss], &info(b"alien-key"));
    let chk = kdf(&[ec, ss], &info(b"alien-chk"));
    let mut check = [0u8; 6];
    check.copy_from_slice(&chk[..6]);
    SharedSecret { key, check, hybrid: !ss.is_empty() }
}

fn ecdh(secret: &EphemeralSecret, point: &[u8]) -> Result<[u8; 32]> {
    let peer = PublicKey::from_sec1_bytes(point).map_err(|_| CoreError::Format)?;
    let shared = secret.diffie_hellman(&peer);
    let mut out = [0u8; 32];
    out.copy_from_slice(shared.raw_secret_bytes());
    Ok(out)
}

fn ec_point(secret: &EphemeralSecret) -> Vec<u8> {
    PublicKey::from(secret).to_encoded_point(false).as_bytes().to_vec()
}

/// Step 1 (initiator): create an offer.
pub fn start(protocol: Protocol) -> PendingOffer {
    let ec = EphemeralSecret::random(&mut rand::rngs::OsRng);
    let hybrid = protocol == Protocol::Hybrid;
    let mut bytes = vec![if hybrid { 0xA2 } else { 0xA1 }];
    bytes.extend_from_slice(&ec_point(&ec));
    let kem = if hybrid {
        let (dk, ek) = MlKem768::generate(&mut rand::rngs::OsRng);
        bytes.extend_from_slice(ek.as_bytes().as_slice());
        Some(dk)
    } else {
        None
    };
    PendingOffer { bytes, ec, kem }
}

/// Step 2 (responder): consume an offer, return `(reply, secret)`.
pub fn respond(offer: &[u8]) -> Result<(Vec<u8>, SharedSecret)> {
    let hybrid = offer.first() == Some(&0xA2);
    let expected = if hybrid { OFFER_HYBRID } else { CLASSIC };
    if !(offer.first() == Some(&0xA1) || hybrid) || offer.len() != expected {
        return Err(CoreError::Format);
    }
    let ec = EphemeralSecret::random(&mut rand::rngs::OsRng);
    let mine = ec_point(&ec);
    let ec_secret = ecdh(&ec, &offer[1..1 + EC_LEN])?;

    let mut reply = vec![if hybrid { 0xB2 } else { 0xB1 }];
    reply.extend_from_slice(&mine);
    let mut kem_secret: Vec<u8> = Vec::new();
    if hybrid {
        let encoded = Encoded::<EncapsulationKey<MlKem768Params>>::try_from(&offer[1 + EC_LEN..])
            .map_err(|_| CoreError::Format)?;
        let ek = EncapsulationKey::<MlKem768Params>::from_bytes(&encoded);
        let (ct, ss) = ek
            .encapsulate(&mut rand::rngs::OsRng)
            .map_err(|_| CoreError::Internal("ML-KEM encapsulation failed".into()))?;
        reply.extend_from_slice(ct.as_slice());
        kem_secret = ss.as_slice().to_vec();
    }
    let transcript = [offer, reply.as_slice()].concat();
    let secret = finish_secret(&ec_secret, &kem_secret, &transcript);
    Ok((reply, secret))
}

/// Step 3 (initiator): consume the reply and obtain the same secret.
pub fn finish(pending: &PendingOffer, reply: &[u8]) -> Result<SharedSecret> {
    let hybrid = reply.first() == Some(&0xB2);
    let offered_hybrid = pending.bytes[0] == 0xA2;
    let expected = if hybrid { REPLY_HYBRID } else { CLASSIC };
    if !(reply.first() == Some(&0xB1) || hybrid) || hybrid != offered_hybrid || reply.len() != expected {
        return Err(CoreError::Format);
    }
    let ec_secret = ecdh(&pending.ec, &reply[1..1 + EC_LEN])?;
    let mut kem_secret: Vec<u8> = Vec::new();
    if hybrid {
        let dk = pending.kem.as_ref().ok_or(CoreError::Format)?;
        let ct = Ciphertext::<MlKem768>::try_from(&reply[1 + EC_LEN..]).map_err(|_| CoreError::Format)?;
        let ss = dk.decapsulate(&ct).map_err(|_| CoreError::Format)?;
        kem_secret = ss.as_slice().to_vec();
    }
    let transcript = [pending.bytes.as_slice(), reply].concat();
    Ok(finish_secret(&ec_secret, &kem_secret, &transcript))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hybrid_and_classic_agree() {
        for p in [Protocol::Hybrid, Protocol::Classic] {
            let pending = start(p);
            let (reply, a) = respond(&pending.bytes).unwrap();
            let b = finish(&pending, &reply).unwrap();
            assert_eq!(a.key, b.key);
            assert_eq!(a.check, b.check);
            assert_eq!(a.hybrid, p == Protocol::Hybrid);
        }
    }

    #[test]
    fn sizes_match_the_wire_format() {
        assert_eq!(start(Protocol::Hybrid).bytes.len(), 1250);
        assert_eq!(start(Protocol::Classic).bytes.len(), 66);
    }

    #[test]
    fn tampered_reply_changes_secret() {
        let pending = start(Protocol::Hybrid);
        let (mut reply, a) = respond(&pending.bytes).unwrap();
        let n = reply.len();
        reply[n - 1] ^= 1;
        let b = finish(&pending, &reply).unwrap();
        assert_ne!(a.key, b.key);
    }
}
