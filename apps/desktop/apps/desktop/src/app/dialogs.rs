//! Modal dialogs: password prompt, confirmation, QR show / scan, quick key, vault entry, media viewer.

use super::vault::SharedId;
use super::{AlienApp, F};
use crate::settings::{Mode, View};
use crate::ui::text_field::FieldEvent;
use crate::ui::widgets::*;
use encryption_core::codec::{b64, unpack};
use gpui::{canvas, div, fill, img, point, prelude::*, px, size, AnyElement, Bounds, ClipboardItem, Context, FontWeight, ImageFormat, ObjectFit, PathPromptOptions, RenderImage, StyledImage, Window};
use qrcode::{Color, EcLevel, QrCode};
use std::sync::Arc;

#[derive(Clone)]
pub enum PwAction {
    PvOpen,
    PvChange,
    MvOpen,
    MvChange,
}

#[derive(Clone)]
pub enum ConfirmAction {
    Wipe,
    PvDelete(String),
    PvErase,
    MvDelete(String),
    MvErase,
}

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum ScanTarget {
    Kr,
    Kt,
}

pub enum Dialog {
    Qr { modules: usize, dark: Vec<bool> },
    Scan { target: ScanTarget, msg: String },
    Password { title: String, confirm: bool, error: String, action: PwAction, shown: bool },
    Confirm { title: String, body: String, ok: String, action: ConfirmAction },
    QuickKey { aes: bool, shown: bool },
    Entry,
    Media { id: String, name: String, image: Option<Arc<RenderImage>>, video: bool },
}

/// Click handler that dismisses the current dialog.
macro_rules! close {
    ($cx:expr) => {
        $cx.listener(|this, _, _, cx| {
            this.dialog = None;
            cx.notify();
        })
    };
}

/// Black-on-white raster of a QR module grid with a quiet zone (also what "Copy QR image" copies).
fn qr_image(modules: usize, dark: &[bool], scale: u32, quiet: u32) -> image::GrayImage {
    let n = modules as u32;
    let dim = (n + quiet * 2) * scale;
    let mut img = image::GrayImage::from_pixel(dim, dim, image::Luma([255]));
    for y in 0..n {
        for x in 0..n {
            if dark[(y * n + x) as usize] {
                for dy in 0..scale {
                    for dx in 0..scale {
                        img.put_pixel((x + quiet) * scale + dx, (y + quiet) * scale + dy, image::Luma([0]));
                    }
                }
            }
        }
    }
    img
}

fn decode_qr(path: &std::path::Path) -> Option<String> {
    let img = image::open(path).ok()?.to_luma8();
    let (w, h) = (img.width() as usize, img.height() as usize);
    let mut prepared = rqrr::PreparedImage::prepare_from_greyscale(w, h, |x, y| img.get_pixel(x as u32, y as u32).0[0]);
    prepared.detect_grids().into_iter().find_map(|g| g.decode().ok().map(|(_, c)| c))
}

impl AlienApp {
    // ---- password prompt ----
    pub fn ask_password(&mut self, title: String, confirm: bool, action: PwAction, cx: &mut Context<Self>) {
        self.set_field(F::Pw, "", cx);
        self.set_field(F::Pw2, "", cx);
        for f in [&self.pw, &self.pw2] {
            f.update(cx, |t, _| t.revealed = false);
        }
        self.dialog = Some(Dialog::Password { title, confirm, error: String::new(), action, shown: false });
        self.focus_req = Some(F::Pw);
        cx.notify();
    }

    pub fn pw_continue(&mut self, cx: &mut Context<Self>) {
        let Some(Dialog::Password { confirm, action, .. }) = &self.dialog else { return };
        let (confirm, action) = (*confirm, action.clone());
        let pw = self.text_of(F::Pw, cx);
        let pw2 = self.text_of(F::Pw2, cx);
        let err = if pw.is_empty() {
            Some("vaultEnterPw")
        } else if confirm && pw.chars().count() < 8 {
            Some("vaultMin8")
        } else if confirm && pw != pw2 {
            Some("vaultMismatch")
        } else {
            None
        };
        if let Some(k) = err {
            let m = self.t(k);
            if let Some(Dialog::Password { error, .. }) = &mut self.dialog {
                *error = m;
            }
            return cx.notify();
        }
        self.dialog = None;
        self.set_field(F::Pw, "", cx);
        self.set_field(F::Pw2, "", cx);
        match action {
            PwAction::PvOpen => self.pv_open_with(pw, cx),
            PwAction::PvChange => self.pv_change_with(pw, cx),
            PwAction::MvOpen => self.mv_open_with(pw, cx),
            PwAction::MvChange => self.mv_change_with(pw, cx),
        }
    }

