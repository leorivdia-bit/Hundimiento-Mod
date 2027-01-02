#!/usr/bin/env python3
"""Las texturas de los bloques de casco, a 16 pixeles por bloque y con pocos tonos, como las de Minecraft y Create: pintura limpia, juntas finas y remaches de un pixel.
Todo sale en gris claro y el juego lo tine. El tono medio es 0.80, que es el que devuelve el color tal cual (ver HullBlock.tint). pixel.py <carpeta de texturas> [muestra.png]"""
import sys, numpy as np
from PIL import Image
R = 16; W, H = 9 * R, 2 * R; BASE = .80
OUT = sys.argv[1]

def specks(rng, v, n, longest, step):
    """Motas de un tono de mas o de menos, tumbadas: la pintura no es lisa del todo."""
    for _ in range(n):
        y, x, l = rng.integers(0, H), rng.integers(0, W), rng.integers(1, longest + 1)
        v[y, (x + np.arange(l)) % W] += step * rng.choice([-1, 1])

def soft(rng, h, w, cy, cx):
    """Manchas muy anchas y muy flojas, que casan de lado a lado."""
    gh, gw = max(1, round(h / cy)), max(1, round(w / cx)); g = rng.random((gh + 2, gw)) * 2 - 1
    y, x = np.mgrid[0:h, 0:w].astype(float); y = y / h * gh; x = x / w * gw; i, j = y.astype(int), x.astype(int); fy, fx = y - i, x - j
    fy, fx = fy * fy * (3 - 2 * fy), fx * fx * (3 - 2 * fx); k = (j + 1) % gw
    return (g[i, j] * (1 - fx) + g[i, k] * fx) * (1 - fy) + (g[i + 1, j] * (1 - fx) + g[i + 1, k] * fx) * fy

def tones(v, n=44):
    """Pocos tonos, como en las texturas del juego."""
    return np.round(v * n) / n

def grit(rng, grain):
    """El grano de la pintura, a pixeles y a manchas de dos y tres, como en el hormigon del juego. Sin marcar los bloques: una plancha del Titanic es de una pieza."""
    g = rng.random((H, W)); v = grain * ((g > .82) * 1. - (g < .18) + .5 * (g > .95) - .5 * (g < .05))
    for _ in range(80):
        y, x, h, w = rng.integers(0, H), rng.integers(0, W), rng.integers(1, 3), rng.integers(2, 6); v[np.ix_((y + np.arange(h)) % H, (x + np.arange(w)) % W)] += grain * .7 * rng.choice([-1, 1])
    return v

def hull(outer, seed, dark):
    """Una plancha remachada de nueve bloques por dos, a dieciseis pixeles por bloque. Cada plancha con su tono, su costura y sus remaches, como en las fotos del Olympic en la grada; la hilada de fuera lleva la luz
    en el canto de arriba y la sombra en el de abajo."""
    rng = np.random.default_rng(seed); k = 1.7 if dark else 1.
    v = np.full((H, W), BASE * (.80 if dark else 1)) + k * .030 * rng.uniform(-1, 1); h = np.zeros((H, W))
    v += k * grit(rng, .030) + k * .016 * soft(rng, H, W, 10, 24)
    # Churretes de lluvia y sal, que nacen en una junta y se pierden hacia abajo.
    for _ in range(7):
        c, r, l = rng.integers(2, W - 2), rng.integers(0, 6), rng.integers(6, 18); f = np.linspace(1, .2, l); e = min(H, r + l); v[r:e, c] -= k * .055 * f[:e - r]
    if outer:
        v[0] += .060 * k; v[H - 1] -= .130 * k; v[H - 2] -= .045 * k; h += 1; rows = (2, H - 4)
    else:
        v[0] -= .130 * k; v[1] -= .060 * k; v[H - 1] -= .020 * k; rows = ()
    v[:, 0] -= .100 * k; v[:, 1] += .035 * k; h[:, 0] -= .7
    spots = [(r, c) for r in rows for c in range(3, W - 1, 4)] + [(r, c) for c in (3, W - 3) for r in range(6 if outer else 3, H - 6 if outer else H - 2, 4)]
    for r, c in spots: v[r, c] = BASE * (.80 if dark else 1) + .130 * k; v[r + 1, c] -= .120 * k; h[r, c] += .6
    return tones(v, 30), h

