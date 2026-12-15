"""Makes the synthesized alarm sounds in app/src/main/res/raw.

Every sound here is computed from scratch, so it carries no third-party licence.
Each clip loops cleanly: it starts and ends at silence.

Run from the project folder:  python tools/make-sirens.py
"""
import wave
from pathlib import Path

import numpy as np

RATE = 16000                   # same rate as the other alarm clips
TOP = 7000                     # keep harmonics under the Nyquist limit
OUT = Path(__file__).resolve().parent.parent / "app/src/main/res/raw"


def tone(freq: np.ndarray) -> np.ndarray:
    """A bright, square-like wave that follows freq (Hz per sample). Odd harmonics only, band-limited."""
    phase = 2 * np.pi * np.cumsum(freq) / RATE
    out = np.zeros_like(freq)
    for n in range(1, 16, 2):
        out += np.where(freq * n < TOP, np.sin(n * phase) / n, 0.0)
    return out


def fade(x: np.ndarray, ms: float = 4) -> np.ndarray:
    k = int(RATE * ms / 1000)
    ramp = np.linspace(0, 1, k)
    x[:k] *= ramp
    x[-k:] *= ramp[::-1]
    return x


def loud(x: np.ndarray) -> np.ndarray:
    """Soft clip for a denser, louder sound on a small speaker, then peak at about -0.5 dB."""
    x = np.tanh(2.2 * x / np.max(np.abs(x)))
    return 0.94 * x / np.max(np.abs(x))


def segment(seconds: float, f) -> np.ndarray:
    t = np.arange(int(RATE * seconds)) / RATE
    return fade(tone(f(t, seconds)))


def yelp() -> np.ndarray:
    # Fast rising sweep, about four per second, as used by police cars.
    up = lambda t, s: 650 + (1750 - 650) * (t / s) ** 0.7
    return np.concatenate([segment(0.24, up) for _ in range(12)])


def hilo() -> np.ndarray:
    # Two alternating tones, half a second each.
    hi = lambda t, s: np.full_like(t, 960.0)
    lo = lambda t, s: np.full_like(t, 770.0)
    return np.concatenate([segment(0.5, f) for _ in range(3) for f in (hi, lo)])


def beeps() -> np.ndarray:
    # Short, high beeps near where phone speakers are loudest and ears are most sensitive.
    on = lambda f: (lambda t, s: np.full_like(t, f))
    gap = np.zeros(int(RATE * 0.05))
    parts = []
    for i in range(16):
        parts += [segment(0.11, on(2900 if i % 2 else 3300)), gap]
    return np.concatenate(parts)


def save(name: str, x: np.ndarray) -> None:
    data = (loud(x) * 32767).astype("<i2").tobytes()
    with wave.open(str(OUT / f"{name}.wav"), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(data)
    print(name, f"{len(x) / RATE:.2f} s", f"{len(data) // 1024} KB")


if __name__ == "__main__":
    save("alarm_yelp", yelp())
    save("alarm_hilo", hilo())
    save("alarm_beeps", beeps())
