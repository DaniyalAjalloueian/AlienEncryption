# AlienEncryption: native desktop app (Rust + GPUI)

`apps/desktop` is a native GPUI port of the web app's `index.html` (no WebView, no HTML/CSS/JS runtime).
All cryptography lives in `crates/encryption-core`; the UI crate never touches a cipher directly.

```
Cargo.toml                 workspace (add your android / web / wasm members back here)
crates/encryption-core/    formats, KDF, AES-GCM, RSA, key exchange (ECDH P-256 + ML-KEM-768), vaults, glyph codec
  tests/web_compat.rs      decrypts data produced by the page's own JavaScript (fixtures in tests/fixtures)
  tests/interop/           Node scripts that run the page's code to make fixtures / cross-check key exchange
apps/desktop/              GPUI application
  src/ui/text_field.rs     text editor control (GPUI has none): single-line, password, wrapped multi-line, IME
  src/ui/widgets.rs        buttons, tabs, switches, pills, cards, dialogs (mirror the CSS classes)
  src/app/                 state + one module per screen (message, files, keys, kx, vault, dialogs, layout)
  src/i18n*.rs             English/Persian tables generated from the page's LANGS/ADD objects
  assets/icon/             empty: drop icon.ico / icon.icns / icon.png here (see its README)
  assets/fonts/            bundled glyph font (Noto subset, SIL OFL) so every alien glyph renders on every OS
vendor/xattr/              1-line patch, see "Dependencies"
```

## Build and run

```
cargo run -p alien-encryption-desktop --release
cargo test -p encryption-core --release      # 16 tests; use --release, PBKDF2/RSA are slow in debug
cargo test -p alien-encryption-desktop       # QR round trip + bidi/shaping/wrapping tests
```

Linux needs these system packages (Debian/Ubuntu names):
`libxkbcommon-dev libxkbcommon-x11-dev libwayland-dev libxcb1-dev libxcb-xkb-dev libx11-xcb-dev libfontconfig-dev libfreetype-dev libasound2-dev libvulkan-dev libdrm-dev libgbm-dev libssl-dev pkg-config`
and a Vulkan driver. macOS needs Xcode command line tools (Metal). Windows needs the MSVC toolchain.

## What was verified, and how

* **Core crypto vs. the web app.** Test vectors were produced by running the page's own functions under Node
  (`tests/interop/gen_vectors.js`). Rust decrypts: glyph text, passphrase and hex-key messages, RSA messages,
  ALF2 files (passphrase / hex / RSA, compressed and plain, empty file, `.enc.alien` glyph files) and
  re-exports the same PEM bytes and fingerprint. `kx_interop.js` runs the page's key-exchange code (with its bundled
  ML-KEM) against the Rust implementation in both directions, hybrid and classic: keys and check codes match.
* **Native UI on Linux** (debug build, Xvfb + software Vulkan): window renders; typing, quick-key dialog, encrypt →
  swap → decrypt round trip with alien glyphs, Files / Keys / Vault / Exchange tabs, dark theme, Persian (RTL),
  pasting a web-generated RSA key pair and decrypting a web-generated RSA message, creating the password vault, adding
  an entry, relaunching and unlocking it again, reveal / use of a vault entry, key-exchange offer and QR dialog.
  Screenshots in `docs/screenshots`. A unit test checks that the QR image the app draws can be read back by its scanner.
  In a debug build the first key-exchange click takes a few seconds (unoptimised ML-KEM); release builds are instant.

## Implemented

Everything in the web app's five tabs: Message (encrypt/decrypt, smart button highlight, swap, clear, copy, paste,
save .txt, copy-after-encrypt, alien-script switch, scramble animation, idle auto-clear, Ctrl+Enter / Ctrl+Shift+Enter);
Files (queue, drop/pick files and folders, folder → ZIP, `.enc` / `.enc.alien`, compression, auto-save, decrypt ALF2 and
legacy ALF1, per-item and "save all"); Keys (passphrase, random 256-bit key, RSA-2048 generate / import .pem / save,
fingerprint, readiness pills); Vault (password vault with add / reveal / copy / use / delete / change password / erase,
media vault with encrypted import, thumbnails, viewer, export, delete); Key exchange (hybrid + classic, QR show, QR from
image, check code, use as key); quick-key dialog; wipe; light/dark; English/Persian with mirrored layout.
Wire formats are byte-compatible with the web app.
Animations: tab transitions, dialog and toast entrances, switch knobs, nav highlight, busy progress bar and spinner,
button press feedback, glyph scramble on encrypt.

