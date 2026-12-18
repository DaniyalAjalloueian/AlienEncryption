//! Visual building blocks that mirror the web app's CSS classes
//! (`.btn .seg .sw .pill .hint .card .fi .dzn dialog`).

use crate::i18n::{self, Lang};
use crate::theme::Palette;
use gpui::{
    div, prelude::*, px, relative, transparent_black, AnyElement, Animation, AnimationElement, AnimationExt, Div, ElementId, FontWeight,
    Hsla, Pixels, Rgba, SharedString, Stateful,
};
use std::collections::HashMap;
use std::sync::Mutex;
use std::time::Duration;

/// Fade + slide-up entrance. The animation replays whenever `id` changes or the element re-appears.
pub fn appear<E: IntoElement + Styled + 'static>(el: E, id: impl Into<ElementId>, ms: u64, dy: f32) -> AnimationElement<E> {
    el.with_animation(
        id,
        Animation::new(Duration::from_millis(ms)).with_easing(gpui::ease_out_quint()),
        move |el, t| el.opacity(t).mt(px(dy * (1.0 - t))),
    )
}

fn lerp_color(a: Hsla, b: Hsla, t: f32) -> Hsla {
    let (a, b) = (Rgba::from(a), Rgba::from(b));
    Rgba { r: a.r + (b.r - a.r) * t, g: a.g + (b.g - a.g) * t, b: a.b + (b.b - a.b) * t, a: a.a + (b.a - a.a) * t }.into()
}

static TOGGLES: Mutex<Option<HashMap<String, u64>>> = Mutex::new(None);

fn toggle_epoch(key: &str) -> u64 {
    TOGGLES.lock().ok().and_then(|g| g.as_ref().and_then(|m| m.get(key).copied())).unwrap_or(0)
}

fn bump_toggle(key: &str) {
    if let Ok(mut g) = TOGGLES.lock() {
        *g.get_or_insert_with(HashMap::new).entry(key.to_string()).or_insert(0) += 1;
    }
}

/// Indeterminate progress bar shown at the top of the main card while a job runs.
pub fn progress_bar(ui: &Ui) -> impl IntoElement {
    let p = ui.p;
    div().relative().w_full().h(px(3.)).rounded(px(2.)).overflow_hidden().bg(p.ln).child(
        div().absolute().top_0().bottom_0().w(relative(0.3)).rounded(px(2.)).bg(p.ac).with_animation(
            "progress-bar",
            Animation::new(Duration::from_millis(1100)).repeat().with_easing(gpui::ease_in_out),
            |el, t| el.left(relative(-0.3 + 1.3 * t)),
        ),
    )
}

/// Small rotating-dots style spinner: three dots pulsing in sequence.
pub fn spinner(ui: &Ui, id: &'static str) -> impl IntoElement {
    let p = ui.p;
    let dot = |i: usize| {
        div().w(px(7.)).h(px(7.)).rounded_full().bg(p.ac).with_animation(
            ElementId::from((id, i)),
            Animation::new(Duration::from_millis(900)).repeat(),
            move |el, t| {
                let phase = (t + 1.0 - i as f32 * 0.18) % 1.0;
                el.opacity(0.25 + 0.75 * (1.0 - (phase * 2.0 - 1.0).abs()))
            },
        )
    };
    div().flex().flex_row().gap(px(4.)).items_center().child(dot(0)).child(dot(1)).child(dot(2))
}

/// Per-frame rendering context.
#[derive(Clone, Copy)]
pub struct Ui {
    pub p: Palette,
    pub lang: Lang,
    pub rtl: bool,
    pub busy: bool,
    pub vw: Pixels,
    pub vh: Pixels,
    /// Width available inside the main card (for grids).
    pub content_w: Pixels,
}

impl Ui {
    pub fn t(&self, key: &str) -> SharedString {
        i18n::tr(self.lang, key).into()
    }
    pub fn f(&self, key: &str, args: &[(&str, String)]) -> String {
        i18n::fmt(self.lang, key, args)
    }
    pub fn n(&self, n: usize) -> String {
        i18n::num(self.lang, n)
    }
    /// `true` at or above the given viewport width (CSS `min-width` media queries).
    pub fn wide(&self, w: f32) -> bool {
        self.vw >= px(w)
    }
    /// Text as an element. On backends without bidi support, Persian/Arabic text is shaped and
    /// reordered by the app (see `crate::bidi`); everywhere else it is a plain string.
    pub fn txt(&self, s: impl Into<SharedString>) -> AnyElement {
        let s: SharedString = s.into();
        if crate::bidi::active() && crate::bidi::has_rtl(&s) {
            crate::ui::bidi_text::BidiText::new(s).into_any_element()
        } else {
            s.into_any_element()
        }
    }
    /// Like [`Ui::txt`] but never wraps (buttons, tabs, pills, short labels).
    pub fn txt_nw(&self, s: impl Into<SharedString>) -> AnyElement {
        let s: SharedString = s.into();
        if crate::bidi::active() && crate::bidi::has_rtl(&s) {
            crate::ui::bidi_text::BidiText::new(s).nowrap().into_any_element()
        } else {
            s.into_any_element()
        }
    }
    /// Pushes a flex-row child to the far end (right in LTR, left in RTL).
    pub fn push_end<E: Styled>(&self, d: E) -> E {
        if self.rtl { d.mr_auto() } else { d.ml_auto() }
    }
    /// A flex row that mirrors in right-to-left languages.
    pub fn row(&self) -> Div {
        let d = div().flex();
        if self.rtl { d.flex_row_reverse() } else { d.flex_row() }
    }
    /// Text alignment that follows the reading direction.
    pub fn align(&self, d: Div) -> Div {
        if self.rtl { d.text_right() } else { d.text_left() }
    }
}

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum BtnKind {
    Normal,
    Primary,
    Text,
}

