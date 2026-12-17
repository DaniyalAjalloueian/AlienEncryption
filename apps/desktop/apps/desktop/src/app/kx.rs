//! Key-exchange tab: ECDH P-256 (+ ML-KEM-768) through two copy-pasteable codes.

use super::dialogs::ScanTarget;
use super::{AlienApp, OutKind, StatusKind, UiErr, F};
use crate::settings::Mode;
use crate::ui::widgets::*;
use encryption_core::kx::{self, Protocol};
use encryption_core::{codec, CoreError};
use gpui::{deferred, div, prelude::*, px, AnyElement, Context, FontWeight};

fn hex(b: &[u8]) -> String {
    b.iter().map(|x| format!("{x:02x}")).collect()
}

impl AlienApp {
    pub fn kx_start(&mut self, cx: &mut Context<Self>) {
        let pending = kx::start(self.kx_protocol);
        let packed = codec::pack(&pending.bytes, self.settings.alien_script);
        self.set_field(F::Ko, &packed, cx);
        self.kx_pending = Some(pending);
        self.kx_secret = None;
        self.set_status(self.t("statusOfferReady"), StatusKind::Ok);
        cx.notify();
    }

    pub fn kx_respond(&mut self, cx: &mut Context<Self>) {
        self.kx_follow(F::Kt, cx);
        let text = self.text_of(F::Kt, cx);
        let result = codec::unpack(&text).and_then(|o| kx::respond(&o));
        match result {
            Ok((reply, secret)) => {
                let packed = codec::pack(&reply, self.settings.alien_script);
                self.set_field(F::Kb, &packed, cx);
                self.kx_secret = Some(secret);
                self.kx_pending = None;
                self.set_status(self.t("statusReplyReady"), StatusKind::Ok);
            }
            Err(e) => {
                let u = self.ui_err(&e, false);
                self.report(UiErr { focus: Some(F::Kt), ..u }, cx);
            }
        }
        cx.notify();
    }

    pub fn kx_finish(&mut self, cx: &mut Context<Self>) {
        self.kx_follow(F::Kr, cx);
        let Some(pending) = self.kx_pending.as_ref() else {
            return self.report(UiErr { msg: self.t("errMakeOfferFirst"), focus: None, clear: false }, cx);
        };
        let text = self.text_of(F::Kr, cx);
        let result: Result<_, CoreError> = codec::unpack(&text).and_then(|r| kx::finish(pending, &r));
        match result {
            Ok(secret) => {
                self.kx_secret = Some(secret);
                self.kx_pending = None;
                self.set_status(self.t("statusSharedReady"), StatusKind::Ok);
            }
            Err(e) => {
                let u = self.ui_err(&e, false);
                self.report(UiErr { focus: Some(F::Kr), ..u }, cx);
            }
        }
        cx.notify();
    }

    /// "Use as my key": the shared secret becomes the passphrase-mode key.
    pub fn kx_use(&mut self, cx: &mut Context<Self>) {
        let Some(s) = self.kx_secret.as_ref() else { return };
        let k = hex(&s.key);
        self.set_field(F::Key, &k, cx);
        self.key_shown = true;
        self.key.update(cx, |t, cx| {
            t.revealed = true;
            cx.notify();
        });
        self.set_mode(Mode::Aes, cx);
        self.toast(self.t("toastKxSetKey"), false, cx);
    }

    pub fn kx_copy(&mut self, cx: &mut Context<Self>) {
        match self.kx_secret.as_ref().map(|s| hex(&s.key)) {
            Some(k) => self.copy_text(&k, cx),
            None => self.toast(self.t("toastNoSecretYet"), false, cx),
        }
    }

    /// Follows the format (glyphs / Base64) of the code you receive.
    pub fn kx_follow(&mut self, f: F, cx: &mut Context<Self>) {
        let text = self.text_of(f, cx);
        if let Some(is_alien) = codec::format_of(&text) {
            if is_alien != self.settings.alien_script {
                self.set_alien(is_alien, cx);
                let k = if is_alien { "toastSwitchedAlien" } else { "toastSwitchedBase64" };
                self.toast(self.t(k), false, cx);
            }
        }
    }

    /// Re-encodes the codes already on screen when the glyph switch changes.
    pub fn kx_repack(&mut self, cx: &mut Context<Self>) {
        for f in [F::Ko, F::Kb] {
            let t = self.text_of(f, cx);
            let t = t.trim();
            if !t.is_empty() {
                if let Ok(raw) = codec::unpack(t) {
                    let packed = codec::pack(&raw, self.settings.alien_script);
                    self.set_field(f, &packed, cx);
                }
            }
        }
    }

