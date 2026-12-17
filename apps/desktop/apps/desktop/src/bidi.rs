//! Arabic shaping + bidirectional reordering for platforms whose GPUI text backend has no bidi support.
//!
//! GPUI's Windows backend (DirectWrite) lays every line out left-to-right (`bidiLevel: 0`), so Persian
//! comes out with its letters in reverse order. Linux (cosmic-text) and macOS (CoreText) do bidi
//! themselves. On Windows we therefore turn each *logical* line into a *visual* string that is already
//! shaped (Arabic presentation forms) and reordered, and let the backend draw it left-to-right.
//! `ALIEN_BIDI_SIM=1` forces the same code path elsewhere (with a left-to-right override) for testing.

#[path = "bidi_data.rs"]
mod data;

use std::ops::Range;
use unicode_bidi::{BidiInfo, Level};

/// `true` when the app must do its own bidi/shaping.
pub fn active() -> bool {
    cfg!(windows) || simulated()
}

/// Test mode on non-Windows: prefix each visual line with LRO so the backend cannot reorder it again.
pub fn simulated() -> bool {
    !cfg!(windows) && std::env::var_os("ALIEN_BIDI_SIM").is_some()
}

/// Prefix prepended to every visual line that is handed to the backend.
pub fn prefix() -> &'static str {
    if simulated() { "\u{202D}" } else { "" }
}

pub fn is_rtl_char(c: char) -> bool {
    matches!(c as u32, 0x0590..=0x08FF | 0xFB1D..=0xFDFF | 0xFE70..=0xFEFF)
}

