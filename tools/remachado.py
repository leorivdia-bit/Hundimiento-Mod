#!/usr/bin/env python3
"""El casco remachado de acero. Planchas de 9 x 1.9 m puestas en tracas alternas, una por fuera y la siguiente por dentro: la de fuera monta 15 cm sobre sus vecinas con dos filas de
remaches de 3 cm cada 12. Los topes montan igual, con tres filas. Las cuadernas van cada 90 cm y entre ellas la chapa cede unos milimetros, cada pano a su manera.
Se dibuja la altura, en pixeles de 1.5 cm, y de ella salen la luz, el relieve y el brillo. remachado.py <carpeta de texturas> [muestras]"""
import sys, numpy as np
from PIL import Image
R = 64; W, H = 9 * R, 2 * R; LAP = 10; VARIANTS = 4

def noise(rng, w, h, cx, cy):
    gw, gh = max(1, int(np.ceil(w / cx))), max(1, int(np.ceil(h / cy))); g = rng.random((gh + 2, gw + 2))
    y, x = np.mgrid[0:h, 0:w].astype(float); y = y / h * gh; x = x / w * gw; i, j = y.astype(int), x.astype(int); fy, fx = y - i, x - j
    fy, fx = fy * fy * (3 - 2 * fy), fx * fx * (3 - 2 * fx)
    return (g[i, j] * (1 - fx) + g[i, j + 1] * fx) * (1 - fy) + (g[i + 1, j] * (1 - fx) + g[i + 1, j + 1] * fx) * fy

def fbm(rng, w, h, cx, cy, n=4):
    s = t = 0; a = 1
    for k in range(n): s = s + a * noise(rng, w, h, max(1, cx / 2 ** k), max(1, cy / 2 ** k)); t += a; a *= .55
    return s / t

def plate(outer, seed):
    rng = np.random.default_rng(seed); y, x = np.mgrid[0:H, 0:W].astype(float) + .5
    frame = .914 * R; off = rng.uniform(0, frame)
    # Lo que cede la chapa entre cuadernas: cada pano lo suyo, alguno hacia fuera.
    bay = np.floor((x + off) / frame).astype(int); deep = np.minimum(1.5, rng.gamma(2.6, .30, 14)) * rng.choice([1, 1, 1, 1, -.5], 14); at = rng.uniform(.38, .62, 14)
    u = ((x + off) % frame) / frame; wy = np.sin(np.pi * np.clip(y / H, 0, 1)) ** rng.uniform(.7, 1.1)
    h = -2.6 * deep[bay] * np.sin(np.pi * u) ** 2 * wy * (.75 + .5 * noise(rng, W, H, R, R / 2))
    h += 2.4 * (fbm(rng, W, H, 3 * R, 1.5 * R, 2) - .5)
    soft = h.copy(); ao = np.ones((H, W)); gloss = np.zeros((H, W))
    if outer:
        # Canto de arriba con la luz encima, y el de abajo que vuela sobre la traca de dentro.
        h += 1.6 * (np.clip(y / 1.0, 0, 1) - 1) + 1.6 * (np.clip((H - y) / 1.0, 0, 1) - 1)
    else:
        ao *= 1 - .62 * np.exp(-y / 1.5) - .16 * np.exp(-y / 6.0); ao *= 1 - .20 * np.exp(-(H - y) / 1.2)
    # Tope: el extremo derecho de esta plancha monta sobre la siguiente.
    ao *= 1 - .42 * np.exp(-(x - .5) / 1.2); h += 1.3 * (np.clip((W - x) / 1.0, 0, 1) - 1)
    spots = []
    if outer:
        for k, r in enumerate((3.0, 7.0)):
            for c in np.arange(4, W - LAP - 4, 8.0): spots += [(c + 4 * k, r, 1), (c + 4 * k, H - r, 1)]
    for k, c in enumerate((W - 3.0, W - 7.0, W - 11.0)):
        for r in np.arange(4 if not outer else 12, H - (4 if not outer else 10), 8.0): spots.append((c, r + 4 * (k % 2), 1))
    for c in np.arange(frame - off, W - LAP - 6, frame):
        for r in np.arange(14, H - 12, 11.0): spots += [(c - 2, r, .45), (c + 3, r + 5, .45)]
    for cx, cy, s in spots:
        cx += rng.uniform(-.35, .35); cy += rng.uniform(-.35, .35); s *= rng.uniform(.75, 1.1); r = np.hypot(x - cx, y - cy)
        h += .62 * s * np.sqrt(np.clip(1 - (r / 1.55) ** 2, 0, 1)); ao *= 1 - .16 * s * np.exp(-((r - 1.8) / .7) ** 2); gloss += .5 * s * np.exp(-(r / 1.2) ** 2)
    grain = noise(rng, W, H, 1.6, 1.6) * .5 + noise(rng, W, H, 7, 1.7) * .5
    h += .10 * (grain - .5)
    up = np.pad(h, 1, mode='edge'); gx, gy = (up[1:-1, 2:] - up[1:-1, :-2]) / 2, (up[2:, 1:-1] - up[:-2, 1:-1]) / 2
    n = np.dstack([-gx, -gy, np.full_like(h, 1.7)]); n /= np.linalg.norm(n, axis=2, keepdims=True)
    # Lavado de lluvia y salitre: velos verticales muy leves. No es oxido, solo pintura con meses de mar.
    veil = noise(rng, W, H, 2.5, 3 * H) * .35 + noise(rng, W, H, 7, 3 * H) * .3 + noise(rng, W, H, 60, H) * .35; veil = np.clip(veil - .5, 0, 1) * np.clip(1.15 - y / H, 0, 1)
    chalk = fbm(rng, W, H, 1.5 * R, .7 * R, 4) - .5
    tone = rng.uniform(-1, 1)
    # El cielo reflejado en la pintura: sigue la curva de cada pano.
    up = np.pad(soft, 1, mode='edge'); sky = (up[2:, 1:-1] - up[:-2, 1:-1]) / 2; side = (up[1:-1, 2:] - up[1:-1, :-2]) / 2
    return dict(n=n, h=h, ao=ao, gloss=gloss, veil=veil, chalk=chalk, tone=tone, grain=grain - .5, sky=sky, side=side, outer=outer)

