//! Text transport format: raw bytes <-> Base64, optionally wrapped as alien glyphs.

use crate::error::{CoreError, Result};
use crate::glyph;
use base64::engine::general_purpose::{GeneralPurpose, GeneralPurposeConfig, STANDARD};
use base64::engine::DecodePaddingMode;
use base64::{alphabet, Engine};

/// Standard alphabet, padding optional on decode (like `atob`).
const LENIENT: GeneralPurpose = GeneralPurpose::new(
    &alphabet::STANDARD,
    GeneralPurposeConfig::new().with_decode_padding_mode(DecodePaddingMode::Indifferent),
);

pub fn b64(bytes: &[u8]) -> String {
    STANDARD.encode(bytes)
}

pub fn unb64(text: &str) -> Result<Vec<u8>> {
    let clean: String = text.chars().filter(|c| !c.is_ascii_whitespace()).collect();
    LENIENT.decode(clean.as_bytes()).map_err(|_| CoreError::Format)
}

/// Base64 text, or that Base64 text re-encoded as glyphs.
pub fn pack(raw: &[u8], alien: bool) -> String {
    let s = b64(raw);
    if alien {
        glyph::encode(s.as_bytes())
    } else {
        s
    }
}

/// Reverses [`pack`], accepting either representation.
pub fn unpack(text: &str) -> Result<Vec<u8>> {
    let t = text.trim();
    if glyph::contains_glyph(t) {
        let inner = glyph::decode(t);
        let s = String::from_utf8_lossy(&inner);
        unb64(&s)
    } else {
        unb64(t)
    }
}

fn is_b64_char(c: char) -> bool {
    c.is_ascii_alphanumeric() || matches!(c, '+' | '/' | '=') || c.is_whitespace()
}

/// Heuristic used to highlight Encrypt vs Decrypt: does this text look like a ciphertext?
pub fn looks_like_cipher(text: &str) -> bool {
    let v = text.trim();
    let n = v.chars().count();
    n > 20 && (glyph::contains_glyph(v) || (n >= 60 && v.chars().all(is_b64_char)))
}

/// Format of a received code: `Some(true)` glyphs, `Some(false)` Base64, `None` unknown/too short.
pub fn format_of(text: &str) -> Option<bool> {
    let t = text.trim();
    if t.chars().count() < 20 {
        None
    } else if glyph::contains_glyph(t) {
        Some(true)
    } else if t.chars().all(is_b64_char) {
        Some(false)
    } else {
        None
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pack_roundtrip() {
        let data = b"hello alien world \x00\xff\x10";
        for alien in [false, true] {
            assert_eq!(unpack(&pack(data, alien)).unwrap(), data);
        }
    }

    #[test]
    fn unpadded_base64_is_accepted() {
        assert_eq!(unpack("aGk").unwrap(), b"hi");
    }
}
