//! Application state and behavior. The window's root view is [`AlienApp`]; the screens live in
//! sibling modules (`message`, `files`, `keys`, `kx`, `vault`, `dialogs`, `layout`).

mod dialogs;
mod files;
mod keys;
mod kx;
mod layout;
mod message;
mod vault;

use crate::i18n::Lang;
use crate::settings::{Mode, Settings, View};
use crate::theme::{self, Palette, Theme};
use crate::ui::text_field::{FieldEvent, FieldOptions, Mask, TextField};
use crate::ui::widgets::Ui;
use encryption_core::kx::{PendingOffer, Protocol, SharedSecret};
use encryption_core::rsa_keys::{PrivateKey, PublicKey};
use encryption_core::vault::{MediaKey, PasswordVault};
use encryption_core::CoreError;
use gpui::{prelude::*, px, App, ClipboardItem, Context, Entity, FocusHandle, Focusable, RenderImage, Window};
use std::collections::{HashMap, HashSet};
use std::sync::Arc;
use std::time::{Duration, Instant};

pub use dialogs::Dialog;
pub use files::QItem;
pub use vault::MediaItem;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum StatusKind {
    Normal,
    Ok,
    Err,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum OutKind {
    Text,
    Cipher,
}

/// Identifies a text field so one subscription handler can serve all of them.
#[derive(Clone, Copy, PartialEq, Eq, Debug, Hash)]
pub enum F {
    Key,
    Pub,
    Priv,
    Inp,
    Out,
    Ko,
    Kr,
    Kt,
    Kb,
    Pw,
    Pw2,
    Kdi,
    Kdp,
    Kdq,
    El,
    Ev,
    En,
}

/// A failed user action: what to say, which field to focus, whether to clear the result box.
pub struct UiErr {
    pub msg: String,
    pub focus: Option<F>,
    pub clear: bool,
}

pub struct AlienApp {
    pub settings: Settings,
    pub lang: Lang,
    pub theme: Theme,
    pub view: View,
    pub mode: Mode,

    // text fields
    pub key: Entity<TextField>,
    pub pubk: Entity<TextField>,
    pub privk: Entity<TextField>,
    pub inp: Entity<TextField>,
    pub out: Entity<TextField>,
    pub ko: Entity<TextField>,
    pub kr: Entity<TextField>,
    pub kt: Entity<TextField>,
    pub kb: Entity<TextField>,
    pub pw: Entity<TextField>,
    pub pw2: Entity<TextField>,
    pub kdi: Entity<TextField>,
    pub kdp: Entity<TextField>,
    pub kdq: Entity<TextField>,
    pub el: Entity<TextField>,
    pub ev: Entity<TextField>,
    pub en: Entity<TextField>,

    // result box + status line
    pub out_text: String,
    pub out_kind: OutKind,
    pub status: Option<(String, StatusKind)>,
    pub toast: Option<(String, bool)>,
    pub toast_gen: u64,
    anim_gen: u64,
    pub busy: bool,
    pub copy_after: bool,

    // keys
    pub pub_key: Option<PublicKey>,
    pub priv_key: Option<PrivateKey>,
    pub pub_bad: bool,
    pub priv_bad: bool,
    pub fingerprint: String,
    pub key_shown: bool,
    pub priv_shown: bool,
    key_parse_gen: [u64; 2],

    // key exchange
    pub kx_protocol: Protocol,
    pub kx_pending: Option<PendingOffer>,
    pub kx_secret: Option<SharedSecret>,
    pub select_open: Option<&'static str>,

    // files
    pub queue: Vec<QItem>,
    pub next_item: usize,

    // vaults
    pub pv: Option<PasswordVault>,
    pub pv_has: bool,
    pub pv_reveal: HashSet<String>,
    pub mv: Option<MediaKey>,
    pub mv_has: bool,
    pub mv_items: Vec<MediaItem>,
    pub mv_thumbs: HashMap<String, Arc<RenderImage>>,

    pub dialog: Option<Dialog>,
    pub entry_type: &'static str,

    pub last_activity: Instant,
    pub focus_req: Option<F>,
    /// Bumped on every tab change so the entrance animation replays.
    pub nav_gen: usize,
    pub focus: FocusHandle,
}

impl Focusable for AlienApp {
    fn focus_handle(&self, _: &App) -> FocusHandle {
        self.focus.clone()
    }
}

impl AlienApp {
    pub fn new(cx: &mut Context<Self>) -> Self {
        let settings = Settings::load();
        let theme = settings.theme();
        let p = Palette::of(theme);
        let mono = theme::mono_font();
        let ui = theme::ui_font();

        let mk = |cx: &mut Context<Self>, tag: F, opts: FieldOptions| -> Entity<TextField> {
            let ent = cx.new(|cx| TextField::new(opts, p, cx));
            cx.subscribe(&ent, move |this, _, ev: &FieldEvent, cx| this.field_event(tag, ev, cx)).detach();
            ent
        };
        let mut pass = FieldOptions::single(mono.clone());
        pass.mask = Mask::Always;
        let mut priv_opts = FieldOptions::multi(mono.clone(), px(120.));
        priv_opts.mask = Mask::UntilFocus;
        priv_opts.line_height = px(18.);
        priv_opts.font_size = px(13.);
        let mut out_opts = FieldOptions::multi(ui.clone(), px(200.));
        out_opts.readonly = true;
        out_opts.text_color = Some(p.sg);
        out_opts.border = Some(p.sg);
        let card_area = |ro: bool| {
            let mut o = FieldOptions::multi(mono.clone(), px(90.));
            o.font_size = px(13.);
            o.line_height = px(18.);
            o.readonly = ro;
            o
        };
        let small_area = |h: f32, font| {
            let mut o = FieldOptions::multi(font, px(h));
            o.font_size = px(12.);
            o.line_height = px(17.);
            o
        };
        let mut pubk_opts = FieldOptions::multi(mono.clone(), px(120.));
        pubk_opts.font_size = px(13.);
        pubk_opts.line_height = px(18.);

        let key = mk(cx, F::Key, pass.clone());
        let pubk = mk(cx, F::Pub, pubk_opts);
        let privk = mk(cx, F::Priv, priv_opts);
        let inp = mk(cx, F::Inp, FieldOptions::multi(ui.clone(), px(200.)));
        let out = mk(cx, F::Out, out_opts);
        let ko = mk(cx, F::Ko, card_area(true));
        let kr = mk(cx, F::Kr, card_area(false));
        let kt = mk(cx, F::Kt, card_area(false));
        let kb = mk(cx, F::Kb, card_area(true));
        let pw = mk(cx, F::Pw, pass.clone());
        let pw2 = mk(cx, F::Pw2, pass.clone());
        let kdi = mk(cx, F::Kdi, pass);
        let kdp = mk(cx, F::Kdp, small_area(80., mono.clone()));
        let mut kdq_opts = small_area(80., mono.clone());
        kdq_opts.mask = Mask::UntilFocus;
        let kdq = mk(cx, F::Kdq, kdq_opts);
        let el = mk(cx, F::El, FieldOptions::single(mono));
        let ev = mk(cx, F::Ev, FieldOptions::multi(ui.clone(), px(90.)));
        let en = mk(cx, F::En, FieldOptions::multi(ui, px(60.)));

        let pv_has = crate::storage::password_vault_path().exists();
        let mv_has = crate::storage::media_meta_path().exists();
        let mut app = AlienApp {
            lang: settings.lang(),
            theme,
            view: settings.view,
            mode: settings.mode,
            settings,
            key, pubk, privk, inp, out, ko, kr, kt, kb, pw, pw2, kdi, kdp, kdq, el, ev, en,
            out_text: String::new(),
            out_kind: OutKind::Text,
            status: None,
            toast: None,
            toast_gen: 0,
            anim_gen: 0,
            busy: false,
            copy_after: false,
            pub_key: None,
            priv_key: None,
            pub_bad: false,
            priv_bad: false,
            fingerprint: String::new(),
            key_shown: false,
            priv_shown: false,
            key_parse_gen: [0; 2],
            kx_protocol: Protocol::Hybrid,
            kx_pending: None,
            kx_secret: None,
            select_open: None,
            queue: Vec::new(),
            next_item: 0,
            pv: None,
            pv_has,
            pv_reveal: HashSet::new(),
            mv: None,
            mv_has,
            mv_items: Vec::new(),
            mv_thumbs: HashMap::new(),
            dialog: None,
            entry_type: "pass",
            last_activity: Instant::now(),
            focus_req: None,
            nav_gen: 0,
            focus: cx.focus_handle(),
        };
        app.start_idle_watch(cx);
        app
    }

    pub fn ui(&self, window: &Window) -> Ui {
        let vp = window.viewport_size();
        let wide = vp.width >= px(900.);
        let outer = if wide { vp.width.min(px(1160.)) - px(32. + 88. + 20.) } else { vp.width.min(px(1040.)) - px(32.) };
        let pad = (vp.width * 0.03).max(px(14.)).min(px(28.));
        Ui {
            p: Palette::of(self.theme),
            lang: self.lang,
            rtl: self.lang.is_rtl(),
            busy: self.busy,
            vw: vp.width,
            vh: vp.height,
            content_w: outer - pad * 2. - px(2.),
        }
    }

    pub fn t(&self, key: &str) -> String {
        crate::i18n::tr(self.lang, key).to_string()
    }

    pub fn tf(&self, key: &str, args: &[(&str, String)]) -> String {
        crate::i18n::fmt(self.lang, key, args)
    }

    pub fn field(&self, f: F) -> &Entity<TextField> {
        match f {
            F::Key => &self.key,
            F::Pub => &self.pubk,
            F::Priv => &self.privk,
            F::Inp => &self.inp,
            F::Out => &self.out,
            F::Ko => &self.ko,
            F::Kr => &self.kr,
            F::Kt => &self.kt,
            F::Kb => &self.kb,
            F::Pw => &self.pw,
            F::Pw2 => &self.pw2,
            F::Kdi => &self.kdi,
            F::Kdp => &self.kdp,
            F::Kdq => &self.kdq,
            F::El => &self.el,
            F::Ev => &self.ev,
            F::En => &self.en,
        }
    }

    pub fn text_of(&self, f: F, cx: &App) -> String {
        self.field(f).read(cx).text().to_string()
    }

    pub fn set_field(&self, f: F, text: &str, cx: &mut Context<Self>) {
        self.field(f).update(cx, |t, cx| t.set_text(text, cx));
    }

    pub fn focus_field(&self, f: F, window: &mut Window, cx: &mut Context<Self>) {
        self.field(f).update(cx, |t, _| t.focus(window));
    }

    // ---- feedback ----
    pub fn set_status(&mut self, msg: impl Into<String>, kind: StatusKind) {
        let m: String = msg.into();
        self.status = if m.is_empty() { None } else { Some((m, kind)) };
    }

    pub fn toast(&mut self, msg: impl Into<String>, err: bool, cx: &mut Context<Self>) {
        self.toast = Some((msg.into(), err));
        self.toast_gen += 1;
        let gen = self.toast_gen;
        cx.spawn(async move |this, cx| {
            cx.background_executor().timer(Duration::from_millis(if err { 4000 } else { 2000 })).await;
            let _ = this.update(cx, |this, cx| {
                if this.toast_gen == gen {
                    this.toast = None;
                    cx.notify();
                }
            });
        })
        .detach();
        cx.notify();
    }

    pub fn err_text(&self, e: &CoreError) -> String {
        match e.i18n_key() {
            Some(k) => self.t(k),
            None => format!("{}{}", self.t("errSomethingWrong"), e),
        }
    }

    pub fn ui_err(&self, e: &CoreError, clear: bool) -> UiErr {
        UiErr { msg: self.err_text(e), focus: None, clear }
    }

    /// Shows an error in the status line and toast (like the web app's `run` error branch).
    pub fn report(&mut self, e: UiErr, cx: &mut Context<Self>) {
        self.set_status(e.msg.clone(), StatusKind::Err);
        self.toast(e.msg, true, cx);
        if e.clear {
            self.show_out("", OutKind::Text, false, cx);
        }
        if e.focus.is_some() {
            self.focus_req = e.focus;
        }
    }

    /// Runs `job` off the UI thread; `done` receives the result on the UI thread.
    pub fn run<T: Send + 'static>(
        &mut self,
        msg: String,
        cx: &mut Context<Self>,
        job: impl FnOnce() -> Result<T, CoreError> + Send + 'static,
        done: impl FnOnce(&mut Self, Result<T, CoreError>, &mut Context<Self>) + 'static,
    ) {
        if self.busy {
            return;
        }
        self.busy = true;
        self.set_status(msg.clone(), StatusKind::Normal);
        cx.notify();
        cx.spawn(async move |this, cx| {
            let res = cx.background_executor().spawn(async move { job() }).await;
            let _ = this.update(cx, move |this, cx| {
                this.busy = false;
                // Drop the "Working..." text unless the handler replaced it with a result.
                if this.status.as_ref().is_some_and(|(m, k)| *k == StatusKind::Normal && *m == msg) {
                    this.status = None;
                }
                done(this, res, cx);
                cx.notify();
            });
        })
        .detach();
    }

    pub fn copy_text(&mut self, text: &str, cx: &mut Context<Self>) {
        if text.is_empty() {
            return self.toast(self.t("toastNothingCopy"), false, cx);
        }
        cx.write_to_clipboard(ClipboardItem::new_string(text.to_string()));
        self.toast(self.t("toastCopied"), false, cx);
    }

    /// Paste into a field, then run the same handling as typing.
    pub fn paste_into(&mut self, f: F, cx: &mut Context<Self>) {
        match cx.read_from_clipboard().and_then(|i| i.text()) {
            Some(t) => {
                self.set_field(f, &t, cx);
                self.field_event(f, &FieldEvent::Changed, cx);
                self.toast(self.t("toastPasted"), false, cx);
            }
            None => {
                self.focus_req = Some(f);
                self.toast(self.t("toastClipboardBlocked"), false, cx);
            }
        }
    }

    pub fn touch(&mut self) {
        self.last_activity = Instant::now();
    }

    pub fn nav(&mut self, v: View, cx: &mut Context<Self>) {
        if self.view != v {
            self.nav_gen += 1;
        }
        self.view = v;
        self.settings.view = v;
        self.settings.save();
        self.select_open = None;
        cx.notify();
    }

    pub fn set_mode(&mut self, m: Mode, cx: &mut Context<Self>) {
        self.mode = m;
        self.settings.mode = m;
        self.settings.save();
        cx.notify();
    }

    pub fn toggle_theme(&mut self, cx: &mut Context<Self>) {
        self.theme = self.theme.toggled();
        self.settings.theme = self.theme.code().into();
        self.settings.save();
        cx.notify();
    }

    pub fn toggle_lang(&mut self, cx: &mut Context<Self>) {
        self.lang = self.lang.toggled();
        self.settings.lang = self.lang.code().into();
        self.settings.save();
        for f in [F::Key, F::Pub, F::Priv, F::Inp, F::Out, F::Ko, F::Kr, F::Kt, F::Kb, F::Pw, F::Pw2, F::Kdi, F::Kdp, F::Kdq, F::El, F::Ev, F::En] {
            let rtl = self.lang.is_rtl();
            self.field(f).update(cx, |t, _| t.opts.rtl = rtl);
        }
        cx.notify();
    }

    /// Updates every field's palette and the placeholders for the current language.
    pub fn sync_fields(&mut self, ui: &Ui, cx: &mut Context<Self>) {
        let p = ui.p;
        let ph: [(F, &str); 15] = [
            (F::Key, "keyPlaceholder"),
            (F::Pub, "pubPlaceholder"),
            (F::Priv, "privPlaceholder"),
            (F::Inp, "msgPlaceholder"),
            (F::Out, "resultPlaceholder"),
            (F::Ko, "offerPlaceholder"),
            (F::Kr, "replyPlaceholderPaste"),
            (F::Kt, "offerPlaceholderPaste"),
            (F::Kb, "replyPlaceholder"),
            (F::Pw, "vaultPh"),
            (F::Pw2, "vaultPh2"),
            (F::Kdi, "keyPlaceholder"),
            (F::Kdp, "pubPlaceholder"),
            (F::Kdq, "privPlaceholder"),
            (F::El, "eLabel"),
        ];
        for (f, k) in ph {
            let text = ui.t(k);
            self.field(f).update(cx, |t, _| {
                t.set_palette(p);
                t.opts.placeholder = text;
            });
        }
        let (ev_ph, en_ph) = (ui.t("eVal"), ui.t("eNote"));
        self.ev.update(cx, |t, _| {
            t.set_palette(p);
            t.opts.placeholder = ev_ph;
        });
        self.en.update(cx, |t, _| {
            t.set_palette(p);
            t.opts.placeholder = en_ph;
        });
        let (sg, mu) = (p.sg, p.sg);
        let _ = mu;
        self.out.update(cx, |t, _| {
            t.opts.text_color = Some(sg);
            t.opts.border = Some(sg);
        });
    }

    fn start_idle_watch(&mut self, cx: &mut Context<Self>) {
        cx.spawn(async move |this, cx| loop {
            cx.background_executor().timer(Duration::from_secs(5)).await;
            let alive = this
                .update(cx, |this, cx| {
                    if this.settings.idle_clear && this.last_activity.elapsed() >= Duration::from_secs(300) {
                        this.wipe(cx);
                        this.toast(this.t("toastIdleCleared"), false, cx);
                        this.touch();
                    }
                })
                .is_ok();
            if !alive {
                break;
            }
        })
        .detach();
    }

    /// Reaction to edits in any field.
    pub fn field_event(&mut self, f: F, ev: &FieldEvent, cx: &mut Context<Self>) {
        self.touch();
        match (f, ev) {
            (F::Pub, FieldEvent::Changed) => self.schedule_key_parse(F::Pub, cx),
            (F::Priv, FieldEvent::Changed) => self.schedule_key_parse(F::Priv, cx),
            (F::Kt, FieldEvent::Changed) | (F::Kr, FieldEvent::Changed) => self.kx_follow(f, cx),
            (F::Inp, FieldEvent::CtrlEnter(shift)) => {
                if *shift { self.decrypt(cx) } else { self.encrypt(cx) }
            }
            (F::Pw, FieldEvent::Submit) | (F::Pw2, FieldEvent::Submit) => self.pw_continue(cx),
            _ => {}
        }
        cx.notify();
    }

    /// Wipe: clears keys, message, result, key-exchange state and the file list.
    pub fn wipe(&mut self, cx: &mut Context<Self>) {
        self.pv = None;
        self.pv_reveal.clear();
        self.mv = None;
        self.mv_items.clear();
        self.mv_thumbs.clear();
        for f in [F::Key, F::Pub, F::Priv, F::Inp, F::Ko, F::Kr, F::Kt, F::Kb] {
            self.set_field(f, "", cx);
        }
        self.pub_key = None;
        self.priv_key = None;
        self.pub_bad = false;
        self.priv_bad = false;
        self.fingerprint.clear();
        self.kx_pending = None;
        self.kx_secret = None;
        self.clear_queue();
        self.show_out("", OutKind::Text, false, cx);
        self.set_status("", StatusKind::Normal);
        if let Some(Dialog::Media { .. }) = self.dialog {
            self.dialog = None;
        }
    }

    pub fn bump_anim(&mut self) -> u64 {
        self.anim_gen += 1;
        self.anim_gen
    }
    pub fn anim_is(&self, g: u64) -> bool {
        self.anim_gen == g
    }
}