pub fn has_rtl(s: &str) -> bool {
    s.chars().any(is_rtl_char)
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Base {
    Auto,
    Rtl,
    Ltr,
}

/// One drawn unit: a shaped letter (plus its combining marks) or a lam-alef ligature.
#[derive(Clone, Debug)]
pub struct Unit {
    /// Logical char range covered by this unit.
    pub log: Range<usize>,
    pub rtl: bool,
}

#[derive(Clone, Debug, Default)]
pub struct Visual {
    /// Text to draw, left to right.
    pub text: String,
    /// Byte offset of each visual unit in `text` (plus the end).
    pub vbyte: Vec<usize>,
    /// Units in visual order.
    pub units: Vec<Unit>,
    /// Logical char index -> visual unit index.
    pub vis_of_log: Vec<usize>,
    pub base_rtl: bool,
    pub nchars: usize,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Edge {
    Left,
    Right,
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum Join {
    None,
    Right,
    Dual,
    Transparent,
}

fn forms(c: char) -> Option<&'static (char, char, char, char, char)> {
    data::FORMS.binary_search_by_key(&c, |f| f.0).ok().map(|i| &data::FORMS[i])
}

fn is_mark(c: char) -> bool {
    let u = c as u32;
    data::MARKS.iter().any(|(a, b)| u >= *a && u <= *b)
}

fn join_of(c: char) -> Join {
    if is_mark(c) {
        return Join::Transparent;
    }
    if c == '\u{0640}' || c == '\u{200D}' {
        return Join::Dual;
    }
    match forms(c) {
        Some(f) if f.3 != '\0' => Join::Dual,
        Some(f) if f.2 != f.1 => Join::Right,
        _ => Join::None,
    }
}

fn mirror(c: char) -> char {
    match c {
        '(' => ')',
        ')' => '(',
        '[' => ']',
        ']' => '[',
        '{' => '}',
        '}' => '{',
        '<' => '>',
        '>' => '<',
        '«' => '»',
        '»' => '«',
        _ => c,
    }
}

/// Paragraph direction of a logical line (first strong character).
pub fn para_is_rtl(text: &str) -> bool {
    if !has_rtl(text) {
        return false;
    }
    BidiInfo::new(text, None).paragraphs.first().map(|p| p.level.is_rtl()).unwrap_or(false)
}

/// Shapes and reorders one logical line (no `\n`).
pub fn visualize(text: &str, base: Base) -> Visual {
    let chars: Vec<char> = text.chars().collect();
    let n = chars.len();
    if n == 0 {
        return Visual { vbyte: vec![0], ..Default::default() };
    }
    // Bidi levels per char.
    let level = match base {
        Base::Auto => None,
        Base::Rtl => Some(Level::rtl()),
        Base::Ltr => Some(Level::ltr()),
    };
    let info = BidiInfo::new(text, level);
    let base_rtl = info.paragraphs.first().map(|p| p.level.is_rtl()).unwrap_or(false);
    let mut levels: Vec<u8> = Vec::with_capacity(n);
    let mut b = 0;
    for c in &chars {
        levels.push(info.levels.get(b).map(|l| l.number()).unwrap_or(0));
        b += c.len_utf8();
    }

    // Arabic joining.
    let joins: Vec<Join> = chars.iter().map(|c| join_of(*c)).collect();
    let prev_joins = |i: usize| -> bool {
        let mut k = i;
        while k > 0 {
            k -= 1;
            match joins[k] {
                Join::Transparent => continue,
                Join::Dual => return true,
                _ => return false,
            }
        }
        false
    };
    let next_joins = |i: usize| -> bool {
        let mut k = i + 1;
        while k < n {
            match joins[k] {
                Join::Transparent => k += 1,
                Join::Dual | Join::Right => return true,
                _ => return false,
            }
        }
        false
    };

    // Clusters: (log range, glyph string, level).
    struct Cluster {
        log: Range<usize>,
        glyphs: String,
        level: u8,
    }
    let mut clusters: Vec<Cluster> = Vec::new();
    let mut i = 0;
    while i < n {
        let c = chars[i];
        if joins[i] == Join::Transparent {
            if let Some(last) = clusters.last_mut() {
                last.glyphs.push(c);
                last.log.end = i + 1;
                i += 1;
                continue;
            }
        }
        let pj = prev_joins(i);
        // lam + alef ligature
        if c == '\u{0644}' && i + 1 < n {
            if let Some(l) = data::LAM_ALEF.iter().find(|l| l.0 == chars[i + 1]) {
                let g = if pj { l.2 } else { l.1 };
                clusters.push(Cluster { log: i..i + 2, glyphs: g.to_string(), level: levels[i] });
                i += 2;
                continue;
            }
        }
        let glyph = match forms(c) {
            Some(f) => {
                let nj = next_joins(i);
                match joins[i] {
                    Join::Dual => match (pj, nj) {
                        (false, false) => f.1,
                        (true, false) => f.2,
                        (false, true) => f.3,
                        (true, true) => f.4,
                    },
                    _ => {
                        if pj { f.2 } else { f.1 }
                    }
                }
            }
            None => c,
        };
        clusters.push(Cluster { log: i..i + 1, glyphs: glyph.to_string(), level: levels[i] });
        i += 1;
    }

    // L2: reverse runs from the highest level down to the lowest odd level.
    let m = clusters.len();
    let mut order: Vec<usize> = (0..m).collect();
    let lv: Vec<u8> = clusters.iter().map(|c| c.level).collect();
    let max = lv.iter().copied().max().unwrap_or(0);
    let min_odd = lv.iter().copied().filter(|l| l % 2 == 1).min();
    if let Some(min_odd) = min_odd {
        let mut l = max;
        while l >= min_odd {
            let mut k = 0;
            while k < m {
                if lv[order[k]] >= l {
                    let s = k;
                    while k < m && lv[order[k]] >= l {
                        k += 1;
                    }
                    order[s..k].reverse();
                } else {
                    k += 1;
                }
            }
            if l == 0 {
                break;
            }
            l -= 1;
        }
    }

    let mut text_out = String::new();
    let mut vbyte = Vec::with_capacity(m + 1);
    let mut units = Vec::with_capacity(m);
    let mut vis_of_log = vec![0usize; n];
    for (vi, &ci) in order.iter().enumerate() {
        let cl = &clusters[ci];
        vbyte.push(text_out.len());
        let rtl = cl.level % 2 == 1;
        if rtl && cl.glyphs.chars().count() == 1 {
            text_out.push(mirror(cl.glyphs.chars().next().unwrap()));
        } else {
            text_out.push_str(&cl.glyphs);
        }
        for j in cl.log.clone() {
            vis_of_log[j] = vi;
        }
        units.push(Unit { log: cl.log.clone(), rtl });
    }
    vbyte.push(text_out.len());
    Visual { text: text_out, vbyte, units, vis_of_log, base_rtl, nchars: n }
}

impl Visual {
    /// Visual unit and side where the caret sits for logical char boundary `i` (0..=nchars).
    pub fn caret_at(&self, i: usize) -> (usize, Edge) {
        if self.units.is_empty() {
            return (0, Edge::Left);
        }
        if i >= self.nchars {
            let v = self.vis_of_log[self.nchars - 1];
            return (v, if self.units[v].rtl { Edge::Left } else { Edge::Right });
        }
        let v = self.vis_of_log[i];
        let u = &self.units[v];
        if i == u.log.start {
            (v, if u.rtl { Edge::Right } else { Edge::Left })
        } else {
            // Inside a cluster (mark / second ligature char): treat as the cluster's trailing edge.
            (v, if u.rtl { Edge::Left } else { Edge::Right })
        }
    }

    /// Logical char boundary for the visual boundary `vb` (between units `vb-1` and `vb`).
    pub fn log_for_boundary(&self, vb: usize) -> usize {
        let a = vb.checked_sub(1).and_then(|k| self.units.get(k));
        let b = self.units.get(vb);
        match (a, b) {
            (Some(a), _) if a.rtl => a.log.start,
            (_, Some(b)) if b.rtl => b.log.end,
            (_, Some(b)) => b.log.start,
            (Some(a), None) => a.log.end,
            (None, None) => 0,
        }
    }
}

/// Greedy word wrap of one logical line. Returns byte ranges of `text`; trailing spaces stay with the
/// chunk they end. `measure` returns the drawn width of a (logical) string.
pub fn wrap(text: &str, max: f32, measure: &mut dyn FnMut(&str) -> f32) -> Vec<Range<usize>> {
    // Layout may hand us a width a hair below the natural one (rounding); never split text for that.
    let max = max + 1.5;
    if text.is_empty() {
        return vec![0..0];
    }
    let space_w = measure(" ");
    let mut out = Vec::new();
    let (mut line_start, mut line_w) = (0usize, 0f32);
    let mut pos = 0usize;
    while pos < text.len() {
        let rest = &text[pos..];
        let word_len = rest.find(' ').unwrap_or(rest.len());
        let spaces = rest[word_len..].chars().take_while(|c| *c == ' ').count();
        let tok_end = pos + word_len + spaces;
        let w = measure(&text[pos..pos + word_len]);
        let add = if line_w > 0.0 { w } else { w };
        if pos > line_start && line_w + add > max {
            out.push(line_start..pos);
            line_start = pos;
            line_w = 0.0;
        }
        if w > max && word_len > 0 {
            // A single word wider than the box: break it by characters.
            let mut cur = pos;
            let mut cw = line_w;
            for (k, ch) in text[pos..pos + word_len].char_indices() {
                let chw = measure(&ch.to_string());
                if cw + chw > max && pos + k > line_start {
                    out.push(line_start..pos + k);
                    line_start = pos + k;
                    cw = 0.0;
                }
                cw += chw;
                cur = pos + k + ch.len_utf8();
            }
            let _ = cur;
            line_w = cw + spaces as f32 * space_w;
        } else {
            line_w += w + spaces as f32 * space_w;
        }
        pos = tok_end;
    }
    out.push(line_start..text.len());
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn persian_word_is_shaped_and_reversed() {
        // سلام = seen, lam, alef, mim. Shaped: seen-initial, lam-alef final ligature, mim-isolated.
        // Drawn left to right (RTL reordered): mim, ligature, seen.
        let v = visualize("سلام", Base::Auto);
        assert_eq!(v.text, "\u{FEE1}\u{FEFC}\u{FEB3}");
        assert!(v.base_rtl);
        assert_eq!(v.units.len(), 3);
    }

    #[test]
    fn latin_inside_persian_keeps_order() {
        let v = visualize("رمز AES-256 است", Base::Auto);
        assert!(v.text.contains("AES-256"));
    }

    #[test]
    fn ltr_text_is_untouched() {
        let v = visualize("Hello world", Base::Auto);
        assert_eq!(v.text, "Hello world");
        assert!(!v.base_rtl);
    }

    #[test]
    fn caret_mapping_roundtrips_for_rtl() {
        // Valid caret positions of "سلام" (the lam-alef ligature is one unit, so 2 is not one).
        let v = visualize("سلام", Base::Auto);
        for i in [0usize, 1, 3, 4] {
            let (u, edge) = v.caret_at(i);
            let vb = if edge == Edge::Left { u } else { u + 1 };
            assert_eq!(v.log_for_boundary(vb), i, "caret {i}");
        }
    }

    #[test]
    fn wrap_breaks_between_words() {
        let mut m = |s: &str| s.chars().count() as f32;
        let r = wrap("aaa bbb ccc", 7.0, &mut m);
        assert_eq!(r.len(), 2);
    }

    #[test]
    fn a_word_that_fits_within_rounding_is_not_split() {
        let mut m = |s: &str| s.chars().count() as f32;
        assert_eq!(wrap("abcdefghij", 9.6, &mut m).len(), 1);
        assert!(wrap("abcdefghij", 5.0, &mut m).len() > 1);
    }
}
