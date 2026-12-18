//! Files tab: queue of files / folders, encrypt to `.enc` / `.enc.alien`, decrypt, save.

use super::{AlienApp, StatusKind, UiErr, F};
use crate::settings::{Mode, View};
use crate::storage;
use crate::ui::widgets::*;
use encryption_core::files::{self, DecKey, EncKey, ALIEN_MAX, FILE_MAX, FOLDER_MAX};
use encryption_core::rsa_keys::{PrivateKey, PublicKey};
use encryption_core::{archive, glyph, CoreError};
use gpui::{div, prelude::*, px, AnyElement, Context, ExternalPaths, FontWeight, PathPromptOptions};
use std::fs::{self, File};
use std::io::{BufReader, BufWriter, Write};
use std::path::{Path, PathBuf};

#[derive(Clone)]
pub struct ResFile {
    pub name: String,
    pub path: PathBuf,
    pub size: u64,
}

#[derive(Clone)]
pub struct QItem {
    pub id: usize,
    pub path: PathBuf,
    /// File name, or folder name for folders.
    pub name: String,
    pub is_dir: bool,
    pub size: u64,
    pub count: usize,
    pub res: Option<ResFile>,
    pub err: bool,
    pub msg: Option<String>,
}

pub fn fsz(n: u64) -> String {
    if n < 1024 {
        format!("{n} B")
    } else if n < 1_048_576 {
        format!("{:.1} KB", n as f64 / 1024.0)
    } else {
        format!("{:.1} MB", n as f64 / 1_048_576.0)
    }
}

fn icon(name: &str) -> &'static str {
    let e = name.rsplit('.').next().unwrap_or("").to_lowercase();
    match e.as_str() {
        "png" | "jpg" | "jpeg" | "gif" | "webp" | "svg" | "bmp" | "heic" | "avif" | "ico" | "tif" | "tiff" => "🖼️",
        "mp4" | "mov" | "mkv" | "avi" | "webm" | "m4v" => "🎞️",
        "mp3" | "wav" | "flac" | "ogg" | "m4a" | "aac" => "🎵",
        "zip" | "rar" | "7z" | "tar" | "gz" | "bz2" | "xz" => "🗜️",
        "pdf" | "doc" | "docx" | "xls" | "xlsx" | "ppt" | "pptx" | "txt" | "md" | "rtf" | "odt" | "csv" => "📄",
        "enc" | "alien" => "🔒",
        _ => "📁",
    }
}

#[derive(Clone)]
struct JobKey {
    secret: Option<String>,
    public: Option<PublicKey>,
    private: Option<PrivateKey>,
}

fn tmp_path(ext: &str) -> std::io::Result<PathBuf> {
    let dir = storage::temp_dir();
    fs::create_dir_all(&dir)?;
    let id: String = encryption_core::aead::random::<8>().iter().map(|b| format!("{b:02x}")).collect();
    Ok(dir.join(format!("{id}.{ext}")))
}

fn encrypt_item(item: &QItem, key: &JobKey, alien: bool, compress: bool) -> Result<ResFile, CoreError> {
    if item.is_dir && item.size > FOLDER_MAX {
        return Err(CoreError::FolderTooBig);
    }
    if item.size > FILE_MAX {
        return Err(CoreError::FileTooBig);
    }
    if alien && item.size > ALIEN_MAX {
        return Err(CoreError::AlienTooBig);
    }
    let (src, stored, base, zipped) = if item.is_dir {
        let z = tmp_path("zip")?;
        archive::zip_folder(&item.path, &z)?;
        (z, format!("{}.zip", item.name), item.name.clone(), true)
    } else {
        (item.path.clone(), item.name.clone(), item.name.clone(), false)
    };
    let enc_key = match (&key.secret, &key.public) {
        (Some(s), _) => EncKey::Secret(s),
        (None, Some(p)) => EncKey::Rsa(p),
        _ => return Err(CoreError::InvalidKey),
    };
    let bin = tmp_path("bin")?;
    let result = (|| -> Result<(), CoreError> {
        let mut w = BufWriter::new(File::create(&bin)?);
        files::encrypt_stream(&stored, BufReader::new(File::open(&src)?), &mut w, enc_key, compress)?;
        w.flush()?;
        Ok(())
    })();
    if zipped {
        let _ = fs::remove_file(&src);
    }
    if let Err(e) = result {
        let _ = fs::remove_file(&bin);
        return Err(e);
    }
    if alien {
        let bytes = fs::read(&bin)?;
        let _ = fs::remove_file(&bin);
        let out = tmp_path("txt")?;
        fs::write(&out, glyph::encode(&bytes))?;
        let size = fs::metadata(&out)?.len();
        Ok(ResFile { name: format!("{base}.enc.alien"), path: out, size })
    } else {
        let size = fs::metadata(&bin)?.len();
        Ok(ResFile { name: format!("{base}.enc"), path: bin, size })
    }
}