    pub fn render_kx(&mut self, ui: &Ui, cx: &mut Context<Self>) -> AnyElement {
        let p = ui.p;
        let two = ui.wide(821.);
        let proto_label = if self.kx_protocol == Protocol::Hybrid { ui.t("protoHybrid") } else { ui.t("protoClassic") };
        let open = self.select_open == Some("kp");
        let select = div()
            .relative()
            .w_full()
            .child(
                ui.row()
                    .id("kp")
                    .mt(px(6.))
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
                    .child(ui.txt(proto_label))
                    .child(div().text_color(p.mu).child("▾"))
                    .on_click(cx.listener(|this, _, _, cx| {
                        this.select_open = if this.select_open == Some("kp") { None } else { Some("kp") };
                        cx.notify();
                    })),
            )
            .when(open, |d| {
                d.child(deferred(
                    div()
                        .absolute()
                        .top(px(54.))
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
                        .child(select_option(ui, "kp-h", ui.t("protoHybrid"), self.kx_protocol == Protocol::Hybrid).on_click(cx.listener(|this, _, _, cx| {
                            this.kx_protocol = Protocol::Hybrid;
                            this.select_open = None;
                            cx.notify();
                        })))
                        .child(select_option(ui, "kp-c", ui.t("protoClassic"), self.kx_protocol == Protocol::Classic).on_click(cx.listener(|this, _, _, cx| {
                            this.kx_protocol = Protocol::Classic;
                            this.select_open = None;
                            cx.notify();
                        }))),
                ).with_priority(10))
            });

        let card1 = card(ui)
            .flex()
            .flex_col()
            .gap(px(8.))
            .child(div().text_size(px(15.)).font_weight(FontWeight::SEMIBOLD).child(ui.txt(ui.t("card1Title"))))
            .child(div().text_size(px(13.)).text_color(p.mu).child(ui.txt(ui.t("card1Hint"))))
            .child(
                ui.row()
                    .gap(px(6.))
                    .flex_wrap()
                    .child(btn(ui, "kx-start", ui.t("makeOffer"), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.kx_start(cx))))
                    .child(btn(ui, "cp-ko", ui.t("copyOffer"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                        let t = this.text_of(F::Ko, cx);
                        this.copy_text(&t, cx)
                    })))
                    .child(btn(ui, "qr-ko", ui.t("qr"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.qr_show(F::Ko, cx)))),
            )
            .child(self.ko.clone())
            .child(self.kr.clone())
            .child(
                ui.row()
                    .gap(px(6.))
                    .flex_wrap()
                    .child(btn(ui, "pst-kr", ui.t("paste"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.paste_into(F::Kr, cx))))
                    .child(btn(ui, "scan-kr", ui.t("scanQr"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.qr_scan(ScanTarget::Kr, cx))))
                    .child(btn(ui, "kx-finish", ui.t("finish"), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.kx_finish(cx)))),
            );
        let card2 = card(ui)
            .flex()
            .flex_col()
            .gap(px(8.))
            .child(div().text_size(px(15.)).font_weight(FontWeight::SEMIBOLD).child(ui.txt(ui.t("card2Title"))))
            .child(div().text_size(px(13.)).text_color(p.mu).child(ui.txt(ui.t("card2Hint"))))
            .child(
                ui.row()
                    .gap(px(6.))
                    .flex_wrap()
                    .child(btn(ui, "pst-kt", ui.t("pasteOffer"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.paste_into(F::Kt, cx))))
                    .child(btn(ui, "scan-kt", ui.t("scanQr"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.qr_scan(ScanTarget::Kt, cx))))
                    .child(btn(ui, "kx-respond", ui.t("makeReply"), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.kx_respond(cx)))),
            )
            .child(self.kt.clone())
            .child(self.kb.clone())
            .child(
                ui.row()
                    .gap(px(6.))
                    .flex_wrap()
                    .child(btn(ui, "cp-kb", ui.t("copyReply"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                        let t = this.text_of(F::Kb, cx);
                        this.copy_text(&t, cx)
                    })))
                    .child(btn(ui, "qr-kb", ui.t("qr"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.qr_show(F::Kb, cx)))),
            );
        let cards = if two {
            ui.row().gap(px(16.)).mt(px(16.)).items_start().child(div().flex_1().min_w_0().child(card1)).child(div().flex_1().min_w_0().child(card2))
        } else {
            div().flex().flex_col().gap(px(12.)).mt(px(16.)).child(card1).child(card2)
        };
        let result = self.kx_secret.as_ref().map(|s| {
            let kind = if s.hybrid { ui.t("hybridPQ") } else { ui.t("classicLbl") };
            let code = format!("{}{}  ·  {}", ui.t("checkCodePrefix"), s.check_code(), kind);
            card(ui)
                .mt(px(16.))
                .flex()
                .flex_col()
                .gap(px(2.))
                .child(div().text_size(px(15.)).font_weight(FontWeight::SEMIBOLD).child(ui.txt(ui.t("kresTitle"))))
                .child(hint(ui, code))
                .child(hint(ui, ui.t("kresHint")))
                .child(
                    ui.row()
                        .gap(px(6.))
                        .mt(px(8.))
                        .flex_wrap()
                        .child(btn(ui, "kx-use", ui.t("useAsKey"), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.kx_use(cx))))
                        .child(btn(ui, "kx-copy", ui.t("copySecret"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.kx_copy(cx)))),
                )
        });
        let _ = OutKind::Text;
        div()
            .id("view-kx")
            .flex()
            .flex_col()
            .child(lb(ui, ui.t("protocolLabel")))
            .child(select)
            .child(
                div().mt(px(12.)).child(
                    switch(ui, "sw-ka", self.settings.alien_script, ui.t("alienGlyphsSwitchTitle"), ui.t("alienGlyphsSwitchDesc"))
                        .on_click(cx.listener(|this, _, _, cx| this.set_alien(!this.settings.alien_script, cx))),
                ),
            )
            .child(hint(ui, ui.t("kxIntro")))
            .child(cards)
            .children(result)
            .into_any_element()
    }
}

pub fn select_option(ui: &Ui, id: &'static str, label: gpui::SharedString, selected: bool) -> gpui::Stateful<gpui::Div> {
    let (ac, fd) = (ui.p.ac, ui.p.fd);
    div()
        .id(id)
        .px(px(12.))
        .py(px(10.))
        .text_size(px(15.))
        .cursor_pointer()
        .when(selected, |d| d.text_color(ac).font_weight(FontWeight::SEMIBOLD))
        .hover(move |s| s.bg(fd))
        .child(ui.txt(label))
}
