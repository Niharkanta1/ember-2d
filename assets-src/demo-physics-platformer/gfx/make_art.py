"""Copies the Pixel Adventure images the physics platformer demo uses (F-036) and draws the few it needs that the pack
does not have (grass tufts, a lantern, a door, a shard). Run from the repository root:

    python assets-src/demo-physics-platformer/gfx/make_art.py

The pack is the developer's copy in assets/platformer-pixel-adventure (CC0, see the demo's ART-CREDITS.txt). The drawn
images are original. Needs only the Python standard library.
"""
import os
import shutil
import struct
import zlib

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..', '..'))
PACK = os.path.join(ROOT, 'assets', 'platformer-pixel-adventure')
OUT = os.path.join(ROOT, 'demos', 'demo-physics-platformer', 'core', 'assets')

COPIES = {
    'Items/Boxes/Box1/Idle.png': 'gfx/props/crate.png',
    'Items/Boxes/Box3/Idle.png': 'gfx/props/crate-heavy.png',
    'Items/Boxes/Box2/Idle.png': 'gfx/props/crate-light.png',
    'Traps/Platforms/Brown Off.png': 'gfx/props/plank.png',
    'Traps/Platforms/Grey Off.png': 'gfx/props/plank-grey.png',
    'Traps/Spiked Ball/Chain.png': 'gfx/props/chain.png',
    'Traps/Spiked Ball/Spiked Ball.png': 'gfx/props/spiked-ball.png',
    'Items/Fruits/Apple.png': 'gfx/items/apple.png',
    'Items/Fruits/Orange.png': 'gfx/items/orange.png',
    'Items/Fruits/Collected.png': 'gfx/items/collected.png',
    'Background/Purple.png': 'maps/bg-dusk.png',
    'Background/Brown.png': 'maps/bg-mine.png',
    'Background/Gray.png': 'maps/bg-storm.png',
}


def png(path, w, h, pixels):
    """Writes RGBA pixels (a list of rows of (r, g, b, a) tuples) as a PNG."""
    raw = b''.join(b'\x00' + b''.join(bytes(p) for p in row) for row in pixels)

    def chunk(kind, data):
        c = kind + data
        return struct.pack('>I', len(data)) + c + struct.pack('>I', zlib.crc32(c) & 0xffffffff)

    data = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0))
    data += chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b'')
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'wb') as f:
        f.write(data)


def canvas(w, h):
    return [[(0, 0, 0, 0) for _ in range(w)] for _ in range(h)]


def grass():
    """A 16x16 tuft: five blades, darker at the base."""
    w, h = 16, 16
    px = canvas(w, h)
    blades = [(2, 9), (5, 13), (8, 15), (11, 12), (14, 8)]
    for x0, height in blades:
        for i in range(height):
            y = h - 1 - i
            lean = (i * (1 if x0 >= 8 else -1)) // 6
            x = x0 + lean
            t = i / max(1, height - 1)
            col = (int(60 + 90 * t), int(120 + 90 * t), int(40 + 30 * t), 255)
            for dx in ((0, 1) if i < height - 3 else (0,)):
                if 0 <= x + dx < w:
                    px[y][x + dx] = col
    return w, h, px


def lantern():
    """A 12x16 lantern: dark frame, warm glass, a hook on top."""
    w, h = 12, 16
    px = canvas(w, h)
    frame = (60, 45, 40, 255)
    for x in range(4, 8):
        px[0][x] = frame
    px[1][5] = frame
    px[1][6] = frame
    for y in range(2, 15):
        for x in range(1, 11):
            edge = y in (2, 14) or x in (1, 10)
            if edge:
                px[y][x] = frame
            else:
                d = abs(x - 5.5) + abs(y - 8.5)
                glow = max(0.0, 1.0 - d / 8.0)
                px[y][x] = (255, int(170 + 70 * glow), int(60 + 120 * glow), 255)
    return w, h, px


def door():
    """A 16x48 iron door: bands and rivets."""
    w, h = 16, 48
    px = canvas(w, h)
    for y in range(h):
        for x in range(w):
            band = y % 12 in (0, 1)
            edge = x in (0, w - 1) or y in (0, h - 1)
            base = (70, 75, 85, 255) if not (band or edge) else (45, 48, 55, 255)
            if band and x % 5 == 2:
                base = (150, 155, 165, 255)
            px[y][x] = base
    return w, h, px


def shard():
    """An 8x6 wooden splinter."""
    w, h = 8, 6
    px = canvas(w, h)
    for y in range(h):
        for x in range(w):
            if abs(y - 2.5) <= 2.5 - x * 0.25:
                px[y][x] = (150 - x * 6, 95 - x * 4, 50, 255)
    return w, h, px


def waterfall():
    """A 16x32 repeating waterfall texture (for material.scroll)."""
    w, h = 16, 32
    px = canvas(w, h)
    for y in range(h):
        for x in range(w):
            streak = ((x * 7 + y * 3) % 11) < 3
            v = 1.0 if streak else 0.7
            px[y][x] = (int(90 * v), int(160 * v), int(220 * v), 220)
    return w, h, px


def main():
    for src, dst in COPIES.items():
        target = os.path.join(OUT, dst)
        os.makedirs(os.path.dirname(target), exist_ok=True)
        shutil.copyfile(os.path.join(PACK, src), target)
    for name, make in (('grass', grass), ('lantern', lantern), ('door', door), ('shard', shard),
                       ('waterfall', waterfall)):
        w, h, px = make()
        png(os.path.join(OUT, 'gfx', 'props', name + '.png'), w, h, px)
    print('art written to', OUT)


if __name__ == '__main__':
    main()
