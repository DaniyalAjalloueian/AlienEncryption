//! Persisted preferences (the web app kept the same values in localStorage).

use crate::i18n::Lang;
use crate::storage;
use crate::theme::Theme;
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, PartialEq, Eq, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Mode {
    #[default]
    Aes,
    Rsa,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum View {
    #[default]
    Msg,
    Files,
    Keys,
    Vault,
    Kx,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Settings {
    pub theme: String,
    pub lang: String,
    pub mode: Mode,
    pub view: View,
    pub alien_script: bool,
    pub compress: bool,
    pub autosave: bool,
    pub idle_clear: bool,
}

impl Default for Settings {
    fn default() -> Self {
        let sys_lang = std::env::var("LC_ALL").or_else(|_| std::env::var("LANG")).unwrap_or_default();
        Settings {
            theme: Theme::Light.code().into(),
            lang: Lang::from_code(&sys_lang.to_lowercase()).code().into(),
            mode: Mode::Aes,
            view: View::Msg,
            alien_script: true,
            compress: false,
            autosave: false,
            idle_clear: false,
        }
    }
}

impl Settings {
    pub fn load() -> Settings {
        std::fs::read(storage::settings_path())
            .ok()
            .and_then(|b| serde_json::from_slice(&b).ok())
            .unwrap_or_default()
    }

    pub fn save(&self) {
        if let Ok(json) = serde_json::to_vec_pretty(self) {
            let _ = storage::write_atomic(&storage::settings_path(), &json);
        }
    }

    pub fn theme(&self) -> Theme {
        Theme::from_code(&self.theme)
    }
    pub fn lang(&self) -> Lang {
        Lang::from_code(&self.lang)
    }
}
