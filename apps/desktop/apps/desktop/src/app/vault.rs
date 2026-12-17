//! Vault tab: password vault (labelled secrets) and media vault (encrypted photos / videos).

use super::dialogs::{ConfirmAction, Dialog, PwAction};
use super::{AlienApp, UiErr, F};
use crate::settings::{Mode, View};
use crate::storage;
use crate::ui::widgets::*;
use encryption_core::codec::{b64, unb64};
use encryption_core::rsa_keys;
use encryption_core::vault::{self, Entry, MediaKey, MediaMeta, PasswordVault};
use encryption_core::CoreError;
use gpui::{div, img, prelude::*, px, AnyElement, Context, FontWeight, ObjectFit, PathPromptOptions, RenderImage, StyledImage};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::fs;
use std::sync::Arc;

#[derive(Clone, Serialize, Deserialize)]
pub struct MediaItem {
    pub id: String,
    pub name: String,
    #[serde(rename = "type")]
    pub mime: String,
    pub size: u64,
    pub t: u64,
    /// Encrypted JPEG thumbnail, Base64.
    pub th: Option<String>,
}

const MAX_MEDIA: u64 = 300_000_000;

fn mime_of(name: &str) -> Option<&'static str> {
    let e = name.rsplit('.').next().unwrap_or("").to_lowercase();
    Some(match e.as_str() {
        "png" => "image/png",
        "jpg" | "jpeg" => "image/jpeg",
        "gif" => "image/gif",
        "webp" => "image/webp",
        "bmp" => "image/bmp",
        "svg" => "image/svg+xml",
        "heic" => "image/heic",
        "avif" => "image/avif",
        "ico" => "image/x-icon",
        "tif" | "tiff" => "image/tiff",
        "mp4" | "m4v" => "video/mp4",
        "mov" => "video/quicktime",
        "mkv" => "video/x-matroska",
        "avi" => "video/x-msvideo",
        "webm" => "video/webm",
        _ => return None,
    })
}

pub fn to_render(img: image::DynamicImage) -> Arc<RenderImage> {
    let mut rgba = img.to_rgba8();
    for px in rgba.pixels_mut() {
        px.0.swap(0, 2); // GPUI expects BGRA
    }
    Arc::new(RenderImage::new(vec![image::Frame::new(rgba)]))
}

fn now_ms() -> u64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_millis() as u64).unwrap_or(0)
}

fn make_thumb(bytes: &[u8]) -> Option<Vec<u8>> {
    let img = image::load_from_memory(bytes).ok()?;
    let thumb = img.thumbnail(192, 192).to_rgb8();
    let mut out = Vec::new();
    image::codecs::jpeg::JpegEncoder::new_with_quality(&mut out, 70).encode_image(&thumb).ok()?;
    Some(out)
}

fn item_json(id: &str) -> std::path::PathBuf {
    storage::media_items_dir().join(format!("{id}.json"))
}
fn item_bin(id: &str) -> std::path::PathBuf {
    storage::media_items_dir().join(format!("{id}.bin"))
}

fn load_items(key: &MediaKey) -> (Vec<MediaItem>, HashMap<String, Arc<RenderImage>>) {
    let mut items: Vec<MediaItem> = Vec::new();
    if let Ok(rd) = fs::read_dir(storage::media_items_dir()) {
        for e in rd.flatten() {
            if e.path().extension().is_some_and(|x| x == "json") {
                if let Some(it) = fs::read(e.path()).ok().and_then(|b| serde_json::from_slice::<MediaItem>(&b).ok()) {
                    items.push(it);
                }
            }
        }
    }
    items.sort_by(|a, b| b.t.cmp(&a.t));
    let mut thumbs = HashMap::new();
    for it in &items {
        if let Some(th) = it.th.as_deref().and_then(|t| unb64(t).ok()) {
            if let Ok(jpeg) = vault::media_open(key, &th) {
                if let Ok(img) = image::load_from_memory(&jpeg) {
                    thumbs.insert(it.id.clone(), to_render(img));
                }
            }
        }
    }
    (items, thumbs)
}

