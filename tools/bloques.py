#!/usr/bin/env python3
"""Ficheros de los bloques de casco: estados, modelos, botin, recetas, etiquetas y nombres. Se leen de Hulls.java para no repetir la lista. bloques.py, desde la raiz."""
import json, os, re, glob
R = 'src/main/resources/'; A = R + 'assets/hundimiento/'; D = R + 'data/hundimiento/'
src = open('src/main/java/com/leorivdia/hundimiento/plate/Hulls.java').read()
styles = re.findall(r'^        [A-Z_]+\("(\w+)", "(\w+)", (true|false), \w+, (?:true|false), SoundType\.(\w+), Role\.(\w+)\)', src, re.M)
DYES = 'white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split()
ES = dict(white='blanca', orange='naranja', magenta='magenta', light_blue='azul claro', yellow='crema', lime='verde lima', pink='rosa', gray='gris', light_gray='gris claro', cyan='turquesa', purple='morada', blue='azul marino', brown='marrón', green='verde', red='roja', black='negra')
EN = dict(white='White', orange='Orange', magenta='Magenta', light_blue='Light Blue', yellow='Buff', lime='Lime', pink='Pink', gray='Gray', light_gray='Light Gray', cyan='Teal', purple='Purple', blue='Navy Blue', brown='Brown', green='Green', red='Antifouling Red', black='Black')
MASC = {'blanca': 'blanco', 'roja': 'rojo', 'negra': 'negro', 'morada': 'morado'}
NAMES = {'plancha_remachada': ('Plancha remachada', '%s Riveted Hull Plate'), 'plancha_soldada': ('Plancha soldada', '%s Welded Hull Plate'), 'mamparo': ('Mamparo estanco', 'Watertight Bulkhead'), 'mamparo_verde': ('Mamparo verde de máquinas', 'Engine Room Bulkhead'),
 'mamparo_corrugado': ('Mamparo corrugado de granelero', 'Corrugated Bulkhead'), 'doble_fondo': ('Doble fondo', 'Double Bottom'), 'cubierta_acero': ('Cubierta de acero con lágrimas', 'Steel Tread Deck'), 'cubierta_acero_roja': ('Cubierta de acero roja', 'Red Steel Deck'),
 'cubierta_antideslizante_verde': ('Cubierta antideslizante verde', 'Green Non-skid Deck'), 'cubierta_antideslizante_gris': ('Cubierta antideslizante gris', 'Gray Non-skid Deck'), 'cubierta_antideslizante_roja': ('Cubierta antideslizante roja', 'Red Non-skid Deck'), 'cubierta_antideslizante_azul': ('Cubierta antideslizante azul', 'Blue Non-skid Deck'),
 'cubierta_teca': ('Cubierta de teca', 'Teak Deck'), 'cubierta_teca_vieja': ('Cubierta de teca envejecida', 'Weathered Teak Deck'), 'cubierta_teca_sintetica': ('Cubierta de teca sintética', 'Synthetic Teak Deck'), 'cubierta_pino': ('Cubierta de pino', 'Pine Deck'),
 'tablazon_roble': ('Tablazón de roble', 'Oak Planking'), 'tablazon_embreada': ('Tablazón embreada', 'Tarred Planking'), 'tablazon_ocre': ('Tablazón ocre', 'Ochre Planking'), 'tablazon_blanca': ('Tablazón blanca', 'White Planking'),
 'tingladillo_roble': ('Tingladillo de roble', 'Oak Clinker Planking'), 'tingladillo_blanco': ('Tingladillo blanco', 'White Clinker Planking'), 'tingladillo_azul': ('Tingladillo azul', 'Blue Clinker Planking'), 'tingladillo_verde': ('Tingladillo verde', 'Green Clinker Planking'),
 'forro_cobre': ('Forro de cobre', 'Copper Sheathing'), 'forro_cobre_viejo': ('Forro de cobre envejecido', 'Weathered Copper Sheathing'), 'aluminio_naval': ('Aluminio naval', 'Marine Aluminium'), 'fibra': ('Fibra de vidrio', '%s Gelcoat Fibreglass'), 'fibra_carbono': ('Fibra de carbono', 'Carbon Fibre'),
 'contenedor': ('Contenedor', '%s Shipping Container'), 'vela': ('Lona de vela', '%s Sailcloth')}
