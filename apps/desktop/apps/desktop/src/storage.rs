//! Where the app keeps its files (settings, password vault, media vault, temporary results).

use std::fs;
use std::io;
use std::path::{Path, PathBuf};

const APP: &str = "AlienEncryption";

fn base(root: Option<PathBuf>) -> PathBuf {
    root.unwrap_or_else(|| PathBuf::from(".")).join(APP)
}

pub fn config_dir() -> PathBuf {
    base(dirs::config_dir())
}
pub fn data_dir() -> PathBuf {
    base(dirs::data_dir())
}
pub fn temp_dir() -> PathBuf {
    base(dirs::cache_dir()).join("tmp")
}
pub fn downloads_dir() -> PathBuf {
    dirs::download_dir().or_else(dirs::home_dir).unwrap_or_else(|| PathBuf::from("."))
}
pub fn settings_path() -> PathBuf {
    config_dir().join("settings.json")
}
pub fn password_vault_path() -> PathBuf {
    data_dir().join("password_vault.pv2")
}
pub fn media_dir() -> PathBuf {
    data_dir().join("media_vault")
}
pub fn media_meta_path() -> PathBuf {
    media_dir().join("meta.json")
}
pub fn media_items_dir() -> PathBuf {
    media_dir().join("items")
}

/// Writes through a temp file so a crash never leaves a half-written vault behind.
pub fn write_atomic(path: &Path, data: &[u8]) -> io::Result<()> {
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent)?;
    }
    let tmp = path.with_extension("tmp");
    fs::write(&tmp, data)?;
    fs::rename(&tmp, path)
}

/// `name`, `name (1)`, `name (2)`... so saving never overwrites an existing file.
pub fn unique_path(dir: &Path, name: &str) -> PathBuf {
    let p = dir.join(name);
    if !p.exists() {
        return p;
    }
    let (stem, ext) = match name.rfind('.') {
        Some(i) if i > 0 => (&name[..i], &name[i..]),
        _ => (name, ""),
    };
    (1..).map(|n| dir.join(format!("{stem} ({n}){ext}"))).find(|p| !p.exists()).expect("infinite iterator")
}
