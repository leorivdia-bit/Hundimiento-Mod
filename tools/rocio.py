"""Dibujos del agua pulverizada: seis jirones de surtidor y cuatro de bruma, a 32 puntos por lado como el resto de texturas finas del mod."""
import numpy as np
from PIL import Image
import os, sys
OUT = os.path.join(os.path.dirname(__file__), '..', 'src/main/resources/assets/hundimiento/textures/particle')
os.makedirs(OUT, exist_ok=True)
S = 32

def noise(rng, octaves, start=3):
    out = np.zeros((S, S)); amp = 1; total = 0
    for o in range(octaves):
        n = start * 2 ** o
        g = rng.random((n + 1, n + 1)); t = np.linspace(0, n, S, endpoint=False); i = t.astype(int); f = t - i; f = f * f * (3 - 2 * f)
        a = g[i][:, i]; b = g[i][:, i + 1]; c = g[i + 1][:, i]; d = g[i + 1][:, i + 1]
        fx = f[None, :]; fy = f[:, None]
        out += amp * ((a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy); total += amp; amp *= 0.55
    return out / total

y, x = np.mgrid[0:S, 0:S]; r = np.hypot(x - S / 2 + .5, y - S / 2 + .5) / (S / 2)
def save(name, a, rng, shade):
    n = noise(rng, 4, 4)
    tone = np.clip(1 - shade * (0.55 * (y / S) + 0.6 * (0.5 - n) + 0.15), 0.55, 1)
    rgb = np.stack([255 * tone ** 1.35, 255 * tone ** 1.12, 255 * tone], -1)
    Image.fromarray(np.dstack([np.clip(rgb, 0, 255), 255 * np.clip(a, 0, 1)]).astype('uint8'), 'RGBA').save(os.path.join(OUT, name + '.png'))

for k in range(6):
    rng = np.random.default_rng(40 + k)
    n = noise(rng, 4, 4)
    body = np.clip((n - 0.22 - 0.60 * r ** 1.7) * 3.2, 0, 1) * np.clip((1 - r) * 5, 0, 1)
    # Gotas sueltas alrededor: cuanto mas lejos, menos y mas pequenas.
    drops = np.zeros((S, S))
    for _ in range(40):
        d, t = rng.uniform(0.45, 0.93), rng.uniform(0, 6.283)
        cx, cy = S / 2 + d * S / 2 * np.cos(t), S / 2 + d * S / 2 * np.sin(t)
        drops = np.maximum(drops, np.clip(rng.uniform(0.6, 1.3) - np.hypot(x - cx, y - cy), 0, 1) * rng.uniform(0.35, 0.9))
    save('rocio_%d' % k, np.maximum(body * 0.95, drops), rng, 0.16)
for k in range(4):
    rng = np.random.default_rng(80 + k)
    save('bruma_%d' % k, np.clip((noise(rng, 3, 3) - 0.18 - 0.55 * r) * 1.9, 0, 1) * np.clip((1 - r) * 3, 0, 1) * 0.8, rng, 0.2)