    // ---- confirmation ----
    pub fn confirm(&mut self, action: ConfirmAction, cx: &mut Context<Self>) {
        let (t, b, ok) = match &action {
            ConfirmAction::Wipe => ("wipeConfirmTitle", "wipeConfirmBody", "wipeConfirmOk"),
            ConfirmAction::PvDelete(_) | ConfirmAction::MvDelete(_) => ("delTitle", "delBody", "del"),
            ConfirmAction::PvErase | ConfirmAction::MvErase => ("eraseTitle", "eraseBody", "erase"),
        };
        self.dialog = Some(Dialog::Confirm { title: self.t(t), body: self.t(b), ok: self.t(ok), action });
        cx.notify();
    }

    fn do_confirm(&mut self, action: ConfirmAction, cx: &mut Context<Self>) {
        self.dialog = None;
        match action {
            ConfirmAction::Wipe => {
                self.wipe(cx);
                self.toast(self.t("toastClearedPage"), false, cx);
            }
            ConfirmAction::PvDelete(id) => self.pv_delete(&id),
            ConfirmAction::PvErase => self.pv_erase(),
            ConfirmAction::MvDelete(id) => self.mv_delete(&id),
            ConfirmAction::MvErase => self.mv_erase(),
        }
        cx.notify();
    }

    // ---- QR ----
    pub fn qr_show(&mut self, f: F, cx: &mut Context<Self>) {
        let text = self.text_of(f, cx);
        if text.trim().is_empty() {
            return self.toast(self.t("errNothingShow"), true, cx);
        }
        let raw = match unpack(&text) {
            Ok(r) => r,
            Err(e) => return self.toast(self.err_text(&e), true, cx),
        };
        let data = b64(&raw);
        match QrCode::with_error_correction_level(data.as_bytes(), EcLevel::L) {
            Ok(code) => {
                let modules = code.width();
                let dark = code.to_colors().into_iter().map(|c| c == Color::Dark).collect();
                self.dialog = Some(Dialog::Qr { modules, dark });
                cx.notify();
            }
            Err(_) => self.toast(self.t("qrFailed"), true, cx),
        }
    }

    pub fn qr_copy(&mut self, cx: &mut Context<Self>) {
        let Some(Dialog::Qr { modules, dark, .. }) = &self.dialog else { return };
        let img = qr_image(*modules, dark, 8, 4);
        let mut png = Vec::new();
        if img.write_to(&mut std::io::Cursor::new(&mut png), image::ImageFormat::Png).is_ok() {
            cx.write_to_clipboard(ClipboardItem::new_image(&gpui::Image::from_bytes(ImageFormat::Png, png)));
            self.toast(self.t("toastCopied"), false, cx);
        } else {
            self.toast(self.t("toastClipboardBlocked"), true, cx);
        }
    }

    pub fn qr_scan(&mut self, target: ScanTarget, cx: &mut Context<Self>) {
        self.dialog = Some(Dialog::Scan { target, msg: self.t("cameraUnavailable") });
        cx.notify();
    }

    fn qr_choose_image(&mut self, target: ScanTarget, cx: &mut Context<Self>) {
        let rx = cx.prompt_for_paths(PathPromptOptions { files: true, directories: false, multiple: false, prompt: None });
        cx.spawn(async move |this, cx| {
            let Ok(Ok(Some(paths))) = rx.await else { return };
            let Some(path) = paths.into_iter().next() else { return };
            let text = cx.background_executor().spawn(async move { decode_qr(&path) }).await;
            let _ = this.update(cx, |this, cx| match text {
                Some(t) => {
                    this.dialog = None;
                    let f = if target == ScanTarget::Kr { F::Kr } else { F::Kt };
                    this.set_field(f, &t, cx);
                    this.field_event(f, &FieldEvent::Changed, cx);
                    this.toast(this.t("toastQrRead"), false, cx);
                }
                None => {
                    let m = this.t("qrNotFound");
                    if let Some(Dialog::Scan { msg, .. }) = &mut this.dialog {
                        *msg = m;
                    }
                    cx.notify();
                }
            });
        })
        .detach();
    }

