//! A text editor control for GPUI: single-line, password-masked, or wrapped multi-line, with
//! selection, clipboard, IME and scrolling. GPUI ships no text input, so this is the app's own.

use crate::theme::Palette;
use crate::ui::bidi_text::{self, RtlLayout, Style4};
use gpui::{
    actions, div, fill, point, prelude::*, px, relative, size, App, AvailableSpace, Bounds, ClipboardItem,
    Context, CursorStyle, ElementId, ElementInputHandler, Entity, EntityInputHandler, EventEmitter, FocusHandle,
    Focusable, Font, GlobalElementId, Hsla, InspectorElementId, IntoElement, LayoutId, MouseButton, MouseDownEvent,
    MouseMoveEvent, MouseUpEvent, Pixels, Point, Render, ScrollHandle, SharedString, Style, TextAlign, TextRun,
    UTF16Selection, UnderlineStyle, Window, WrappedLine,
};
use smallvec::SmallVec;
use std::cell::RefCell;
use std::ops::Range;
use std::rc::Rc;
use unicode_segmentation::UnicodeSegmentation;

actions!(
    text_field,
    [
        MoveLeft, MoveRight, MoveUp, MoveDown, SelectLeft, SelectRight, SelectUp, SelectDown, WordLeft, WordRight,
        SelectWordLeft, SelectWordRight, Home, End, DocStart, DocEnd, SelectHome, SelectEnd, SelectAll, Backspace,
        Delete, BackspaceWord, DeleteWord, Enter, CtrlEnter, CtrlShiftEnter, Paste, Copy, Cut
    ]
);

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Mask {
    None,
    /// Always shown as bullets (password inputs).
    Always,
    /// Bullets unless focused or revealed (the private-key box: the web version blurs it).
    UntilFocus,
}

#[derive(Clone, Debug)]
pub enum FieldEvent {
    /// The user changed the text.
    Changed,
    /// Enter pressed in a single-line field.
    Submit,
    /// Ctrl/Cmd+Enter (`true` when Shift is also held).
    CtrlEnter(bool),
}

#[derive(Clone)]
pub struct FieldOptions {
    pub multiline: bool,
    pub readonly: bool,
    pub mask: Mask,
    pub placeholder: SharedString,
    pub font: Font,
    pub font_size: Pixels,
    pub line_height: Pixels,
    /// Fixed outer height (multi-line); `None` grows with the content.
    pub height: Option<Pixels>,
    pub text_color: Option<Hsla>,
    /// Border color when not focused (the result box uses the accent-2 color).
    pub border: Option<Hsla>,
    pub rtl: bool,
}

impl FieldOptions {
    pub fn single(font: Font) -> Self {
        FieldOptions {
            multiline: false,
            readonly: false,
            mask: Mask::None,
            placeholder: SharedString::default(),
            font,
            font_size: px(16.),
            line_height: px(24.),
            height: None,
            text_color: None,
            border: None,
            rtl: false,
        }
    }
    pub fn multi(font: Font, height: Pixels) -> Self {
        FieldOptions { multiline: true, height: Some(height), ..Self::single(font) }
    }
}

/// Result of shaping the (display) text at the current width.
pub struct Shaped {
    lines: SmallVec<[WrappedLine; 1]>,
    /// Byte offset (in display text) at which each line starts.
    starts: Vec<usize>,
    ys: Vec<Pixels>,
    line_height: Pixels,
    pub height: Pixels,
    /// Set when the app shapes/reorders right-to-left text itself (see `crate::bidi`).
    rtl: Option<RtlLayout>,
}

impl Shaped {
    fn line_for(&self, offset: usize) -> usize {
        for (i, l) in self.lines.iter().enumerate() {
            if offset <= self.starts[i] + l.len() {
                return i;
            }
        }
        self.lines.len().saturating_sub(1)
    }

    /// Position of a display-text offset relative to the text origin.
    fn pos(&self, offset: usize) -> Point<Pixels> {
        if let Some(r) = &self.rtl {
            return r.pos(offset);
        }
        if self.lines.is_empty() {
            return point(px(0.), px(0.));
        }
        let i = self.line_for(offset);
        let local = offset.saturating_sub(self.starts[i]).min(self.lines[i].len());
        let p = self.lines[i].position_for_index(local, self.line_height).unwrap_or_default();
        point(p.x, self.ys[i] + p.y)
    }

    /// Display-text offset closest to a point relative to the text origin.
    fn index(&self, p: Point<Pixels>) -> usize {
        if let Some(r) = &self.rtl {
            return r.index(p);
        }
        if self.lines.is_empty() {
            return 0;
        }
        if p.y < px(0.) {
            return 0;
        }
        let mut i = self.lines.len() - 1;
        for (k, y) in self.ys.iter().enumerate() {
            let h = self.lines[k].size(self.line_height).height;
            if p.y < *y + h {
                i = k;
                break;
            }
        }
        let local = point(p.x, p.y - self.ys[i]);
        let idx = match self.lines[i].closest_index_for_position(local, self.line_height) {
            Ok(v) | Err(v) => v,
        };
        self.starts[i] + idx.min(self.lines[i].len())
    }

