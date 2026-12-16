//! Colors and fonts, taken from the CSS variables of the web app (light + dark).

use gpui::{rgb, Font, FontFallbacks, FontFeatures, FontStyle, FontWeight, Hsla};

#[derive(Clone, Copy, PartialEq, Eq, Debug, Default)]
pub enum Theme {
    #[default]
    Light,
    Dark,
}

impl Theme {
    pub fn code(self) -> &'static str {
        match self {
            Theme::Light => "light",
            Theme::Dark => "dark",
        }
    }
    pub fn from_code(c: &str) -> Theme {
        if c == "dark" { Theme::Dark } else { Theme::Light }
    }
    pub fn toggled(self) -> Theme {
        match self {
            Theme::Light => Theme::Dark,
            Theme::Dark => Theme::Light,
        }
    }
}

/// `--bg --sf --fd --ln --tx --mu --ac --ai --sg --er --ok --tr`
#[derive(Clone, Copy, Debug)]
pub struct Palette {
    pub bg: Hsla,
    pub sf: Hsla,
    pub fd: Hsla,
    pub ln: Hsla,
    pub tx: Hsla,
    pub mu: Hsla,
    pub ac: Hsla,
    pub ai: Hsla,
    pub sg: Hsla,
    pub er: Hsla,
    pub ok: Hsla,
    pub tr: Hsla,
}

fn c(hex: u32) -> Hsla {
    rgb(hex).into()
}

impl Palette {
    pub fn of(theme: Theme) -> Palette {
        match theme {
            Theme::Light => Palette {
                bg: c(0xeef1f7), sf: c(0xffffff), fd: c(0xf6f7fb), ln: c(0xd3d9e8), tx: c(0x161a2c), mu: c(0x566086),
                ac: c(0xa85600), ai: c(0xffffff), sg: c(0x0a6a88), er: c(0xb3261e), ok: c(0x1a7a45), tr: c(0x9aa3c4),
            },
            Theme::Dark => Palette {
                bg: c(0x0c1120), sf: c(0x141a31), fd: c(0x0e1326), ln: c(0x28315a), tx: c(0xe8ebf8), mu: c(0x97a1c6),
                ac: c(0xffb454), ai: c(0x1b1200), sg: c(0x6fdcff), er: c(0xff9494), ok: c(0x7fe3a4), tr: c(0x3a4470),
            },
        }
    }
}

fn font(family: &str, fallbacks: &[&str]) -> Font {
    Font {
        family: family.to_string().into(),
        features: FontFeatures::default(),
        fallbacks: Some(FontFallbacks::from_fonts(fallbacks.iter().map(|s| s.to_string()).collect())),
        weight: FontWeight::NORMAL,
        style: FontStyle::Normal,
    }
}

/// `--ui`: system UI font, with Persian-capable fallbacks.
pub fn ui_font() -> Font {
    #[cfg(any(target_os = "macos", target_os = "windows"))]
    let first = ".SystemUIFont";
    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
    let first = "Noto Sans";
    font(first, &["Segoe UI", "Cantarell", "Roboto", "DejaVu Sans", "Vazirmatn", "Noto Sans Arabic", "Tahoma", ".SystemUIFont"])
}

/// `--ti`: serif used by the title.
pub fn title_font() -> Font {
    font("Iowan Old Style", &["Palatino Linotype", "Palatino", "Georgia", "DejaVu Serif", ".SystemUIFont"])
}

/// `--mo`: monospace.
pub fn mono_font() -> Font {
    #[cfg(target_os = "macos")]
    let first = "SF Mono";
    #[cfg(target_os = "windows")]
    let first = "Consolas";
    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
    let first = "DejaVu Sans Mono";
    font(first, &["Menlo", "Consolas", "Liberation Mono", "monospace", ".SystemUIFont"])
}

/// `--gl`: fonts that carry the alien glyph ranges (Yi, Vai, Javanese, Cham, Hangul).
pub fn glyph_font() -> Font {
    font(
        "Alien Glyphs",
        &[
            "Noto Sans Yi",
            "Noto Sans Vai", "Noto Sans Javanese", "Noto Sans Cham", "Microsoft Yi Baiti", "Nirmala UI",
            "Malgun Gothic", "Noto Sans CJK KR", "Apple SD Gothic Neo", ".SystemUIFont",
        ],
    )
}
