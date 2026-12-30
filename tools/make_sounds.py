"""Встроенные звуки Stickly. Синтезированы здесь, чужих записей нет: python3 tools/make_sounds.py"""
import pathlib, subprocess, numpy as np

SR = 44100
OUT = pathlib.Path(__file__).parent.parent / "androidApp/src/main/res/raw"
A4 = 440.0
def hz(n): return A4 * 2 ** ((n - 69) / 12)  # номер ноты MIDI

def tone(freq, length, partials, attack=0.003):
    """partials: (кратность частоты, громкость, время затухания)."""
    t = np.arange(int(length * SR)) / SR
    wave = sum(a * np.sin(2 * np.pi * freq * k * t) * np.exp(-t / d) for k, a, d in partials)
    return wave * np.minimum(1, t / attack)

def mix(length, *events):
    out = np.zeros(int(length * SR))
    for at, wave in events:
        i = int(at * SR); n = min(len(wave), len(out) - i); out[i:i + n] += wave[:n]
    return out

def room(x, amount=0.25):
    out = x.copy()
    for delay, gain in ((0.031, .5), (0.047, .4), (0.071, .3), (0.113, .2), (0.167, .12)):
        n = int(delay * SR); out[n:] += amount * gain * x[:-n]
    return out

BELL = [(1, 1, .9), (2.0, .55, .6), (2.76, .35, .35), (5.4, .18, .14)]
GLASS = [(1, 1, .7), (3.01, .3, .25), (6.2, .12, .08)]
WOOD = [(1, 1, .22), (3.93, .35, .06), (9.2, .1, .02)]
STRING = [(k, 1 / k ** 1.3, .8 / k ** .5) for k in range(1, 9)]
# Динамик телефона почти не передаёт звук ниже 500 Гц: основная энергия каждого звука должна быть выше.
GONG = [(1, .6, 1.9), (1.48, .8, 1.5), (2.09, .7, 1.1), (2.56, .5, .8), (3.9, .3, .4)]

def bell(): return room(mix(2.4, (0, tone(hz(84), 2, BELL)), (.22, .8 * tone(hz(79), 2, BELL))))
def crystal(): return room(mix(2.2, *[(i * .09, (1 - i * .1) * tone(hz(n), 1.6, GLASS)) for i, n in enumerate((84, 88, 91, 96))]), .4)
def marimba(): return room(mix(1.5, *[(t, tone(hz(n), .8, WOOD)) for t, n in ((0, 72), (.13, 76), (.26, 79), (.45, 84))]))
def harp(): return room(mix(2.6, *[(i * .075, .8 * tone(hz(n), 2, STRING, .002)) for i, n in enumerate((72, 76, 79, 83, 86, 91))]), .35)
def gong(): return room(tone(hz(69), 3.6, GONG, .012), .3)
def knock():
    def hit(f): return tone(f, .25, [(1, 1, .035), (1.6, .6, .025), (2.7, .3, .012)], .001)
    return room(mix(1.1, (0, hit(640)), (.15, hit(580)), (.42, 1.1 * hit(640))), .5)
def drop():
    t = np.arange(int(.22 * SR)) / SR
    def one(f): return np.sin(2 * np.pi * np.cumsum(f * (1 + 1.6 * (t / .22) ** 2)) / SR) * np.exp(-t / .06) * np.minimum(1, t / .004)
    return room(mix(1.0, (0, one(520)), (.17, .8 * one(700))), .6)
def bird():
    def chirp(a, b, length):
        t = np.arange(int(length * SR)) / SR; x = t / length
        f = a + (b - a) * x + 120 * np.sin(2 * np.pi * 28 * t)
        return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.sin(np.pi * x) ** .7
    song = [(0, chirp(2600, 3500, .11)), (.15, chirp(3400, 2500, .12)), (.33, chirp(2700, 3800, .09)), (.45, chirp(2700, 3800, .09)), (.58, chirp(3700, 2400, .2))]
    return room(mix(1.2, *song), .4)
def signal():
    """Настойчивый: три раза по три коротких."""
    beep = lambda f: tone(f, .16, [(1, 1, .3), (2, .35, .3), (3, .2, .3)]) * np.minimum(1, (.16 - np.arange(int(.16 * SR)) / SR) / .02)
    return mix(4.2, *[(r * 1.4 + i * .2, beep(hz(83 if i < 2 else 88))) for r in range(3) for i in range(3)])

OUT.mkdir(parents=True, exist_ok=True)
for make in (bell, crystal, marimba, harp, drop, bird, knock, gong, signal):
    x = make(); fade = int(.06 * SR); x[-fade:] *= np.linspace(1, 0, fade)
    rms = np.sqrt(np.mean(np.sort(x ** 2)[-SR // 4:]))                 # громкость самой громкой четверти секунды
    x *= min(.9 / np.abs(x).max(), .28 / rms)
    pcm = (x * 32767).astype("<i2").tobytes()
    path = OUT / f"sound_{make.__name__}.ogg"
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "4",
                    "-map_metadata", "-1", str(path)], input=pcm, check=True)
    print(path.name, round(len(x) / SR, 1), "с", path.stat().st_size, "Б", "пик", round(float(np.abs(x).max()), 2), "rms", round(float(np.sqrt(np.mean(np.sort(x ** 2)[-SR // 4:]))), 2))