impl AlienApp {
    // ---------------------------------------------------------------- password vault
    fn pv_write(&self) {
        if let Some(v) = &self.pv {
            if let Ok(blob) = v.to_blob() {
                let _ = storage::write_atomic(&storage::password_vault_path(), blob.as_bytes());
            }
        }
    }

    pub fn pv_open(&mut self, cx: &mut Context<Self>) {
        let ex = self.pv_has;
        self.ask_password(self.t(if ex { "pvUnlock" } else { "pvCreate" }), !ex, PwAction::PvOpen, cx);
    }

    pub fn pv_open_with(&mut self, pw: String, cx: &mut Context<Self>) {
        let ex = self.pv_has;
        let msg = self.t("statusUnlocking");
        self.run(
            msg,
            cx,
            move || {
                if ex {
                    let blob = fs::read_to_string(storage::password_vault_path())?;
                    PasswordVault::unlock(&blob, &pw).map_err(|_| CoreError::Wrong)
                } else {
                    Ok(PasswordVault::create(&pw))
                }
            },
            |this, r, cx| match r {
                Ok(v) => {
                    this.pv = Some(v);
                    this.pv_has = true;
                    this.pv_write();
                }
                Err(_) => this.report(UiErr { msg: this.t("vaultWrong"), focus: None, clear: false }, cx),
            },
        );
    }

    pub fn pv_change_with(&mut self, pw: String, cx: &mut Context<Self>) {
        let Some(mut v) = self.pv.take() else { return };
        let msg = self.t("statusLocking");
        self.run(
            msg,
            cx,
            move || {
                v.change_password(&pw);
                Ok(v)
            },
            |this, r, cx| {
                if let Ok(v) = r {
                    this.pv = Some(v);
                    this.pv_write();
                    this.toast(this.t("pvChanged"), false, cx);
                }
            },
        );
    }

    pub fn pv_erase(&mut self) {
        let _ = fs::remove_file(storage::password_vault_path());
        self.pv = None;
        self.pv_has = false;
        self.pv_reveal.clear();
    }

    pub fn pv_add(&mut self, ty: &'static str, cx: &mut Context<Self>) {
        if self.pv.is_none() {
            return;
        }
        self.entry_type = ty;
        self.set_field(F::El, "", cx);
        self.set_field(F::En, "", cx);
        self.pv_fill(cx);
        self.dialog = Some(Dialog::Entry);
        self.focus_req = Some(F::El);
        cx.notify();
    }

    /// Prefills the value box from the active key (or key pair).
    pub fn pv_fill(&mut self, cx: &mut Context<Self>) {
        let v = if self.entry_type == "rsa" {
            [self.text_of(F::Pub, cx).trim().to_string(), self.text_of(F::Priv, cx).trim().to_string()].iter().filter(|s| !s.is_empty()).cloned().collect::<Vec<_>>().join("\n")
        } else {
            self.text_of(F::Key, cx)
        };
        self.set_field(F::Ev, &v, cx);
    }

    pub fn pv_add_key(&mut self, cx: &mut Context<Self>) {
        if self.pv.is_none() {
            self.toast(self.t("qkLocked"), true, cx);
            return self.nav(View::Vault, cx);
        }
        self.nav(View::Vault, cx);
        let ty = if self.mode == Mode::Rsa { "rsa" } else { "pass" };
        self.pv_add(ty, cx);
    }

    pub fn entry_save(&mut self, cx: &mut Context<Self>) {
        let l = self.text_of(F::El, cx).trim().to_string();
        let v = self.text_of(F::Ev, cx).trim().to_string();
        if l.is_empty() || v.is_empty() {
            return self.toast(self.t("pvNeed"), true, cx);
        }
        let n = self.text_of(F::En, cx).trim().to_string();
        let ty = self.entry_type.to_string();
        if let Some(pv) = self.pv.as_mut() {
            pv.entries.push(Entry { id: vault::new_id(), l, t: ty, v, n });
        }
        self.pv_write();
        self.dialog = None;
        self.toast(format!("{} ✓", self.t("save")), false, cx);
    }

