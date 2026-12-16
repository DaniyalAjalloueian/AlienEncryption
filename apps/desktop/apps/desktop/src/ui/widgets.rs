//! Visual building blocks that mirror the web app's CSS classes
//! (`.btn .seg .sw .pill .hint .card .fi .dzn dialog`).

use crate::i18n::{self, Lang};
use crate::theme::Palette;
use gpui::{
    div, prelude::*, px, transparent_black, ElementId, FontWeight, Hsla, Pixels, SharedString, Stateful, Div, AnyElement,
};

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
        .child(label.into());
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
    div().text_size(px(14.)).font_weight(FontWeight::SEMIBOLD).text_color(ui.p.tx).child(text.into())
}

pub fn hint(ui: &Ui, text: impl Into<SharedString>) -> Div {
    ui.align(div().w_full().mt(px(8.)).text_size(px(13.)).text_color(ui.p.mu).child(text.into()))
}

pub fn hint_warn(ui: &Ui, text: impl Into<SharedString>) -> Div {
    ui.align(div().w_full().mt(px(8.)).text_size(px(13.)).text_color(ui.p.er).child(text.into()))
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
        .child(text.into())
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
    d = d.child(label.into());
    if let Some(s) = small {
        d = d.child(div().text_size(px(if stacked { 11. } else { 12. })).font_weight(FontWeight::MEDIUM).font(crate::theme::mono_font()).child(s.to_string()));
    }
    d
}

/// `.sw`: switch with a bold title and a description.
pub fn switch(ui: &Ui, id: impl Into<ElementId>, on: bool, title: impl Into<SharedString>, desc: impl Into<SharedString>) -> Stateful<Div> {
    let p = ui.p;
    let knob = div().absolute().top(px(3.)).w(px(20.)).h(px(20.)).rounded_full().bg(gpui::white());
    let knob = if on != ui.rtl { knob.right(px(3.)) } else { knob.left(px(3.)) };
    let track = div().relative().flex_none().w(px(44.)).h(px(26.)).rounded(px(99.)).bg(if on { p.ac } else { p.tr }).child(knob);
    ui.row()
        .id(id.into())
        .gap(px(10.))
        .items_center()
        .cursor_pointer()
        .child(track)
        .child(
            div()
                .flex()
                .flex_col()
                .text_size(px(13.))
                .text_color(p.mu)
                .line_height(px(17.))
                .child(div().text_size(px(14.)).text_color(p.tx).font_weight(FontWeight::SEMIBOLD).child(title.into()))
                .child(desc.into()),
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
        .child(div().text_size(px(15.)).text_color(p.tx).font_weight(FontWeight::SEMIBOLD).child(title.into()))
        .child(sub.into())
}

/// Centered modal with a dimmed backdrop (`dialog::backdrop`).
pub fn modal(ui: &Ui, width: f32, content: impl IntoElement, bottom_sheet: bool) -> AnyElement {
    let p = ui.p;
    let panel = div()
        .id("modal-panel")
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
    backdrop.child(panel).into_any_element()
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