    /// Highlight rectangles (relative to the text origin) for a display range.
    fn selection_rects(&self, range: Range<usize>, width: Pixels) -> Vec<(Point<Pixels>, Pixels)> {
        if let Some(r) = &self.rtl {
            return r.selection_rects(range);
        }
        let mut out = Vec::new();
        for (i, l) in self.lines.iter().enumerate() {
            let (ls, le) = (self.starts[i], self.starts[i] + l.len());
            let a = range.start.max(ls);
            let b = range.end.min(le);
            let spans_newline = range.end > le && range.start <= le;
            if a > b || (a == b && !spans_newline) {
                continue;
            }
            let pa = self.lines[i].position_for_index(a - ls, self.line_height).unwrap_or_default();
            let pb = self.lines[i].position_for_index(b - ls, self.line_height).unwrap_or_default();
            let rows = ((pb.y - pa.y) / self.line_height).round() as i32;
            let nl = if spans_newline { px(6.) } else { px(0.) };
            if rows <= 0 {
                out.push((point(pa.x, self.ys[i] + pa.y), (pb.x - pa.x) + nl));
            } else {
                out.push((point(pa.x, self.ys[i] + pa.y), width - pa.x));
                for r in 1..rows {
                    out.push((point(px(0.), self.ys[i] + pa.y + self.line_height * r as f32), width));
                }
                out.push((point(px(0.), self.ys[i] + pb.y), pb.x + nl));
            }
        }
        out
    }
}

pub struct TextField {
    id: usize,
    focus: FocusHandle,
    content: String,
    selected: Range<usize>,
    reversed: bool,
    marked: Option<Range<usize>>,
    pub opts: FieldOptions,
    pub revealed: bool,
    palette: Palette,
    shaped: Rc<RefCell<Option<Shaped>>>,
    last_bounds: Option<Bounds<Pixels>>,
    scroll: ScrollHandle,
    h_scroll: Pixels,
    goal_x: Option<Pixels>,
    scroll_to_cursor: bool,
    selecting: bool,
}

impl EventEmitter<FieldEvent> for TextField {}

impl Focusable for TextField {
    fn focus_handle(&self, _: &App) -> FocusHandle {
        self.focus.clone()
    }
}

fn next_id() -> usize {
    use std::sync::atomic::{AtomicUsize, Ordering};
    static N: AtomicUsize = AtomicUsize::new(1);
    N.fetch_add(1, Ordering::Relaxed)
}

impl TextField {
    pub fn new(opts: FieldOptions, palette: Palette, cx: &mut Context<Self>) -> Self {
        TextField {
            id: next_id(),
            focus: cx.focus_handle(),
            content: String::new(),
            selected: 0..0,
            reversed: false,
            marked: None,
            opts,
            revealed: false,
            palette,
            shaped: Rc::new(RefCell::new(None)),
            last_bounds: None,
            scroll: ScrollHandle::new(),
            h_scroll: px(0.),
            goal_x: None,
            scroll_to_cursor: false,
            selecting: false,
        }
    }

    pub fn text(&self) -> &str {
        &self.content
    }

    /// Replaces the text without emitting `Changed` (programmatic update).
    pub fn set_text(&mut self, text: &str, cx: &mut Context<Self>) {
        self.content = if self.opts.multiline { text.to_string() } else { text.replace(['\r', '\n'], " ") };
        let n = self.content.len();
        self.selected = n..n;
        self.reversed = false;
        self.marked = None;
        self.scroll_to_cursor = false;
        self.h_scroll = px(0.);
        cx.notify();
    }

    pub fn set_palette(&mut self, p: Palette) {
        self.palette = p;
    }

    pub fn focus(&self, window: &mut Window) {
        window.focus(&self.focus);
    }

    fn masked(&self, focused: bool) -> bool {
        match self.opts.mask {
            Mask::None => false,
            Mask::Always => !self.revealed,
            Mask::UntilFocus => !self.revealed && !focused,
        }
    }

    // ---- offset helpers (actual text <-> displayed text) ----
    fn to_display(&self, off: usize, masked: bool) -> usize {
        if !masked {
            return off;
        }
        self.content[..off.min(self.content.len())].chars().map(|c| if c == '\n' { 1 } else { '•'.len_utf8() }).sum()
    }
    fn from_display(&self, d: usize, masked: bool) -> usize {
        if !masked {
            return d.min(self.content.len());
        }
        let (mut acc, mut real) = (0, 0);
        for c in self.content.chars() {
            let w = if c == '\n' { 1 } else { '•'.len_utf8() };
            if acc + w > d {
                break;
            }
            acc += w;
            real += c.len_utf8();
        }
        real
    }