    pub fn pv_use(&mut self, e: &Entry, cx: &mut Context<Self>) {
        if e.t == "rsa" {
            let pu = rsa_keys::extract_pem_block(&e.v, "PUBLIC KEY").unwrap_or_default();
            let pr = rsa_keys::extract_pem_block(&e.v, "PRIVATE KEY").unwrap_or_default();
            self.set_field(F::Pub, &pu, cx);
            self.set_field(F::Priv, &pr, cx);
            self.key_text(F::Pub, cx);
            self.key_text(F::Priv, cx);
            self.set_mode(Mode::Rsa, cx);
        } else {
            self.set_field(F::Key, &e.v, cx);
            self.set_mode(Mode::Aes, cx);
        }
        self.toast(self.t("pvUsed"), false, cx);
        if matches!(self.dialog, Some(Dialog::QuickKey { .. })) {
            self.dialog = None;
        }
    }

    pub fn pv_delete(&mut self, id: &str) {
        if let Some(pv) = self.pv.as_mut() {
            pv.entries.retain(|e| e.id != id);
        }
        self.pv_write();
    }

    // ---------------------------------------------------------------- media vault
    pub fn mv_open(&mut self, cx: &mut Context<Self>) {
        let ex = self.mv_has;
        self.ask_password(self.t(if ex { "pvUnlock" } else { "pvCreate" }), !ex, PwAction::MvOpen, cx);
    }

    pub fn mv_open_with(&mut self, pw: String, cx: &mut Context<Self>) {
        let ex = self.mv_has;
        let msg = self.t("statusUnlocking");
        self.run(
            msg,
            cx,
            move || {
                let key = if ex {
                    let meta: MediaMeta = serde_json::from_slice(&fs::read(storage::media_meta_path())?).map_err(|_| CoreError::Format)?;
                    vault::media_unlock(&meta, &pw).map_err(|_| CoreError::Wrong)?
                } else {
                    let (k, meta) = vault::media_create(&pw)?;
                    let json = serde_json::to_vec(&meta).map_err(|e| CoreError::Internal(e.to_string()))?;
                    storage::write_atomic(&storage::media_meta_path(), &json)?;
                    k
                };
                let (items, thumbs) = load_items(&key);
                Ok((key, items, thumbs))
            },
            |this, r, cx| match r {
                Ok((k, items, thumbs)) => {
                    this.mv = Some(k);
                    this.mv_has = true;
                    this.mv_items = items;
                    this.mv_thumbs = thumbs;
                }
                Err(_) => this.report(UiErr { msg: this.t("vaultWrong"), focus: None, clear: false }, cx),
            },
        );
    }

    pub fn mv_lock(&mut self) {
        self.mv = None;
        self.mv_items.clear();
        self.mv_thumbs.clear();
        if matches!(self.dialog, Some(Dialog::Media { .. })) {
            self.dialog = None;
        }
    }

    pub fn mv_change_with(&mut self, pw: String, cx: &mut Context<Self>) {
        let Some(k) = self.mv.as_ref().map(|k| k.0) else { return };
        let msg = self.t("statusLocking");
        self.run(
            msg,
            cx,
            move || {
                let meta = vault::media_wrap(&k, &pw)?;
                let json = serde_json::to_vec(&meta).map_err(|e| CoreError::Internal(e.to_string()))?;
                storage::write_atomic(&storage::media_meta_path(), &json)?;
                Ok(())
            },
            |this, r, cx| {
                if r.is_ok() {
                    this.toast(this.t("pvChanged"), false, cx);
                }
            },
        );
    }

    pub fn mv_erase(&mut self) {
        self.mv_lock();
        let _ = fs::remove_dir_all(storage::media_dir());
        self.mv_has = false;
    }

