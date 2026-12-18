//! Keys tab: passphrase / random key, RSA-2048 key pair (generate, import, save, fingerprint).

use super::{AlienApp, Dialog, StatusKind, F};
use crate::settings::{Mode, View};
use crate::ui::widgets::*;
use encryption_core::kdf::is_hex_key;
use encryption_core::rsa_keys::{self, KeyPair};
use encryption_core::CoreError;
use gpui::{div, prelude::*, px, AnyElement, Context, ElementId, PathPromptOptions, Window};
use std::time::Duration;

impl AlienApp {
    pub fn render_keys(&mut self, ui: &Ui, cx: &mut Context<Self>) -> AnyElement {
        let p = ui.p;
        let stacked = !ui.wide(521.);
        let aes = self.mode == Mode::Aes;
        let tabs = seg(ui)
            .when(stacked, |d| d.w_full())
            .child(seg_tab(ui, "t-aes", ui.t("tabPass"), Some("AES-256"), aes, stacked).on_click(cx.listener(|this, _, _, cx| this.set_mode(Mode::Aes, cx))))
            .child(seg_tab(ui, "t-rsa", ui.t("tabKeyPair"), Some("RSA-2048"), !aes, stacked).on_click(cx.listener(|this, _, _, cx| this.set_mode(Mode::Rsa, cx))));
        let panel = if aes { self.render_aes_panel(ui, cx) } else { self.render_rsa_panel(ui, cx) };
        div().id("view-keys").flex().flex_col().child(div().flex().child(tabs).when(stacked, |d| d.w_full())).child(div().mt(px(22.)).child(panel)).text_color(p.tx).into_any_element()
    }

    fn key_hint(&self, cx: &gpui::App) -> (String, bool) {
        let k = self.text_of(F::Key, cx);
        let k = k.trim();
        if k.is_empty() {
            (self.t("hintEmpty"), false)
        } else if is_hex_key(k) {
            (self.t("hintHex"), false)
        } else if k.chars().count() < 10 {
            (self.t("hintShort"), true)
        } else {
            (self.t("hintStretched"), false)
        }
    }