    fn cursor(&self) -> usize {
        if self.reversed { self.selected.start } else { self.selected.end }
    }

    fn set_cursor(&mut self, off: usize, select: bool, cx: &mut Context<Self>) {
        let off = off.min(self.content.len());
        if select {
            let anchor = if self.reversed { self.selected.end } else { self.selected.start };
            if off < anchor {
                self.selected = off..anchor;
                self.reversed = true;
            } else {
                self.selected = anchor..off;
                self.reversed = false;
            }
        } else {
            self.selected = off..off;
            self.reversed = false;
        }
        self.scroll_to_cursor = true;
        cx.notify();
    }

    fn prev_boundary(&self, off: usize) -> usize {
        self.content.grapheme_indices(true).rev().find_map(|(i, _)| (i < off).then_some(i)).unwrap_or(0)
    }
    fn next_boundary(&self, off: usize) -> usize {
        self.content.grapheme_indices(true).find_map(|(i, _)| (i > off).then_some(i)).unwrap_or(self.content.len())
    }
    fn prev_word(&self, off: usize) -> usize {
        self.content.split_word_bound_indices().rev().find_map(|(i, w)| (i < off && !w.trim().is_empty()).then_some(i)).unwrap_or(0)
    }
    fn next_word(&self, off: usize) -> usize {
        self.content
            .split_word_bound_indices()
            .find_map(|(i, w)| (i + w.len() > off && !w.trim().is_empty()).then_some(i + w.len()))
            .unwrap_or(self.content.len())
    }
    fn line_start(&self, off: usize) -> usize {
        self.content[..off].rfind('\n').map(|i| i + 1).unwrap_or(0)
    }
    fn line_end(&self, off: usize) -> usize {
        self.content[off..].find('\n').map(|i| off + i).unwrap_or(self.content.len())
    }

    // ---- editing ----
    fn replace(&mut self, range: Range<usize>, text: &str, cx: &mut Context<Self>) {
        if self.opts.readonly {
            return;
        }
        let text: String = if self.opts.multiline { text.replace('\r', "") } else { text.replace(['\r', '\n'], " ") };
        self.content.replace_range(range.clone(), &text);
        let c = range.start + text.len();
        self.selected = c..c;
        self.reversed = false;
        self.marked = None;
        self.goal_x = None;
        self.scroll_to_cursor = true;
        cx.emit(FieldEvent::Changed);
        cx.notify();
    }

    fn move_vertical(&mut self, dir: i32, select: bool, cx: &mut Context<Self>) {
        let masked = self.masked(self.focus.is_focused_hint());
        let shaped = self.shaped.borrow();
        let Some(sh) = shaped.as_ref() else { return };
        let cur = self.to_display(self.cursor(), masked);
        let p = sh.pos(cur);
        let gx = self.goal_x.unwrap_or(p.x);
        let ty = p.y + sh.line_height * dir as f32 + sh.line_height / 2.;
        let idx = if ty < px(0.) {
            0
        } else if ty > sh.height {
            self.to_display(self.content.len(), masked)
        } else {
            sh.index(point(gx, ty))
        };
        drop(shaped);
        let off = self.from_display(idx, masked);
        self.set_cursor(off, select, cx);
        self.goal_x = Some(gx);
    }

    fn selected_text(&self) -> String {
        self.content[self.selected.clone()].to_string()
    }

    // ---- UTF-16 helpers for the platform IME ----
    fn offset_from_utf16(&self, off: usize) -> usize {
        let (mut u8o, mut u16c) = (0, 0);
        for ch in self.content.chars() {
            if u16c >= off {
                break;
            }
            u16c += ch.len_utf16();
            u8o += ch.len_utf8();
        }
        u8o
    }
    fn offset_to_utf16(&self, off: usize) -> usize {
        let (mut u16o, mut u8c) = (0, 0);
        for ch in self.content.chars() {
            if u8c >= off {
                break;
            }
            u8c += ch.len_utf8();
            u16o += ch.len_utf16();
        }
        u16o
    }
    fn range_to_utf16(&self, r: &Range<usize>) -> Range<usize> {
        self.offset_to_utf16(r.start)..self.offset_to_utf16(r.end)
    }
    fn range_from_utf16(&self, r: &Range<usize>) -> Range<usize> {
        self.offset_from_utf16(r.start)..self.offset_from_utf16(r.end)
    }