IRON, BASE = 'minecraft:iron_ingot', {'white': 'minecraft:white_dye'}
def put(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True); open(path, 'w').write(json.dumps(obj, indent=2, ensure_ascii=False) + '\n')
def shaped(rows, key, out, n): return {'type': 'minecraft:crafting_shaped', 'category': 'building', 'group': 'hundimiento', 'pattern': rows, 'key': {k: ({'tag': v[1:]} if v[0] == '#' else {'item': v}) for k, v in key.items()}, 'result': {'id': 'hundimiento:' + out, 'count': n}}
put(A + 'models/block/casco.json', {'parent': 'minecraft:block/block', 'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {s: {'texture': '#all', 'cullface': s, 'tintindex': 0} for s in ('down', 'up', 'north', 'south', 'west', 'east')}}]})
ids, wood, metal, names = [], [], [], []
PAINT = {a.lower(): int(b, 16) for a, b in re.findall(r'case ([A-Z_]+) -> 0x([0-9A-F]{6})', src)}
def first(art, dye):
    """El trozo que se ve en la mano: ver HullModel.sprite y HullBlock.dark."""
    if art != 'casco': return art + '0_4'
    p = PAINT[dye]; return 'casco_' + ('o' if .3 * (p >> 16) + .59 * (p >> 8 & 255) + .11 * (p & 255) < 80 else 'c') + '00_0_4'
for id, art, dyed, sound, role in styles:
    for dye in (DYES if dyed == 'true' else [None]):
        name = id + ('_' + dye if dye else ''); ids.append(name); (wood if sound == 'WOOD' else metal if sound != 'WOOL' else []).append('hundimiento:' + name)
        put(A + f'blockstates/{name}.json', {'variants': {'': {'model': f'hundimiento:block/{name}'}}})
        put(A + f'models/block/{name}.json', {'parent': 'hundimiento:block/casco', 'textures': {'all': f'hundimiento:block/chapa/{first(art, dye)}', 'particle': f'hundimiento:block/chapa/{first(art, dye)}'}})
        put(A + f'models/item/{name}.json', {'parent': f'hundimiento:block/{name}'})
        put(D + f'loot_table/blocks/{name}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'hundimiento:' + name}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
        d = f'minecraft:{dye}_dye'
        r = {'plancha_remachada': (['INI', 'IDI', 'INI'], {'I': IRON, 'N': 'minecraft:iron_nugget', 'D': d}, 24), 'plancha_soldada': (['III', 'IDI', 'III'], {'I': IRON, 'D': d}, 32), 'mamparo': (['IBI', 'IBI', 'IBI'], {'I': IRON, 'B': 'minecraft:iron_bars'}, 32), 'mamparo_verde': (['IBI', 'IDI', 'IBI'], {'I': IRON, 'B': 'minecraft:iron_bars', 'D': 'minecraft:green_dye'}, 32),
             'mamparo_corrugado': (['I I', ' I ', 'I I'], {'I': IRON}, 20), 'doble_fondo': (['III', 'I I', 'III'], {'I': IRON}, 16), 'cubierta_acero': (['   ', 'III', 'NNN'], {'I': IRON, 'N': 'minecraft:iron_nugget'}, 12), 'cubierta_teca': (['PPP', 'SSS', 'PPP'], {'P': 'minecraft:jungle_planks', 'S': 'minecraft:dried_kelp'}, 12),
             'cubierta_pino': (['PPP', 'SSS', 'PPP'], {'P': 'minecraft:spruce_planks', 'S': 'minecraft:dried_kelp'}, 12), 'tablazon_roble': (['PPP', 'PNP', 'PPP'], {'P': 'minecraft:oak_planks', 'N': 'minecraft:iron_nugget'}, 12), 'tingladillo_roble': (['PP ', ' PP', 'PPN'], {'P': 'minecraft:oak_planks', 'N': 'minecraft:iron_nugget'}, 12),
             'forro_cobre': (['CCC', 'CNC', 'CCC'], {'C': 'minecraft:copper_ingot', 'N': 'minecraft:iron_nugget'}, 32), 'aluminio_naval': (['IQI', 'Q Q', 'IQI'], {'I': IRON, 'Q': 'minecraft:quartz'}, 24), 'fibra': (['GSG', 'SDS', 'GSG'], {'G': 'minecraft:glass_pane', 'S': 'minecraft:slime_ball', 'D': d}, 32), 'fibra_carbono': (['CSC', 'SCS', 'CSC'], {'C': 'minecraft:coal', 'S': 'minecraft:string'}, 16),
             'contenedor': (['III', 'NDN', 'III'], {'I': IRON, 'N': 'minecraft:iron_nugget', 'D': d}, 24), 'vela': (['WSW', 'SDS', 'WSW'], {'W': '#minecraft:wool', 'S': 'minecraft:string', 'D': d}, 16), 'cubierta_teca_sintetica': (['BKB', 'BKB', 'BKB'], {'B': 'minecraft:gray_concrete_powder', 'K': 'minecraft:dried_kelp'}, 16)}.get(id)
        if r: put(D + f'recipe/{name}.json', shaped(*r[:2], name, r[2]))
        else:
            # Las demas son una variante pintada de otra.
            base, paint = {'cubierta_acero_roja': ('cubierta_acero', 'red'), 'cubierta_antideslizante_verde': ('cubierta_acero', 'green'), 'cubierta_antideslizante_gris': ('cubierta_acero', 'gray'), 'cubierta_antideslizante_roja': ('cubierta_acero_roja', 'red'), 'cubierta_antideslizante_azul': ('cubierta_acero', 'blue'), 'cubierta_teca_vieja': ('cubierta_teca', 'light_gray'), 'tablazon_embreada': ('tablazon_roble', 'black'),
                'tablazon_ocre': ('tablazon_roble', 'yellow'), 'tablazon_blanca': ('tablazon_roble', 'white'), 'tingladillo_blanco': ('tingladillo_roble', 'white'), 'tingladillo_azul': ('tingladillo_roble', 'blue'), 'tingladillo_verde': ('tingladillo_roble', 'green'), 'forro_cobre_viejo': ('forro_cobre', 'cyan')}[id]
            put(D + f'recipe/{name}.json', shaped(['BBB', 'BDB', 'BBB'], {'B': 'hundimiento:' + base, 'D': f'minecraft:{paint}_dye'}, name, 8))
        es, en = NAMES[id]
        if dye: c = ES[dye]; es += ' ' + (MASC.get(c, c) if id == 'contenedor' else c); en = en % EN[dye]
        names.append((name, es, en))
# Planchas conformadas: una por color, con todas sus formas en un solo dibujo (ver ShapedModel).
put(A + 'models/block/conformada.json', {'parent': 'minecraft:block/block', 'elements': [{'from': [0, 0, 8], 'to': [16, 16, 16], 'faces': {s: {'texture': '#all', 'tintindex': 0} for s in ('north', 'south', 'east', 'west', 'up', 'down')}, 'rotation': {'origin': [8, 8, 12], 'axis': 'y', 'angle': 22.5}}]})
for name, dye, base, es, en in [('plancha_conformada_black', 'black', None, 'Plancha conformada negra', 'Black Shaped Hull Plate'), ('plancha_conformada_white', 'white', None, 'Plancha conformada blanca', 'White Shaped Hull Plate'),
        ('plancha_conformada_yellow', 'yellow', None, 'Plancha conformada amarilla', 'Yellow Shaped Hull Plate'), ('plancha_conformada_red', 'red', None, 'Plancha conformada roja', 'Red Shaped Hull Plate'), ('plancha_filete', 'black', 'gold_nugget', 'Plancha con filete dorado', 'Gold-striped Hull Plate'),
        ('plancha_portillo_black', 'black', 'glass_pane', 'Plancha negra con portillo', 'Black Hull Plate with Porthole'), ('plancha_portillo_white', 'white', 'glass_pane', 'Plancha blanca con portillo', 'White Hull Plate with Porthole'),
        ('plancha_conformada_filete', 'black', 'gold_nugget', 'Plancha conformada con filete dorado', 'Gold-striped Shaped Hull Plate'), ('plancha_conformada_portillo_black', 'black', 'glass_pane', 'Plancha conformada negra con portillo', 'Black Shaped Plate with Porthole'),
        ('plancha_conformada_portillo_white', 'white', 'glass_pane', 'Plancha conformada blanca con portillo', 'White Shaped Plate with Porthole')]:
    form = 'conformada' in name; ids.append(name); metal.append('hundimiento:' + name)
    put(A + f'blockstates/{name}.json', {'variants': {'': {'model': f'hundimiento:block/{name}'}}})
    put(A + f'models/block/{name}.json', {'parent': 'hundimiento:block/' + ('conformada' if form else 'casco'), 'textures': {'all': f'hundimiento:block/chapa/{first("casco", dye)}', 'particle': f'hundimiento:block/chapa/{first("casco", dye)}'}})
    put(A + f'models/item/{name}.json', {'parent': f'hundimiento:block/{name}'})
    put(D + f'loot_table/blocks/{name}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'hundimiento:' + name}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
    plate = 'hundimiento:plancha_' + ('conformada_' if form else 'remachada_') + dye
    put(D + f'recipe/{name}.json', shaped(['PPP', 'PXP', 'PPP'], {'P': plate, 'X': 'minecraft:' + base}, name, 8) if base else shaped(['P  ', 'PP '], {'P': 'hundimiento:plancha_remachada_' + dye}, name, 6))
    names.append((name, es, en))
# Lo fino: regalas, barandillas, palos y ventanas (ver TrimModel).
for name, base, es, en, rec in [('regala_blanca', 'white_concrete', 'Regala blanca', 'White Gunwale', (['TTT', 'PPP'], {'T': 'hundimiento:cubierta_teca', 'P': 'hundimiento:plancha_remachada_white'}, 12)),
        ('regala_negra', 'black_concrete', 'Regala negra', 'Black Gunwale', (['TTT', 'PPP'], {'T': 'hundimiento:cubierta_teca', 'P': 'hundimiento:plancha_remachada_black'}, 12)),
        ('barandilla_blanca', 'white_concrete', 'Barandilla de barco', 'Ship Railing', (['NNN', 'IDI'], {'N': 'minecraft:iron_nugget', 'I': IRON, 'D': 'minecraft:white_dye'}, 12)),
        ('palo_ocre', 'yellow_terracotta', 'Palo de barco', 'Ship Mast', (['I', 'D', 'I'], {'I': 'minecraft:iron_block', 'D': 'minecraft:yellow_dye'}, 12)),
        ('palo_ocre_fino', 'yellow_terracotta', 'Mastelero', 'Ship Topmast', (['P', 'P'], {'P': 'hundimiento:palo_ocre'}, 4)),
        ('palo_blanco', 'white_concrete', 'Tubo blanco de barco', 'White Ship Tube', (['I', 'D', 'I'], {'I': 'minecraft:iron_block', 'D': 'minecraft:white_dye'}, 12)),
        ('palo_blanco_fino', 'white_concrete', 'Puntal blanco fino', 'Thin White Stanchion', (['P', 'P'], {'P': 'hundimiento:palo_blanco'}, 4)),
        ('pluma_blanca', 'white_concrete', 'Pluma de grúa blanca', 'White Crane Boom', (['  P', ' P ', 'P  '], {'P': 'hundimiento:palo_blanco'}, 4)),
        ('chimenea_ocre', 'yellow_concrete', 'Chapa de chimenea ocre', 'Buff Funnel Plate', ([' P ', 'P P', ' P '], {'P': 'hundimiento:plancha_remachada_yellow'}, 8)),
        ('chimenea_negra', 'black_concrete', 'Chapa de chimenea negra', 'Black Funnel Plate', ([' P ', 'P P', ' P '], {'P': 'hundimiento:plancha_remachada_black'}, 8)),
        ('chimenea_roja', 'red_concrete', 'Chapa de chimenea roja', 'Red Funnel Plate', ([' P ', 'P P', ' P '], {'P': 'hundimiento:plancha_remachada_red'}, 8)),
        ('chimenea_blanca', 'white_concrete', 'Chapa de chimenea blanca', 'White Funnel Plate', ([' P ', 'P P', ' P '], {'P': 'hundimiento:plancha_remachada_white'}, 8)),
        ('chimenea_gris', 'gray_concrete', 'Chapa de chimenea gris', 'Gray Funnel Plate', ([' P ', 'P P', ' P '], {'P': 'hundimiento:plancha_remachada_gray'}, 8)),
        ('manguerote_blanco', 'white_concrete', 'Manguerote de ventilación', 'Ventilator Cowl', (['PP', 'P ', 'P '], {'P': 'hundimiento:plancha_remachada_white'}, 2)),
        ('bita_negra', 'black_concrete', 'Bita de amarre', 'Mooring Bollard', (['I I', 'I I', 'III'], {'I': IRON}, 2)),
        ('cabrestante_negro', 'black_concrete', 'Cabrestante', 'Capstan', (['III', ' I ', 'III'], {'I': IRON}, 1)),
        ('molinete_negro', 'black_concrete', 'Molinete del ancla', 'Anchor Windlass', (['III', 'III'], {'I': IRON}, 1)),
        ('cadena_ancla', 'black_concrete', 'Cadena del ancla', 'Anchor Cable', (['I', 'I'], {'I': IRON}, 4)),
        ('cofa_ocre', 'yellow_concrete', 'Cofa del vigía', "Crow's Nest", (['P P', 'P P', 'PPP'], {'P': 'hundimiento:plancha_remachada_yellow'}, 1)),
        ('helice_tres', 'copper_block', 'Hélice de bronce de tres palas', 'Three-Bladed Bronze Propeller', ([' C ', ' I ', 'C C'], {'C': 'minecraft:copper_block', 'I': 'minecraft:iron_block'}, 1)),
        ('helice_cuatro', 'copper_block', 'Hélice de bronce de cuatro palas', 'Four-Bladed Bronze Propeller', ([' C ', 'CIC', ' C '], {'C': 'minecraft:copper_block', 'I': 'minecraft:iron_block'}, 1)),
        ('ancla', None, 'Ancla de barco', 'Ship Anchor', ([' I ', ' I ', 'III'], {'I': 'minecraft:iron_block'}, 1)),
        ('ventana_blanca', None, 'Ventana de barco blanca', 'White Ship Window', (['PGP', 'GGG', 'PGP'], {'P': 'hundimiento:plancha_remachada_white', 'G': 'minecraft:glass'}, 8))]:
    ids.append(name); metal.append('hundimiento:' + name)
    put(A + f'blockstates/{name}.json', {'variants': {'': {'model': f'hundimiento:block/{name}'}}})
    if base: put(A + f'models/block/{name}.json', {'parent': 'minecraft:block/block', 'textures': {'particle': f'minecraft:block/{base}'}})
    else: put(A + f'models/block/{name}.json', {'parent': 'minecraft:block/cube_all', 'render_type': 'minecraft:translucent', 'textures': {'all': f'hundimiento:block/{name}'}})
    if name == 'ancla':
        put(A + f'blockstates/{name}.json', {'variants': {f'facing={d}': {'model': 'hundimiento:block/ancla', 'y': r} for d, r in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})
        el = lambda a, b, rot=None: dict({'from': a, 'to': b, 'faces': {q: {'texture': '#all', 'uv': [0, 0, 8, 8]} for q in ('down', 'up', 'north', 'south', 'east', 'west')}}, **({'rotation': rot} if rot else {}))
        tilt = lambda a: {'origin': [8, 2, 12], 'axis': 'z', 'angle': a}
        put(A + 'models/block/ancla.json', {'parent': 'minecraft:block/block', 'textures': {'all': 'minecraft:block/gray_concrete', 'particle': 'minecraft:block/gray_concrete'}, 'elements': [
            el([6.5, 2, 12], [9.5, 20, 15]), el([5.5, 19, 11.5], [10.5, 21.5, 15.5]), el([1, -2, 11.5], [15, 2.5, 15.9]), el([-2, 0, 11], [2, 11, 14], tilt(22.5)), el([14, 0, 11], [18, 11, 14], tilt(-22.5))]})
    put(A + f'models/item/{name}.json', {'parent': f'hundimiento:block/{name}'})
    put(D + f'loot_table/blocks/{name}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'hundimiento:' + name}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
    put(D + f'recipe/{name}.json', shaped(*rec[:2], name, rec[2]))
    names.append((name, es, en))
put(D + 'recipe/remachadora.json', shaped([' II', ' SI', 'S  '], {'I': IRON, 'S': 'minecraft:stick'}, 'remachadora', 1))
def tag(path, values):
    old = json.load(open(path))['values'] if os.path.exists(path) else []
    put(path, {'replace': False, 'values': [v for v in old if not (isinstance(v, str) and v.startswith('hundimiento:') and v[12:] in ids)] + values})
tag(R + 'data/minecraft/tags/block/mineable/pickaxe.json', metal); tag(R + 'data/minecraft/tags/block/mineable/axe.json', wood)
# Pesan lo mismo que la lana con la que se hacen casi todos los cascos: cambiar un barco de una a otra no lo hunde.
put(R + 'data/sable/tags/block/super_light.json', {'replace': False, 'values': ['hundimiento:' + i for i in ids]})
extra = {'es': [('itemGroup.hundimiento', 'Hundimiento: barcos'), ('item.hundimiento.remachadora', 'Remachadora'), ('item.hundimiento.remachadora.uso', 'Clic en un casco de lana, hormigón o terracota: lo cambia por planchas del mismo color'), ('item.hundimiento.remachadora.agachado', 'Agachado: solo ese bloque'), ('item.hundimiento.remachadora.hecho', '%s planchas colocadas')],
         'en': [('itemGroup.hundimiento', 'Hundimiento: Ships'), ('item.hundimiento.remachadora', 'Rivet Gun'), ('item.hundimiento.remachadora.uso', 'Click a wool, concrete or terracotta hull to turn it into plating of the same colour'), ('item.hundimiento.remachadora.agachado', 'Sneaking: only that block'), ('item.hundimiento.remachadora.hecho', '%s plates riveted')]}
for f in glob.glob(A + 'lang/*.json'):
    t = json.load(open(f)); k = 'en' if '/en_' in f else 'es'
    for name, es, en in names: t['block.hundimiento.' + name] = es if k == 'es' else en
    for a, b in extra[k]: t[a] = b
    open(f, 'w').write(json.dumps(t, indent=2, ensure_ascii=False) + '\n')
print(len(ids), 'bloques')