fn decrypt_item(item: &QItem, key: &JobKey) -> Result<ResFile, CoreError> {
    if item.is_dir {
        return Err(CoreError::Format);
    }
    let dec_key = match (&key.secret, &key.private) {
        (Some(s), _) => DecKey::Secret(s),
        (None, Some(p)) => DecKey::Rsa(p),
        _ => return Err(CoreError::InvalidKey),
    };
    let out = tmp_path("dec")?;
    let out2 = out.clone();
    let r = files::decrypt_any(BufReader::new(File::open(&item.path)?), dec_key, move |_| File::create(&out2).map(BufWriter::new));
    match r {
        Ok(name) => {
            let size = fs::metadata(&out)?.len();
            Ok(ResFile { name, path: out, size })
        }
        Err(e) => {
            let _ = fs::remove_file(&out);
            Err(e)
        }
    }
}

fn describe(path: &Path) -> Option<(bool, u64, usize)> {
    let m = fs::metadata(path).ok()?;
    if m.is_dir() {
        Some((true, archive::folder_size(path).ok()?, archive::count_files(path).ok()?))
    } else {
        Some((false, m.len(), 0))
    }
}

impl AlienApp {
    pub fn pick_files(&mut self, cx: &mut Context<Self>) {
        let rx = cx.prompt_for_paths(PathPromptOptions { files: true, directories: false, multiple: true, prompt: None });
        cx.spawn(async move |this, cx| {
            if let Ok(Ok(Some(paths))) = rx.await {
                let _ = this.update(cx, |this, cx| this.add_paths(paths, cx));
            }
        })
        .detach();
    }

    pub fn pick_folder(&mut self, cx: &mut Context<Self>) {
        let rx = cx.prompt_for_paths(PathPromptOptions { files: false, directories: true, multiple: true, prompt: None });
        cx.spawn(async move |this, cx| {
            if let Ok(Ok(Some(paths))) = rx.await {
                let _ = this.update(cx, |this, cx| this.add_paths(paths, cx));
            }
        })
        .detach();
    }

    /// Adds files and folders (picked or dropped) to the queue and opens the Files tab.
    pub fn add_paths(&mut self, paths: Vec<PathBuf>, cx: &mut Context<Self>) {
        for path in paths {
            let Some((is_dir, size, count)) = describe(&path) else { continue };
            if is_dir && count == 0 {
                self.toast(self.t("errEmptyFolder"), true, cx);
                continue;
            }
            let name = path.file_name().map(|s| s.to_string_lossy().into_owned()).unwrap_or_else(|| "file".into());
            self.next_item += 1;
            self.queue.push(QItem { id: self.next_item, path, name, is_dir, size, count, res: None, err: false, msg: None });
        }
        self.nav(View::Files, cx);
    }

    pub fn clear_queue(&mut self) {
        for q in self.queue.drain(..) {
            if let Some(r) = q.res {
                let _ = fs::remove_file(r.path);
            }
        }
    }

