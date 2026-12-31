#!/usr/bin/env python3
"""Las planchas del casco: nueve bloques de largo por dos de alto, con su solape, sus remaches y las abolladuras suaves que quedan entre cuaderna y cuaderna.
Se dibuja una altura y de ella salen la sombra, el relieve para los shaders y el brillo. chapa.py <carpeta de texturas>"""
import sys, numpy as np
from PIL import Image
R, W, H = 32, 9 * 32, 2 * 32
out = sys.argv[1]

def noise(w, h, cell, seed):
    g = np.random.default_rng(seed).random((h // cell + 3, w // cell + 3)); k = max(1, round(w / cell)); g[:, k:] = g[:, :g.shape[1] - k]
    y, x = np.mgrid[0:h, 0:w].astype(float); y /= cell; x *= max(1, round(w / cell)) / w; i, j = y.astype(int), x.astype(int); fy, fx = y - i, x - j
    fy, fx = fy * fy * (3 - 2 * fy), fx * fx * (3 - 2 * fx)
    return (g[i, j] * (1 - fx) + g[i, j + 1] * fx) * (1 - fy) + (g[i + 1, j] * (1 - fx) + g[i + 1, j + 1] * fx) * fy

def plate(riveted, seed):
    y, x = np.mgrid[0:H, 0:W].astype(float)
    # Entre cuaderna y cuaderna la chapa se hunde un poco: es lo que se ve en los costados de los barcos viejos cuando les da la luz de lado.
    frame = 29.0
    h = -0.9 * np.sin(np.pi * ((x + 6) % frame) / frame) ** 2 * np.sin(np.pi * np.clip((y + 1) / (H + 1), 0, 1)) ** 0.7 * (0.5 + 0.8 * noise(W, H, 32, seed))
    h += 0.5 * (noise(W, H, 16, seed + 1) - 0.5) + 0.16 * (noise(W, H, 4, seed + 2) - 0.5)
    ao = np.ones((H, W))
    if riveted:
        # Solape: el canto de abajo monta sobre la plancha siguiente. El de arriba queda debajo de la anterior, a la sombra.
        h += 1.6 * np.clip((y - (H - 13)) / 2, 0, 1)
        ao *= 1 - 0.55 * np.exp(-y / 1.6)
        # La junta de tope, con su cubrejunta.
        d = np.minimum(x, W - 1 - x)
        h += 1.1 * (d < 11); ao *= 1 - 0.5 * np.exp(-np.abs(d - 11.5) / 0.9) * (d > 10); ao *= np.where(d < 0.6, 0.5, 1)
        spots = [(cx, cy) for cy in (H - 9.5, H - 3.5) for cx in np.arange(4, W, 8.0)] + [(cx, cy) for cx in (3.5, 8.5, W - 3.5, W - 8.5) for cy in np.arange(6, H - 13, 8.0)]
        # Y los de cada cuaderna, mas separados.
        spots += [(cx, cy) for cx in np.arange(frame - 6, W - 12, frame) for cy in np.arange(7, H - 12, 11.0)]
        for cx, cy in spots:
            r = np.hypot(x - cx, y - cy)
            h += 1.25 * np.sqrt(np.clip(1 - (r / 1.7) ** 2, 0, 1)); ao *= 1 - 0.32 * np.exp(-((r - 2.0) / 0.7) ** 2)
    else:
        # Soldada: solo el cordon, fino y algo irregular.
        d = np.minimum(x, W - 1 - x); e = np.minimum(y, H - 1 - y)
        for q in (d, e): h += 0.55 * np.exp(-(q / 1.1) ** 2) * (0.8 + 0.4 * noise(W, H, 4, seed + 5)); ao *= 1 - 0.14 * np.exp(-((q - 2.2) / 0.9) ** 2)
    up = np.pad(h, 1, mode='edge'); up[:, 0], up[:, -1] = up[:, -2], up[:, 1]
    gx, gy = (up[1:-1, 2:] - up[1:-1, :-2]) / 2, (up[2:, 1:-1] - up[:-2, 1:-1]) / 2
    n = np.dstack([-gx, -gy, np.full_like(h, 1.55)]); n /= np.linalg.norm(n, axis=2, keepdims=True)
    light = np.array([-0.34, -0.62, 0.71]); light /= np.linalg.norm(light)
    shade = np.clip(n @ light, 0, 1) / light[2]
    # Churretes muy suaves: el agua baja siempre por los mismos sitios.
    streak = noise(W, H * 4, 5, seed + 3)[::4][:H]; grime = 1 - 0.07 * np.clip(streak - 0.45, 0, 1) * 2
    v = 0.80 * (0.42 + 0.58 * shade) * ao * grime * (0.985 + 0.03 * noise(W, H, 2, seed + 4))
    return np.clip(v, 0, 1), n, ao, h

def lit(h, ao, k=1.55):
    up = np.pad(h, 1, mode='edge'); up[:, 0], up[:, -1] = up[:, -2], up[:, 1]
    gx, gy = (up[1:-1, 2:] - up[1:-1, :-2]) / 2, (up[2:, 1:-1] - up[:-2, 1:-1]) / 2
    n = np.dstack([-gx, -gy, np.full_like(h, k)]); n /= np.linalg.norm(n, axis=2, keepdims=True)
    light = np.array([-0.34, -0.62, 0.71]); light /= np.linalg.norm(light)
    return n, 0.80 * (0.42 + 0.58 * np.clip(n @ light, 0, 1) / light[2]) * ao

def bulkhead(seed):
    """Mamparo: chapa lisa con refuerzos verticales cada tres cuartos de metro."""
    y, x = np.mgrid[0:H, 0:W].astype(float); h = 0.4 * (noise(W, H, 16, seed) - 0.5) + 0.14 * (noise(W, H, 4, seed + 1) - 0.5); ao = np.ones((H, W))
    d = np.abs((x + 12) % 24 - 12)
    h += 2.6 * np.clip((3.4 - d) / 1.2, 0, 1); ao *= 1 - 0.42 * np.exp(-np.clip(d - 3.4, 0, 99) / 1.8) * (d > 3.0)
    e = np.minimum(y, H - 1 - y); h += 0.5 * np.exp(-(e / 1.1) ** 2)
    for cx in np.arange(0, W + 1, 24):
        for cy in np.arange(5, H, 9):
            r = np.hypot(x - cx, y - cy); h += 0.9 * np.sqrt(np.clip(1 - (r / 1.4) ** 2, 0, 1))
    n, v = lit(h, ao); return v * (0.985 + 0.03 * noise(W, H, 2, seed + 4)), n, ao, h

def teak(seed):
    """Cubierta de teca: tablas estrechas a lo largo, con la brea negra entre una y otra y los tapones de los tornillos."""
    rng = np.random.default_rng(seed); y, x = np.mgrid[0:H, 0:W].astype(float); w = 5.0; row = np.floor((y + 0.5) / (H / 13)).astype(int); inside = (y + 0.5) % (H / 13)
    tone = rng.random(14); butt = rng.integers(0, W, 14); grain = noise(W, H * 3, 6, seed)[::3][:H] * 0.6 + noise(W, H, 2, seed + 1) * 0.4
    v = 0.74 + 0.14 * (tone[row] - 0.5) + 0.11 * (grain - 0.5); h = np.zeros((H, W)); ao = np.ones((H, W))
    seam = inside < 1.0; end = np.abs((x - butt[row]) % W) < 1.0; v = np.where(seam | end, 0.17, v); h -= 0.8 * (seam | end)
    for r in range(13):
        for off in (3, -3):
            cx = (butt[r] + off) % W; cy = (r + 0.62) * H / 13; v = np.where(np.hypot(x - cx, y - cy) < 0.9, v * 0.72, v)
    n, _ = lit(h, ao); return v, n, ao, h

def tread(seed):
    """Cubierta de acero: chapa con lagrimas en relieve, para no resbalar."""
    y, x = np.mgrid[0:H, 0:W].astype(float); h = 0.3 * (noise(W, H, 16, seed) - 0.5); ao = np.ones((H, W))
    for j in range(H // 4 + 1):
        for i in range(W // 8 + 1):
            cx, cy, a = i * 8 + (j % 2) * 4 + 2, j * 4 + 2, 0.7 if (i + j) % 2 else -0.7
            dx, dy = (x - cx + W / 2) % W - W / 2, y - cy; u, t = dx * np.cos(a) + dy * np.sin(a), -dx * np.sin(a) + dy * np.cos(a)
            h += 0.9 * np.sqrt(np.clip(1 - (u / 2.7) ** 2 - (t / 0.95) ** 2, 0, 1))
    d, e = np.minimum(x, W - 1 - x), np.minimum(y, H - 1 - y)
    for q in (d, e): ao *= np.where(q < 0.8, 0.62, 1)
    n, v = lit(h, ao); return v, n, ao, h

def cells(seed):
    """Doble fondo: varengas y longitudinales con sus agujeros de aligeramiento."""
    y, x = np.mgrid[0:H, 0:W].astype(float); h = 0.3 * (noise(W, H, 16, seed) - 0.5); ao = np.ones((H, W)); v0 = 1.0
    for r in range(2):
        for c in range(9):
            cx, cy = c * R + R / 2, r * R + R / 2; q = np.hypot((x + .5 - cx) / 8.5, (y + .5 - cy) / 6.0)
            h += 1.5 * np.exp(-((q - 1.12) / 0.13) ** 2); ao = np.where(q < 1, 0.16 + 0.20 * np.clip((y - cy) / 6 + 0.5, 0, 1), ao)
    d, e = np.abs((x + 16) % 32 - 16), np.abs((y + 16) % 32 - 16)
    h += 1.6 * np.clip((3 - np.minimum(d, e)) / 1.2, 0, 1); ao *= 1 - 0.35 * np.exp(-np.clip(np.minimum(d, e) - 3, 0, 99) / 1.5) * (np.minimum(d, e) > 2.6)
    n, v = lit(h, ao); return v, n, ao, h

def corrugated(seed, pitch, deep, seams):
    """Chapa ondulada en trapecios: el costado de un contenedor o el mamparo de un granelero."""
    y, x = np.mgrid[0:H, 0:W].astype(float); t = np.abs((x + pitch / 4) % pitch - pitch / 2) / (pitch / 2)
    h = deep * np.clip((t - 0.28) / 0.34, 0, 1) + 0.12 * (noise(W, H, 4, seed) - 0.5); ao = 1 - 0.20 * np.exp(-((t - 0.24) / 0.10) ** 2)
    if seams: e = np.minimum(y, H - 1 - y); h += 1.4 * np.clip((3 - e) / 1.0, 0, 1); ao = ao * (1 - 0.35 * np.exp(-np.clip(e - 3, 0, 99) / 1.2) * (e > 2.6))
    n, v = lit(h, ao); return v * (0.985 + 0.03 * noise(W, H, 2, seed + 4)), n, ao, h

def smooth(seed, wave=0.35):
    """Fibra pulida: casi un espejo, con una ondulacion muy larga y la linea del molde."""
    y, x = np.mgrid[0:H, 0:W].astype(float); h = wave * (noise(W, H, 32, seed) - 0.5) * 2; ao = np.ones((H, W))
    n, v = lit(h, ao, 2.2); return v * (0.99 + 0.02 * noise(W, H, 32, seed + 2)) * 1.06, n, ao, h

def grit(seed):
    """Cubierta moderna: pintura con grano, para no resbalar, y cordones de soldadura."""
    y, x = np.mgrid[0:H, 0:W].astype(float); g = noise(W, H, 1, seed); h = 0.55 * (g - 0.5) + 0.3 * (noise(W, H, 16, seed + 1) - 0.5); ao = np.ones((H, W))
    d, e = np.minimum(x, W - 1 - x), np.minimum(y, H - 1 - y)
    for q in (d, e): h += 0.8 * np.exp(-(q / 1.0) ** 2)
    n, v = lit(h, ao); return v * (0.93 + 0.10 * g), n, ao, h

def carbon(seed):
    """Fibra de carbono: el tejido cruzado."""
    y, x = np.mgrid[0:H, 0:W].astype(int); a = ((x // 2 + y // 2) % 4 < 2); f = np.where(a, (x % 2) * 0.5 + 0.25, (y % 2) * 0.5 + 0.25)
    v = np.where(a, 0.62 + 0.24 * f, 0.36 + 0.20 * f); h = 0.3 * f; n, _ = lit(h, np.ones((H, W)), 2.0); return v, n, np.ones((H, W)), h

def planking(seed, rows, lap, wander, tone):
    """Tablazon de un casco de madera: tablas a lo largo con sus clavos; lap, lo que monta cada una sobre la de abajo (tingladillo)."""
    rng = np.random.default_rng(seed); y, x = np.mgrid[0:H, 0:W].astype(float); t = H / rows; row = np.floor((y + .5) / t).astype(int) % rows; inside = ((y + .5) % t) / t
    shades = rng.random(rows); butt = rng.integers(20, W - 20, rows); grain = noise(W, H * 4, 9, seed)[::4][:H] * 0.55 + noise(W, H * 2, 3, seed + 1)[::2][:H] * 0.45
    v = tone * (0.90 + 0.20 * (shades[row] - 0.5) + 0.34 * (grain - 0.5)); h = 0.4 * (grain - 0.5); ao = np.ones((H, W))
    end = np.abs(x - butt[row]) < 0.8
    if lap: h += 2.4 * inside; ao *= 1 - 0.55 * np.exp(-inside * t / 1.5)
    else: ao *= np.where(inside * t < 1, 0.42, 1); h -= 0.7 * (inside * t < 1)
    ao *= np.where(end, 0.45, 1); h -= 0.6 * end
    for r in range(rows):
        for cx in np.arange(8, W, 24):
            for dy in (0.32, 0.72):
                q = np.hypot(x - cx, y - (r + dy) * t); v = np.where(q < 1.0, v * 0.55, v)
    n, sh = lit(h, ao); return v * (sh / 0.8), n, ao, h

def copper(seed):
    """Fondo forrado de planchas de cobre, clavadas y solapadas, como el de una fragata."""
    y, x = np.mgrid[0:H, 0:W].astype(float); pw, ph = 36.0, 16.0; r = np.floor(y / ph).astype(int); xx = x + (r % 2) * pw / 2; c = np.floor(xx / pw).astype(int) % 8; u, w = xx % pw, y % ph
    tone = np.random.default_rng(seed).random((5, 9))[r % 5, c]; h = 0.9 * np.clip((w - ph + 3) / 1.5, 0, 1) + 0.5 * (noise(W, H, 8, seed) - 0.5); ao = (1 - 0.5 * np.exp(-w / 1.1)) * (1 - 0.45 * np.exp(-u / 0.8))
    for ex in (np.minimum(u, pw - u),): h += 0.8 * ((np.abs(ex - 3) < 0.9) & (np.abs(w % 4 - 2) < 0.9))
    h += 0.8 * ((np.abs(w - ph + 2.5) < 0.9) & (np.abs(u % 4 - 2) < 0.9)); n, v = lit(h, ao); return v * (0.86 + 0.26 * tone), n, ao, h

def canvas(seed):
    """Lona de una vela: panos cosidos, con la trama a la vista."""
    y, x = np.mgrid[0:H, 0:W].astype(float); d = np.minimum((x + 1) % 48, 47 - (x + 1) % 48); weave = 0.06 * ((x + y) % 2) + 0.05 * noise(W, H, 2, seed)
    h = 0.9 * (noise(W, H, 32, seed + 1) - 0.5) * 2 + 0.6 * (d < 2.5); ao = 1 - 0.16 * np.exp(-((d - 2.8) / 0.8) ** 2) - 0.14 * ((d < 1) & (y % 4 < 2)); n, v = lit(h, ao, 2.0); return v * (0.95 + weave), n, ao, h

def slats(seed):
    """Teca sintetica de yate: tiras grises con junta de goma clara."""
    y, x = np.mgrid[0:H, 0:W].astype(float); t = 8.0; inside = (y + .5) % t; g = noise(W, H * 3, 7, seed)[::3][:H]; v = 0.80 + 0.10 * (g - 0.5); seam = inside < 1.4; v = np.where(seam, 0.24, v); h = -0.5 * seam; ao = np.ones((H, W)); n, _ = lit(h, ao); return v, n, ao, h

ALL = {'remachada': plate(True, 11), 'soldada': plate(False, 47), 'mamparo': bulkhead(71), 'teca': teak(83), 'cubierta': tread(97), 'doble_fondo': cells(101),
       'corrugado': corrugated(131, 32.0, 5.0, False), 'contenedor': corrugated(137, 9.6, 2.4, True), 'fibra': smooth(139), 'antideslizante': grit(149), 'carbono': carbon(151), 'aluminio': plate(False, 157),
       'tablazon': planking(163, 8, False, 0, 0.80), 'tingladillo': planking(167, 8, True, 0, 0.80), 'cubierta_pino': planking(173, 10, False, 0, 0.84), 'cobre': copper(179), 'vela': canvas(181), 'teca_sintetica': slats(191)}
for name, (v, n, ao, h) in ALL.items():
    v = np.clip(v, 0, 1)
    rgb = np.dstack([v * 255] * 3 + [np.full_like(v, 255)]).round().astype(np.uint8)
    # LabPBR: relieve en rojo y verde, oclusion en azul, altura en opacidad.
    nn = np.dstack([(n[..., 0] * 1.5).clip(-1, 1) * 127.5 + 127.5, (n[..., 1] * 1.5).clip(-1, 1) * 127.5 + 127.5, ao * 255, np.full_like(v, 255)]).round().clip(0, 255).astype(np.uint8)
    # Pintura vieja: algo de brillo en los remaches y los cantos, y nada de espejo.
    sm = np.dstack([(40 if name == 'teca' else 90) + 40 * np.clip(h, 0, 2) / 2, np.full_like(v, 12), np.zeros_like(v), np.full_like(v, 255)]).round().astype(np.uint8)
    for row in range(2):
        for col in range(9):
            box = (slice(row * R, (row + 1) * R), slice(col * R, (col + 1) * R))
            for kind, img in (('', rgb), ('_n', nn), ('_s', sm)): Image.fromarray(img[box], 'RGBA').save(f'{out}/{name}{row}_{col}{kind}.png')
    # Muestra: cuatro hiladas a rompejuntas, tenida.
    if len(sys.argv) > 2:
        rows = [np.roll(rgb[..., :3], -(k * 4 * R if name in ('remachada', 'soldada', 'cubierta', 'antideslizante', 'aluminio', 'teca') else 0), axis=1) for k in range(5)]
        tint = {'remachada': (30, 31, 36), 'soldada': (142, 42, 34), 'mamparo': (205, 208, 200), 'teca': (178, 134, 82), 'cubierta': (112, 116, 118), 'doble_fondo': (120, 60, 48), 'corrugado': (196, 190, 170), 'contenedor': (36, 92, 150),
                'fibra': (232, 234, 236), 'antideslizante': (54, 104, 78), 'carbono': (58, 60, 66), 'aluminio': (188, 194, 200), 'tablazon': (138, 92, 54), 'tingladillo': (160, 112, 66), 'cubierta_pino': (206, 168, 112), 'cobre': (184, 104, 66), 'vela': (236, 226, 200), 'teca_sintetica': (150, 140, 126)}[name]
        m = np.vstack(rows).astype(float) / 255 * np.array(tint) * 1.25
        Image.fromarray(m.clip(0, 255).astype(np.uint8)).resize((W * 3, H * 15), 0).save(f'{sys.argv[2]}/{name}.png')
