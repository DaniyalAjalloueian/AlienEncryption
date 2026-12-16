//! AlienEncryption core: every cryptographic format of the app, independent of any UI.
//!
//! Wire formats are byte-compatible with the web app (`index.html`).

pub mod aead;
pub mod archive;
pub mod codec;
pub mod error;
pub mod files;
pub mod glyph;
pub mod kdf;
pub mod kx;
pub mod message;
pub mod rsa_keys;
pub mod vault;

pub use error::{CoreError, Result};
