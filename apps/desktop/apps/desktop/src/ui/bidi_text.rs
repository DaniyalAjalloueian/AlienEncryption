//! Right-to-left aware text drawing for backends without bidi support (see `crate::bidi`).

use crate::bidi::{self, Base, Edge, Visual};
use gpui::{
    point, px, size, App, AvailableSpace, Bounds, Element, ElementId, GlobalElementId, Hsla, InspectorElementId,
    IntoElement, LayoutId, Pixels, Point, ShapedLine, SharedString, Style, TextRun, Window,
};
use std::ops::Range;

/// One drawn row: a (wrapped) piece of a logical line, already shaped and reordered.
pub struct RLine {
    /// Logical byte range in the full text.
    pub range: Range<usize>,
    /// Last row of its logical line (the caret may sit at its very end).
    pub para_end: bool,
    pub vis: Visual,
    pub shaped: ShapedLine,
    pub x: Pixels,
    pub y: Pixels,
    /// Byte offset (relative to `range.start`) of each logical char, plus the length.
    pub char_byte: Vec<usize>,
    /// x of each visual unit boundary relative to the row start (`units + 1` entries). Measured per
    /// unit, so caret and selection do not depend on how a backend numbers its glyph clusters.
    pub xs: Vec<Pixels>,
}

pub struct RtlLayout {
    pub lines: Vec<RLine>,
    pub lh: Pixels,
    pub height: Pixels,
    pub width: Pixels,
}

pub struct Style4 {
    pub font: gpui::Font,
    pub size: Pixels,
    pub lh: Pixels,
    pub color: Hsla,
}

/// The app-shaped Arabic text is drawn with the bundled font first (it owns every presentation form),
/// falling back to the regular UI font for Latin letters and digits.
pub fn arabic_font(f: &gpui::Font) -> gpui::Font {
    let mut out = f.clone();
    let mut fallbacks = vec![f.family.to_string()];
    if let Some(fb) = &f.fallbacks {
        fallbacks.extend(fb.fallback_list().iter().cloned());
    }
    out.family = "Alien Arabic".into();
    out.fallbacks = Some(gpui::FontFallbacks::from_fonts(fallbacks));
    out
}

/// Shapes `text` for drawing. `wrap` wraps at that width; `align_w` is the box width used to right-align RTL rows.
pub fn build(text: &str, st: &Style4, wrap: Option<Pixels>, align_w: Pixels, window: &mut Window) -> RtlLayout {
    let pre = bidi::prefix();
    let font = arabic_font(&st.font);
    let run = |len: usize| TextRun { len, font: font.clone(), color: st.color, background_color: None, underline: None, strikethrough: None };
    let mut lines: Vec<RLine> = Vec::new();
    let mut y = px(0.);
    let mut base = 0usize;
    let paras: Vec<&str> = text.split('\n').collect();
    for (pi, para) in paras.iter().enumerate() {
        let para_rtl = bidi::para_is_rtl(para);
        let pbase = if para_rtl { Base::Rtl } else { Base::Ltr };
        let chunks: Vec<Range<usize>> = match wrap {
            Some(w) => {
                let mut measure = |s: &str| -> f32 {
                    let v = bidi::visualize(s, Base::Auto);
                    let t = format!("{pre}{}", v.text);
                    f32::from(window.text_system().layout_line(&t, st.size, &[run(t.len())], None).width)
                };
                bidi::wrap(para, f32::from(w), &mut measure)
            }
            None => vec![0..para.len()],
        };
        let last = chunks.len() - 1;
        for (ci, r) in chunks.into_iter().enumerate() {
            let chunk = &para[r.clone()];
            let vis = bidi::visualize(chunk, pbase);
            let shown: SharedString = format!("{pre}{}", vis.text).into();
            let shaped = window.text_system().shape_line(shown.clone(), st.size, &[run(shown.len())], None);
            let x = if para_rtl { (align_w - shaped.width).max(px(0.)) } else { px(0.) };
            let mut char_byte: Vec<usize> = chunk.char_indices().map(|(i, _)| i).collect();
            char_byte.push(chunk.len());
            let mut xs = vec![px(0.)];
            for k in 0..vis.units.len() {
                let u = &vis.text[vis.vbyte[k]..vis.vbyte[k + 1]];
                let w = window.text_system().layout_line(u, st.size, &[run(u.len())], None).width;
                xs.push(*xs.last().unwrap() + w);
            }
            let total = *xs.last().unwrap();
            if total > px(0.) && (total - shaped.width).abs() > px(0.01) {
                let k = shaped.width / total;
                xs.iter_mut().for_each(|x| *x = *x * k);
            }
            lines.push(RLine { range: base + r.start..base + r.end, para_end: ci == last, vis, shaped, x, y, char_byte, xs });
            y += st.lh;
        }
        base += para.len() + 1;
        let _ = pi;
    }
    let width = lines.iter().map(|l| l.shaped.width).fold(px(0.), |a, b| a.max(b));
    RtlLayout { lines, lh: st.lh, height: y.max(st.lh), width }
}

