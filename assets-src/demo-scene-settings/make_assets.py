"""Generates the scene-settings demo's map, tileset, sky and music (F-046, I-1341).

Original, generated content; standard library only:

    python assets-src/demo-scene-settings/make_assets.py

Writes into demos/demo-scene-settings/core/assets:
  maps/tiles.png    4 tiles of 16x16: grass, dirt, hill, flower
  maps/sky.png      the sky and far mountains (image layer, parallax 0.15)
  maps/level1.tmx   64x14 tiles: sky image layer, "hills" (parallax 0.5), "ground", an "entities" object layer
  music/theme.wav   a short looping tune, 22 050 Hz mono 16-bit

Replace any file with your own under the same name; the manifest IDs stay the same.
"""
import math
import os
import struct
import wave
import zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'demos', 'demo-scene-settings', 'core',
                    'assets')
W, H = 64, 14        # map size in tiles
T = 16               # tile size in pixels


def out(path):
    full = os.path.normpath(os.path.join(ROOT, path))
    os.makedirs(os.path.dirname(full), exist_ok=True)
    return full


def png(path, width, height, pixel):
    """Writes an RGBA PNG; pixel(x, y) returns (r, g, b, a)."""
    rows = bytearray()
    for y in range(height):
        rows.append(0)
        for x in range(width):
            rows.extend(pixel(x, y))

    def chunk(kind, data):
        return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data) & 0xFFFFFFFF)

    data = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8, 6, 0, 0, 0))
            + chunk(b'IDAT', zlib.compress(bytes(rows), 9)) + chunk(b'IEND', b''))
    with open(out(path), 'wb') as f:
        f.write(data)


def noise(x, y):
    return ((x * 73856093) ^ (y * 19349663)) % 7


def tile_pixel(x, y):
    t, lx = divmod(x, T)
    if t == 0:   # grass over dirt
        if y < 4 - (1 if noise(lx, 0) > 4 else 0):
            return (88, 179, 76, 255)
        return (125, 84, 52, 255) if noise(lx, y) else (104, 68, 41, 255)
    if t == 1:   # dirt
        return (125, 84, 52, 255) if noise(lx, y) else (104, 68, 41, 255)
    if t == 2:   # distant hill
        return (58, 104, 92, 255) if noise(lx, y) else (52, 94, 84, 255)
    # flower: transparent with a stem and a bloom
    if lx in (7, 8) and y >= 9:
        return (70, 150, 60, 255)
    if 5 <= lx <= 10 and 4 <= y <= 8 and (lx - 7.5) ** 2 + (y - 6) ** 2 <= 6:
        return (240, 200, 90, 255)
    return (0, 0, 0, 0)


def sky_pixel(x, y):
    width, height = W * T, H * T
    k = y / height
    top, bottom = (40, 64, 120), (240, 170, 120)
    r, g, b = (int(top[i] + (bottom[i] - top[i]) * k) for i in range(3))
    ridge = height * 0.55 + 18 * math.sin(x / 61.0) + 9 * math.sin(x / 23.0)
    if y > ridge:
        return (70, 72, 110, 255)
    return (r, g, b, 255)


def tmx():
    ground = [[0] * W for _ in range(H)]
    hills = [[0] * W for _ in range(H)]
    for x in range(W):
        ground[H - 2][x] = 1          # grass (gid 1)
        ground[H - 1][x] = 2          # dirt (gid 2)
        if x % 9 == 4:
            ground[H - 3][x] = 4      # a flower on the grass (gid 4)
        top = H - 3 - int(2.5 + 2.5 * math.sin(x / 4.0))
        for y in range(top, H - 2):
            hills[y][x] = 3           # hill (gid 3)
    for x in range(20, 26):           # a floating ledge
        ground[H - 6][x] = 1

    def csv(grid):
        return ',\n'.join(','.join(str(v) for v in row) for row in grid)

    return f'''<?xml version="1.0" encoding="UTF-8"?>
<map version="1.10" tiledversion="1.10.2" orientation="orthogonal" renderorder="right-down" width="{W}" height="{H}" tilewidth="{T}" tileheight="{T}" infinite="0" nextlayerid="5" nextobjectid="3">
 <tileset firstgid="1" name="tiles" tilewidth="{T}" tileheight="{T}" tilecount="4" columns="4">
  <image source="tiles.png" width="{4 * T}" height="{T}"/>
 </tileset>
 <imagelayer id="1" name="sky" parallaxx="0.15" parallaxy="0.15">
  <image source="sky.png" width="{W * T}" height="{H * T}"/>
 </imagelayer>
 <layer id="2" name="hills" width="{W}" height="{H}" parallaxx="0.5">
  <data encoding="csv">
{csv(hills)}
</data>
 </layer>
 <layer id="3" name="ground" width="{W}" height="{H}">
  <data encoding="csv">
{csv(ground)}
</data>
 </layer>
 <objectgroup id="4" name="entities">
  <object id="1" name="Flag" type="flag" x="{40 * T}" y="{(H - 2) * T}"><point/></object>
  <object id="2" name="Ledge flag" type="flag" x="{23 * T}" y="{(H - 6) * T}"><point/></object>
 </objectgroup>
</map>
'''


def music(path, seconds_per_note=0.18):
    rate = 22050
    melody = ['C5', 'E5', 'G5', 'E5', 'A4', 'C5', 'E5', 'C5', 'F4', 'A4', 'C5', 'A4', 'G4', 'B4', 'D5', 'B4'] * 2
    names = {'C': -9, 'D': -7, 'E': -5, 'F': -4, 'G': -2, 'A': 0, 'B': 2}
    frames = bytearray()
    for i, n in enumerate(melody):
        freq = 440.0 * 2 ** ((names[n[0]] + (int(n[-1]) - 4) * 12) / 12)
        bass = freq / 4
        count = int(rate * seconds_per_note)
        for s in range(count):
            t = s / rate
            env = min(1.0, s / 200) * (1 - s / count) ** 0.6
            lead = 1.0 if (freq * t) % 1.0 < 0.25 else -1.0
            low = 4 * abs((bass * t) % 1.0 - 0.5) - 1
            v = 0.16 * lead * env + 0.18 * low
            frames += struct.pack('<h', int(max(-1.0, min(1.0, v)) * 32767))
    with wave.open(out(path), 'wb') as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(rate)
        w.writeframes(bytes(frames))


if __name__ == '__main__':
    png('maps/tiles.png', 4 * T, T, tile_pixel)
    png('maps/sky.png', W * T, H * T, sky_pixel)
    with open(out('maps/level1.tmx'), 'w', encoding='utf-8', newline='\n') as f:
        f.write(tmx())
    music('music/theme.wav')
    print('Wrote tiles.png, sky.png, level1.tmx and theme.wav to', os.path.normpath(ROOT))