pub fn btn(ui: &Ui, id: impl Into<ElementId>, label: impl Into<SharedString>, kind: BtnKind, small: bool) -> Stateful<Div> {
    let p = ui.p;
    let (bg, border, fg): (Hsla, Hsla, Hsla) = match kind {
        BtnKind::Normal => (p.sf, p.ln, p.tx),
        BtnKind::Primary => (p.ac, p.ac, p.ai),
        BtnKind::Text => (transparent_black(), transparent_black(), p.ac),
    };
    let (h, padx, fs) = match (kind, small) {
        (BtnKind::Text, _) => (36., 8., 14.),
        (_, true) => (40., 12., 14.),
        _ => (44., 18., 15.),
    };
    let mut d = div()
        .id(id.into())
        .flex()
        .items_center()
        .justify_center()
        .flex_none()
        .min_h(px(h))
        .px(px(padx))
        .rounded(px(10.))
        .border_1()
        .border_color(border)
        .bg(bg)
        .text_color(fg)
        .text_size(px(fs))
        .font_weight(FontWeight::SEMIBOLD)
        .cursor_pointer()
        .active(|s| s.opacity(0.78))
        .child(ui.txt_nw(label));
    if kind != BtnKind::Text {
        let ac = p.ac;
        d = d.hover(move |s| s.border_color(ac));
    }
    if ui.busy {
        d = d.opacity(0.6);
    }
    d
}

pub fn lb(ui: &Ui, text: impl Into<SharedString>) -> Div {
    div().text_size(px(14.)).font_weight(FontWeight::SEMIBOLD).text_color(ui.p.tx).child(ui.txt_nw(text))
}

pub fn hint(ui: &Ui, text: impl Into<SharedString>) -> Div {
    ui.align(div().w_full().mt(px(8.)).text_size(px(13.)).text_color(ui.p.mu).child(ui.txt(text)))
}

pub fn hint_warn(ui: &Ui, text: impl Into<SharedString>) -> Div {
    ui.align(div().w_full().mt(px(8.)).text_size(px(13.)).text_color(ui.p.er).child(ui.txt(text)))
}

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum PillKind {
    Normal,
    On,
    Bad,
}

pub fn pill(ui: &Ui, text: impl Into<SharedString>, kind: PillKind) -> Div {
    let p = ui.p;
    let c = match kind {
        PillKind::Normal => p.mu,
        PillKind::On => p.ok,
        PillKind::Bad => p.er,
    };
    let b = if kind == PillKind::Normal { p.ln } else { c };
    div()
        .flex_none()
        .px(px(10.))
        .py(px(2.))
        .rounded(px(99.))
        .border_1()
        .border_color(b)
        .text_color(c)
        .text_size(px(12.))
        .font_weight(FontWeight::SEMIBOLD)
        .child(ui.txt_nw(text))
}

pub fn card(ui: &Ui) -> Div {
    div().w_full().bg(ui.p.fd).border_1().border_color(ui.p.ln).rounded(px(14.)).p(px(14.))
}

/// `.seg`: segmented control container.
pub fn seg(ui: &Ui) -> Div {
    ui.row().gap(px(4.)).p(px(4.)).bg(ui.p.fd).border_1().border_color(ui.p.ln).rounded(px(12.)).flex_none().max_w_full()
}

/// `.seg [role=tab]`; `small` is the monospace caption (e.g. "AES-256").
pub fn seg_tab(ui: &Ui, id: impl Into<ElementId>, label: impl Into<SharedString>, small: Option<&str>, selected: bool, stacked: bool) -> Stateful<Div> {
    let p = ui.p;
    let mut d = div()
        .id(id.into())
        .flex()
        .items_center()
        .justify_center()
        .min_h(px(44.))
        .px(px(if stacked { 4. } else { 16. }))
        .py(px(8.))
        .rounded(px(9.))
        .cursor_pointer()
        .text_size(px(15.))
        .font_weight(FontWeight::SEMIBOLD)
        .text_color(if selected { p.ai } else { p.mu });
    if selected {
        d = d.bg(p.ac);
    }
    d = if stacked { d.flex_col().flex_1() } else { d.gap(px(8.)) };
    d = d.child(ui.txt_nw(label));
    if let Some(s) = small {
        d = d.child(div().text_size(px(if stacked { 11. } else { 12. })).font_weight(FontWeight::MEDIUM).font(crate::theme::mono_font()).child(s.to_string()));
    }
    d
}