    // ---- actions ----
    fn move_to(&mut self, off: usize, select: bool, cx: &mut Context<Self>) {
        self.goal_x = None;
        self.set_cursor(off, select, cx);
    }
    fn left(&mut self, select: bool, cx: &mut Context<Self>) {
        if !select && !self.selected.is_empty() {
            return self.move_to(self.selected.start, false, cx);
        }
        self.move_to(self.prev_boundary(self.cursor()), select, cx)
    }
    fn right(&mut self, select: bool, cx: &mut Context<Self>) {
        if !select && !self.selected.is_empty() {
            return self.move_to(self.selected.end, false, cx);
        }
        self.move_to(self.next_boundary(self.cursor()), select, cx)
    }
    /// In a right-to-left line the Left arrow moves forward in the text.
    fn cursor_rtl(&self) -> bool {
        self.shaped.borrow().as_ref().and_then(|s| s.rtl.as_ref().map(|r| r.line_is_rtl(self.cursor()))).unwrap_or(false)
    }
    fn on_left(&mut self, _: &MoveLeft, _: &mut Window, cx: &mut Context<Self>) { if self.cursor_rtl() { self.right(false, cx) } else { self.left(false, cx) } }
    fn on_right(&mut self, _: &MoveRight, _: &mut Window, cx: &mut Context<Self>) { if self.cursor_rtl() { self.left(false, cx) } else { self.right(false, cx) } }
    fn on_sleft(&mut self, _: &SelectLeft, _: &mut Window, cx: &mut Context<Self>) { if self.cursor_rtl() { self.right(true, cx) } else { self.left(true, cx) } }
    fn on_sright(&mut self, _: &SelectRight, _: &mut Window, cx: &mut Context<Self>) { if self.cursor_rtl() { self.left(true, cx) } else { self.right(true, cx) } }
    fn on_up(&mut self, _: &MoveUp, _: &mut Window, cx: &mut Context<Self>) {
        if self.opts.multiline { self.move_vertical(-1, false, cx) } else { self.move_to(0, false, cx) }
    }
    fn on_down(&mut self, _: &MoveDown, _: &mut Window, cx: &mut Context<Self>) {
        if self.opts.multiline { self.move_vertical(1, false, cx) } else { self.move_to(self.content.len(), false, cx) }
    }
    fn on_sup(&mut self, _: &SelectUp, _: &mut Window, cx: &mut Context<Self>) {
        if self.opts.multiline { self.move_vertical(-1, true, cx) } else { self.move_to(0, true, cx) }
    }
    fn on_sdown(&mut self, _: &SelectDown, _: &mut Window, cx: &mut Context<Self>) {
        if self.opts.multiline { self.move_vertical(1, true, cx) } else { self.move_to(self.content.len(), true, cx) }
    }
    fn on_wleft(&mut self, _: &WordLeft, _: &mut Window, cx: &mut Context<Self>) { let o = if self.cursor_rtl() { self.next_word(self.cursor()) } else { self.prev_word(self.cursor()) }; self.move_to(o, false, cx) }
    fn on_wright(&mut self, _: &WordRight, _: &mut Window, cx: &mut Context<Self>) { let o = if self.cursor_rtl() { self.prev_word(self.cursor()) } else { self.next_word(self.cursor()) }; self.move_to(o, false, cx) }
    fn on_swleft(&mut self, _: &SelectWordLeft, _: &mut Window, cx: &mut Context<Self>) { let o = if self.cursor_rtl() { self.next_word(self.cursor()) } else { self.prev_word(self.cursor()) }; self.move_to(o, true, cx) }
    fn on_swright(&mut self, _: &SelectWordRight, _: &mut Window, cx: &mut Context<Self>) { let o = if self.cursor_rtl() { self.prev_word(self.cursor()) } else { self.next_word(self.cursor()) }; self.move_to(o, true, cx) }
    fn on_home(&mut self, _: &Home, _: &mut Window, cx: &mut Context<Self>) { self.move_to(self.line_start(self.cursor()), false, cx) }
    fn on_end(&mut self, _: &End, _: &mut Window, cx: &mut Context<Self>) { self.move_to(self.line_end(self.cursor()), false, cx) }
    fn on_shome(&mut self, _: &SelectHome, _: &mut Window, cx: &mut Context<Self>) { self.move_to(self.line_start(self.cursor()), true, cx) }
    fn on_send(&mut self, _: &SelectEnd, _: &mut Window, cx: &mut Context<Self>) { self.move_to(self.line_end(self.cursor()), true, cx) }
    fn on_docstart(&mut self, _: &DocStart, _: &mut Window, cx: &mut Context<Self>) { self.move_to(0, false, cx) }
    fn on_docend(&mut self, _: &DocEnd, _: &mut Window, cx: &mut Context<Self>) { self.move_to(self.content.len(), false, cx) }
    fn on_select_all(&mut self, _: &SelectAll, _: &mut Window, cx: &mut Context<Self>) {
        self.selected = 0..self.content.len();
        self.reversed = false;
        cx.notify();
    }
    fn on_backspace(&mut self, _: &Backspace, _: &mut Window, cx: &mut Context<Self>) {
        let r = if self.selected.is_empty() { self.prev_boundary(self.cursor())..self.cursor() } else { self.selected.clone() };
        if !r.is_empty() { self.replace(r, "", cx) }
    }
    fn on_delete(&mut self, _: &Delete, _: &mut Window, cx: &mut Context<Self>) {
        let r = if self.selected.is_empty() { self.cursor()..self.next_boundary(self.cursor()) } else { self.selected.clone() };
        if !r.is_empty() { self.replace(r, "", cx) }
    }
    fn on_backspace_word(&mut self, _: &BackspaceWord, _: &mut Window, cx: &mut Context<Self>) {
        let r = if self.selected.is_empty() { self.prev_word(self.cursor())..self.cursor() } else { self.selected.clone() };
        if !r.is_empty() { self.replace(r, "", cx) }
    }
    fn on_delete_word(&mut self, _: &DeleteWord, _: &mut Window, cx: &mut Context<Self>) {
        let r = if self.selected.is_empty() { self.cursor()..self.next_word(self.cursor()) } else { self.selected.clone() };
        if !r.is_empty() { self.replace(r, "", cx) }
    }
    fn on_enter(&mut self, _: &Enter, _: &mut Window, cx: &mut Context<Self>) {
        if self.opts.multiline {
            let r = self.selected.clone();
            self.replace(r, "\n", cx);
        } else {
            cx.emit(FieldEvent::Submit);
        }
    }
    fn on_ctrl_enter(&mut self, _: &CtrlEnter, _: &mut Window, cx: &mut Context<Self>) { cx.emit(FieldEvent::CtrlEnter(false)) }
    fn on_ctrl_shift_enter(&mut self, _: &CtrlShiftEnter, _: &mut Window, cx: &mut Context<Self>) { cx.emit(FieldEvent::CtrlEnter(true)) }
    fn on_paste(&mut self, _: &Paste, _: &mut Window, cx: &mut Context<Self>) {
        if let Some(t) = cx.read_from_clipboard().and_then(|i| i.text()) {
            let r = self.selected.clone();
            self.replace(r, &t, cx);
        }
    }
    fn on_copy(&mut self, _: &Copy, _: &mut Window, cx: &mut Context<Self>) {
        if !self.selected.is_empty() && self.opts.mask == Mask::None {
            cx.write_to_clipboard(ClipboardItem::new_string(self.selected_text()));
        }
    }
    fn on_cut(&mut self, _: &Cut, _: &mut Window, cx: &mut Context<Self>) {
        if !self.selected.is_empty() && self.opts.mask == Mask::None {
            cx.write_to_clipboard(ClipboardItem::new_string(self.selected_text()));
            let r = self.selected.clone();
            self.replace(r, "", cx);
        }
    }

