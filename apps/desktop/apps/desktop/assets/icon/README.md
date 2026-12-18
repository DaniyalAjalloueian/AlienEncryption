# App icon (empty on purpose, add your files here)

Drop your icon files in this folder and rebuild. Nothing else needs to change.

| File         | Used for                                                                 |
|--------------|--------------------------------------------------------------------------|
| `icon.ico`   | Windows: embedded in the .exe (file icon, taskbar, window title bar). Include 16, 24, 32, 48, 64, 128 and 256 px sizes. |
| `icon.icns`  | macOS: used when you bundle the app (`cargo install cargo-bundle`, then `cargo bundle --release`). |
| `icon.png`   | Linux / bundlers: 512x512 PNG, referenced by `[package.metadata.bundle]` in `Cargo.toml`. |

Without these files the app builds and runs with the default system icon.