def deck(seed, tar):
    """Tablas de cuatro pixeles, como los tablones del juego: cada tramo con su tono, la veta en rayas cortas de dos tonos, la junta oscura y un tope clavado cada pocos bloques."""
    rng = np.random.default_rng(seed); v = np.full((H, W), BASE); h = np.zeros((H, W)); w = 4; shade = np.array([-.075, -.035, 0, .030, .065])
    for k in range(H // w):
        y = k * w; cuts = sorted((k * 53 + rng.integers(0, 14) + 48 * i) % W for i in range(3)); pick = rng.permutation(5)
        for x in range(W): v[y:y + 3, x] += shade[pick[sum(x >= c for c in cuts) % 3]]
        for j in range(3):
            for _ in range(13):
                x, l = rng.integers(0, W), rng.integers(2, 8); v[y + j, (x + np.arange(l)) % W] += .032 * rng.choice([-1, 1], p=[.6, .4])
        v[y] += .020; v[y + 3] = BASE - tar * 1.15 + .03 * (rng.random(W) > .7); h[y + 3] -= .8
        for c in cuts:
            v[y:y + 3, c] = BASE - tar * 1.0; h[y:y + 3, c] -= .5
            for o in (-2, 2): v[y + 1, (c + o) % W] -= .10
    return tones(v, 30), h

def coat(seed):
    """Pintura a brocha sobre hierro, para lo que no es chapa: palos, barandillas, chimeneas, bitas."""
    rng = np.random.default_rng(seed); v = np.full((16, 16), .83); g = rng.random((16, 16)); v += .045 * ((g > .78) * 1. - (g < .24)) + .05 * (np.kron(rng.random((4, 4)), np.ones((4, 4))) - .5)
    return tones(v, 30), np.zeros((16, 16))

def welded(seed):
    rng = np.random.default_rng(seed); v = np.full((H, W), BASE) + grit(rng, .026); h = np.zeros((H, W))
    v[H - 1] -= .025; v[0] += .012; v[:, 0] -= .022; v[:, 1] += .010; h[H - 1] += .6; h[:, 0] += .6; return v, h

def bulkhead(seed):
    """Mamparo pintado: refuerzos verticales cada bloque y un zocalo de remaches."""
    rng = np.random.default_rng(seed); v = np.full((H, W), BASE) + grit(rng, .026); h = np.zeros((H, W))
    for c in range(0, W, 16):
        v[:, c + 7] += .055; v[:, c + 8] += .030; v[:, c + 9] -= .085; v[:, c + 6] -= .030; h[:, c + 7:c + 9] += 2
        for r in range(3, H, 8): v[r, c + 4] += .05; v[r + 1, c + 4] -= .05; v[r, c + 12] += .05; v[r + 1, c + 12] -= .05
    v[H - 1] -= .07; v[0] += .035; return v, h

def planks(seed, wide, seam, grain, butts=True, step=.035):
    """Tablas a lo largo, de wide pixeles."""
    rng = np.random.default_rng(seed); v = np.full((H, W), BASE); h = np.zeros((H, W)); n = H // wide
    for k in range(n):
        r = slice(k * wide, (k + 1) * wide); v[r] += step * rng.choice([-1.2, -.5, 0, .4, 1])
        for _ in range(int(W * wide * grain)):
            y, x, l = k * wide + rng.integers(0, wide - 1), rng.integers(0, W), rng.integers(3, 11); v[y, (x + np.arange(l)) % W] += .022 * rng.choice([-1, 1])
        v[(k + 1) * wide - 1] = BASE - seam; h[(k + 1) * wide - 1] -= 1
        if butts:
            c = rng.integers(0, W); v[k * wide:(k + 1) * wide - 1, c] = BASE - seam; h[k * wide:(k + 1) * wide - 1, c] -= 1
            for off in (-2, 2): v[k * wide + (wide - 1) // 2, (c + off) % W] -= .07
    return v, h

def tread(seed):
    """Cubierta de acero: lagrimas de dos pixeles, muy flojas, y la junta de cada plancha."""
    rng = np.random.default_rng(seed); v = np.full((H, W), BASE) + grit(rng, .026); h = np.zeros((H, W))
    for r in range(0, H, 4):
        for c in range(0, W, 8):
            x = c + (r // 4 % 2) * 4 + 1
            if (r // 4) % 2: v[r + 1, x] += .045; v[r + 1, x + 1] += .045; v[r + 2, x] -= .035; v[r + 2, x + 1] -= .035
            else: v[r, x] += .045; v[r + 1, x] += .045; v[r, x + 1] -= .035; v[r + 1, x + 1] -= .035
    v[H - 1] -= .035; v[:, 0] -= .035; return v, h

def girders(seed):
    """Doble fondo: una reticula de varengas con sus agujeros."""
    rng = np.random.default_rng(seed); v = np.full((H, W), BASE - .03); h = np.zeros((H, W)); specks(rng, v, 40, 3, .014)
    for r in range(0, H, 16):
        for c in range(0, W, 16):
            v[r, c:c + 16] += .07; v[r + 15, c:c + 16] -= .09; v[r:r + 16, c] += .05; v[r:r + 16, c + 15] -= .07
            yy, xx = np.mgrid[0:16, 0:16]; q = np.hypot((xx - 7.5) / 4.6, (yy - 7.5) / 3.4); box = v[r:r + 16, c:c + 16]; box[(q < 1.35) & (q >= 1)] += .06; box[q < 1] = .36; box[(q < 1) & (yy < 6)] = .27
    return v, h

def clinker(seed):
    v, h = planks(seed, 4, .17, .02, True, .018)
    for k in range(H // 4): v[k * 4] += .045; h[k * 4:k * 4 + 3] += 1
    return v, h

def soften(name):
    """Las demas: la de siempre, reducida a dieciseis y con los tonos contados."""
    rows = [np.hstack([np.asarray(Image.open(f'{OUT}/{name}{r}_{c}.png').convert('L').resize((R, R), Image.BOX), float) / 255 for c in range(9)]) for r in range(2)]
    v = np.vstack(rows); m = v.mean(); return np.round((m + (v - m) * .8) * 28) / 28, (v - m) * 6

def save(name, v, h, shine=70):
    v = np.clip(v, 0, 1); up = np.pad(h, 1, mode='edge')
    gx, gy = (up[1:-1, 2:] - up[1:-1, :-2]) / 2, (up[2:, 1:-1] - up[:-2, 1:-1]) / 2; n = np.dstack([-gx, -gy, np.full_like(h, 2.4)]); n /= np.linalg.norm(n, axis=2, keepdims=True)
    full = np.full_like(v, 255.)
    sets = {'': np.dstack([v * 255] * 3 + [full]), '_n': np.dstack([n[..., 0] * 127.5 + 127.5, n[..., 1] * 127.5 + 127.5, full, full]), '_s': np.dstack([full * 0 + shine, full * 0 + 10, full * 0, full])}
    for kind, img in sets.items():
        img = img.round().clip(0, 255).astype(np.uint8)
        q = v.shape[0] // 2
        for r in range(2):
            for c in range(9): Image.fromarray(img[r * q:(r + 1) * q, c * q:(c + 1) * q], 'RGBA').save(f'{OUT}/{name}{r}_{c}{kind}.png', optimize=True)

if __name__ == '__main__':
    import os
    for o in (0, 1):
        for k in range(4):
            for d in (0, 1): V = hull(o == 0, 40 * o + k + 1, d); save(f"casco_{'co'[d]}{o}{k}_", V[0] * (1.09 if d == 0 else 1), *V[1:], shine=112)   # la clara, casi blanca: el tinte solo puede oscurecer
    save('soldada', *welded(5)); save('mamparo', *bulkhead(6)); save('teca', *deck(7, .17), shine=40); save('tablazon', *planks(8, 4, .13, .022), shine=40)
    save('cubierta', *tread(9)); save('doble_fondo', *girders(10)); save('tingladillo', *clinker(11), shine=50); save('cubierta_pino', *deck(12, .16), shine=40)
    v, h = coat(21); g = (v * 255).round().astype(np.uint8); full = np.full_like(g, 255)
    Image.fromarray(np.dstack([g, g, g, full]), 'RGBA').save(f'{OUT}/pintura.png'); Image.fromarray(np.dstack([full // 2 + 1, full // 2 + 1, full, full]), 'RGBA').save(f'{OUT}/pintura_n.png')
    Image.fromarray(np.dstack([full * 0 + 90, full * 0 + 10, full * 0, full]), 'RGBA').save(f'{OUT}/pintura_s.png')
    for name in ('corrugado', 'contenedor', 'antideslizante', 'carbono', 'cobre', 'vela', 'teca_sintetica', 'fibra', 'aluminio'):
        if Image.open(f'{OUT}/{name}0_0.png').size[0] != R: save(name, *soften(name))
