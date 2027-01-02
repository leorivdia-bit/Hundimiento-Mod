#!/usr/bin/env python3
"""Las texturas de los pecios: chapa con tracas, juntas y remaches, lo que le crece encima, el lodo y el oxido.
Uso: python3 tools/patina.py [muestra.png]. Se dibuja primero el relieve, y de el salen la luz de la textura y el mapa de relieve de los shaders."""
import os, sys
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '../src/main/resources/assets/hundimiento/textures/block/patina/')
rng = np.random.default_rng(23)


def field(n, lo, hi, p=1.0, ax=1.0, ay=1.0):
    """Ruido que casa por los bordes, con manchas de entre n/hi y n/lo pixeles."""
    f = np.fft.fftfreq(n) * n
    x, y = np.meshgrid(f, f)
    r = np.hypot(x * ax, y * ay)
    s = np.fft.fft2(rng.normal(size=(n, n))) * ((r >= lo) & (r <= hi)) / np.maximum(1, r) ** p
    v = np.real(np.fft.ifft2(s))
    return v / v.std()


def rank(x):
    return (np.argsort(np.argsort(x.ravel())).reshape(x.shape) + .5) / x.size


def ss(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def blur(x, k=1):
    for _ in range(k):
        x = (4 * x + np.roll(x, 1, 0) + np.roll(x, -1, 0) + np.roll(x, 1, 1) + np.roll(x, -1, 1)) / 8
    return x


def mix(a, b, k):
    return a * (1 - k[..., None]) + np.asarray(b) * k[..., None]


def plates(n):
    """Altura de la chapa: tracas de dos bloques, una por encima y otra por debajo, juntas al tresbolillo y remaches."""
    h, seam, rivet = np.zeros((n, n)), np.zeros((n, n)), np.zeros((n, n))
    for b in range(n // 32):
        y = 32 * b
        if b % 2 == 0:
            h[y:y + 32] += .55
        seam[y] = 1
        for x in range(1, n, 4):
            rivet[(y + 3) % n, x] = 1
            rivet[(y - 3) % n, (x + 2) % n] = 1
        for x0 in ([10, 74], [42, 106], [26, 98], [58, 122])[b % 4]:
            seam[y:y + 32, x0 % n] = np.maximum(seam[y:y + 32, x0 % n], .8)
            for q in range(y + 5, y + 30, 4):
                rivet[q, (x0 - 2) % n] = rivet[q, (x0 + 2) % n] = 1
    return h, seam, rivet


def light(h, k):
    """Luz de arriba a la izquierda sobre ese relieve."""
    return k * (h - np.roll(h, 1, 0)) * -1 + .5 * k * (h - np.roll(h, 1, 1)) * -1


def normals(h, k=.8):
    dx, dy = k * (np.roll(h, -1, 1) - np.roll(h, 1, 1)) / 2, k * (np.roll(h, -1, 0) - np.roll(h, 1, 0)) / 2
    z = 1 / np.sqrt(1 + dx * dx + dy * dy)
    return np.stack([-dx * z, -dy * z, np.ones_like(z)], -1)


def save(name, col, q, cov, h=None):
    a = np.clip(col * 255, 0, 255).astype('uint8')
    n = len(a) // 16
    for s, c in enumerate(cov):
        al = np.full(q.shape, 255, 'uint8') if c >= 1 else np.where(q > 1 - c, 255, 0).astype('uint8')
        im = Image.fromarray(np.dstack([a, al]), 'RGBA')
        for v in range(n * n):
            im.crop(((v % n) * 16, (v // n) * 16, (v % n) * 16 + 16, (v // n) * 16 + 16)).save(f'{OUT}{name}{v}_{s}.png', optimize=True)


COVER = [.06, .13, .21, .31, .44, .60, .80, 1.0]


def hull(n, drips, growth):
    """Una pared de n pixeles. drips: cuanto chorrea; growth: cuanto le ha crecido encima, que borra remaches y juntas."""
    h, seam, rivet = plates(n)
    clump = rank(field(n, 5, 26, .5) + .5 * field(n, 2, 6, .6))
    grain = rng.normal(size=(n, n))
    wide = field(n, 1, 5, .8)
    # Lo que crece: bultitos claros en corros, con calvas donde se ve la chapa.
    crust = ss(.42, .74, clump) * growth
    show = 1 - .72 * crust
    relief = h * .8 - 1.7 * seam * show + 1.25 * rivet * show + .55 * crust + .20 * blur(grain) * (1 + crust)
    # El oxido nace en costuras, juntas y remaches saltados, en manchas sueltas de contorno roto.
    edge = blur(np.maximum(seam, .7 * rivet), 5)
    where = rank(field(n, 3, 16, .55) + 1.7 * edge / edge.max() + .55 * field(n, 12, 50, .2) + .22 * grain)
    rust, core = ss(.90, .985, where), ss(.975, 1.0, where)
    relief -= .5 * core
    val = .815 + .045 * wide / 2 + .030 * grain + light(relief, .078)
    col = np.stack([val, val * .995, val * .975], -1)
    col = mix(col, col * np.array([1.13, 1.12, 1.05]), crust * .75)
    speck = (rng.random((n, n)) < .035 * (1 + 2 * crust))
    col[speck] *= np.array([1.20, 1.19, 1.13])
    dark = (rng.random((n, n)) < .022)
    col[dark] *= .72
    tone = (.93 + .05 * grain)[..., None]
    col = mix(col, np.array([1.00, .77, .55]) * tone * (.86 + light(relief, .06))[..., None], rust * .80)
    col = mix(col, np.array([.74, .53, .39]) * tone, core * .75)
    drip = np.zeros((n, n))
    if drips > 0:
        for y in range(n):
            for x in range(n):
                if where[y, x] > .92 and where[(y + 1) % n, x] <= .92 and rng.random() < .30 * drips or seam[y, x] == 1 and rng.random() < .05 * drips:
                    long_, j = int(4 + rng.exponential(11)), x
                    for k in range(min(long_, 44)):
                        if rng.random() < .05:
                            j += rng.choice([-1, 1])
                        i = (y + 1 + k) % n
                        drip[i, j % n] = max(drip[i, j % n], (1 - k / long_) ** .7)
        col = mix(col, col * np.array([1.02, .80, .62]), .72 * drip)
    q = rank(.55 * where + .30 * clump + .25 * drip + .06 * rng.random((n, n)))
    return col, q, relief


def mud(n):
    """Lodo posado en una cubierta: fino, casi liso, con ondas suaves, y algun resto que asoma."""
    soft, fine, grain = field(n, 1, 4, .9), field(n, 5, 22, .7), rng.normal(size=(n, n))
    relief = .5 * soft + .35 * fine + .12 * grain
    val = .855 + .022 * soft + .022 * fine + .026 * grain + light(relief, .045)
    col = np.stack([val, val * .99, val * .955], -1)
    junk = rng.random((n, n))
    col[junk < .010] *= .78
    col[junk > .985] *= 1.13
    w = rank(fine + .6 * field(n, 8, 30, .4))
    col = mix(col, col * np.array([1.05, .86, .66]), ss(.96, 1, w) * .5)
    q = rank(.7 * soft + .5 * fine + .25 * grain)
    return col, q, relief


def streaks():
    """Chorretones largos que bajan de ventanas, bordas y huecos: cuatro bloques seguidos."""
    for v in range(4):
        a = np.zeros((64, 16, 4))
        for x in rng.choice(16, [4, 3, 5, 2][v], replace=False):
            long_, w, j = int(np.clip(7 + rng.exponential(16), 7, 62)), 1 + (rng.random() < .3), x
            for y in range(long_):
                if rng.random() < .03:
                    j += rng.choice([-1, 1])
                t = y / long_
                if t > .5 and rng.random() < (t - .5) * 1.6:
                    continue
                for k in range(w if t < .4 else 1):
                    if 0 <= j + k < 16:
                        s = .96 - .26 * t + .05 * rng.normal()
                        a[y, j + k] = [s, s * .93, s * .88, 1]
        for x in range(16):
            for y in range(int(1 + 2.2 * rng.random())):
                if rng.random() < .5:
                    a[y, x] = [.86, .80, .76, 1]
        im = Image.fromarray(np.clip(a * 255, 0, 255).astype('uint8'), 'RGBA')
        for k in range(4):
            im.crop((0, 16 * k, 16, 16 * k + 16)).save(f'{OUT}chorro{v}_{k}.png', optimize=True)


def icicles():
    """Carambanos de oxido: rojo oscuro por fuera, en racimos apretados."""
    for v in range(4):
        a, x = np.zeros((16, 16, 4)), rng.integers(0, 2)
        while x < 16:
            w, long_ = int(rng.integers(1, 4)), int(rng.integers(5, 16)) if rng.random() < .8 else 3
            for y in range(long_):
                ww = max(1, int(round(w * (1 - (y / long_) ** 1.6) + .2)))
                o = (w - ww) // 2
                for k in range(ww):
                    if x + o + k < 16:
                        s = .98 - .34 * (y / long_) + .07 * rng.normal() + (-.14 if k == 0 and ww > 1 else 0)
                        a[y, x + o + k] = [s, s * .95, s * .92, 1]
            x += w + int(rng.integers(0, 2))
        Image.fromarray(np.clip(a * 255, 0, 255).astype('uint8'), 'RGBA').save(f'{OUT}carambano{v}.png', optimize=True)


def bumps(name, relief):
    """Mapa de relieve de cada cuadro, para los shaders."""
    where = os.environ.get('NORMALES', '/tmp/normales')
    os.makedirs(where, exist_ok=True)
    v = np.clip((normals(relief) * .5 + .5) * 255, 0, 255).astype('uint8')
    n = len(v) // 16
    im = Image.fromarray(v, 'RGB')
    for k in range(n * n):
        im.crop(((k % n) * 16, (k // n) * 16, (k % n) * 16 + 16, (k // n) * 16 + 16)).save(f'{where}/{name}{k}.png')


def wall(kind, tint, own, c, size=(6, 12)):
    col, q, _ = kind
    hh, ww = 16 * size[0], 16 * size[1]
    y, x = np.mgrid[0:hh, 0:ww]
    i, j = y % len(col), x % len(col)
    w = (.88 + .06 * np.sin(x * 1.7) * np.sin(y * 1.9))[..., None]
    t = np.array(tint) / 255 / .88
    out = np.where((q[i, j] > 1 - c)[..., None], t * col[i, j], np.array(tint) / 255 / .88 * w)
    return Image.fromarray(np.clip(out * 255, 0, 255).astype('uint8')).resize((ww * 4, hh * 4), 0)


if __name__ == '__main__':
    side, crust, floor = hull(128, 1, .75), hull(128, 0, 1.0), mud(64)
    save('casco', side[0], side[1], COVER)
    save('costra', crust[0], crust[1], COVER)
    save('lodo', floor[0], floor[1], [.10, .22, .36, .50, .64, .78, .90, 1.0])
    bumps('casco', side[2])
    bumps('costra', crust[2])
    bumps('lodo', floor[2])
    streaks()
    icicles()
    if len(sys.argv) > 1:
        im = Image.new('RGB', (1546, 1174), (20, 20, 30))
        for k, (t, tint, c) in enumerate([(side, (104, 98, 86), 1), (side, (118, 104, 66), .5), (crust, (150, 146, 122), 1), (crust, (150, 146, 122), .6), (floor, (146, 137, 117), 1), (side, (98, 58, 47), .8)]):
            im.paste(wall(t, tint, 0, c), (778 * (k % 2), 394 * (k // 2)))
        im.save(sys.argv[1])
