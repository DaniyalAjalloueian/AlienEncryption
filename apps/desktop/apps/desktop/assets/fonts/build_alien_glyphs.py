import json, sys, copy
from fontTools.ttLib import TTFont, newTable
from fontTools.subset import Subsetter, Options
from fontTools.merge import Merger
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib.scaleUpem import scale_upem

plan = json.load(open('/tmp/fontplan.json'))
OUT = '/tmp/fb/'
parts = []
def to_truetype(font):
    """CFF -> glyf (quadratic), keeps metrics."""
    if 'glyf' in font: return font
    gs = font.getGlyphSet(); order = font.getGlyphOrder()
    glyf = newTable('glyf'); glyf.glyphOrder = order; glyf.glyphs = {}
    for name in order:
        pen = TTGlyphPen(gs)
        gs[name].draw(Cu2QuPen(pen, 1.0, reverse_direction=True))
        glyf.glyphs[name] = pen.glyph()
    font['loca'] = newTable('loca'); font['glyf'] = glyf
    maxp = font['maxp']; maxp.tableVersion = 0x00010000
    for a in ('maxZones','maxTwilightPoints','maxStorage','maxFunctionDefs','maxInstructionDefs','maxStackElements','maxSizeOfInstructions','maxComponentElements'): setattr(maxp, a, 0)
    maxp.maxZones = 1; maxp.maxPoints = maxp.maxContours = maxp.maxCompositePoints = maxp.maxCompositeContours = maxp.maxComponentDepth = 0
    del font['CFF ']
    if 'VORG' in font: del font['VORG']
    font['head'].glyphDataFormat = 0
    font['post'].formatType = 2.0; font['post'].extraNames = []; font['post'].mapping = {}; font['post'].glyphOrder = order
    return font

for i, (path, cps) in enumerate(plan.items()):
    f = TTFont(path, fontNumber=0) if path.endswith('.ttc') else TTFont(path)
    if 'fvar' in f:
        from fontTools.varLib.instancer import instantiateVariableFont
        f = instantiateVariableFont(f, {'wght': 400})
    opt = Options(); opt.layout_features = []; opt.hinting = False; opt.notdef_outline = True
    opt.drop_tables += ['GSUB','GPOS','GDEF','BASE','JSTF','MATH','DSIG','STAT','vhea','vmtx','VORG','gasp','kern','fvar','gvar','avar','HVAR','MVAR']
    opt.name_IDs = [1, 2]; opt.glyph_names = False; opt.recalc_bounds = True
    s = Subsetter(opt); s.populate(unicodes=cps); s.subset(f)
    f = to_truetype(f)
    if f['head'].unitsPerEm != 1000: scale_upem(f, 1000)
    p = f'{OUT}part{i}.ttf'; f.save(p); parts.append(p)
    print('part', i, path.split('/')[-1], len(cps), f['maxp'].numGlyphs)

m = Merger(); font = m.merge(parts)
# custom glyphs for the 10 unassigned code points the alphabet contains (drawn as hollow diamonds)
G = json.load(open('/tmp/glyphs.json', encoding='utf-8'))['G']
cmap = font.getBestCmap()
missing = [ord(c) for c in G if ord(c) not in cmap]
print('missing after merge:', [hex(c) for c in missing])
glyf, hmtx = font['glyf'], font['hmtx']
order = list(font.getGlyphOrder())
def diamond():
    pen = TTGlyphPen(None)
    outer = [(300, 100), (550, 350), (300, 600), (50, 350)]
    inner = [(300, 200), (150, 350), (300, 500), (450, 350)]
    pen.moveTo(outer[0]); [pen.lineTo(p) for p in outer[1:]]; pen.closePath()
    pen.moveTo(inner[0]); [pen.lineTo(p) for p in inner[1:]]; pen.closePath()
    return pen.glyph()
for cp in missing:
    name = f'uni{cp:04X}'; order.append(name); glyf.glyphs[name] = diamond(); hmtx.metrics[name] = (600, 50)
font.setGlyphOrder(order); glyf.glyphOrder = order
for t in font['cmap'].tables:
    if t.isUnicode():
        for cp in missing: t.cmap[cp] = f'uni{cp:04X}'
font['maxp'].numGlyphs = len(order)
if 'post' in font: font['post'].formatType = 3.0; font['post'].glyphOrder = None
name = font['name']
for rec in list(name.names): 
    if rec.nameID in (1,2,3,4,6,16,17): name.removeNames(nameID=rec.nameID)
for pid,eid,lid in ((3,1,0x409),(1,0,0)):
    name.setName('Alien Glyphs',1,pid,eid,lid); name.setName('Regular',2,pid,eid,lid)
    name.setName('Alien Glyphs Regular',4,pid,eid,lid); name.setName('AlienGlyphs-Regular',6,pid,eid,lid)
    name.setName('Alien Glyphs Regular; subset of Noto fonts (SIL OFL 1.1)',3,pid,eid,lid)
font['OS/2'].usWeightClass = 400
font.save('/tmp/fb/AlienGlyphs.ttf')
f2 = TTFont('/tmp/fb/AlienGlyphs.ttf'); c2 = f2.getBestCmap()
print('final coverage', sum(1 for c in G if ord(c) in c2), '/ 256; size', __import__('os').path.getsize('/tmp/fb/AlienGlyphs.ttf'))
