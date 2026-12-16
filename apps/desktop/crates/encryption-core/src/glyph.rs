//! "Alien script": a reversible byte -> glyph encoding.
//!
//! The 256-glyph alphabet and the byte shifting are identical to the web app, so
//! text produced by either application decodes in the other.

use std::collections::HashMap;
use std::sync::OnceLock;

const ALPHABET: &str = "ꗃꘘꖙꕷꔠꓴꒀꑊꐻꏫꎻꍡꌷꋗꊡꉣꈦꇵꆟꅢꄯꃒꂵꁰꀫ꒻꒺꒴꒱꒭꒩꒡ꔕꔻꕅꕻꖝꖵꗋꗵ꘍꘦ꙌꙬꚐꚶꛗ꛺꜏ꜰꝃꝰ꞉Ꞿꟷꠃ꠱ꡍ꡺ꢕꢽꣲꤌꤧꥃꥬꦇꦶ꧕ꧾꨑ꨼ꩢꪄꪱꫂꫨꬍꬵꭄꭲꭿ꯱꯿ힼힺힸힶힴힲힰ힮힬힪힨힦힤힢힠힞힜힚힘힖힔힒힐힎힌힊히힆힄힂힀ힾ꿾꿼꿺꿸꿶꿴꿲꿰꿮꿬꿪꿨꿦꿤꿢꿠꿞꿜꿚꿘꿖꿔꿒꿐꿎꿌꿊꿈꿆꿄꿂꿀꾾꾼꾺꾸꾶꾴꾲꾰꾮꾬꾪꾨꾦꾤꾢꾠꾞꾜꾚꾘꾖꾔꾒꾐꾎꾌꾊꾈꾆꾄꾂꾀껾껼껺껸껶껴껲껰껮껬껪껨껦껤껢껠껞껜껚께껖껔껒껐껎껌껊껈껆껄껂껀꺾꺼꺺꺸꺶꺴꺲꺰꺮꺬꺪꺨꺦꺤꺢꺠꺞꺜꺚꺘꺖꺔꺒꺐꺎꺌꺊꺈꺆꺄꺂꺀꽾꽼꽺꽸꽶꽴꽲꽰꽮꽬꽪꽨";
const SEPARATORS: &str = "꧁꧂꧃꧄꧅꧆꧇꧈";

struct Tables {
    glyphs: Vec<char>,
    separators: Vec<char>,
    reverse: HashMap<char, u8>,
}

fn tables() -> &'static Tables {
    static T: OnceLock<Tables> = OnceLock::new();
    T.get_or_init(|| {
        let glyphs: Vec<char> = ALPHABET.chars().collect();
        let separators: Vec<char> = SEPARATORS.chars().collect();
        debug_assert_eq!(glyphs.len(), 256);
        debug_assert_eq!(separators.len(), 8);
        let reverse = glyphs.iter().enumerate().map(|(i, c)| (*c, i as u8)).collect();
        Tables { glyphs, separators, reverse }
    })
}

#[inline]
fn shift(i: usize) -> usize {
    (i * 7 + 13) % 37
}

/// The 256 glyphs, in alphabet order (used by the UI for the "scramble" animation).
pub fn alphabet() -> &'static [char] {
    &tables().glyphs
}

/// Encodes bytes as glyphs, inserting a separator glyph after every 8 bytes.
pub fn encode(bytes: &[u8]) -> String {
    let t = tables();
    let mut out = String::with_capacity(bytes.len() * 4);
    let mut s = 0usize;
    for (i, &v) in bytes.iter().enumerate() {
        out.push(t.glyphs[(v as usize + shift(i)) & 255]);
        if (i + 1) % 8 == 0 {
            out.push(t.separators[s % 8]);
            s += 1;
        }
    }
    out
}

/// Decodes glyph text back to bytes. Every character that is not an alphabet glyph
/// (separators, whitespace, anything else) is ignored.
pub fn decode(text: &str) -> Vec<u8> {
    let t = tables();
    let mut out = Vec::with_capacity(text.len() / 3);
    let mut i = 0usize;
    for c in text.chars() {
        if let Some(&v) = t.reverse.get(&c) {
            out.push(((v as i32 - shift(i) as i32 + 256) & 255) as u8);
            i += 1;
        }
    }
    out
}

/// True when the text contains at least one alphabet glyph.
pub fn contains_glyph(text: &str) -> bool {
    let t = tables();
    text.chars().any(|c| t.reverse.contains_key(&c))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn alphabet_is_complete() {
        assert_eq!(alphabet().len(), 256);
    }

    #[test]
    fn roundtrip_all_bytes() {
        let data: Vec<u8> = (0..=255u8).cycle().take(1000).collect();
        assert_eq!(decode(&encode(&data)), data);
    }
}
