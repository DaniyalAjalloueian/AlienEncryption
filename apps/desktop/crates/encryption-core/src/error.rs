use std::fmt;

/// Every failure the core can report. The UI maps each variant to a translated message
/// through [`CoreError::i18n_key`]; the core itself carries no UI text.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum CoreError {
    /// Not a message/file produced by this app, or truncated.
    Format,
    /// A key-pair message was given while in passphrase mode.
    RsaMessage,
    /// A passphrase message was given while in key-pair mode.
    AesMessage,
    /// Salt-less passphrase message from a very old web version (needs that browser's stored salt).
    Legacy,
    /// Wrong key, or the data was modified.
    Wrong,
    /// Encrypted for a different key pair.
    WrongRsa,
    NotPublicKey,
    NotPrivateKey,
    /// PEM is "BEGIN RSA PRIVATE KEY" (PKCS#1); only PKCS#8 is accepted.
    ConvertPkcs8,
    InvalidKey,
    /// A file/folder exceeds the size limit for the chosen output.
    FolderTooBig,
    FileTooBig,
    AlienTooBig,
    EmptyFolder,
    Io(String),
    Internal(String),
}

impl CoreError {
    /// Key of the translated message in the UI string tables.
    pub fn i18n_key(&self) -> Option<&'static str> {
        Some(match self {
            CoreError::Format => "mFormat",
            CoreError::RsaMessage => "mRsa",
            CoreError::AesMessage => "mAes",
            CoreError::Legacy => "mLegacy",
            CoreError::Wrong => "mWrong",
            CoreError::WrongRsa => "mWrongR",
            CoreError::NotPublicKey => "errNotPub",
            CoreError::NotPrivateKey => "errNotPriv",
            CoreError::ConvertPkcs8 => "errConvertPkcs8",
            CoreError::InvalidKey => "errInvalidKey",
            CoreError::FolderTooBig => "errFolderTooBig",
            CoreError::FileTooBig => "errFileTooBig",
            CoreError::AlienTooBig => "errAlienTooBig",
            CoreError::EmptyFolder => "errEmptyFolder",
            CoreError::Io(_) | CoreError::Internal(_) => return None,
        })
    }
}

impl fmt::Display for CoreError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            CoreError::Io(m) | CoreError::Internal(m) => write!(f, "{m}"),
            other => write!(f, "{other:?}"),
        }
    }
}

impl std::error::Error for CoreError {}

impl From<std::io::Error> for CoreError {
    fn from(e: std::io::Error) -> Self {
        CoreError::Io(e.to_string())
    }
}

pub type Result<T> = std::result::Result<T, CoreError>;
