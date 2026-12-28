"""Genera los sonidos del mod: agua entrando (bucle) y crujidos del casco."""
import subprocess, sys, os
import numpy as np
from scipy.signal import butter, sosfilt

SR = 44100
rng = np.random.default_rng(7)
out = sys.argv[1]

def band(x, lo, hi, order=2):
    return sosfilt(butter(order, [lo, hi], "band", fs=SR, output="sos"), x)

def save(name, x, peak=0.85):
    x = x / np.max(np.abs(x)) * peak
    raw = (x * 32767).astype("<i2").tobytes()
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", "5", os.path.join(out, name + ".ogg")], input=raw, check=True)

# Agua: ruido en tres bandas con oleadas lentas y gorgoteos; se cruza consigo misma para que el bucle no se note.
n, fade = SR * 6, SR
t = np.arange(n + fade) / SR
noise = rng.standard_normal(n + fade)
def swell(rate, depth):
    k = np.interp(t, np.arange(0, 9, 1 / rate), rng.uniform(1 - depth, 1, len(np.arange(0, 9, 1 / rate))))
    return k
water = band(noise, 60, 260) * 1.6 * swell(3, .4) + band(noise, 300, 1400) * swell(6, .5) + band(noise, 1500, 6000) * .35 * swell(9, .6)
for _ in range(110):
    at, dur = rng.integers(0, n), int(SR * rng.uniform(.03, .11))
    f = rng.uniform(180, 700)
    k = np.arange(dur) / SR
    blip = np.sin(2 * np.pi * (f * k + f * 2.2 * k ** 2)) * np.hanning(dur) * rng.uniform(.05, .22)
    water[at:at + dur] += blip[:len(water[at:at + dur])]
ramp = np.sin(np.linspace(0, np.pi / 2, fade))
water[:fade] = water[:fade] * ramp + water[n:] * np.cos(np.linspace(0, np.pi / 2, fade))
save("agua_entrando", water[:n], .7)

# Crujidos: friccion a tirones que excita las resonancias graves del casco.
for i, (dur, base) in enumerate([(3.2, 62), (2.4, 85), (4.0, 48)], 1):
    n = int(SR * dur)
    t = np.arange(n) / SR
    rate = np.interp(t, np.linspace(0, dur, 7), rng.uniform(14, 42, 7))
    phase = np.cumsum(rate) / SR
    ticks = np.diff(np.floor(phase), prepend=0) * rng.uniform(.4, 1, n)
    drive = sosfilt(butter(1, 2500, fs=SR, output="sos"), ticks) + rng.standard_normal(n) * .002
    x = np.zeros(n)
    for ratio, gain, q in [(1, 1, 18), (1.52, .8, 22), (2.31, .6, 26), (3.4, .35, 30), (5.1, .2, 30), (7.7, .1, 25)]:
        f = base * ratio
        x += gain * band(drive, f * (1 - 1 / q), f * (1 + 1 / q), 1)
    env = np.sin(np.pi * np.clip(t / dur, 0, 1)) ** .7 * np.interp(t, np.linspace(0, dur, 9), rng.uniform(.35, 1, 9))
    x *= env
    wet = x.copy()
    for d, g in [(.043, .5), (.071, .4), (.113, .3), (.19, .2)]:
        s = int(SR * d)
        wet[s:] += x[:-s] * g
    save(f"crujido{i}", wet)
