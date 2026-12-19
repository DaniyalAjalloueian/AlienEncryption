//! AlienEncryption desktop: native Rust + GPUI front end for the shared `encryption-core` crate.

// Windows: build a GUI-subsystem executable so no console window opens next to the app.
#![cfg_attr(windows, windows_subsystem = "windows")]

mod app;
mod bidi;
mod i18n;
mod i18n_data;
mod settings;
mod storage;
mod theme;
mod ui;

use app::AlienApp;
use gpui::{px, size, App, AppContext, Application, Bounds, KeyBinding, TitlebarOptions, WindowBounds, WindowOptions};
use ui::text_field as tf;

#[cfg(target_os = "macos")]
const MOD: &str = "cmd";
#[cfg(not(target_os = "macos"))]
const MOD: &str = "ctrl";
#[cfg(target_os = "macos")]
const WORD: &str = "alt";
#[cfg(not(target_os = "macos"))]
const WORD: &str = "ctrl";

fn bind_keys(cx: &mut App) {
    let ctx = Some("TextField");
    let k = |s: String| s;
    cx.bind_keys([
        KeyBinding::new("backspace", tf::Backspace, ctx),
        KeyBinding::new("delete", tf::Delete, ctx),
        KeyBinding::new("left", tf::MoveLeft, ctx),
        KeyBinding::new("right", tf::MoveRight, ctx),
        KeyBinding::new("up", tf::MoveUp, ctx),
        KeyBinding::new("down", tf::MoveDown, ctx),
        KeyBinding::new("shift-left", tf::SelectLeft, ctx),
        KeyBinding::new("shift-right", tf::SelectRight, ctx),
        KeyBinding::new("shift-up", tf::SelectUp, ctx),
        KeyBinding::new("shift-down", tf::SelectDown, ctx),
        KeyBinding::new(&k(format!("{WORD}-left")), tf::WordLeft, ctx),
        KeyBinding::new(&k(format!("{WORD}-right")), tf::WordRight, ctx),
        KeyBinding::new(&k(format!("shift-{WORD}-left")), tf::SelectWordLeft, ctx),
        KeyBinding::new(&k(format!("shift-{WORD}-right")), tf::SelectWordRight, ctx),
        KeyBinding::new(&k(format!("{WORD}-backspace")), tf::BackspaceWord, ctx),
        KeyBinding::new(&k(format!("{WORD}-delete")), tf::DeleteWord, ctx),
        KeyBinding::new("home", tf::Home, ctx),
        KeyBinding::new("end", tf::End, ctx),
        KeyBinding::new("shift-home", tf::SelectHome, ctx),
        KeyBinding::new("shift-end", tf::SelectEnd, ctx),
        KeyBinding::new(&k(format!("{MOD}-home")), tf::DocStart, ctx),
        KeyBinding::new(&k(format!("{MOD}-end")), tf::DocEnd, ctx),
        KeyBinding::new(&k(format!("{MOD}-a")), tf::SelectAll, ctx),
        KeyBinding::new(&k(format!("{MOD}-c")), tf::Copy, ctx),
        KeyBinding::new(&k(format!("{MOD}-v")), tf::Paste, ctx),
        KeyBinding::new(&k(format!("{MOD}-x")), tf::Cut, ctx),
        KeyBinding::new("enter", tf::Enter, ctx),
        KeyBinding::new("shift-enter", tf::Enter, ctx),
        KeyBinding::new(&k(format!("{MOD}-enter")), tf::CtrlEnter, ctx),
        KeyBinding::new(&k(format!("{MOD}-shift-enter")), tf::CtrlShiftEnter, ctx),
    ]);
}

/// Subset of Noto fonts covering all 256 alien glyphs, so they render identically everywhere.
static ALIEN_GLYPHS: &[u8] = include_bytes!("../assets/fonts/AlienGlyphs.ttf");
/// Arabic letters + presentation forms (Noto Sans Arabic subset). Used for text that the app shapes itself.
static ARABIC_REGULAR: &[u8] = include_bytes!("../assets/fonts/AlienArabic-Regular.ttf");
static ARABIC_BOLD: &[u8] = include_bytes!("../assets/fonts/AlienArabic-Bold.ttf");

/// Without a console (Windows GUI subsystem) panics would vanish, so they are also appended to
/// `<data dir>/AlienEncryption/crash.log`.
fn install_panic_log() {
    let default = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        use std::io::Write;
        let dir = storage::data_dir();
        let _ = std::fs::create_dir_all(&dir);
        if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(dir.join("crash.log")) {
            let _ = writeln!(f, "{info}\n");
        }
        default(info);
    }));
}

fn main() {
    install_panic_log();
    Application::new().run(|cx: &mut App| {
        if let Err(e) = cx.text_system().add_fonts(vec![
            std::borrow::Cow::Borrowed(ALIEN_GLYPHS),
            std::borrow::Cow::Borrowed(ARABIC_REGULAR),
            std::borrow::Cow::Borrowed(ARABIC_BOLD),
        ]) {
            eprintln!("could not load the bundled glyph font: {e}");
        }
        bind_keys(cx);
        let bounds = Bounds::centered(None, size(px(1180.), px(820.)), cx);
        cx.open_window(
            WindowOptions {
                window_bounds: Some(WindowBounds::Windowed(bounds)),
                window_min_size: Some(size(px(340.), px(500.))),
                titlebar: Some(TitlebarOptions { title: Some("Alien Encryption".into()), ..Default::default() }),
                ..Default::default()
            },
            |_, cx| cx.new(AlienApp::new),
        )
        .expect("failed to open the main window");
        cx.on_window_closed(|cx| {
            if cx.windows().is_empty() {
                cx.quit();
            }
        })
        .detach();
        cx.activate(true);
    });
}
