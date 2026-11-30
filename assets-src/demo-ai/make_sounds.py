"""Generates the AI demo's own sound effects (F-038, I-1050): a grenade's pin and its explosion.

Original, synthesised (noise and square voices), 22 050 Hz mono 16-bit WAV, standard library only:

    python assets-src/demo-ai/make_sounds.py
"""
import math
import os
import random
import struct
import wave

RATE = 22050
OUT = os.path.join("demos", "demo-ai", "core", "assets", "sfx")


def write(name, samples):
    os.makedirs(OUT, exist_ok=True)
    peak = max(1e-9, max(abs(s) for s in samples))
    scale = min(1.0, 0.9 / peak)
    with wave.open(os.path.join(OUT, name), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(s * scale * 32767)) for s in samples))


def boom():
    random.seed(1050)
    n = int(RATE * 0.9)
    out = []
    low = 0.0
    for i in range(n):
        t = i / RATE
        env = math.exp(-t * 5.0)
        low += (random.uniform(-1, 1) - low) * 0.08   # a low-passed rumble
        thump = math.sin(2 * math.pi * (70 - 40 * t) * t) * math.exp(-t * 9.0)
        out.append(env * (low * 2.2 + 0.35 * random.uniform(-1, 1) * math.exp(-t * 18.0)) + thump * 0.8)
    return out


def pin():
    n = int(RATE * 0.12)
    return [(1.0 if (i * 1800 / RATE) % 1.0 < 0.5 else -1.0) * 0.4 * math.exp(-i / RATE * 40.0) for i in range(n)]


if __name__ == "__main__":
    write("boom.wav", boom())
    write("pin.wav", pin())
    print("wrote boom.wav and pin.wav")