    pub fn mv_import(&mut self, cx: &mut Context<Self>) {
        let Some(k) = self.mv.as_ref().map(|k| k.0) else { return };
        let rx = cx.prompt_for_paths(PathPromptOptions { files: true, directories: false, multiple: true, prompt: None });
        cx.spawn(async move |this, cx| {
            let Ok(Ok(Some(paths))) = rx.await else { return };
            let _ = this.update(cx, |this, cx| {
                let msg = this.t("statusEncrypting");
                this.run(
                    msg,
                    cx,
                    move || {
                        let key = MediaKey(k);
                        let mut added = Vec::new();
                        let mut too_big = false;
                        fs::create_dir_all(storage::media_items_dir())?;
                        for p in paths {
                            let name = p.file_name().map(|s| s.to_string_lossy().into_owned()).unwrap_or_default();
                            let Some(mime) = mime_of(&name) else { continue };
                            let size = fs::metadata(&p)?.len();
                            if size > MAX_MEDIA {
                                too_big = true;
                                continue;
                            }
                            let data = fs::read(&p)?;
                            let th = make_thumb(&data);
                            let id = vault::new_id();
                            let sealed = vault::media_seal(&key, &data)?;
                            storage::write_atomic(&item_bin(&id), &sealed)?;
                            let th_b64 = match &th {
                                Some(t) => Some(b64(&vault::media_seal(&key, t)?)),
                                None => None,
                            };
                            let item = MediaItem { id: id.clone(), name: encryption_core::files::safe_name(&name), mime: mime.into(), size, t: now_ms(), th: th_b64 };
                            storage::write_atomic(&item_json(&id), &serde_json::to_vec(&item).map_err(|e| CoreError::Internal(e.to_string()))?)?;
                            let render = th.and_then(|t| image::load_from_memory(&t).ok()).map(to_render);
                            added.push((item, render));
                        }
                        Ok((added, too_big))
                    },
                    |this, r, cx| match r {
                        Ok((added, too_big)) => {
                            if too_big {
                                this.toast(this.t("mvBig"), true, cx);
                            }
                            let n = added.len();
                            for (item, render) in added {
                                if let Some(r) = render {
                                    this.mv_thumbs.insert(item.id.clone(), r);
                                }
                                this.mv_items.insert(0, item);
                            }
                            if !too_big || n > 0 {
                                this.toast(this.tf("mvDone", &[("n", this.fmt_n(n))]), false, cx);
                            }
                        }
                        Err(e) => {
                            let u = this.ui_err(&e, false);
                            this.report(u, cx)
                        }
                    },
                );
            });
        })
        .detach();
    }

    pub fn mv_view(&mut self, id: &str, cx: &mut Context<Self>) {
        let Some(k) = self.mv.as_ref().map(|k| k.0) else { return };
        let Some(item) = self.mv_items.iter().find(|i| i.id == id).cloned() else { return };
        let video = item.mime.starts_with("video/");
        let idc = id.to_string();
        self.run(
            self.t("statusUnlocking"),
            cx,
            move || {
                let key = MediaKey(k);
                if video {
                    return Ok(None);
                }
                let plain = vault::media_open(&key, &fs::read(item_bin(&idc))?).map_err(|_| CoreError::Wrong)?;
                let img = image::load_from_memory(&plain).ok().map(|i| {
                    let (w, h) = (image::GenericImageView::width(&i), image::GenericImageView::height(&i));
                    if w.max(h) > 1600 { i.thumbnail(1600, 1600) } else { i }
                });
                Ok(img.map(to_render))
            },
            {
                let id = id.to_string();
                move |this, r, cx| match r {
                    Ok(image) => {
                        let name = this.mv_items.iter().find(|i| i.id == id).map(|i| i.name.clone()).unwrap_or_default();
                        this.dialog = Some(Dialog::Media { id, name, image, video });
                    }
                    Err(_) => this.toast(this.t("vaultWrong"), true, cx),
                }
            },
        );
    }

