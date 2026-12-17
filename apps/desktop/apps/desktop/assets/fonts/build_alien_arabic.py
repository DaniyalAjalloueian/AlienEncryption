"""(run add_latin.py afterwards: GPUI drops bundled fonts that lack a Latin "m")
Builds assets/fonts/AlienArabic-{Regular,Bold}.ttf from Noto Sans Arabic (SIL OFL).
Maps the Arabic presentation-form code points (FB50-FDFF, FE70-FEFF) to the glyphs HarfBuzz
selects for each joining form, so text shaped by the app itself draws correctly on every platform."""
import sys, unicodedata
import uharfbuzz as hb
from fontTools.ttLib import TTFont
from fontTools.subset import Subsetter, Options

def build(src, out, weight_name):
    blob = hb.Blob.from_file_path(src); face = hb.Face(blob); font = hb.Font(face)
    tt = TTFont(src)
    order = tt.getGlyphOrder()
    cmap = tt.getBestCmap()
    ZWJ = '\u200d'
    def shape(text):
        buf = hb.Buffer(); buf.add_str(text); buf.guess_segment_properties(); buf.direction = 'rtl'; buf.script = 'Arab'
        hb.shape(font, buf, {})
        return [(order[i.codepoint], i.cluster) for i in buf.glyph_infos]
    def glyph_for(text, target_cluster_char_idx):
        res = shape(text)
        # RTL: clusters are byte/char indices into the string; pick glyph(s) of the wanted char
        picks = [g for g, cl in res if cl == target_cluster_char_idx]
        return picks[0] if len(picks) == 1 else None
    add = {}
    for cp in list(range(0xFB50, 0xFE00)) + list(range(0xFE70, 0xFF00)):
        d = unicodedata.decomposition(chr(cp))
        if not d.startswith('<'): continue
        tag, rest = d.split(' ', 1); tag = tag.strip('<>'); parts = rest.split()
        if tag not in ('isolated', 'initial', 'medial', 'final'): continue
        if cp in cmap: continue  # Noto Sans Arabic already maps most presentation forms natively
        if len(parts) == 1:
            c = chr(int(parts[0], 16))
            s, idx = {'isolated': (c, 0), 'initial': (c + ZWJ, 0), 'medial': (ZWJ + c + ZWJ, 1), 'final': (ZWJ + c, 1)}[tag]
            g = glyph_for(s, idx)
        else:  # lam-alef ligatures
            s = ''.join(chr(int(p, 16)) for p in parts)
            s = {'isolated': s, 'final': ZWJ + s}[tag] if tag in ('isolated', 'final') else None
            if s is None: continue
            res = shape(s); lig = [g for g, cl in res if 'lam' in g.lower() and 'alef' in g.lower() or 'lam_alef' in g.lower() or g.lower().startswith('laa')]
            g = lig[0] if lig else (res[-1][0] if len(res) == 1 else None)
            if g is None and len(res) == 2: g = res[-1][0]
        if g: add[cp] = g
    for cp, g in add.items():
        for t in tt['cmap'].tables:
            if t.isUnicode(): t.cmap[cp] = g
    # keep: Arabic blocks, presentation forms, Arabic-Indic and Persian digits, punctuation used in the UI
    keep = set(add) | set(range(0xFB50, 0xFE00)) | set(range(0xFE70, 0xFF00)) | set(range(0x0600, 0x0700)) | set(range(0x0750, 0x0780)) | {0x200C, 0x200D, 0x00A0, 0x0020}
    opt = Options(); opt.layout_features = []; opt.hinting = False; opt.notdef_outline = True
    opt.drop_tables += ['GSUB', 'GPOS', 'GDEF', 'DSIG', 'STAT', 'kern']
    opt.name_IDs = [1, 2]; opt.glyph_names = False
    s = Subsetter(opt); s.populate(unicodes=sorted(keep)); s.subset(tt)
    name = tt['name']
    for rec in list(name.names):
        if rec.nameID in (1, 2, 3, 4, 6, 16, 17): name.removeNames(nameID=rec.nameID)
    for pid, eid, lid in ((3, 1, 0x409), (1, 0, 0)):
        name.setName('Alien Arabic', 1, pid, eid, lid); name.setName(weight_name, 2, pid, eid, lid)
        name.setName(f'Alien Arabic {weight_name}', 4, pid, eid, lid); name.setName(f'AlienArabic-{weight_name}', 6, pid, eid, lid)
        name.setName('Alien Arabic; subset of Noto Sans Arabic (SIL OFL 1.1)', 3, pid, eid, lid)
    tt['OS/2'].usWeightClass = 700 if weight_name == 'Bold' else 400
    if weight_name == 'Bold':
        tt['OS/2'].fsSelection = (tt['OS/2'].fsSelection & ~0x40) | 0x20; tt['head'].macStyle |= 1
    tt.save(out)
    c2 = TTFont(out).getBestCmap()
    print(out, 'forms mapped:', len(add), 'cmap size', len(c2))

build('/usr/share/fonts/truetype/noto/NotoSansArabic-Regular.ttf', '/tmp/ar/AlienArabic-Regular.ttf', 'Regular')
build('/usr/share/fonts/truetype/noto/NotoSansArabic-Bold.ttf', '/tmp/ar/AlienArabic-Bold.ttf', 'Bold')
