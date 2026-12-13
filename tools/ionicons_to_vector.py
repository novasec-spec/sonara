"""Convert selected Ionicons (MIT, https://ionic.io/ionicons) SVGs into Android VectorDrawables.

Usage: python3 -I tools/ionicons_to_vector.py <ionicons svg dir> <res/drawable dir>
Icons are drawn black; Compose's Icon() tints them.
"""
import sys, os, re
import xml.etree.ElementTree as ET

ICONS = """
play pause play-skip-forward play-skip-back shuffle repeat heart heart-outline list
timer-outline moon-outline search search-outline home home-outline library library-outline
settings-outline musical-notes musical-note disc disc-outline person-outline people-outline folder-outline
folder-open-outline chevron-down chevron-back chevron-forward ellipsis-vertical ellipsis-horizontal add add-circle-outline
close trash-outline reorder-three arrow-up arrow-down mic-outline stats-chart stats-chart-outline time-outline
speedometer-outline information-circle-outline share-social-outline albums-outline albums sparkles sparkles-outline
refresh checkmark checkmark-circle pencil color-palette-outline swap-vertical copy-outline image-outline
volume-high-outline headset-outline text-outline flame-outline calendar-outline play-circle play-forward
radio-outline layers-outline shield-checkmark-outline sunny-outline moon contrast-outline eye-off-outline
remove-circle-outline grid-outline expand-outline contract-outline pulse-outline trophy-outline hourglass-outline
musical-notes-outline cloud-offline-outline arrow-redo-outline save-outline download-outline
options-outline document-text-outline cloud-download-outline globe-outline apps-outline
alarm-outline bluetooth-outline flash-outline phone-portrait-outline stop-circle-outline
compass-outline compass open-outline
git-compare-outline swap-horizontal-outline ear-outline create-outline gift-outline
"""

NS = '{http://www.w3.org/2000/svg}'

def num(v):
    return float(str(v).replace('px', ''))

def fmt(x):
    s = ('%.3f' % x).rstrip('0').rstrip('.')
    return s if s != '-0' else '0'

def shape_to_path(el):
    tag = el.tag.replace(NS, '')
    a = el.attrib
    if tag == 'path':
        return a['d']
    if tag == 'circle':
        cx, cy, r = num(a['cx']), num(a['cy']), num(a['r'])
        return f"M{fmt(cx-r)},{fmt(cy)}a{fmt(r)},{fmt(r)} 0 1,0 {fmt(2*r)},0a{fmt(r)},{fmt(r)} 0 1,0 {fmt(-2*r)},0z"
    if tag == 'ellipse':
        cx, cy, rx, ry = num(a['cx']), num(a['cy']), num(a['rx']), num(a['ry'])
        return f"M{fmt(cx-rx)},{fmt(cy)}a{fmt(rx)},{fmt(ry)} 0 1,0 {fmt(2*rx)},0a{fmt(rx)},{fmt(ry)} 0 1,0 {fmt(-2*rx)},0z"
    if tag == 'rect':
        x, y = num(a.get('x', 0)), num(a.get('y', 0))
        w, h = num(a['width']), num(a['height'])
        rx = num(a.get('rx', a.get('ry', 0)))
        ry = num(a.get('ry', a.get('rx', 0)))
        if rx == 0:
            return f"M{fmt(x)},{fmt(y)}h{fmt(w)}v{fmt(h)}h{fmt(-w)}z"
        return (f"M{fmt(x+rx)},{fmt(y)}h{fmt(w-2*rx)}a{fmt(rx)},{fmt(ry)} 0 0,1 {fmt(rx)},{fmt(ry)}"
                f"v{fmt(h-2*ry)}a{fmt(rx)},{fmt(ry)} 0 0,1 {fmt(-rx)},{fmt(ry)}h{fmt(-(w-2*rx))}"
                f"a{fmt(rx)},{fmt(ry)} 0 0,1 {fmt(-rx)},{fmt(-ry)}v{fmt(-(h-2*ry))}a{fmt(rx)},{fmt(ry)} 0 0,1 {fmt(rx)},{fmt(-ry)}z")
    if tag == 'line':
        return f"M{fmt(num(a['x1']))},{fmt(num(a['y1']))}L{fmt(num(a['x2']))},{fmt(num(a['y2']))}"
    if tag in ('polyline', 'polygon'):
        pts = re.split(r'[\s,]+', a['points'].strip())
        pairs = [(pts[i], pts[i+1]) for i in range(0, len(pts) - 1, 2)]
        d = 'M' + ' L'.join(f"{p[0]},{p[1]}" for p in pairs)
        return d + ('z' if tag == 'polygon' else '')
    return None

def convert(svg_path):
    root = ET.parse(svg_path).getroot()
    vb = [float(v) for v in root.attrib.get('viewBox', '0 0 512 512').split()]
    out = ['<?xml version="1.0" encoding="utf-8"?>',
           '<!-- Ionicons (MIT) converted by tools/ionicons_to_vector.py -->',
           f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="{fmt(vb[2])}" android:viewportHeight="{fmt(vb[3])}">']
    for el in root.iter():
        if el is root:
            continue
        d = shape_to_path(el)
        if not d:
            continue
        a = el.attrib
        attrs = [f'android:pathData="{d}"']
        fill = a.get('fill')
        stroke = a.get('stroke')
        if fill == 'none':
            attrs.append('android:fillColor="#00000000"')
        else:
            attrs.append('android:fillColor="#FF000000"')
        if stroke and stroke != 'none':
            attrs.append('android:strokeColor="#FF000000"')
            attrs.append(f'android:strokeWidth="{fmt(num(a.get("stroke-width", 1)))}"')
            cap = a.get('stroke-linecap')
            if cap in ('round', 'square', 'butt'):
                attrs.append(f'android:strokeLineCap="{cap}"')
            join = a.get('stroke-linejoin')
            if join in ('round', 'bevel', 'miter'):
                attrs.append(f'android:strokeLineJoin="{join}"')
            if 'stroke-miterlimit' in a:
                attrs.append(f'android:strokeMiterLimit="{fmt(num(a["stroke-miterlimit"]))}"')
        if 'opacity' in a:
            attrs.append(f'android:fillAlpha="{a["opacity"]}"')
        out.append('  <path ' + ' '.join(attrs) + '/>')
    out.append('</vector>')
    return '\n'.join(out) + '\n'

def main():
    src, dst = sys.argv[1], sys.argv[2]
    names = ICONS.split()
    for n in names:
        p = os.path.join(src, n + '.svg')
        if not os.path.exists(p):
            print('missing', n)
            continue
        res = 'ion_' + n.replace('-', '_') + '.xml'
        with open(os.path.join(dst, res), 'w') as f:
            f.write(convert(p))
    print('converted', len(names))

main()
