//! Message tab: encrypt / decrypt text, result box, copy / swap / clear / save.

use super::{AlienApp, OutKind, StatusKind, UiErr, F};
use crate::settings::Mode;
use crate::theme;
use crate::ui::widgets::*;
use encryption_core::{codec, glyph, message, CoreError};
use gpui::{div, prelude::*, px, AnyElement, Context, ExternalPaths, FontWeight};
use std::time::{Duration, Instant};

impl AlienApp {
    /// The active secret key text (passphrase or hex), or an error pointing at the field.
    pub fn secret(&self, cx: &gpui::App) -> Result<String, UiErr> {
        let k = self.text_of(F::Key, cx).trim().to_string();
        if k.is_empty() {
            return Err(UiErr { msg: self.t("errEnterKey"), focus: Some(F::Key), clear: false });
        }
        Ok(k)
    }

    pub fn show_out(&mut self, text: &str, kind: OutKind, anim: bool, cx: &mut Context<Self>) {
        self.out_text = text.to_string();
        self.out_kind = kind;
        let is_glyph = glyph::contains_glyph(text);
        let (font, size, lh) = match (kind, is_glyph) {
            (OutKind::Text, _) => (theme::ui_font(), 16., 24.),
            (OutKind::Cipher, true) => (theme::glyph_font(), 20., 30.),
            (OutKind::Cipher, false) => (theme::mono_font(), 15., 22.),
        };
        self.out.update(cx, |t, _| {
            t.opts.font = font;
            t.opts.font_size = px(size);
            t.opts.line_height = px(lh);
        });
        let gen = self.bump_anim();
        self.set_field(F::Out, text, cx);
        if anim && !text.is_empty() {
            let full = text.to_string();
            let pool: Vec<char> = if is_glyph {
                glyph::alphabet().to_vec()
            } else {
                "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".chars().collect()
            };
            let total = full.chars().count();
            let dur = Duration::from_millis((300 + total as u64 * 2).min(900));
            cx.spawn(async move |this, cx| {
                let start = Instant::now();
                loop {
                    cx.background_executor().timer(Duration::from_millis(33)).await;
                    let p = start.elapsed().as_secs_f32() / dur.as_secs_f32();
                    let frame = full.clone();
                    let pool = pool.clone();
                    let ok = this
                        .update(cx, move |this, cx| {
                            if !this.anim_is(gen) {
                                return false;
                            }
                            if p >= 1.0 {
                                this.set_field(F::Out, &frame, cx);
                                return false;
                            }
                            let n = (p * total as f32) as usize;
                            let rnd = encryption_core::aead::random::<14>();
                            let mut s: String = frame.chars().take(n).collect();
                            s.extend(rnd.iter().map(|b| pool[*b as usize % pool.len()]));
                            this.set_field(F::Out, &s, cx);
                            true
                        })
                        .unwrap_or(false);
                    if !ok {
                        break;
                    }
                }
            })
            .detach();
        }
        cx.notify();
    }

    pub fn encrypt(&mut self, cx: &mut Context<Self>) {
        if self.busy {
            return;
        }
        let text = self.text_of(F::Inp, cx);
        if text.trim().is_empty() {
            return self.report(UiErr { msg: self.t("errTypeMsg"), focus: Some(F::Inp), clear: false }, cx);
        }
        let alien = self.settings.alien_script;
        let msg = self.t("statusEncrypting");
        match self.mode {
            Mode::Aes => {
                let secret = match self.secret(cx) {
                    Ok(s) => s,
                    Err(e) => return self.report(e, cx),
                };
                self.run(msg, cx, move || message::encrypt_text_aes(&text, &secret), move |this, r, cx| this.finish_encrypt(r, "AES-256-GCM", alien, cx));
            }
            Mode::Rsa => {
                let Some(public) = self.pub_key.clone() else {
                    return self.report(UiErr { msg: self.t("errAddPub"), focus: Some(F::Pub), clear: false }, cx);
                };
                self.run(msg, cx, move || message::encrypt_text_rsa(&text, &public), move |this, r, cx| {
                    this.finish_encrypt(r, "RSA-2048 + AES-256-GCM", alien, cx)
                });
            }
        }
    }

    fn finish_encrypt(&mut self, r: Result<Vec<u8>, CoreError>, how: &str, alien: bool, cx: &mut Context<Self>) {
        match r {
            Ok(raw) => {
                let packed = codec::pack(&raw, alien);
                self.show_out(&packed, OutKind::Cipher, alien, cx);
                let s = self.tf("encryptedWithStatus", &[("h", how.to_string())]);
                self.set_status(s, StatusKind::Ok);
                if self.copy_after {
                    self.copy_text(&packed, cx);
                }
            }
            Err(e) => {
                let u = self.ui_err(&e, true);
                self.report(u, cx)
            }
        }
    }