    fn index_for_mouse(&self, pos: Point<Pixels>, masked: bool) -> usize {
        let Some(b) = self.last_bounds else { return self.cursor() };
        let guard = self.shaped.borrow();
        let Some(sh) = guard.as_ref() else { return self.cursor() };
        let local = point(pos.x - b.origin.x + if self.opts.multiline { px(0.) } else { self.h_scroll }, pos.y - b.origin.y);
        self.from_display(sh.index(local), masked)
    }

    fn on_mouse_down(&mut self, e: &MouseDownEvent, window: &mut Window, cx: &mut Context<Self>) {
        window.focus(&self.focus);
        let masked = self.masked(true);
        let idx = self.index_for_mouse(e.position, masked);
        self.selecting = true;
        self.goal_x = None;
        match e.click_count {
            2 => {
                let s = self.content.split_word_bound_indices().find(|(i, w)| *i <= idx && idx <= i + w.len()).map(|(i, w)| i..i + w.len());
                if let Some(r) = s {
                    self.selected = r;
                    self.reversed = false;
                    cx.notify();
                }
            }
            n if n >= 3 => {
                self.selected = self.line_start(idx)..self.line_end(idx);
                self.reversed = false;
                cx.notify();
            }
            _ => self.set_cursor(idx, e.modifiers.shift, cx),
        }
    }
    fn on_mouse_up(&mut self, _: &MouseUpEvent, _: &mut Window, _: &mut Context<Self>) {
        self.selecting = false;
    }
    fn on_mouse_move(&mut self, e: &MouseMoveEvent, _: &mut Window, cx: &mut Context<Self>) {
        if self.selecting {
            let masked = self.masked(true);
            let idx = self.index_for_mouse(e.position, masked);
            self.set_cursor(idx, true, cx);
        }
    }
}