LIGHT = np.array([-.30, -.66, .69]); LIGHT /= np.linalg.norm(LIGHT)

def paint(p, dark):
    """El gris que luego se tine. La pintura oscura refleja mas de lo que su color da: por eso lleva mas contraste y mas sitio por arriba."""
    lam = np.clip(p['n'] @ LIGHT, 0, 1) / LIGHT[2]
    if dark:
        v = .62 * p['ao'] * (.34 + .66 * lam) * (1 + .10 * p['tone'] + .34 * p['chalk'] + .10 * p['grain']) + .50 * np.tanh(p['sky'] * 2.2) / 2.2 * 1.3 - .30 * np.tanh(p['side'] * 3) / 3 + .20 * p['veil'] + .26 * p['gloss']
        half = np.array([-.17, -.40, .90]); half /= np.linalg.norm(half); v += .40 * (np.clip(p['n'] @ half, 0, 1) ** 26 - (half[2] ** 26))
    else:
        v = .80 * p['ao'] * (.45 + .55 * lam) * (1 + .03 * p['tone'] + .13 * p['chalk'] + .045 * p['grain']) + .22 * p['sky'] - .14 * p['side'] - .20 * p['veil']
    return np.clip(v, 0, 1)

OUT = sys.argv[1] if len(sys.argv) > 1 else None

def cut(img, name):
    for row in range(2):
        for col in range(9): Image.fromarray(img[row * R:(row + 1) * R, col * R:(col + 1) * R], 'RGBA').save(f'{OUT}/{name}_{row}_{col}%s.png' % cut.kind, optimize=True)

def variant(strake, plank):
    """La misma cuenta que HullModel.variant."""
    k = (plank * 73856093) ^ (strake * 19349663); return ((k ^ (k >> 13)) & 0x7fffffff) % VARIANTS

if __name__ == '__main__':
    P = {(o, v): plate(o == 0, 1000 + 10 * v + o) for o in (0, 1) for v in range(VARIANTS)}
    G = {(o, v, d): paint(P[o, v], d) for (o, v) in P for d in (0, 1)}
    if OUT:
        full = np.full((H, W), 255.)
        for (o, v), p in P.items():
            hh = (p['h'] - p['h'].min()) / max(1e-6, np.ptp(p['h']))
            nn = np.dstack([p['n'][..., 0] * 127.5 + 127.5, p['n'][..., 1] * 127.5 + 127.5, p['ao'] * 255, 200 + 55 * hh]).round().clip(0, 255).astype(np.uint8)
            for d in (0, 1):
                name = f"casco_{'co'[d]}{o}{v}"; g = G[o, v, d] * 255
                # Esmalte con meses de mar: brillo medio, algo mas en lo que sobresale y menos donde esta lavado.
                sm = np.clip((118 if d else 104) + 26 * p['gloss'] - 90 * p['veil'] + 70 * p['chalk'], 40, 170)
                for kind, img in (('', np.dstack([g, g, g, full])), ('_n', nn), ('_s', np.dstack([sm, full * 0 + 10, full * 0, full]))):
                    cut.kind = kind; cut(np.asarray(img).round().clip(0, 255).astype(np.uint8), name)
    if len(sys.argv) > 2:
        def wall(tint, cols, rows, y0):
            dark = sum(t * w for t, w in zip(tint, (.3, .59, .11))) < 80; c = np.zeros((rows * R, cols * R, 3))
            for by in range(rows):
                hi = y0 + rows - 1 - by; st = hi >> 1; row = 1 - (hi & 1)
                for bx in range(cols):
                    a = bx + 4 * st + 900; v = G[st & 1, variant(st, a // 9), int(dark)]
                    c[by * R:(by + 1) * R, bx * R:(bx + 1) * R] = v[row * R:(row + 1) * R, a % 9 * R:(a % 9 + 1) * R, None] * np.array(tint) * (1.8 if dark else 1.25)
            return c.clip(0, 255).astype(np.uint8)
        big = np.vstack([wall((222, 220, 210), 27, 4, 14), wall((38, 39, 43), 27, 8, 6), wall((122, 44, 36), 27, 6, 0)])
        Image.fromarray(big).resize((27 * 48, 18 * 48), Image.LANCZOS).save(sys.argv[2] + '/lejos.png'); Image.fromarray(big[2 * R:15 * R, 5 * R:19 * R]).save(sys.argv[2] + '/cerca.png')