    /// Encrypt (`dec == false`) or decrypt every queued item, one after another.
    pub fn run_files(&mut self, dec: bool, cx: &mut Context<Self>) {
        if self.busy {
            return;
        }
        if self.queue.is_empty() {
            return self.report(UiErr { msg: self.t("errAddFiles"), focus: None, clear: false }, cx);
        }
        let key = match self.mode {
            Mode::Aes => match self.secret(cx) {
                Ok(s) => JobKey { secret: Some(s), public: None, private: None },
                Err(e) => return self.report(e, cx),
            },
            Mode::Rsa => {
                if dec && self.priv_key.is_none() {
                    return self.report(UiErr { msg: self.t("errAddPriv"), focus: Some(F::Priv), clear: false }, cx);
                }
                if !dec && self.pub_key.is_none() {
                    return self.report(UiErr { msg: self.t("errAddPub"), focus: Some(F::Pub), clear: false }, cx);
                }
                JobKey { secret: None, public: self.pub_key.clone(), private: self.priv_key.clone() }
            }
        };
        let (alien, compress, autosave) = (self.settings.alien_script, self.settings.compress, self.settings.autosave);
        self.busy = true;
        self.set_status(self.t(if dec { "statusDecryptingFiles" } else { "statusEncryptingFiles" }), StatusKind::Normal);
        let ids: Vec<usize> = self.queue.iter().map(|q| q.id).collect();
        cx.notify();
        cx.spawn(async move |this, cx| {
            let total = ids.len();
            let mut ok = 0usize;
            for id in ids {
                let item = this
                    .update(cx, |this, cx| {
                        let msg = this.t(if dec { "statusDecrypting" } else { "statusEncrypting" });
                        let q = this.queue.iter_mut().find(|q| q.id == id)?;
                        if let Some(r) = q.res.take() {
                            let _ = fs::remove_file(r.path);
                        }
                        q.err = false;
                        q.msg = Some(msg);
                        let item = q.clone();
                        cx.notify();
                        Some(item)
                    })
                    .ok()
                    .flatten();
                let Some(item) = item else { continue };
                let k = key.clone();
                let res = cx
                    .background_executor()
                    .spawn(async move { if dec { decrypt_item(&item, &k) } else { encrypt_item(&item, &k, alien, compress) } })
                    .await;
                let success = this
                    .update(cx, |this, cx| {
                        let lang_msg = match &res {
                            Ok(r) => Ok(if dec { this.t("fileDecryptedTag") } else { this.tf("fileEncryptedSize", &[("sz", fsz(r.size))]) }),
                            Err(e) => Err(match e.i18n_key() {
                                Some(k) => this.t(k),
                                None => format!("{}{}", this.t("failedPrefix"), e),
                            }),
                        };
                        let mut saved = None;
                        if let Some(q) = this.queue.iter_mut().find(|q| q.id == id) {
                            match (res, lang_msg) {
                                (Ok(r), Ok(m)) => {
                                    q.msg = Some(m);
                                    if autosave {
                                        saved = Some(r.clone());
                                    }
                                    q.res = Some(r);
                                    cx.notify();
                                    if let Some(r) = saved.take() {
                                        let _ = fs::copy(&r.path, storage::unique_path(&storage::downloads_dir(), &r.name));
                                    }
                                    return true;
                                }
                                (_, Err(m)) => {
                                    q.err = true;
                                    q.msg = Some(m);
                                }
                                _ => {}
                            }
                        }
                        cx.notify();
                        false
                    })
                    .unwrap_or(false);
                if success {
                    ok += 1;
                }
            }
            let _ = this.update(cx, move |this, cx| {
                this.busy = false;
                let key = if dec { "filesResultDec" } else { "filesResultEnc" };
                let s = this.tf(key, &[("ok", this.fmt_n(ok)), ("total", this.fmt_n(total))]);
                this.set_status(s, if ok > 0 { StatusKind::Ok } else { StatusKind::Err });
                cx.notify();
            });
        })
        .detach();
    }

    pub fn fmt_n(&self, n: usize) -> String {
        crate::i18n::num(self.lang, n)
    }

    pub fn save_result(&mut self, id: usize, cx: &mut Context<Self>) {
        let Some(r) = self.queue.iter().find(|q| q.id == id).and_then(|q| q.res.clone()) else { return };
        let rx = cx.prompt_for_new_path(&storage::downloads_dir(), Some(&r.name));
        cx.spawn(async move |this, cx| {
            if let Ok(Ok(Some(dest))) = rx.await {
                let res = fs::copy(&r.path, &dest);
                let _ = this.update(cx, |this, cx| match res {
                    Ok(_) => this.toast(format!("{} ✓ {}", this.t("save"), dest.file_name().map(|s| s.to_string_lossy().into_owned()).unwrap_or_default()), false, cx),
                    Err(e) => this.toast(e.to_string(), true, cx),
                });
            }
        })
        .detach();
    }