trait FocusHint {
    fn is_focused_hint(&self) -> bool;
}
impl FocusHint for FocusHandle {
    /// Without a `Window` at hand, treat a masked-until-focus field as focused (it is being edited).
    fn is_focused_hint(&self) -> bool {
        true
    }
}

impl EntityInputHandler for TextField {
    fn text_for_range(&mut self, r16: Range<usize>, actual: &mut Option<Range<usize>>, _: &mut Window, _: &mut Context<Self>) -> Option<String> {
        let r = self.range_from_utf16(&r16);
        actual.replace(self.range_to_utf16(&r));
        Some(self.content[r].to_string())
    }
    fn selected_text_range(&mut self, _: bool, _: &mut Window, _: &mut Context<Self>) -> Option<UTF16Selection> {
        Some(UTF16Selection { range: self.range_to_utf16(&self.selected), reversed: self.reversed })
    }
    fn marked_text_range(&self, _: &mut Window, _: &mut Context<Self>) -> Option<Range<usize>> {
        self.marked.as_ref().map(|r| self.range_to_utf16(r))
    }
    fn unmark_text(&mut self, _: &mut Window, _: &mut Context<Self>) {
        self.marked = None;
    }
    fn replace_text_in_range(&mut self, r16: Option<Range<usize>>, text: &str, _: &mut Window, cx: &mut Context<Self>) {
        let range = r16.as_ref().map(|r| self.range_from_utf16(r)).or(self.marked.clone()).unwrap_or(self.selected.clone());
        self.replace(range, text, cx);
    }
    fn replace_and_mark_text_in_range(&mut self, r16: Option<Range<usize>>, text: &str, sel16: Option<Range<usize>>, _: &mut Window, cx: &mut Context<Self>) {
        if self.opts.readonly {
            return;
        }
        let range = r16.as_ref().map(|r| self.range_from_utf16(r)).or(self.marked.clone()).unwrap_or(self.selected.clone());
        let text = text.replace(['\r', '\n'], " ");
        self.content.replace_range(range.clone(), &text);
        self.marked = if text.is_empty() { None } else { Some(range.start..range.start + text.len()) };
        self.selected = sel16
            .as_ref()
            .map(|r| self.range_from_utf16(r))
            .map(|n| n.start + range.start..n.end + range.start)
            .unwrap_or_else(|| range.start + text.len()..range.start + text.len());
        self.reversed = false;
        cx.emit(FieldEvent::Changed);
        cx.notify();
    }
    fn bounds_for_range(&mut self, r16: Range<usize>, element_bounds: Bounds<Pixels>, _: &mut Window, _: &mut Context<Self>) -> Option<Bounds<Pixels>> {
        let sh = self.shaped.borrow();
        let sh = sh.as_ref()?;
        let masked = self.masked(true);
        let r = self.range_from_utf16(&r16);
        let a = sh.pos(self.to_display(r.start, masked));
        let b = sh.pos(self.to_display(r.end, masked));
        Some(Bounds::new(
            point(element_bounds.left() + a.x - if self.opts.multiline { px(0.) } else { self.h_scroll }, element_bounds.top() + a.y),
            size((b.x - a.x).max(px(1.)), sh.line_height),
        ))
    }
    fn character_index_for_point(&mut self, p: Point<Pixels>, _: &mut Window, _: &mut Context<Self>) -> Option<usize> {
        let masked = self.masked(true);
        Some(self.offset_to_utf16(self.index_for_mouse(p, masked)))
    }
}

struct FieldElement {
    field: Entity<TextField>,
}

impl IntoElement for FieldElement {
    type Element = Self;
    fn into_element(self) -> Self::Element {
        self
    }
}

struct Prepaint {
    display: SharedString,
    is_placeholder: bool,
    masked: bool,
}

impl gpui::Element for FieldElement {
    type RequestLayoutState = Rc<RefCell<Option<Shaped>>>;
    type PrepaintState = Prepaint;

    fn id(&self) -> Option<ElementId> {
        None
    }
    fn source_location(&self) -> Option<&'static core::panic::Location<'static>> {
        None
    }

