import xml.etree.ElementTree as ET, os, glob

base = r'C:\Program Files (x86)\Steam\steamapps\common\SpaceHaven\mods\ZergSwarm'
for rel in ('info.xml', 'library/haven.xml', 'library/texts.xml', 'library/animations.xml', 'library/textures.xml', 'patches/haven_ZergSwarm.xml'):
    ET.parse(os.path.join(base, rel))
    print('  -> XML valido:', rel)

anim_tree = ET.parse(os.path.join(base, 'library/animations.xml'))
for ap in anim_tree.findall('.//assetPos'):
    fn = ap.attrib.get('filename')
    if fn:
        p = os.path.join(base, 'textures', fn)
        assert os.path.isfile(p), f'PNG ausente referenciado por animations.xml: {fn}'

pngs = glob.glob(os.path.join(base, 'textures', '*.png'))
print(f'  -> Sprites verificados em textures/: {len(pngs)} arquivos PNG')
assert len(pngs) >= 75, f'Esperado >= 75 PNGs, encontrado {len(pngs)}'
assert os.path.isfile(os.path.join(base, 'ZergSwarm.jar')), 'JAR ausente!'
assert os.path.isfile(os.path.join(base, 'preview.png')), 'preview.png ausente!'