    // ---- quick key ----
    pub fn open_quick_key(&mut self, _window: &mut Window, cx: &mut Context<Self>) {
        let (p, q, k) = (self.text_of(F::Pub, cx), self.text_of(F::Priv, cx), self.text_of(F::Key, cx));
        self.set_field(F::Kdp, &p, cx);
        self.set_field(F::Kdq, &q, cx);
        self.set_field(F::Kdi, &k, cx);
        self.kdi.update(cx, |t, _| t.revealed = false);
        self.dialog = Some(Dialog::QuickKey { aes: self.mode != Mode::Rsa, shown: false });
        cx.notify();
    }

    fn qk_apply(&mut self, cx: &mut Context<Self>) {
        let Some(Dialog::QuickKey { aes, .. }) = &self.dialog else { return };
        let aes = *aes;
        if aes {
            let k = self.text_of(F::Kdi, cx).trim().to_string();
            self.set_field(F::Key, &k, cx);
            self.set_mode(Mode::Aes, cx);
        } else {
            let (p, q) = (self.text_of(F::Kdp, cx).trim().to_string(), self.text_of(F::Kdq, cx).trim().to_string());
            self.set_field(F::Pub, &p, cx);
            self.set_field(F::Priv, &q, cx);
            self.key_text(F::Pub, cx);
            self.key_text(F::Priv, cx);
            self.set_mode(Mode::Rsa, cx);
        }
        self.dialog = None;
        cx.notify();
    }