    pub fn mv_export(&mut self, id: &str, cx: &mut Context<Self>) {
        let Some(k) = self.mv.as_ref().map(|k| k.0) else { return };
        let Some(item) = self.mv_items.iter().find(|i| i.id == id).cloned() else { return };
        let idc = id.to_string();
        self.run(
            self.t("statusUnlocking"),
            cx,
            move || {
                let plain = vault::media_open(&MediaKey(k), &fs::read(item_bin(&idc))?).map_err(|_| CoreError::Wrong)?;
                let dest = storage::unique_path(&storage::downloads_dir(), &item.name);
                fs::write(&dest, plain)?;
                Ok(dest)
            },
            |this, r, cx| match r {
                Ok(p) => this.toast(format!("{} ✓ {}", this.t("save"), p.display()), false, cx),
                Err(e) => this.toast(e.to_string(), true, cx),
            },
        );
    }

    pub fn mv_delete(&mut self, id: &str) {
        let _ = fs::remove_file(item_bin(id));
        let _ = fs::remove_file(item_json(id));
        self.mv_items.retain(|i| i.id != id);
        self.mv_thumbs.remove(id);
        self.dialog = None;
    }

    // ---------------------------------------------------------------- view
    pub fn render_vault(&mut self, ui: &Ui, cx: &mut Context<Self>) -> AnyElement {
        let p = ui.p;
        let title = |k: &str| div().text_size(px(15.)).font_weight(FontWeight::SEMIBOLD).child(ui.t(k));

        // password vault
        let mut pv_buttons = ui.row().gap(px(6.)).flex_wrap().mt(px(10.));
        let mut pv_list = div().flex().flex_col();
        match &self.pv {
            None => {
                pv_buttons = pv_buttons.child(btn(ui, "pv-open", ui.t(if self.pv_has { "pvUnlock" } else { "pvCreate" }), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.pv_open(cx))));
            }
            Some(pv) => {
                pv_buttons = pv_buttons
                    .child(btn(ui, "pv-add", ui.t("pvAdd"), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.pv_add("pass", cx))))
                    .child(btn(ui, "pv-chg", ui.t("pvChange"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.ask_password(this.t("pvChange"), true, PwAction::PvChange, cx))))
                    .child(btn(ui, "pv-lock", ui.t("pvLock"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                        this.pv = None;
                        cx.notify();
                    })))
                    .child(btn(ui, "pv-erase", ui.t("pvErase"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.confirm(ConfirmAction::PvErase, cx))));
                if pv.entries.is_empty() {
                    pv_list = pv_list.child(hint(ui, ui.t("pvEmpty")));
                }
                for e in &pv.entries {
                    let (id, shown) = (e.id.clone(), self.pv_reveal.contains(&e.id));
                    let ty = match e.t.as_str() {
                        "pass" => ui.t("tPass"),
                        "key" => ui.t("tKey"),
                        _ => ui.t("tRsa"),
                    };
                    let (e_use, e_copy) = (e.clone(), e.v.clone());
                    let (i1, i2, i3) = (id.clone(), id.clone(), id.clone());
                    let row = ui
                        .row()
                        .items_center()
                        .flex_wrap()
                        .gap(px(10.))
                        .px(px(12.))
                        .py(px(10.))
                        .mt(px(8.))
                        .bg(p.sf)
                        .border_1()
                        .border_color(p.ln)
                        .rounded(px(12.))
                        .child(div().text_size(px(22.)).child(if e.t == "rsa" { "🧾" } else { "🔑" }))
                        .child(div().flex_1().min_w(px(140.)).child(div().text_size(px(14.)).font_weight(FontWeight::SEMIBOLD).child(ui.txt(e.l.clone()))).child(div().text_size(px(12.)).text_color(p.mu).child(ui.txt(ty))))
                        .child(btn(ui, SharedId(format!("pv-eye-{i1}")), "👁️", BtnKind::Normal, true).on_click(cx.listener(move |this, _, _, cx| {
                            if !this.pv_reveal.remove(&i1) {
                                this.pv_reveal.insert(i1.clone());
                            }
                            cx.notify();
                        })))
                        .child(btn(ui, SharedId(format!("pv-cp-{i2}")), ui.t("copy"), BtnKind::Normal, true).on_click(cx.listener(move |this, _, _, cx| this.copy_text(&e_copy, cx))))
                        .child(btn(ui, SharedId(format!("pv-use-{id}")), ui.t("use"), BtnKind::Primary, true).on_click(cx.listener(move |this, _, _, cx| this.pv_use(&e_use, cx))))
                        .child(btn(ui, SharedId(format!("pv-del-{i3}")), "✕", BtnKind::Text, false).on_click(cx.listener(move |this, _, _, cx| this.confirm(ConfirmAction::PvDelete(i3.clone()), cx))))
                        .when(shown, |d| {
                            d.child(
                                div()
                                    .w_full()
                                    .p(px(10.))
                                    .bg(p.fd)
                                    .border_1()
                                    .border_color(p.ln)
                                    .rounded(px(10.))
                                    .text_size(px(13.))
                                    .font(crate::theme::mono_font())
                                    .child(ui.txt(format!("{}{}", e.v, if e.n.is_empty() { String::new() } else { format!("\n\n{}", e.n) }))),
                            )
                        });
                    pv_list = pv_list.child(row);
                }
            }
        }

        // media vault
        let mut mv_buttons = ui.row().gap(px(6.)).flex_wrap().mt(px(10.));
        let mut grid = div().flex().flex_row().flex_wrap().gap(px(8.)).mt(px(12.));
        if self.mv.is_none() {
            mv_buttons = mv_buttons.child(btn(ui, "mv-open", ui.t(if self.mv_has { "pvUnlock" } else { "pvCreate" }), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.mv_open(cx))));
        } else {
            mv_buttons = mv_buttons
                .child(btn(ui, "mv-imp", ui.t("mvImport"), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.mv_import(cx))))
                .child(btn(ui, "mv-chg", ui.t("pvChange"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.ask_password(this.t("pvChange"), true, PwAction::MvChange, cx))))
                .child(btn(ui, "mv-lock", ui.t("pvLock"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                    this.mv_lock();
                    cx.notify();
                })))
                .child(btn(ui, "mv-erase", ui.t("pvErase"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.confirm(ConfirmAction::MvErase, cx))));
            if self.mv_items.is_empty() {
                grid = grid.child(hint(ui, ui.t("pvEmpty")));
            }
            let avail = ui.content_w - px(28.);
            let cols = (((avail + px(8.)) / px(118.)).floor() as usize).max(1);
            let tile = (avail - px(8.) * (cols as f32 - 1.)) / cols as f32;
            for it in &self.mv_items {
                let id = it.id.clone();
                let inner = match self.mv_thumbs.get(&it.id) {
                    Some(r) => img(r.clone()).size_full().object_fit(ObjectFit::Cover).into_any_element(),
                    None => div().size_full().flex().items_center().justify_center().text_size(px(30.)).child(if it.mime.starts_with("video/") { "🎞️" } else { "🖼️" }).into_any_element(),
                };
                grid = grid.child(
                    div()
                        .id(SharedId(format!("tile-{}", it.id)))
                        .relative()
                        .w(tile)
                        .h(tile)
                        .overflow_hidden()
                        .bg(p.fd)
                        .border_1()
                        .border_color(p.ln)
                        .rounded(px(12.))
                        .cursor_pointer()
                        .child(inner)
                        .child(div().absolute().bottom_0().left_0().right_0().px(px(6.)).py(px(2.)).bg(gpui::rgba(0x00000099)).text_color(gpui::white()).text_size(px(11.)).truncate().child(it.name.clone()))
                        .on_click(cx.listener(move |this, _, _, cx| this.mv_view(&id, cx))),
                );
            }
        }

        div()
            .id("view-vault")
            .flex()
            .flex_col()
            .gap(px(16.))
            .child(card(ui).child(title("pvTitle")).child(hint(ui, ui.t("pvHint"))).child(pv_buttons).child(pv_list))
            .child(card(ui).child(title("mvTitle")).child(hint(ui, ui.t("mvHint"))).child(mv_buttons).child(grid))
            .into_any_element()
    }
}

/// An owned string usable as a GPUI element id.
pub struct SharedId(pub String);
impl From<SharedId> for gpui::ElementId {
    fn from(s: SharedId) -> Self {
        gpui::ElementId::Name(s.0.into())
    }
}
