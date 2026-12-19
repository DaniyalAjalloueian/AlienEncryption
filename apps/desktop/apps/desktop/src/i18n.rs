//! Translations (English / Persian). Same keys and texts as the web app.

use crate::i18n_data::{EN, FA};
use std::collections::HashMap;
use std::sync::OnceLock;

#[derive(Clone, Copy, PartialEq, Eq, Debug, Default)]
pub enum Lang {
    #[default]
    En,
    Fa,
}

impl Lang {
    pub fn code(self) -> &'static str {
        match self {
            Lang::En => "en",
            Lang::Fa => "fa",
        }
    }
    pub fn from_code(c: &str) -> Lang {
        if c.starts_with("fa") { Lang::Fa } else { Lang::En }
    }
    pub fn is_rtl(self) -> bool {
        self == Lang::Fa
    }
    pub fn toggled(self) -> Lang {
        match self {
            Lang::En => Lang::Fa,
            Lang::Fa => Lang::En,
        }
    }
}

fn table(l: Lang) -> &'static HashMap<&'static str, &'static str> {
    static EN_MAP: OnceLock<HashMap<&'static str, &'static str>> = OnceLock::new();
    static FA_MAP: OnceLock<HashMap<&'static str, &'static str>> = OnceLock::new();
    match l {
        Lang::En => EN_MAP.get_or_init(|| EN.iter().copied().collect()),
        Lang::Fa => FA_MAP.get_or_init(|| FA.iter().copied().collect()),
    }
}

/// Strings that differ in the desktop app (the web texts talk about "your browser").
fn desktop_override(l: Lang, key: &str) -> Option<&'static str> {
    Some(match (l, key) {
        (Lang::En, "appTitle") => "Alien Encryption",
        (Lang::Fa, "appTitle") => "رمزنگاری بیگانه",
        (Lang::En, "tagline") => "Everything is encrypted on your device. Your data never leaves it.",
        (Lang::En, "vaultHint") => "This password locks this vault on this device. If you forget it, what is inside cannot be recovered.",
        (Lang::En, "wipeConfirmBody") => "Keys, messages, files and key-exchange codes will be cleared from this window. Your saved vaults are not affected.",
        (Lang::En, "mLegacy") => "This passphrase message came from an older web version. It only opens in the browser that made it.",
        (Lang::En, "pvHint") => "Labeled passphrases, secret keys and RSA key pairs, locked with one password on this device.",
        (Lang::En, "eraseBody") => "Everything in it is deleted from this device. This cannot be undone.",
        (Lang::En, "mvHint") => "Photos and videos encrypted with AES-256-GCM and stored only on this device. Previews are decrypted in memory and cleared when you lock.",
        (Lang::En, "autosaveDesc") => "Save each file to Downloads when it's done",
        (Lang::Fa, "tagline") => "همه‌چیز روی دستگاه شما رمزگذاری می‌شود. داده‌های شما هرگز از آن خارج نمی‌شود.",
        (Lang::Fa, "vaultHint") => "این گذرواژه این مخزن را روی همین دستگاه قفل می‌کند. اگر آن را فراموش کنید، محتوای ذخیره‌شده قابل بازیابی نیست.",
        (Lang::Fa, "wipeConfirmBody") => "کلیدها، پیام‌ها، فایل‌ها و کدهای تبادل کلید از این پنجره پاک خواهند شد. مخزن‌های ذخیره‌شده شما تحت تأثیر قرار نمی‌گیرند.",
        (Lang::Fa, "mLegacy") => "این پیام گذرواژه‌ای از یک نسخه وب قدیمی‌تر است. فقط در همان مرورگری که ساخته شده باز می‌شود.",
        (Lang::Fa, "pvHint") => "گذرواژه‌ها، کلیدهای محرمانه و جفت‌کلیدهای RSA با برچسب، قفل‌شده با یک گذرواژه روی این دستگاه.",
        (Lang::Fa, "eraseBody") => "همه‌چیز آن از این دستگاه حذف می‌شود. این کار قابل بازگشت نیست.",
        (Lang::Fa, "mvHint") => "عکس‌ها و ویدیوها با AES-256-GCM رمزگذاری و فقط روی این دستگاه ذخیره می‌شوند. پیش‌نمایش‌ها در حافظه رمزگشایی شده و با قفل کردن پاک می‌شوند.",
        (Lang::Fa, "autosaveDesc") => "هر فایل را پس از اتمام در پوشه دانلودها ذخیره می‌کند",
        _ => return None,
    })
}

/// Looks a string up, falling back to English and then to the key itself.
pub fn tr(l: Lang, key: &str) -> &'static str {
    if let Some(s) = desktop_override(l, key) {
        return s;
    }
    if let Some(s) = table(l).get(key) {
        return s;
    }
    if let Some(s) = table(Lang::En).get(key) {
        return s;
    }
    // Unknown key: leak-free fallback keeps the UI usable.
    "?"
}

/// `tr` with `{name}` placeholders replaced.
pub fn fmt(l: Lang, key: &str, args: &[(&str, String)]) -> String {
    let mut s = tr(l, key).to_string();
    for (k, v) in args {
        s = s.replace(&format!("{{{k}}}"), v);
    }
    s
}

/// Locale-aware integer (Persian digits for `fa`, grouping separators for `en`).
pub fn num(l: Lang, n: usize) -> String {
    let digits = n.to_string();
    match l {
        Lang::En => {
            let mut out = String::new();
            for (i, c) in digits.chars().enumerate() {
                if i > 0 && (digits.len() - i) % 3 == 0 {
                    out.push(',');
                }
                out.push(c);
            }
            out
        }
        Lang::Fa => {
            let mut out = String::new();
            for (i, c) in digits.chars().enumerate() {
                if i > 0 && (digits.len() - i) % 3 == 0 {
                    out.push('٬');
                }
                out.push(char::from_u32('۰' as u32 + c.to_digit(10).unwrap()).unwrap());
            }
            out
        }
    }
}