    pub fn decrypt(&mut self, cx: &mut Context<Self>) {
        if self.busy {
            return;
        }
        let text = self.text_of(F::Inp, cx);
        if text.trim().is_empty() {
            return self.report(UiErr { msg: self.t("errPasteMsg"), focus: Some(F::Inp), clear: false }, cx);
        }
        let msg = self.t("statusDecrypting");
        match self.mode {
            Mode::Aes => {
                let secret = match self.secret(cx) {
                    Ok(s) => s,
                    Err(e) => return self.report(e, cx),
                };
                let raw = match codec::unpack(&text) {
                    Ok(r) => r,
                    Err(e) => {
                        let u = self.ui_err(&e, true);
                        return self.report(u, cx);
                    }
                };
                self.run(msg, cx, move || message::decrypt_text_aes(&raw, &secret), |this, r, cx| this.finish_decrypt(r, cx));
            }
            Mode::Rsa => {
                let Some(private) = self.priv_key.clone() else {
                    return self.report(UiErr { msg: self.t("errAddPriv"), focus: Some(F::Priv), clear: false }, cx);
                };
                let raw = match codec::unpack(&text) {
                    Ok(r) => r,
                    Err(e) => {
                        let u = self.ui_err(&e, true);
                        return self.report(u, cx);
                    }
                };
                self.run(msg, cx, move || message::decrypt_text_rsa(&raw, &private), |this, r, cx| this.finish_decrypt(r, cx));
            }
        }
    }

    fn finish_decrypt(&mut self, r: Result<String, CoreError>, cx: &mut Context<Self>) {
        match r {
            Ok(t) => {
                self.show_out(&t, OutKind::Text, false, cx);
                self.set_status(self.t("statusDecryptedDone"), StatusKind::Ok);
            }
            Err(e) => {
                let u = self.ui_err(&e, true);
                self.report(u, cx)
            }
        }
    }

    pub fn swap(&mut self, cx: &mut Context<Self>) {
        let a = self.text_of(F::Inp, cx);
        let b = self.out_text.clone();
        self.set_field(F::Inp, &b, cx);
        let kind = if codec::looks_like_cipher(&a) { OutKind::Cipher } else { OutKind::Text };
        self.show_out(&a, kind, false, cx);
        self.set_status("", StatusKind::Normal);
    }

    pub fn clear_msg(&mut self, cx: &mut Context<Self>) {
        self.set_field(F::Inp, "", cx);
        self.show_out("", OutKind::Text, false, cx);
        self.set_status("", StatusKind::Normal);
    }

    pub fn save_out_txt(&mut self, cx: &mut Context<Self>) {
        if self.out_text.is_empty() {
            return self.toast(self.t("toastNothingSave"), false, cx);
        }
        let text = self.out_text.clone();
        self.save_text_as("alien-message.txt", text, cx);
    }

    /// Native "save as" for a text payload.
    pub fn save_text_as(&mut self, name: &str, text: String, cx: &mut Context<Self>) {
        let rx = cx.prompt_for_new_path(&crate::storage::downloads_dir(), Some(name));
        cx.spawn(async move |this, cx| {
            if let Ok(Ok(Some(path))) = rx.await {
                let r = std::fs::write(&path, text);
                let _ = this.update(cx, |this, cx| match r {
                    Ok(()) => this.toast(format!("{} ✓", this.t("save")), false, cx),
                    Err(e) => this.toast(e.to_string(), true, cx),
                });
            }
        })
        .detach();
    }

