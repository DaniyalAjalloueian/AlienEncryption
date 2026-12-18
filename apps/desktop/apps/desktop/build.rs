//! Embeds `assets/icon/icon.ico` into the Windows executable when the file exists.
//! GPUI loads window icons from Windows resource #1, which is where `winresource` puts it, so this one
//! file covers the .exe icon, the taskbar and the title bar. Without the file nothing happens.

fn main() {
    println!("cargo:rerun-if-changed=assets/icon/icon.ico");
    println!("cargo:rerun-if-changed=build.rs");
    #[cfg(windows)]
    {
        let ico = std::path::Path::new("assets/icon/icon.ico");
        if ico.exists() {
            let mut res = winresource::WindowsResource::new();
            res.set_icon("assets/icon/icon.ico");
            if let Err(e) = res.compile() {
                // Never fail the build over an icon (needs rc.exe from the Windows SDK).
                println!("cargo:warning=could not embed assets/icon/icon.ico: {e}");
            }
        }
    }
}