    pub fn save_all(&mut self, cx: &mut Context<Self>) {
        let results: Vec<ResFile> = self.queue.iter().filter_map(|q| q.res.clone()).collect();
        if results.is_empty() {
            return self.toast(self.t("toastNothingSaveYet"), false, cx);
        }
        let dir = storage::downloads_dir();
        let mut n = 0;
        for r in &results {
            if fs::copy(&r.path, storage::unique_path(&dir, &r.name)).is_ok() {
                n += 1;
            }
        }
        self.toast(format!("{} ✓ {} → {}", self.t("save"), self.fmt_n(n), dir.display()), false, cx);
    }

    pub fn render_files(&mut self, ui: &Ui, cx: &mut Context<Self>) -> AnyElement {
        let p = ui.p;
        let alien = self.settings.alien_script;
        let any_enc = self.queue.iter().any(|q| q.name.ends_with(".enc") || q.name.ends_with(".alien"));
        let stacked = !ui.wide(521.);
        let fmt = seg(ui)
            .child(seg_tab(ui, "fmt-alien", format!("👽 {}", ui.t("fmtAlienLabel")), Some(".enc.alien"), alien, stacked).on_click(cx.listener(|this, _, _, cx| this.set_alien(true, cx))))
            .child(seg_tab(ui, "fmt-bin", format!("📦 {}", ui.t("fmtBinaryLabel")), Some(".enc"), !alien, stacked).on_click(cx.listener(|this, _, _, cx| this.set_alien(false, cx))));

        let drag_ac = p.ac;
        let zone = dropzone(ui, "dzn", ui.t("dznTitle"), ui.t("dznSub"))
            .drag_over::<ExternalPaths>(move |s, _, _, _| s.border_color(drag_ac))
            .on_click(cx.listener(|this, _, _, cx| this.pick_files(cx)));

        let mut list = div().flex().flex_col();
        for q in &self.queue {
            let id = q.id;
            let shown = q.res.as_ref().map(|r| r.name.clone()).unwrap_or_else(|| q.name.clone());
            let mut sub = fsz(q.size);
            if q.is_dir {
                sub += &ui.f("filesCountSuffix", &[("n", ui.n(q.count))]);
            }
            sub += " · ";
            sub += &match &q.msg {
                Some(m) => m.clone(),
                None if shown.ends_with(".enc") || shown.ends_with(".alien") => ui.t("readyToDecrypt").to_string(),
                None => ui.f("readyArrow", &[("name", format!("{}{}", shown, if alien { ".enc.alien" } else { ".enc" }))]),
            };
            let ic = if q.is_dir && q.res.is_none() { "📂" } else { icon(&shown) };
            let row = ui
                .row()
                .id(("fi", id))
                .items_center()
                .flex_wrap()
                .gap(px(10.))
                .px(px(12.))
                .py(px(10.))
                .mt(px(8.))
                .bg(p.fd)
                .border_1()
                .border_color(p.ln)
                .rounded(px(12.))
                .child(div().text_size(px(22.)).child(ic))
                .child(
                    div()
                        .flex_1()
                        .min_w(px(140.))
                        .overflow_hidden()
                        .child(div().text_size(px(14.)).font_weight(FontWeight::SEMIBOLD).truncate().child(ui.txt(shown)))
                        .child(div().text_size(px(12.)).text_color(if q.err { p.er } else { p.mu }).child(ui.txt(sub))),
                )
                .children(q.res.as_ref().map(|_| {
                    btn(ui, ("fi-save", id), ui.t("save"), BtnKind::Normal, true).on_click(cx.listener(move |this, _, _, cx| this.save_result(id, cx)))
                }))
                .child(btn(ui, ("fi-rm", id), "✕", BtnKind::Text, false).on_click(cx.listener(move |this, _, _, cx| {
                    if let Some(i) = this.queue.iter().position(|q| q.id == id) {
                        if let Some(r) = this.queue.remove(i).res {
                            let _ = fs::remove_file(r.path);
                        }
                    }
                    cx.notify();
                })));
            list = list.child(row);
        }

        let status = self.status.clone();
        div()
            .id("view-files")
            .flex()
            .flex_col()
            .child(self.qk_button(ui, cx))
            .child(
                div()
                    .mt(px(22.))
                    .flex()
                    .flex_col()
                    .child(if ui.rtl || !ui.wide(521.) {
                        // Stacked: avoids squeezing the hint next to the label.
                        div().flex().flex_col().gap(px(2.)).child(lb(ui, ui.t("filesLabel"))).child(ui.align(div().text_size(px(13.)).text_color(p.mu).child(ui.txt(ui.t("filesHint")))))
                    } else {
                        ui.row().justify_between().items_center().gap(px(8.)).child(lb(ui, ui.t("filesLabel"))).child(div().text_size(px(13.)).text_color(p.mu).child(ui.t("filesHint")))
                    })
                    .child(ui.row().justify_between().items_center().flex_wrap().gap(px(8.)).mt(px(6.)).child(lb(ui, ui.t("outputFormatLabel"))).child(fmt))
                    .child(zone)
                    .child(
                        ui.row()
                            .gap(px(6.))
                            .flex_wrap()
                            .mt(px(12.))
                            .child(btn(ui, "add-files", ui.t("addFiles"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.pick_files(cx))))
                            .child(btn(ui, "add-folder", ui.t("addFolder"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.pick_folder(cx)))),
                    )
                    .child(list)
                    .child(
                        ui.row()
                            .gap(px(18.))
                            .flex_wrap()
                            .mt(px(12.))
                            .child(switch(ui, "sw-cz", self.settings.compress, ui.t("compressTitle"), ui.t("compressDesc")).on_click(cx.listener(|this, _, _, cx| {
                                this.settings.compress = !this.settings.compress;
                                this.settings.save();
                                cx.notify();
                            })))
                            .child(switch(ui, "sw-as", self.settings.autosave, ui.t("autosaveTitle"), ui.t("autosaveDesc")).on_click(cx.listener(|this, _, _, cx| {
                                this.settings.autosave = !this.settings.autosave;
                                this.settings.save();
                                cx.notify();
                            }))),
                    )
                    .child(
                        ui.row()
                            .gap(px(6.))
                            .flex_wrap()
                            .mt(px(12.))
                            .child(btn(ui, "f-enc", ui.t("encryptFiles"), if any_enc { BtnKind::Normal } else { BtnKind::Primary }, false).on_click(cx.listener(|this, _, _, cx| this.run_files(false, cx))))
                            .child(btn(ui, "f-dec", ui.t("decryptFiles"), if any_enc { BtnKind::Primary } else { BtnKind::Normal }, false).on_click(cx.listener(|this, _, _, cx| this.run_files(true, cx))))
                            .child(btn(ui, "f-all", ui.t("saveAll"), BtnKind::Normal, false).on_click(cx.listener(|this, _, _, cx| this.save_all(cx))))
                            .child(btn(ui, "f-clr", ui.t("clearList"), BtnKind::Text, false).on_click(cx.listener(|this, _, _, cx| {
                                this.clear_queue();
                                cx.notify();
                            }))),
                    )
                    .children(status.map(|(m, k)| {
                        let c = match k {
                            StatusKind::Err => p.er,
                            StatusKind::Ok => p.ok,
                            StatusKind::Normal => p.mu,
                        };
                        div().mt(px(8.)).text_size(px(13.)).text_color(c).child(ui.txt(m))
                    }))
                    .child(ui.align(div().w_full().mt(px(8.)).text_size(px(13.)).text_color(p.mu).child(if crate::bidi::active() && ui.rtl {
                        ui.txt(ui.t("fzHint").replace("<b>", "").replace("</b>", "")).into_any_element()
                    } else {
                        rich_text(&ui.t("fzHint")).into_any_element()
                    }))),
            )
            .into_any_element()
    }
}