impl RtlLayout {
    fn line_for(&self, off: usize) -> usize {
        for (i, l) in self.lines.iter().enumerate() {
            if off >= l.range.start && (off < l.range.end || (off == l.range.end && l.para_end)) {
                return i;
            }
        }
        self.lines.len().saturating_sub(1)
    }

    pub fn line_is_rtl(&self, off: usize) -> bool {
        self.lines.get(self.line_for(off)).map(|l| l.vis.base_rtl).unwrap_or(false)
    }

    fn x_of(&self, l: &RLine, boundary: usize) -> Pixels {
        l.x + l.xs.get(boundary).copied().unwrap_or(l.shaped.width)
    }

    /// Caret position for a logical byte offset, relative to the text origin.
    pub fn pos(&self, off: usize) -> Point<Pixels> {
        let Some(l) = self.lines.get(self.line_for(off)) else { return point(px(0.), px(0.)) };
        let local = off.saturating_sub(l.range.start);
        let ci = l.char_byte.iter().position(|b| *b >= local).unwrap_or(l.vis.nchars).min(l.vis.nchars);
        let (u, edge) = l.vis.caret_at(ci);
        point(self.x_of(l, if edge == Edge::Left { u } else { u + 1 }), l.y)
    }

    /// Logical byte offset closest to `p` (relative to the text origin).
    pub fn index(&self, p: Point<Pixels>) -> usize {
        if self.lines.is_empty() || p.y < px(0.) {
            return 0;
        }
        let k = ((p.y / self.lh).floor() as usize).min(self.lines.len() - 1);
        let l = &self.lines[k];
        let x = p.x - l.x;
        let vb = l
            .xs
            .iter()
            .enumerate()
            .min_by(|a, b| (*a.1 - x).abs().partial_cmp(&(*b.1 - x).abs()).unwrap_or(std::cmp::Ordering::Equal))
            .map(|(i, _)| i)
            .unwrap_or(0);
        let ci = l.vis.log_for_boundary(vb).min(l.vis.nchars);
        l.range.start + l.char_byte[ci]
    }

    /// Highlight rectangles for a logical byte range.
    pub fn selection_rects(&self, range: Range<usize>) -> Vec<(Point<Pixels>, Pixels)> {
        let mut out = Vec::new();
        for l in &self.lines {
            let a = range.start.max(l.range.start);
            let b = range.end.min(l.range.end);
            if a >= b {
                continue;
            }
            let ca = l.char_byte.iter().position(|x| *x >= a - l.range.start).unwrap_or(0);
            let cb = l.char_byte.iter().position(|x| *x >= b - l.range.start).unwrap_or(l.vis.nchars);
            let mut marked = vec![false; l.vis.units.len()];
            for j in ca..cb.min(l.vis.nchars) {
                marked[l.vis.vis_of_log[j]] = true;
            }
            let mut v = 0;
            while v < marked.len() {
                if marked[v] {
                    let s = v;
                    while v < marked.len() && marked[v] {
                        v += 1;
                    }
                    let (x0, x1) = (self.x_of(l, s), self.x_of(l, v));
                    out.push((point(x0, l.y), x1 - x0));
                } else {
                    v += 1;
                }
            }
        }
        out
    }