    fn request_layout(&mut self, _: Option<&GlobalElementId>, _: Option<&InspectorElementId>, window: &mut Window, cx: &mut App) -> (LayoutId, Self::RequestLayoutState) {
        let f = self.field.read(cx);
        let focused = f.focus.is_focused(window);
        let masked = f.masked(focused);
        let (text, is_ph): (SharedString, bool) = if f.content.is_empty() {
            (if f.opts.placeholder.is_empty() { " ".into() } else { f.opts.placeholder.clone() }, true)
        } else if masked {
            (f.content.chars().map(|c| if c == '\n' { '\n' } else { '•' }).collect::<String>().into(), false)
        } else {
            (f.content.clone().into(), false)
        };
        let color = if is_ph { f.palette.mu } else { f.opts.text_color.unwrap_or(f.palette.tx) };
        let mut run = TextRun { len: text.len(), font: f.opts.font.clone(), color, background_color: None, underline: None, strikethrough: None };
        let runs: Vec<TextRun> = match (&f.marked, masked, is_ph) {
            (Some(m), false, false) => vec![
                TextRun { len: m.start, ..run.clone() },
                TextRun { len: m.end - m.start, underline: Some(UnderlineStyle { color: Some(color), thickness: px(1.), wavy: false }), ..run.clone() },
                TextRun { len: text.len() - m.end, ..run.clone() },
            ]
            .into_iter()
            .filter(|r| r.len > 0)
            .collect(),
            _ => {
                run.len = text.len();
                vec![run]
            }
        };
        let (font_size, lh, multiline) = (f.opts.font_size, f.opts.line_height, f.opts.multiline);
        let rtl_mode = crate::bidi::active() && !masked && crate::bidi::has_rtl(&text);
        let st4 = Style4 { font: f.opts.font.clone(), size: font_size, lh, color };
        let cell = f.shaped.clone();
        let cell2 = cell.clone();
        let mut style = Style::default();
        style.size.width = relative(1.).into();
        let id = window.request_measured_layout(style, move |known, avail, window, _| {
            let width = known.width.unwrap_or(match avail.width {
                AvailableSpace::Definite(w) => w,
                _ => px(320.),
            });
            let wrap = if multiline { Some(width) } else { None };
            if rtl_mode {
                let layout = bidi_text::build(&text, &st4, wrap, width, window);
                let height = layout.height;
                *cell2.borrow_mut() = Some(Shaped { lines: SmallVec::new(), starts: vec![], ys: vec![], line_height: lh, height, rtl: Some(layout) });
                return size(width, height);
            }
            let lines = window.text_system().shape_text(text.clone(), font_size, &runs, wrap, None).unwrap_or_default();
            let (mut starts, mut ys, mut y, mut start) = (Vec::new(), Vec::new(), px(0.), 0usize);
            for l in &lines {
                starts.push(start);
                ys.push(y);
                y += l.size(lh).height;
                start += l.len() + 1;
            }
            let height = if lines.is_empty() { lh } else { y };
            *cell2.borrow_mut() = Some(Shaped { lines, starts, ys, line_height: lh, height, rtl: None });
            size(width, height)
        });
        (id, cell)
    }

    fn prepaint(&mut self, _: Option<&GlobalElementId>, _: Option<&InspectorElementId>, _: Bounds<Pixels>, _: &mut Self::RequestLayoutState, window: &mut Window, cx: &mut App) -> Prepaint {
        let f = self.field.read(cx);
        let focused = f.focus.is_focused(window);
        Prepaint { display: SharedString::default(), is_placeholder: f.content.is_empty(), masked: f.masked(focused) }
    }

    fn paint(&mut self, _: Option<&GlobalElementId>, _: Option<&InspectorElementId>, bounds: Bounds<Pixels>, cell: &mut Self::RequestLayoutState, pre: &mut Prepaint, window: &mut Window, cx: &mut App) {
        let _ = &pre.display;
        let focus = self.field.read(cx).focus.clone();
        window.handle_input(&focus, ElementInputHandler::new(bounds, self.field.clone()), cx);
        let focused = focus.is_focused(window);
        let (sel_color, accent, multiline, lh, rtl) = {
            let f = self.field.read(cx);
            let mut s = f.palette.ac;
            s.a = 0.28;
            (s, f.palette.ac, f.opts.multiline, f.opts.line_height, f.opts.rtl)
        };
        let guard = cell.borrow();
        let Some(sh) = guard.as_ref() else { return };

        // Caret / selection in display coordinates.
        let (sel, cursor_disp, h_scroll_new, want_scroll) = {
            let f = self.field.read(cx);
            let m = pre.masked;
            let sel = f.to_display(f.selected.start, m)..f.to_display(f.selected.end, m);
            let cur = f.to_display(f.cursor(), m);
            let mut hs = f.h_scroll;
            if !multiline && f.scroll_to_cursor {
                let x = sh.pos(cur).x;
                if x - hs > bounds.size.width - px(3.) {
                    hs = x - bounds.size.width + px(3.);
                }
                if x - hs < px(0.) {
                    hs = x;
                }
            }
            (sel, cur, hs, f.scroll_to_cursor)
        };

        let origin = point(bounds.origin.x - if multiline { px(0.) } else { h_scroll_new }, bounds.origin.y);
        window.with_content_mask(Some(gpui::ContentMask { bounds }), |window| {
            if focused && !sel.is_empty() && !pre.is_placeholder {
                for (p, w) in sh.selection_rects(sel.clone(), bounds.size.width) {
                    window.paint_quad(fill(Bounds::new(point(origin.x + p.x, origin.y + p.y), size(w, lh)), sel_color));
                }
            }
            if let Some(r) = &sh.rtl {
                r.paint(origin, window, cx);
            } else {
                let align = if pre.is_placeholder && rtl { TextAlign::Right } else { TextAlign::Left };
                for (i, l) in sh.lines.iter().enumerate() {
                    let o = point(origin.x, origin.y + sh.ys[i]);
                    let _ = l.paint(o, lh, align, Some(bounds), window, cx);
                }
            }
            if focused && sel.is_empty() {
                let p = sh.pos(cursor_disp);
                window.paint_quad(fill(Bounds::new(point(origin.x + p.x, origin.y + p.y), size(px(2.), lh)), accent));
            }
        });

        // Keep the caret visible.
        let caret = sh.pos(cursor_disp);
        let total_h = sh.height;
        drop(guard);
        self.field.update(cx, |f, _| {
            f.last_bounds = Some(bounds);
            if !multiline {
                f.h_scroll = h_scroll_new;
            } else if want_scroll {
                let vb = f.scroll.bounds();
                let off = f.scroll.offset();
                let top = -off.y;
                let mut new_top = top;
                if caret.y < top {
                    new_top = caret.y;
                } else if caret.y + lh > top + vb.size.height {
                    new_top = caret.y + lh - vb.size.height;
                }
                new_top = new_top.max(px(0.)).min((total_h - vb.size.height).max(px(0.)));
                if new_top != top {
                    f.scroll.set_offset(point(off.x, -new_top));
                    window.refresh();
                }
            }
            f.scroll_to_cursor = false;
        });
    }
}

