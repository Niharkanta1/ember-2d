"""Generates the physics platformer demo's extra sound effects (F-036): thunder, a fruit pickup, a splash and a
breaking board. Original, synthesised (noise and tones), written as 22 050 Hz mono 16-bit WAV files into
demos/demo-physics-platformer/core/assets/sfx. The other sounds and the music come from the platformer demo's
generator. Standard library only:

    python assets-src/demo-physics-platformer/sound/make_sounds.py
"""
import math
import os
import random
import struct
import wave

RATE = 22050
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', '..', 'demos', 'demo-physics-platformer',
                   'core', 'assets', 'sfx')


def write(name, samples):
    os.makedirs(OUT, exist_ok=True)
    peak = max(1e-6, max(abs(s) for s in samples))
    with wave.open(os.path.join(OUT, name), 'wb') as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b''.join(struct.pack('<h', int(s / peak * 0.8 * 32767)) for s in samples))


def lowpass(samples, k):
    out, y = [], 0.0
    for s in samples:
        y += k * (s - y)
        out.append(y)
    return out


def thunder():
    rnd = random.Random(3)
    n = int(RATE * 2.6)
    noise = [rnd.uniform(-1, 1) for _ in range(n)]
    rumble = lowpass(lowpass(noise, 0.02), 0.05)
    out = []
    for i, s in enumerate(rumble):
        t = i / RATE
        crack = math.exp(-t * 9) * noise[i] * 0.25
        env = min(1.0, t / 0.05) * math.exp(-t * 1.3) * (1 + 0.4 * math.sin(t * 7))
        out.append(s * env + crack)
    return out


def pickup():
    out = []
    for i in range(int(RATE * 0.16)):
        t = i / RATE
        f = 880 if t < 0.06 else 1320
        out.append(math.sin(2 * math.pi * f * t) * math.exp(-t * 18) + 0.3 * math.sin(4 * math.pi * f * t) * math.exp(-t * 30))
    return out


def splash():
    rnd = random.Random(5)
    n = int(RATE * 0.5)
    noise = [rnd.uniform(-1, 1) for _ in range(n)]
    hiss = lowpass(noise, 0.35)
    return [s * min(1.0, i / (RATE * 0.01)) * math.exp(-(i / RATE) * 7) for i, s in enumerate(hiss)]


def crack():
    rnd = random.Random(9)
    out = []
    for i in range(int(RATE * 0.35)):
        t = i / RATE
        knock = math.sin(2 * math.pi * (180 - 120 * t) * t) * math.exp(-t * 25)
        out.append(knock + rnd.uniform(-1, 1) * math.exp(-t * 14) * 0.6)
    return out


if __name__ == '__main__':
    write('thunder.wav', thunder())
    write('pickup.wav', pickup())
    write('splash.wav', splash())
    write('break.wav', crack())
    print('sounds written to', os.path.normpath(OUT))