    // ---- rendering ----
    pub fn render_dialog(&mut self, ui: &Ui, cx: &mut Context<Self>) -> Option<AnyElement> {
        let p = ui.p;
        let dialog = self.dialog.as_ref()?;
        let bold = |t: gpui::SharedString| div().font_weight(FontWeight::BOLD).child(ui.txt(t));
        Some(match dialog {
            Dialog::Confirm { title, body, ok, action } => {
                let action = action.clone();
                modal(
                    ui,
                    380.,
                    div()
                        .flex()
                        .flex_col()
                        .gap(px(8.))
                        .child(bold(title.clone().into()))
                        .child(hint(ui, body.clone()))
                        .child(
                            ui.row()
                                .gap(px(6.))
                                .mt(px(12.))
                                .child(btn(ui, "cd-yes", ok.clone(), BtnKind::Primary, true).on_click(cx.listener(move |this, _, _, cx| this.do_confirm(action.clone(), cx))))
                                .child(btn(ui, "cd-no", ui.t("cancelBtn"), BtnKind::Normal, true).on_click(close!(cx))),
                        ),
                    false,
                )
            }
            Dialog::Password { title, confirm, error, shown, .. } => {
                let (confirm, shown) = (*confirm, *shown);
                modal(
                    ui,
                    380.,
                    div()
                        .flex()
                        .flex_col()
                        .gap(px(8.))
                        .child(bold(title.clone().into()))
                        .child(hint(ui, ui.t("vaultHint")))
                        .child(self.pw.clone())
                        .when(confirm, |d| d.child(self.pw2.clone()))
                        .child(hint_warn(ui, error.clone()))
                        .child(
                            ui.row()
                                .gap(px(6.))
                                .mt(px(10.))
                                .child(btn(ui, "vgo", ui.t("continueBtn"), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.pw_continue(cx))))
                                .child(btn(ui, "vno", ui.t("cancelBtn"), BtnKind::Normal, true).on_click(close!(cx)))
                                .child(btn(ui, "vsh", if shown { "🙈" } else { "👁️" }, BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                                    let now = if let Some(Dialog::Password { shown, .. }) = &mut this.dialog {
                                        *shown = !*shown;
                                        *shown
                                    } else {
                                        false
                                    };
                                    for f in [&this.pw, &this.pw2] {
                                        f.update(cx, |t, cx| {
                                            t.revealed = now;
                                            cx.notify();
                                        });
                                    }
                                }))),
                        ),
                    false,
                )
            }
            Dialog::Qr { modules, dark, .. } => {
                let (n, dark) = (*modules, dark.clone());
                let side = (ui.vw * 0.8).min(px(420.));
                let qr = canvas(
                    |_, _, _| (),
                    move |b: Bounds<gpui::Pixels>, _, window, _| {
                        window.paint_quad(fill(b, gpui::white()));
                        let quiet = 4usize;
                        let m = b.size.width / (n + quiet * 2) as f32;
                        for y in 0..n {
                            let mut x = 0;
                            while x < n {
                                if dark[y * n + x] {
                                    let start = x;
                                    while x < n && dark[y * n + x] {
                                        x += 1;
                                    }
                                    let o = point(b.origin.x + m * (start + quiet) as f32, b.origin.y + m * (y + quiet) as f32);
                                    window.paint_quad(fill(Bounds::new(o, size(m * (x - start) as f32 + px(0.5), m + px(0.5))), gpui::black()));
                                } else {
                                    x += 1;
                                }
                            }
                        }
                    },
                )
                .w(side)
                .h(side);
                modal(
                    ui,
                    f32::from(side) + 40.,
                    div()
                        .flex()
                        .flex_col()
                        .items_center()
                        .gap(px(8.))
                        .child(qr)
                        .child(btn(ui, "qr-copy", ui.t("qrCopyBtn"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.qr_copy(cx))))
                        .child(hint(ui, ui.t("qrFriendHint")))
                        .child(btn(ui, "qr-close", ui.t("closeBtn"), BtnKind::Primary, true).on_click(close!(cx))),
                    false,
                )
            }
            Dialog::Scan { target, msg } => {
                let target = *target;
                modal(
                    ui,
                    420.,
                    div()
                        .flex()
                        .flex_col()
                        .gap(px(8.))
                        .child(hint(ui, msg.clone()))
                        .child(btn(ui, "qr-img", ui.t("chooseImage"), BtnKind::Normal, true).on_click(cx.listener(move |this, _, _, cx| this.qr_choose_image(target, cx))))
                        .child(btn(ui, "qr-close2", ui.t("closeBtn"), BtnKind::Primary, true).on_click(close!(cx))),
                    false,
                )
            }
            Dialog::QuickKey { aes, shown } => {
                let (aes, shown) = (*aes, *shown);
                let sheet = !ui.wide(700.);
                let seg_row = seg(ui)
                    .mt(px(8.))
                    .child(seg_tab(ui, "kdm-aes", "AES-256", None, aes, false).on_click(cx.listener(|this, _, _, cx| {
                        if let Some(Dialog::QuickKey { aes, .. }) = &mut this.dialog {
                            *aes = true;
                        }
                        cx.notify();
                    })))
                    .child(seg_tab(ui, "kdm-rsa", "RSA-2048", None, !aes, false).on_click(cx.listener(|this, _, _, cx| {
                        if let Some(Dialog::QuickKey { aes, .. }) = &mut this.dialog {
                            *aes = false;
                        }
                        cx.notify();
                    })));
                let body = if aes {
                    div().flex().flex_col().gap(px(8.)).mt(px(8.)).child(self.kdi.clone()).child(
                        ui.row()
                            .gap(px(6.))
                            .flex_wrap()
                            .child(btn(ui, "qk-show", if shown { ui.t("hide") } else { ui.t("show") }, BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                                let now = if let Some(Dialog::QuickKey { shown, .. }) = &mut this.dialog {
                                    *shown = !*shown;
                                    *shown
                                } else {
                                    false
                                };
                                this.kdi.update(cx, |t, cx| {
                                    t.revealed = now;
                                    cx.notify();
                                });
                            })))
                            .child(btn(ui, "qk-paste", ui.t("paste"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.paste_into(F::Kdi, cx))))
                            .child(btn(ui, "qk-gen", ui.t("randomKey"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                                let k: String = encryption_core::aead::random::<32>().iter().map(|b| format!("{b:02x}")).collect();
                                this.set_field(F::Kdi, &k, cx);
                                this.kdi.update(cx, |t, cx| {
                                    t.revealed = true;
                                    cx.notify();
                                });
                                if let Some(Dialog::QuickKey { shown, .. }) = &mut this.dialog {
                                    *shown = true;
                                }
                            }))),
                    )
                } else {
                    div()
                        .flex()
                        .flex_col()
                        .gap(px(6.))
                        .mt(px(8.))
                        .child(
                            ui.row()
                                .items_center()
                                .gap(px(10.))
                                .child(btn(ui, "qk-gr", ui.t("genRsaBtn"), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.gen_rsa(cx))))
                                .children(self.busy.then(|| spinner(ui, "qk-spin")))
                                .children(self.busy.then(|| div().text_size(px(13.)).text_color(p.mu).child(self.status.as_ref().map(|s| s.0.clone()).unwrap_or_default()))),
                        )
                        .child(lb(ui, ui.t("publicKeyLabel")))
                        .child(self.kdp.clone())
                        .child(div().flex().child(btn(ui, "qk-pp", ui.t("paste"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.paste_into(F::Kdp, cx)))))
                        .child(div().mt(px(6.)).child(lb(ui, ui.t("privateKeyLabel"))))
                        .child(self.kdq.clone())
                        .child(div().flex().child(btn(ui, "qk-pq", ui.t("paste"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.paste_into(F::Kdq, cx)))))
                };
                let mut vault_row = ui.row().gap(px(6.)).flex_wrap().mt(px(6.));
                match &self.pv {
                    Some(pv) if !pv.entries.is_empty() => {
                        for e in &pv.entries {
                            let e2 = e.clone();
                            vault_row = vault_row.child(btn(ui, SharedId(format!("qk-v-{}", e.id)), e.l.clone(), BtnKind::Normal, true).on_click(cx.listener(move |this, _, _, cx| this.pv_use(&e2, cx))));
                        }
                    }
                    Some(_) => vault_row = vault_row.child(hint(ui, ui.t("pvEmpty"))),
                    None => vault_row = vault_row.child(hint(ui, ui.t("qkLocked"))),
                }
                modal(
                    ui,
                    520.,
                    div()
                        .flex()
                        .flex_col()
                        .child(bold(ui.t("qkTitle")))
                        .child(hint(ui, ui.t("qkHint")))
                        .child(seg_row)
                        .child(body)
                        .child(div().mt(px(14.)).child(lb(ui, ui.t("qkVaultLbl"))))
                        .child(vault_row)
                        .child(
                            ui.row()
                                .gap(px(6.))
                                .flex_wrap()
                                .mt(px(14.))
                                .child(btn(ui, "qk-apply", ui.t("qkApply"), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.qk_apply(cx))))
                                .child(btn(ui, "qk-keys", ui.t("qkGoKeys"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                                    this.dialog = None;
                                    this.nav(View::Keys, cx);
                                })))
                                .child(btn(ui, "qk-close", ui.t("closeBtn"), BtnKind::Normal, true).on_click(close!(cx))),
                        ),
                    sheet,
                )
            }
            Dialog::Entry => {
                let ty = self.entry_type;
                let open = self.select_open == Some("et");
                let label = match ty {
                    "pass" => ui.t("tPass"),
                    "key" => ui.t("tKey"),
                    _ => ui.t("tRsa"),
                };
                let opt = |id: &'static str, v: &'static str, k: &str, cx: &mut Context<Self>| {
                    super::kx::select_option(ui, id, ui.t(k), ty == v).on_click(cx.listener(move |this, _, _, cx| {
                        this.entry_type = v;
                        this.select_open = None;
                        this.pv_fill(cx);
                    }))
                };
                let select = div()
                    .relative()
                    .w_full()
                    .child(
                        ui.row()
                            .id("et")
                            .w_full()
                            .items_center()
                            .justify_between()
                            .px(px(12.))
                            .py(px(12.))
                            .bg(p.fd)
                            .border_1()
                            .border_color(p.ln)
                            .rounded(px(12.))
                            .cursor_pointer()
                            .text_size(px(15.))
                            .child(ui.txt(label))
                            .child(div().text_color(p.mu).child("▾"))
                            .on_click(cx.listener(|this, _, _, cx| {
                                this.select_open = if this.select_open == Some("et") { None } else { Some("et") };
                                cx.notify();
                            })),
                    )
                    .when(open, |d| {
                        d.child(gpui::deferred(
                            div()
                                .absolute()
                                .top(px(50.))
                                .left_0()
                                .w_full()
                                .occlude()
                                .flex()
                                .flex_col()
                                .bg(p.sf)
                                .border_1()
                                .border_color(p.ln)
                                .rounded(px(12.))
                                .overflow_hidden()
                                .child(opt("et-pass", "pass", "tPass", cx))
                                .child(opt("et-key", "key", "tKey", cx))
                                .child(opt("et-rsa", "rsa", "tRsa", cx)),
                        ).with_priority(10))
                    });
                modal(
                    ui,
                    460.,
                    div()
                        .flex()
                        .flex_col()
                        .gap(px(8.))
                        .child(bold(ui.t("pvAdd")))
                        .child(self.el.clone())
                        .child(select)
                        .child(self.ev.clone())
                        .child(self.en.clone())
                        .child(
                            ui.row()
                                .gap(px(6.))
                                .child(btn(ui, "eok", ui.t("save"), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.entry_save(cx))))
                                .child(btn(ui, "eno", ui.t("cancelBtn"), BtnKind::Normal, true).on_click(close!(cx))),
                        ),
                    false,
                )
            }
            Dialog::Media { id, name, image, video } => {
                let (id1, id2) = (id.clone(), id.clone());
                let body = match image {
                    Some(r) => img(r.clone()).max_w_full().max_h(ui.vh * 0.6).object_fit(ObjectFit::Contain).into_any_element(),
                    None => div()
                        .flex()
                        .flex_col()
                        .items_center()
                        .gap(px(8.))
                        .py(px(24.))
                        .child(div().text_size(px(48.)).child(if *video { "🎞️" } else { "🖼️" }))
                        .child(div().font_weight(FontWeight::SEMIBOLD).child(ui.txt(name.clone())))
                        .child(hint(ui, if ui.lang.is_rtl() { "پخش ویدیو در نسخه دسکتاپ نیست؛ آن را در پوشه دانلود ذخیره کنید." } else { "Video preview isn't built into the desktop app. Save it to Downloads to play it." }))
                        .into_any_element(),
                };
                modal(
                    ui,
                    720.,
                    div()
                        .flex()
                        .flex_col()
                        .items_center()
                        .gap(px(8.))
                        .child(body)
                        .child(
                            ui.row()
                                .gap(px(6.))
                                .child(btn(ui, "mv-exp", ui.t("mvExport"), BtnKind::Primary, true).on_click(cx.listener(move |this, _, _, cx| this.mv_export(&id1, cx))))
                                .child(btn(ui, "mv-rm", ui.t("del"), BtnKind::Normal, true).on_click(cx.listener(move |this, _, _, cx| this.confirm(ConfirmAction::MvDelete(id2.clone()), cx))))
                                .child(btn(ui, "mv-close", ui.t("closeBtn"), BtnKind::Normal, true).on_click(close!(cx))),
                        ),
                    false,
                )
            }
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use encryption_core::kx::{self, Protocol};

    /// A hybrid key-exchange offer (the largest code the app shows) must survive
    /// "show QR" -> image -> "scan QR from image".
    #[test]
    fn qr_roundtrip_of_a_hybrid_offer() {
        let offer = kx::start(Protocol::Hybrid);
        let data = b64(&offer.bytes);
        let code = QrCode::with_error_correction_level(data.as_bytes(), EcLevel::L).unwrap();
        let dark: Vec<bool> = code.to_colors().into_iter().map(|c| c == Color::Dark).collect();
        let path = std::env::temp_dir().join("alien-qr-test.png");
        qr_image(code.width(), &dark, 6, 4).save(&path).unwrap();
        assert_eq!(decode_qr(&path).as_deref(), Some(data.as_str()));
        let _ = std::fs::remove_file(path);
    }
}
