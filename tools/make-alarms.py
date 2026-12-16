"""Makes the alarm sounds in app/src/main/res/raw.

The sirens are computed from scratch, so they carry no third-party licence. The spoken alarms are one shouted recording
per accent or language (a folder of <id>.wav files) after a short burst of siren. Nothing is clipped, because distortion
makes a small phone speaker sound broken instead of loud. Every clip starts and ends at silence, so it loops cleanly.

Needs numpy, scipy and soundfile. Run from the project folder:
    python tools/make-alarms.py [folder with the voice recordings]
"""
import sys
from pathlib import Path

import numpy as np
import soundfile as sf
from scipy.signal import butter, fftconvolve, sosfilt

RATE = 24000
OUT = Path(__file__).resolve().parent.parent / "app/src/main/res/raw"


def peak(x, top=0.97):
    return top * x / np.max(np.abs(x))


def silence(seconds):
    return np.zeros(int(RATE * seconds))


def fade(x, ms=12.0):
    k = int(RATE * ms / 1000)
    ramp = np.linspace(0, 1, k)
    x = x.copy()
    x[:k] *= ramp
    x[-k:] *= ramp[::-1]
    return x


def tone(freq, harmonics=6, soft=1.4):
    """A wave that follows freq (Hz per sample), with overtones that get weaker as they go up."""
    phase = 2 * np.pi * np.cumsum(freq) / RATE
    x = sum(np.where(freq * n < 9000, np.sin(n * phase) / n ** soft, 0.0) for n in range(1, harmonics + 1))
    return fade(peak(x, 1.0))


def street(x, seconds=0.6, wet=0.22):
    """Adds the echo of a street, so the sound seems to fill the space around the phone. Keeps the length."""
    n = int(seconds * RATE)
    tail = np.random.default_rng(1).standard_normal(n) * np.exp(-np.arange(n) / (n / 5))
    tail = sosfilt(butter(2, 4500, "lowpass", fs=RATE, output="sos"), tail)
    echo = fftconvolve(x, tail)[: len(x)]
    return peak(x + wet * echo * np.max(np.abs(x)) / np.max(np.abs(echo)))


def sweep(seconds, low, high, per_second):
    t = np.arange(int(RATE * seconds)) / RATE
    return tone((low + high) / 2 - (high - low) / 2 * np.cos(2 * np.pi * per_second * t))


def steady(seconds, *notes, harmonics=6, soft=1.4):
    return peak(sum(tone(np.full(int(RATE * seconds), n), harmonics, soft) for n in notes), 1.0)


def horn():
    """Two notes honked together, the way a car alarm sounds its horn."""
    return np.concatenate([p for _ in range(6) for p in (steady(0.42, 420.0, 525.0, harmonics=12, soft=0.8), silence(0.28))])


def chirps():
    return np.concatenate([p for _ in range(13) for p in (*(steady(0.09, f, harmonics=4) for f in (1900.0, 2500.0, 3100.0)), silence(0.08))])


def two_tone():
    return np.concatenate([steady(0.45, f) for _ in range(5) for f in (1150.0, 860.0)])


def trim(x):
    loud = np.flatnonzero(np.abs(x) > 0.02 * np.max(np.abs(x)))
    return x[max(loud[0] - 240, 0): loud[-1] + 1200]


def even(x):
    """Gently lifts the quieter words, so the whole sentence carries."""
    k = int(RATE * 0.15)
    env = np.sqrt(np.convolve(x ** 2, np.ones(k) / k, "same"))
    return x / np.maximum(env, 0.2 * env.max()) ** 0.4


def voice(path):
    x, rate = sf.read(path)
    assert rate == RATE, f"{path}: expected {RATE} Hz"
    x = sosfilt(butter(2, 180, "highpass", fs=RATE, output="sos"), x if x.ndim == 1 else x.mean(1))
    spoken = np.concatenate([fade(peak(even(trim(x)))), silence(0.45)])
    return np.concatenate([street(np.concatenate([sweep(1.0, 700, 1600, 3), silence(0.25)])), street(spoken, 0.4, 0.12)])


def save(name, x):
    sf.write(str(OUT / f"{name}.ogg"), fade(x).astype("float32"), RATE, format="OGG", subtype="VORBIS")
    print(f"{name:18} {len(x) / RATE:5.2f} s {20 * np.log10(np.sqrt(np.mean(x ** 2))):6.1f} dB {(OUT / f'{name}.ogg').stat().st_size // 1024} KB")


if __name__ == "__main__":
    save("alarm_siren", street(sweep(6.0, 650, 1550, 0.5)))
    save("alarm_yelp", street(sweep(4.0, 700, 1600, 3)))
    save("alarm_car", street(horn(), 0.5, 0.18))
    save("alarm_hilo", street(two_tone()))
    save("alarm_beeps", street(chirps(), 0.3, 0.12))
    if len(sys.argv) > 1:
        for f in sorted(Path(sys.argv[1]).glob("*.wav")):
            save(f"alarm_{f.stem}", voice(f))