    fn render_aes_panel(&mut self, ui: &Ui, cx: &mut Context<Self>) -> AnyElement {
        let (hint_text, warn) = self.key_hint(cx);
        let tools = ui
            .row()
            .gap(px(6.))
            .flex_wrap()
            .child(btn(ui, "eye", if self.key_shown { ui.t("hide") } else { ui.t("show") }, BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                this.key_shown = !this.key_shown;
                let s = this.key_shown;
                this.key.update(cx, |t, cx| {
                    t.revealed = s;
                    cx.notify();
                });
            })))
            .child(btn(ui, "paste-key", ui.t("paste"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.paste_into(F::Key, cx))))
            .child(btn(ui, "gen-key", ui.t("randomKey"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.random_key(cx))))
            .child(btn(ui, "copy-key", ui.t("copy"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                let t = this.text_of(F::Key, cx);
                this.copy_text(&t, cx)
            })));
        let input_row = if ui.wide(621.) {
            ui.row().gap(px(8.)).items_start().child(div().flex_1().min_w_0().child(self.key.clone())).child(tools)
        } else {
            div().flex().flex_col().gap(px(8.)).child(self.key.clone()).child(tools)
        };
        div()
            .flex()
            .flex_col()
            .child(lb(ui, ui.t("secretKeyLabel")))
            .child(div().mt(px(8.)).child(input_row))
            .child(if warn { hint_warn(ui, hint_text) } else { hint(ui, hint_text) })
            .child(
                ui.row()
                    .flex_wrap()
                    .items_center()
                    .gap_x(px(6.))
                    .mt(px(12.))
                    .pt(px(12.))
                    .border_t_1()
                    .border_color(ui.p.ln)
                    .child(btn(ui, "save-vault", ui.t("saveToVault"), BtnKind::Text, false).on_click(cx.listener(|this, _, _, cx| this.pv_add_key(cx))))
                    .child(btn(ui, "open-vault", ui.t("openVault"), BtnKind::Text, false).on_click(cx.listener(|this, _, _, cx| this.nav(View::Vault, cx)))),
            )
            .into_any_element()
    }

    fn render_rsa_panel(&mut self, ui: &Ui, cx: &mut Context<Self>) -> AnyElement {
        let p = ui.p;
        let area_font = if ui.wide(821.) { 13. } else { 16. };
        for f in [&self.pubk, &self.privk] {
            f.update(cx, |t, _| {
                t.opts.font_size = px(area_font);
                t.opts.line_height = px(area_font * if ui.wide(821.) { 1.4 } else { 1.4 });
            });
        }
        let pill_of = |bad: bool, set: bool, ready_key: &str| -> (String, PillKind) {
            if bad {
                (ui.t("pillInvalid").to_string(), PillKind::Bad)
            } else if set {
                (ui.t(ready_key).to_string(), PillKind::On)
            } else {
                (ui.t("pillNotSet").to_string(), PillKind::Normal)
            }
        };
        let (pt, pk) = pill_of(self.pub_bad, self.pub_key.is_some(), "pillReadyEnc");
        let (vt, vk) = pill_of(self.priv_bad, self.priv_key.is_some(), "pillReadyDec");
        let top = ui
            .row()
            .gap(px(6.))
            .flex_wrap()
            .child(btn(ui, "gen-rsa", ui.t("genRsaBtn"), BtnKind::Primary, true).on_click(cx.listener(|this, _, _, cx| this.gen_rsa(cx))))
            .child(btn(ui, "pem", ui.t("importPemBtn"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.import_pem(cx))))
            .child(btn(ui, "save-keys", ui.t("saveKeysBtn"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.save_keys(cx))));
        let fp = if self.fingerprint.is_empty() { String::new() } else { format!("{}{}", ui.t("fingerprintPrefix"), self.fingerprint) };
        let pub_col = div()
            .flex_1()
            .min_w_0()
            .flex()
            .flex_col()
            .gap(px(8.))
            .child(ui.row().justify_between().items_center().gap(px(8.)).child(lb(ui, ui.t("publicKeyLabel"))).child(pill(ui, pt, pk)))
            .child(self.pubk.clone())
            .child(
                ui.row()
                    .gap(px(6.))
                    .child(btn(ui, "cp-pub", ui.t("copy"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                        let t = this.text_of(F::Pub, cx);
                        this.copy_text(&t, cx)
                    })))
                    .child(btn(ui, "pst-pub", ui.t("paste"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.paste_into(F::Pub, cx)))),
            )
            .child(hint(ui, ui.t("pubHint")))
            .child(div().mt(px(8.)).text_size(px(13.)).text_color(p.mu).font(crate::theme::mono_font()).child(fp));
        let priv_col = div()
            .flex_1()
            .min_w_0()
            .flex()
            .flex_col()
            .gap(px(8.))
            .child(ui.row().justify_between().items_center().gap(px(8.)).child(lb(ui, ui.t("privateKeyLabel"))).child(pill(ui, vt, vk)))
            .child(self.privk.clone())
            .child(
                ui.row()
                    .gap(px(6.))
                    .child(btn(ui, "show-priv", if self.priv_shown { ui.t("hide") } else { ui.t("reveal") }, BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                        this.priv_shown = !this.priv_shown;
                        let s = this.priv_shown;
                        this.privk.update(cx, |t, cx| {
                            t.revealed = s;
                            cx.notify();
                        });
                    })))
                    .child(btn(ui, "cp-priv", ui.t("copy"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| {
                        let t = this.text_of(F::Priv, cx);
                        this.copy_text(&t, cx)
                    })))
                    .child(btn(ui, "pst-priv", ui.t("paste"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.paste_into(F::Priv, cx)))),
            );
        let grid = if ui.wide(821.) {
            ui.row().gap(px(16.)).items_start().mt(px(16.)).child(pub_col).child(priv_col)
        } else {
            div().flex().flex_col().gap(px(12.)).mt(px(16.)).child(pub_col).child(priv_col)
        };
        let status = self.status.clone();
        div()
            .flex()
            .flex_col()
            .child(top)
            .child(grid)
            .child(match status {
                Some((m, StatusKind::Err)) => hint_warn(ui, m),
                Some((m, _)) => hint(ui, m),
                None => div(),
            })
            .into_any_element()
    }

    pub fn random_key(&mut self, cx: &mut Context<Self>) {
        let k = hex::encode_bytes(&encryption_core::aead::random::<32>());
        self.set_field(F::Key, &k, cx);
        self.key_shown = true;
        self.key.update(cx, |t, cx| {
            t.revealed = true;
            cx.notify();
        });
        self.toast(self.t("toastRandomKeyMade"), false, cx);
    }

    pub fn gen_rsa(&mut self, cx: &mut Context<Self>) {
        let msg = self.t("statusGenRsa");
        self.run(msg, cx, rsa_keys::generate, |this, r, cx| match r {
            Ok(KeyPair { public, private }) => {
                let (pu, pr) = (rsa_keys::public_to_pem(&public), rsa_keys::private_to_pem(&private));
                if let (Ok(pu), Ok(pr)) = (pu, pr) {
                    this.set_field(F::Pub, &pu, cx);
                    this.set_field(F::Priv, &pr, cx);
                    this.pub_key = Some(public);
                    this.priv_key = Some(private);
                    this.pub_bad = false;
                    this.priv_bad = false;
                    this.refresh_fingerprint();
                    // Quick-key dialog open: show the new pair in its own boxes too.
                    if matches!(this.dialog, Some(Dialog::QuickKey { .. })) {
                        this.set_field(F::Kdp, &pu, cx);
                        this.set_field(F::Kdq, &pr, cx);
                    }
                    this.set_status(this.t("statusGenRsaDone"), StatusKind::Ok);
                }
            }
            Err(e) => {
                let u = this.ui_err(&e, false);
                this.report(u, cx)
            }
        });
    }

    pub fn refresh_fingerprint(&mut self) {
        self.fingerprint = self.pub_key.as_ref().and_then(|k| rsa_keys::fingerprint(k).ok()).unwrap_or_default();
    }

    /// Debounced (350 ms) re-parse of the public/private key text boxes.
    pub fn schedule_key_parse(&mut self, f: F, cx: &mut Context<Self>) {
        let i = if f == F::Pub { 0 } else { 1 };
        self.key_parse_gen[i] += 1;
        let gen = self.key_parse_gen[i];
        cx.spawn(async move |this, cx| {
            cx.background_executor().timer(Duration::from_millis(350)).await;
            let _ = this.update(cx, |this, cx| {
                if this.key_parse_gen[i] == gen {
                    this.key_text(f, cx);
                }
            });
        })
        .detach();
    }

    /// Parses the key text box `f` (`F::Pub` or `F::Priv`) and updates the key state.
    pub fn key_text(&mut self, f: F, cx: &mut Context<Self>) {
        let text = self.text_of(f, cx);
        let result: Result<(), CoreError> = if f == F::Pub {
            rsa_keys::parse_public(&text).map(|k| {
                self.pub_key = k;
                self.pub_bad = false;
            })
        } else {
            rsa_keys::parse_private(&text).map(|k| {
                if let Some(k) = &k {
                    if self.text_of(F::Pub, cx).trim().is_empty() {
                        let public = rsa_keys::PublicKey::from(k);
                        if let Ok(pem) = rsa_keys::public_to_pem(&public) {
                            self.set_field(F::Pub, &pem, cx);
                            self.pub_key = Some(public);
                            self.pub_bad = false;
                        }
                    }
                }
                self.priv_key = k;
                self.priv_bad = false;
            })
        };
        if let Err(e) = result {
            if f == F::Pub {
                self.pub_key = None;
                self.pub_bad = true;
            } else {
                self.priv_key = None;
                self.priv_bad = true;
            }
            let m = match e.i18n_key() {
                Some(k) => self.t(k),
                None => self.t("errInvalidKey"),
            };
            self.set_status(m, StatusKind::Err);
        }
        self.refresh_fingerprint();
        cx.notify();
    }

    pub fn import_pem(&mut self, cx: &mut Context<Self>) {
        let rx = cx.prompt_for_paths(PathPromptOptions { files: true, directories: false, multiple: false, prompt: None });
        cx.spawn(async move |this, cx| {
            let Ok(Ok(Some(paths))) = rx.await else { return };
            let Some(path) = paths.into_iter().next() else { return };
            let text = match std::fs::metadata(&path) {
                Ok(m) if m.len() > 2_000_000 => Err(true),
                _ => std::fs::read_to_string(&path).map_err(|_| false),
            };
            let _ = this.update(cx, |this, cx| match text {
                Err(true) => this.toast(this.t("toastFileTooLarge2MB"), true, cx),
                Err(false) => this.toast(this.t("toastNoPem"), true, cx),
                Ok(t) => {
                    let private = rsa_keys::extract_pem_block(&t, "PRIVATE KEY");
                    let public = rsa_keys::extract_pem_block(&t, "PUBLIC KEY");
                    if private.is_none() && public.is_none() {
                        return this.toast(this.t("toastNoPem"), true, cx);
                    }
                    if let Some(k) = &public {
                        this.set_field(F::Pub, k, cx);
                    }
                    if let Some(k) = &private {
                        this.set_field(F::Priv, k, cx);
                    }
                    if public.is_some() {
                        this.key_text(F::Pub, cx);
                    }
                    if private.is_some() {
                        this.key_text(F::Priv, cx);
                    }
                    this.toast(this.t("toastKeyImported"), false, cx);
                }
            });
        })
        .detach();
    }

    /// Writes `private_key.pem` / `public_key.pem` into a folder the user picks.
    pub fn save_keys(&mut self, cx: &mut Context<Self>) {
        let (private, public) = (self.text_of(F::Priv, cx).trim().to_string(), self.text_of(F::Pub, cx).trim().to_string());
        if private.is_empty() && public.is_empty() {
            return self.toast(self.t("toastNoKeysSave"), true, cx);
        }
        let rx = cx.prompt_for_paths(PathPromptOptions { files: false, directories: true, multiple: false, prompt: None });
        cx.spawn(async move |this, cx| {
            let Ok(Ok(Some(dirs))) = rx.await else { return };
            let Some(dir) = dirs.into_iter().next() else { return };
            let mut res = Ok(());
            if !private.is_empty() {
                res = res.and(std::fs::write(crate::storage::unique_path(&dir, "private_key.pem"), &private));
            }
            if !public.is_empty() {
                res = res.and(std::fs::write(crate::storage::unique_path(&dir, "public_key.pem"), &public));
            }
            let _ = this.update(cx, |this, cx| match res {
                Ok(()) => this.toast(this.t("toastKeysSaved"), false, cx),
                Err(e) => this.toast(e.to_string(), true, cx),
            });
        })
        .detach();
    }

    /// The "active key" bar shown above Message and Files.
    pub fn qk_button(&mut self, ui: &Ui, cx: &mut Context<Self>) -> gpui::Stateful<gpui::Div> {
        let p = ui.p;
        let k = self.text_of(F::Key, cx);
        let k = k.trim();
        let rsa = self.mode == Mode::Rsa;
        let ok = if rsa { self.pub_key.is_some() || self.priv_key.is_some() } else { !k.is_empty() };
        let text = if ok {
            if rsa { ui.t("qkRsa") } else if is_hex_key(k) { ui.t("qkHex") } else { ui.t("qkPass") }
        } else {
            ui.t("qkNone")
        };
        let id = ElementId::Name(format!("qk-{:?}", self.view).into());
        ui.row()
            .id(id)
            .items_center()
            .gap(px(10.))
            .w_full()
            .px(px(14.))
            .py(px(10.))
            .border_1()
            .border_color(p.ln)
            .rounded(px(14.))
            .bg(p.fd)
            .cursor_pointer()
            .text_size(px(14.))
            .font_weight(gpui::FontWeight::SEMIBOLD)
            .child(pill(ui, "🔑", if ok { PillKind::On } else { PillKind::Normal }))
            .child(div().child(ui.txt(text)))
            .child(ui.push_end(div()).text_color(p.ac).text_size(px(13.)).flex_none().child(ui.txt_nw(ui.t("qkEdit"))))
            .on_click(cx.listener(|this, _, window, cx| this.open_quick_key(window, cx)))
    }
}

mod hex {
    pub fn encode_bytes(b: &[u8]) -> String {
        b.iter().map(|x| format!("{x:02x}")).collect()
    }
}

#[allow(dead_code)]
fn _unused(_: &mut Window) {}