    pub fn render_msg(&mut self, ui: &Ui, cx: &mut Context<Self>) -> AnyElement {
        let p = ui.p;
        let inp_text = self.text_of(F::Inp, cx);
        let is_cipher = codec::looks_like_cipher(&inp_text);
        let two_col = ui.wide(860.);
        let box_h = (ui.vh * 0.28).max(px(170.)).min(px(300.));
        self.inp.update(cx, |t, _| t.opts.height = Some(box_h));
        self.out.update(cx, |t, _| t.opts.height = Some(box_h));
        let chars = ui.n(inp_text.encode_utf16().count());
        let out_chars = if self.out_text.is_empty() { String::new() } else { format!("{}{}", ui.n(self.out_text.encode_utf16().count()), ui.t("charSuffix")) };
        let status = self.status.clone();

        let pi = div()
            .flex()
            .flex_col()
            .gap(px(8.))
            .when(two_col, |d| d.flex_1().min_w_0())
            .child(
                ui.row()
                    .justify_between()
                    .items_center()
                    .gap(px(8.))
                    .flex_wrap()
                    .child(lb(ui, ui.t("messageLabel")))
                    .child(
                        ui.row()
                            .gap(px(6.))
                            .child(btn(ui, "add-files-m", ui.t("addFiles"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.pick_files(cx))))
                            .child(btn(ui, "paste-inp", ui.t("paste"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.paste_into(F::Inp, cx)))),
                    ),
            )
            .child(self.inp.clone())
            .child(
                ui.row()
                    .justify_between()
                    .gap(px(12.))
                    .text_size(px(13.))
                    .text_color(p.mu)
                    .child(ui.txt(format!("{chars}{}", ui.t("charSuffix"))))
                    .child(ui.txt(ui.t("ctrlEnterHint"))),
            );

        let po = div()
            .flex()
            .flex_col()
            .gap(px(8.))
            .when(two_col, |d| d.flex_1().min_w_0())
            .child(
                ui.row()
                    .justify_between()
                    .items_center()
                    .gap(px(8.))
                    .flex_wrap()
                    .child(lb(ui, ui.t("resultLabel")))
                    .child(
                        ui.row()
                            .gap(px(6.))
                            .child(btn(ui, "copy-out", ui.t("copy"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                                let t = this.out_text.clone();
                                this.copy_text(&t, cx)
                            })))
                            .child(btn(ui, "save-txt", ui.t("saveTxt"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.save_out_txt(cx)))),
                    ),
            )
            .child(self.out.clone())
            .child(
                ui.row()
                    .justify_between()
                    .gap(px(12.))
                    .min_h(px(20.))
                    .text_size(px(13.))
                    .text_color(p.mu)
                    .child(ui.txt(out_chars))
                    .child(match status {
                        Some((m, k)) => div().text_color(match k {
                            StatusKind::Err => p.er,
                            StatusKind::Ok => p.ok,
                            StatusKind::Normal => p.mu,
                        }).child(ui.txt(m)),
                        None => div(),
                    }),
            );

        let pa = ui
            .row()
            .flex_wrap()
            .items_center()
            .gap_x(px(24.))
            .gap_y(px(12.))
            .child(
                ui.row()
                    .gap(px(8.))
                    .when(ui.wide(620.), |d| d.min_w(px(300.)))
                    .child(btn(ui, "enc", ui.t("encryptBtn"), if is_cipher { BtnKind::Normal } else { BtnKind::Primary }, false).flex_1().on_click(cx.listener(|this, _, _, cx| this.encrypt(cx))))
                    .child(btn(ui, "dec", ui.t("decryptBtn"), if is_cipher { BtnKind::Primary } else { BtnKind::Normal }, false).flex_1().on_click(cx.listener(|this, _, _, cx| this.decrypt(cx)))),
            )
            .child(btn(ui, "swap", ui.t("swapBtn"), BtnKind::Normal, false).on_click(cx.listener(|this, _, _, cx| this.swap(cx))))
            .child(btn(ui, "clr", ui.t("clearBtn"), BtnKind::Normal, false).on_click(cx.listener(|this, _, _, cx| this.clear_msg(cx))))
            .child(
                switch(ui, "sw-alien", self.settings.alien_script, ui.t("alienScriptTitle"), ui.t("alienScriptDesc"))
                    .when(ui.wide(620.), |d| ui.push_end(d))
                    .on_click(cx.listener(|this, _, _, cx| this.set_alien(!this.settings.alien_script, cx))),
            )
            .child(switch(ui, "sw-copy", self.copy_after, ui.t("copyAfterTitle"), ui.t("copyAfterDesc")).on_click(cx.listener(|this, _, _, cx| {
                this.copy_after = !this.copy_after;
                cx.notify();
            })))
            .child(switch(ui, "sw-idle", self.settings.idle_clear, ui.t("autoClearTitle"), ui.t("autoClearDesc")).on_click(cx.listener(|this, _, _, cx| {
                this.settings.idle_clear = !this.settings.idle_clear;
                this.settings.save();
                cx.notify();
            })));

        let grid = if two_col {
            div().flex().flex_col().gap(px(18.)).child(ui.row().gap(px(18.)).items_start().child(pi).child(po)).child(pa)
        } else {
            div().flex().flex_col().gap(px(14.)).child(pi).child(pa).child(po)
        };
        div()
            .id("view-msg")
            .flex()
            .flex_col()
            .on_drop(cx.listener(|this, paths: &ExternalPaths, _, cx| this.add_paths(paths.paths().to_vec(), cx)))
            .child(self.qk_button(ui, cx))
            .child(div().mt(px(10.)).child(grid))
            .font_weight(FontWeight::NORMAL)
            .into_any_element()
    }

    /// Alien-script switch: shared by Message, Files and Key exchange. Re-packs the exchange codes.
    pub fn set_alien(&mut self, on: bool, cx: &mut Context<Self>) {
        self.settings.alien_script = on;
        self.settings.save();
        self.kx_repack(cx);
        cx.notify();
    }
}