/// `.sw`: switch with a bold title and a description. The knob and track animate when toggled.
pub fn switch(ui: &Ui, id: impl Into<ElementId>, on: bool, title: impl Into<SharedString>, desc: impl Into<SharedString>) -> Stateful<Div> {
    let p = ui.p;
    let id: ElementId = id.into();
    let key = id.to_string();
    let epoch = toggle_epoch(&key);
    let rtl = ui.rtl;
    // `t` = how far the switch has travelled towards its current state (1 = settled).
    let build = move |t: f32| {
        let frac_on = if on { t } else { 1.0 - t };
        let pos = if rtl { 1.0 - frac_on } else { frac_on };
        let knob = div().absolute().top(px(3.)).left(px(3. + 18. * pos)).w(px(20.)).h(px(20.)).rounded_full().bg(gpui::white());
        div().relative().flex_none().w(px(44.)).h(px(26.)).rounded(px(99.)).bg(lerp_color(p.tr, p.ac, frac_on)).child(knob)
    };
    let track = if epoch == 0 {
        build(1.0).into_any_element()
    } else {
        build(1.0)
            .with_animation(
                ElementId::from((SharedString::from(key.clone()), epoch as usize)),
                Animation::new(Duration::from_millis(170)).with_easing(gpui::ease_in_out),
                move |_, t| build(t),
            )
            .into_any_element()
    };
    ui.row()
        .id(id)
        .gap(px(10.))
        .items_center()
        .cursor_pointer()
        .on_click(move |_, _, _| bump_toggle(&key))
        .child(track)
        .child(
            div()
                .flex()
                .flex_col()
                .text_size(px(13.))
                .text_color(p.mu)
                .line_height(px(17.))
                .child(div().text_size(px(14.)).text_color(p.tx).font_weight(FontWeight::SEMIBOLD).child(ui.txt_nw(title)))
                .child(ui.txt(desc)),
        )
}

/// `.dzn` drop zone.
pub fn dropzone(ui: &Ui, id: impl Into<ElementId>, title: impl Into<SharedString>, sub: impl Into<SharedString>) -> Stateful<Div> {
    let p = ui.p;
    let (ln, ac) = (p.ln, p.ac);
    div()
        .id(id.into())
        .mt(px(10.))
        .w_full()
        .flex()
        .flex_col()
        .items_center()
        .py(px(22.))
        .px(px(14.))
        .border_2()
        .border_dashed()
        .border_color(ln)
        .rounded(px(14.))
        .cursor_pointer()
        .text_size(px(14.))
        .text_color(p.mu)
        .hover(move |s| s.border_color(ac))
        .child(div().text_size(px(15.)).text_color(p.tx).font_weight(FontWeight::SEMIBOLD).child(ui.txt(title)))
        .child(ui.txt(sub))
}

/// Centered modal with a dimmed backdrop (`dialog::backdrop`).
pub fn modal(ui: &Ui, width: f32, content: impl IntoElement, bottom_sheet: bool) -> AnyElement {
    let p = ui.p;
    let panel = div()
        .id("modal-panel")
        .active(|s| s)
        .occlude()
        .flex()
        .flex_col()
        .gap(px(8.))
        .w(px(width))
        .max_w_full()
        .max_h(ui.vh * 0.92)
        .overflow_y_scroll()
        .bg(p.sf)
        .border_1()
        .border_color(p.ln)
        .p(px(18.))
        .text_color(p.tx)
        .child(content);
    let panel = if bottom_sheet { panel.rounded_t(px(20.)) } else { panel.rounded(px(16.)) };
    let mut backdrop = div().absolute().inset_0().occlude().bg(gpui::rgba(0x0000008c)).flex().justify_center().px(px(8.));
    backdrop = if bottom_sheet { backdrop.items_end() } else { backdrop.items_center() };
    let panel = panel.with_animation(
        "modal-panel-in",
        Animation::new(Duration::from_millis(240)).with_easing(gpui::ease_out_quint()),
        move |el, t| el.opacity(t).mt(px(if bottom_sheet { 60.0 } else { 18.0 } * (1.0 - t))),
    );
    backdrop
        .child(panel)
        .with_animation("modal-backdrop-in", Animation::new(Duration::from_millis(180)).with_easing(gpui::ease_out_quint()), |el, t| el.opacity(t))
        .into_any_element()
}

/// Renders text containing `<b>..</b>` spans (used by the file-format hint).
pub fn rich_text(text: &str) -> gpui::StyledText {
    let mut plain = String::new();
    let mut spans = Vec::new();
    let mut rest = text;
    while let Some(i) = rest.find("<b>") {
        plain.push_str(&rest[..i]);
        let after = &rest[i + 3..];
        let end = after.find("</b>").unwrap_or(after.len());
        let start = plain.len();
        plain.push_str(&after[..end]);
        spans.push((
            start..plain.len(),
            gpui::HighlightStyle { font_weight: Some(FontWeight::BOLD), ..Default::default() },
        ));
        rest = after.get(end + 4..).unwrap_or("");
    }
    plain.push_str(rest);
    gpui::StyledText::new(plain).with_highlights(spans)
}
