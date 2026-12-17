"""GPUI rejects a bundled font that has no Latin 'm'. Merge printable ASCII from Noto Sans into it."""
import sys
from fontTools.ttLib import TTFont
from fontTools.subset import Subsetter, Options
from fontTools.merge import Merger
def add_latin(target, latin_src, out):
    f = TTFont(latin_src)
    opt = Options(); opt.layout_features = []; opt.hinting = False; opt.notdef_outline = True
    opt.drop_tables += ['GSUB','GPOS','GDEF','DSIG','STAT','kern','fvar','gvar','avar','HVAR','MVAR']
    s = Subsetter(opt); s.populate(unicodes=list(range(0x20, 0x7F))); s.subset(f)
    f.save('/tmp/latin_tmp.ttf')
    t = TTFont(target)
    if t['head'].unitsPerEm != f['head'].unitsPerEm:
        from fontTools.ttLib.scaleUpem import scale_upem
        t2 = TTFont('/tmp/latin_tmp.ttf'); scale_upem(t2, t['head'].unitsPerEm); t2.save('/tmp/latin_tmp.ttf')
    merged = Merger().merge([target, '/tmp/latin_tmp.ttf'])
    names = TTFont(target)['name']
    for rec in list(merged['name'].names): merged['name'].removeNames(nameID=rec.nameID)
    for rec in names.names: merged['name'].names.append(rec)
    merged.save(out)
    cm = TTFont(out).getBestCmap(); print(out, 'has m:', ord('m') in cm, 'glyphs', len(TTFont(out).getGlyphOrder()))
add_latin('/tmp/ar/AlienArabic-Regular.ttf','/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf','/tmp/ar/AlienArabic-Regular.ttf')
add_latin('/tmp/ar/AlienArabic-Bold.ttf','/usr/share/fonts/truetype/noto/NotoSans-Bold.ttf','/tmp/ar/AlienArabic-Bold.ttf')
add_latin('/tmp/fb/AlienGlyphs.ttf','/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf','/tmp/fb/AlienGlyphs.ttf')
