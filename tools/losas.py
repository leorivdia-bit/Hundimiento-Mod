#!/usr/bin/env python3
"""Losas y escaleras de las chapas y maderas del mod: el dibujo de la chapa ya tenido, los modelos, las recetas y los nombres. losas.py <carpeta resources>"""
import sys, json, os, re, glob, numpy as np
from PIL import Image
R = sys.argv[1]; A = R + '/assets/hundimiento/'; D = R + '/data/'; C = A + 'textures/block/chapa/'
def hx(c, k=1.25):
    """El tinte, como HullBlock.tint: sin recortar ningun canal, para no perder el tono."""
    v = np.array([(c >> s) & 255 for s in (16, 8, 0)]); return v * min(k, 255 / v.max()) / 255
KINDS = {'plancha_blanca': ('casco_c01_1_3', hx(0xF6EAD0, 1.147), 'plancha_remachada_white', 'blanca', 'white plate'), 'plancha_negra': ('casco_o01_1_3', hx(0x373635, 1.5), 'plancha_remachada_black', 'negra', 'black plate'),
         'plancha_roja': ('casco_c02_1_3', hx(0x8E4A36, 1.147), 'plancha_remachada_red', 'roja', 'red plate'), 'plancha_gris': ('casco_c03_1_3', hx(0xB6B2A6, 1.147), 'plancha_remachada_light_gray', 'gris', 'grey plate'),
         'plancha_crema': ('casco_c01_1_5', hx(0xD8A068, 1.147), 'plancha_remachada_yellow', 'crema', 'buff plate'), 'teca': ('teca0_3', hx(0x9A7749), 'cubierta_teca', 'de teca', 'teak'), 'tingladillo_blanco': ('tingladillo0_3', hx(0xE6DAC0), 'tingladillo_blanco', 'de tingladillo blanco', 'white clinker')}
def w(f, o): os.makedirs(os.path.dirname(f), exist_ok=True); json.dump(o, open(f, 'w'), indent=2)
axe, pick, light = [], [], []
for id, (art, tint, src, es, en) in KINDS.items():
    im = np.asarray(Image.open(C + art + '.png').convert('RGB'), float) / 255; Image.fromarray((np.clip(im * tint, 0, 1) * 255).round().astype(np.uint8)).save(f'{A}textures/block/losa_{id}.png')
    for k in ('_n', '_s'): Image.open(C + art + k + '.png').save(f'{A}textures/block/losa_{id}{k}.png')
    T = {k: f'hundimiento:block/losa_{id}' for k in ('bottom', 'top', 'side')}; L, E = f'{id}_losa', f'{id}_escalera'
    for m, par in ((L, 'slab'), (L + '_arriba', 'slab_top'), (E, 'stairs'), (E + '_dentro', 'inner_stairs'), (E + '_fuera', 'outer_stairs')): w(f'{A}models/block/{m}.json', {'parent': f'minecraft:block/{par}', 'textures': T})
    w(f'{A}models/block/{L}_doble.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': T['side']}})
    for n in (L, E): w(f'{A}models/item/{n}.json', {'parent': f'hundimiento:block/{n}'})
    w(f'{A}blockstates/{L}.json', {'variants': {'type=bottom': {'model': f'hundimiento:block/{L}'}, 'type=top': {'model': f'hundimiento:block/{L}_arriba'}, 'type=double': {'model': f'hundimiento:block/{L}_doble'}}})
    V = {}; face = {'east': 0, 'south': 90, 'west': 180, 'north': 270}
    for f, y in face.items():
        for half in ('bottom', 'top'):
            for sh in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right'):
                r = y; m = E + ('_dentro' if 'inner' in sh else '_fuera' if 'outer' in sh else '')
                if half == 'bottom' and sh.endswith('left'): r -= 90
                if half == 'top' and sh.endswith('right'): r += 90
                v = {'model': f'hundimiento:block/{m}'}
                if half == 'top': v['x'] = 180
                if r % 360: v['y'] = r % 360
                if len(v) > 1: v['uvlock'] = True
                V[f'facing={f},half={half},shape={sh}'] = v
    w(f'{A}blockstates/{E}.json', {'variants': V})
    w(f'{D}hundimiento/recipe/{L}.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': ['###'], 'key': {'#': {'item': f'hundimiento:{src}'}}, 'result': {'id': f'hundimiento:{L}', 'count': 6}})
    w(f'{D}hundimiento/recipe/{E}.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': ['#  ', '## ', '###'], 'key': {'#': {'item': f'hundimiento:{src}'}}, 'result': {'id': f'hundimiento:{E}', 'count': 4}})
    w(f'{D}hundimiento/loot_table/blocks/{E}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'hundimiento:{E}'}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
    w(f'{D}hundimiento/loot_table/blocks/{L}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'hundimiento:{L}', 'functions': [{'function': 'minecraft:set_count', 'count': 2, 'conditions': [{'condition': 'minecraft:block_state_property', 'block': f'hundimiento:{L}', 'properties': {'type': 'double'}}]}, {'function': 'minecraft:explosion_decay'}]}]}]})
    (axe if id in ('teca', 'tingladillo_blanco') else pick).extend([f'hundimiento:{L}', f'hundimiento:{E}']); light += [f'hundimiento:{L}', f'hundimiento:{E}']
    for f in glob.glob(A + 'lang/*.json'):
        o = json.load(open(f)); s = os.path.basename(f).startswith('es')
        o[f'block.hundimiento.{L}'] = (f'Losa {es}' if id.startswith(('teca', 'ting')) else f'Losa de plancha {es}') if s else f'{en.capitalize()} slab'
        o[f'block.hundimiento.{E}'] = (f'Escalera {es}' if id.startswith(('teca', 'ting')) else f'Escalera de plancha {es}') if s else f'{en.capitalize()} stairs'
        json.dump(o, open(f, 'w'), indent=2, ensure_ascii=False)
def tag(f, v):
    o = json.load(open(f)) if os.path.exists(f) else {'values': []}; o['values'] += [x for x in v if x not in o['values']]; w(f, o)
tag(D + 'minecraft/tags/block/mineable/pickaxe.json', pick); tag(D + 'minecraft/tags/block/mineable/axe.json', axe); tag(D + 'sable/tags/block/super_light.json', light)
tag(D + 'minecraft/tags/block/stairs.json', [x for x in light if x.endswith('escalera')]); tag(D + 'minecraft/tags/block/slabs.json', [x for x in light if x.endswith('losa')])