## Not done / differences (please read)

* **Only Linux was compiled and run.** Windows and macOS code paths (fonts, shortcuts) are written with `cfg`s but I
  could not build there. A `--release` binary was not built in my sandbox (type-check and debug build were).
* **Native file/folder/save dialogs and OS drag-and-drop could not be exercised** (no desktop portal in the sandbox).
  They use GPUI's own prompts and `on_drop::<ExternalPaths>`. The pipelines behind them are covered by core tests.
* **No camera QR scanning**; "Scan QR" reads a QR from an image file instead. The torch button is dropped.
  The Share button is omitted (no cross-platform share API).
* **Videos in the media vault** are encrypted/stored/exported but have no thumbnail or playback (no decoder).
* **Persian / RTL on Windows is simulated, not tested on Windows.** GPUI's Windows text backend lays everything out
  left to right (no bidi), so Persian came out letter-reversed. The app therefore shapes Arabic itself
  (`src/bidi.rs`: joining forms, lam-alef ligatures, bidi reordering, word wrapping, caret/selection mapping) and draws
  the already-ordered text with a bundled Arabic font. It is active on Windows, and on other systems with
  `ALIEN_BIDI_SIM=1` (adds an LTR override so the backend cannot reorder again), which is how I tested it on Linux
  (`docs/screenshots/persian-*`). Linux and macOS use their own native bidi by default. If anything looks wrong on
  Windows, that is the first place to look. Limits: no ligatures beyond lam-alef, harakat positioning is basic.
* The private-key box shows bullets until revealed/focused instead of the web's CSS blur. No undo/redo in text boxes.
* Vaults are files in the app's data directory (not localStorage/IndexedDB), so web vault data is not imported.
  The one-time "old master key" migration of the web app is therefore not ported.
* Texts that said "browser" were reworded for the desktop (`i18n.rs: desktop_override`).
* The web's ZIP writer and the `zip` crate produce different but equally valid stored-ZIP bytes.

## No console window

On Windows the executable uses the GUI subsystem (`#![windows_subsystem = "windows"]`), so no console opens next to the
app. Because that also hides panic messages, panics are appended to `%APPDATA%\AlienEncryption\crash.log`
(`~/Library/Application Support/AlienEncryption/crash.log` on macOS, `~/.local/share/AlienEncryption/crash.log` on Linux).
On macOS a bare binary opened from Finder gets a Terminal window; ship the `.app` made by `cargo bundle --release`
instead. On Linux, launch from a `.desktop` entry with `Terminal=false`. Neither needs code changes.

## App icon

`apps/desktop/assets/icon/` is intentionally empty. Put `icon.ico` there (16-256 px) and rebuild: `build.rs` embeds it
as Windows resource #1, which GPUI uses for the window/taskbar icon as well as the .exe icon. `icon.icns` / `icon.png`
are picked up by `cargo bundle` through `[package.metadata.bundle]`. No file, no problem: the build never fails over it.

## Dependencies

* `rfd` is not used: GPUI already provides native open/save prompts. The crypto crates you listed moved into
  `encryption-core`; the desktop crate keeps `gpui, dirs, image, qrcode, serde, serde_json` and adds
  `rqrr` (decode QR images), `unicode-segmentation` and `smallvec` (text editor). GPUI stays at 0.2 (resolves to 0.2.2).
* GPUI 0.2.2 pulls in `xattr 0.2.3`, which no longer compiles on Linux with `libc >= 0.2.191` (the `ENOATTR` alias was
  removed). `vendor/xattr` is the unmodified crate plus a mapping of `ENOATTR` to `ENODATA` on Linux, wired in with
  `[patch.crates-io]`. Delete both once GPUI/xattr update. `Cargo.lock` is included.
* `assets/fonts/*.ttf` are generated by the scripts next to them (needs `fonttools`, `uharfbuzz` and Noto fonts):
  `AlienGlyphs` (the 256 alien glyphs), `AlienArabic-Regular/Bold` (Arabic letters and presentation forms for the app's own
  shaping). GPUI silently drops a bundled font that lacks a Latin "m", so `add_latin.py` merges basic Latin into each.