impl Render for TextField {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let focused = self.focus.is_focused(window);
        let p = self.palette;
        let inner = FieldElement { field: cx.entity() };
        let body = if self.opts.multiline {
            div()
                .id(ElementId::from(("tf-scroll", self.id)))
                .size_full()
                .overflow_y_scroll()
                .track_scroll(&self.scroll)
                .child(inner)
                .into_any_element()
        } else {
            div().w_full().child(inner).into_any_element()
        };
        let mut chrome = div()
            .id(ElementId::from(("tf", self.id)))
            .key_context("TextField")
            .track_focus(&self.focus)
            .cursor(CursorStyle::IBeam)
            .on_action(cx.listener(Self::on_left))
            .on_action(cx.listener(Self::on_right))
            .on_action(cx.listener(Self::on_sleft))
            .on_action(cx.listener(Self::on_sright))
            .on_action(cx.listener(Self::on_up))
            .on_action(cx.listener(Self::on_down))
            .on_action(cx.listener(Self::on_sup))
            .on_action(cx.listener(Self::on_sdown))
            .on_action(cx.listener(Self::on_wleft))
            .on_action(cx.listener(Self::on_wright))
            .on_action(cx.listener(Self::on_swleft))
            .on_action(cx.listener(Self::on_swright))
            .on_action(cx.listener(Self::on_home))
            .on_action(cx.listener(Self::on_end))
            .on_action(cx.listener(Self::on_shome))
            .on_action(cx.listener(Self::on_send))
            .on_action(cx.listener(Self::on_docstart))
            .on_action(cx.listener(Self::on_docend))
            .on_action(cx.listener(Self::on_select_all))
            .on_action(cx.listener(Self::on_backspace))
            .on_action(cx.listener(Self::on_delete))
            .on_action(cx.listener(Self::on_backspace_word))
            .on_action(cx.listener(Self::on_delete_word))
            .on_action(cx.listener(Self::on_enter))
            .on_action(cx.listener(Self::on_ctrl_enter))
            .on_action(cx.listener(Self::on_ctrl_shift_enter))
            .on_action(cx.listener(Self::on_paste))
            .on_action(cx.listener(Self::on_copy))
            .on_action(cx.listener(Self::on_cut))
            .on_mouse_down(MouseButton::Left, cx.listener(Self::on_mouse_down))
            .on_mouse_up(MouseButton::Left, cx.listener(Self::on_mouse_up))
            .on_mouse_up_out(MouseButton::Left, cx.listener(Self::on_mouse_up))
            .on_mouse_move(cx.listener(Self::on_mouse_move))
            .w_full()
            .bg(p.fd)
            .rounded(px(12.))
            .overflow_hidden()
            .text_size(self.opts.font_size)
            .line_height(self.opts.line_height)
            .font(self.opts.font.clone())
            .text_color(p.tx)
            .border_color(if focused { p.ac } else { self.opts.border.unwrap_or(p.ln) });
        chrome = if focused { chrome.border_2().px(px(13.)).py(px(11.)) } else { chrome.border_1().px(px(14.)).py(px(12.)) };
        if let Some(h) = self.opts.height {
            chrome = chrome.h(h);
        }
        chrome.child(body)
    }
}