    pub fn paint(&self, origin: Point<Pixels>, window: &mut Window, cx: &mut App) {
        for l in &self.lines {
            let _ = l.shaped.paint(point(origin.x + l.x, origin.y + l.y), self.lh, window, cx);
        }
    }
}

/// Static RTL-aware text (labels, hints). Wraps to the width it is finally given and right-aligns RTL paragraphs.
///
/// The layout engine measures an element several times (min-content, max-content, definite widths), so
/// `request_layout` only reports sizes; the rows themselves are built in `paint` from the real width.
pub struct BidiText {
    text: SharedString,
    nowrap: bool,
    style: Option<Style4>,
}

impl BidiText {
    pub fn new(text: impl Into<SharedString>) -> Self {
        BidiText { text: text.into(), nowrap: false, style: None }
    }
    /// Never wrap (buttons, tabs, pills, short labels).
    pub fn nowrap(mut self) -> Self {
        self.nowrap = true;
        self
    }
}

impl IntoElement for BidiText {
    type Element = Self;
    fn into_element(self) -> Self::Element {
        self
    }
}

impl Element for BidiText {
    type RequestLayoutState = ();
    type PrepaintState = ();

    fn id(&self) -> Option<ElementId> {
        None
    }
    fn source_location(&self) -> Option<&'static core::panic::Location<'static>> {
        None
    }

    fn request_layout(&mut self, _: Option<&GlobalElementId>, _: Option<&InspectorElementId>, window: &mut Window, _: &mut App) -> (LayoutId, ()) {
        let ts = window.text_style();
        let rem = window.rem_size();
        let st = Style4 { font: ts.font(), size: ts.font_size.to_pixels(rem), lh: ts.line_height_in_pixels(rem), color: ts.color };
        self.style = Some(Style4 { font: st.font.clone(), ..st });
        let st = self.style.as_ref().map(|s| Style4 { font: s.font.clone(), size: s.size, lh: s.lh, color: s.color }).unwrap();
        let (text, nowrap) = (self.text.clone(), self.nowrap);
        let id = window.request_measured_layout(Style::default(), move |known, avail, window, _| {
            let natural = build(&text, &st, None, px(100000.), window);
            if nowrap {
                return size(known.width.unwrap_or(natural.width), natural.height);
            }
            let width = match (known.width, avail.width) {
                (Some(w), _) => w,
                (None, AvailableSpace::Definite(w)) => natural.width.min(w),
                (None, AvailableSpace::MinContent) => {
                    let mut m = px(0.);
                    for w in text.split_whitespace() {
                        m = m.max(build(w, &st, None, px(100000.), window).width);
                    }
                    m
                }
                (None, AvailableSpace::MaxContent) => natural.width,
            };
            let height = if natural.width > width + px(1.5) { build(&text, &st, Some(width), width, window).height } else { natural.height };
            size(width, height)
        });
        (id, ())
    }

    fn prepaint(&mut self, _: Option<&GlobalElementId>, _: Option<&InspectorElementId>, _: Bounds<Pixels>, _: &mut (), _: &mut Window, _: &mut App) {}

    fn paint(&mut self, _: Option<&GlobalElementId>, _: Option<&InspectorElementId>, bounds: Bounds<Pixels>, _: &mut (), _: &mut (), window: &mut Window, cx: &mut App) {
        let Some(st) = self.style.as_ref() else { return };
        let w = bounds.size.width;
        let natural = build(&self.text, st, None, px(100000.), window);
        let layout = if !self.nowrap && natural.width > w + px(1.5) { build(&self.text, st, Some(w), w, window) } else { build(&self.text, st, None, w, window) };
        layout.paint(bounds.origin, window, cx);
    }
}
