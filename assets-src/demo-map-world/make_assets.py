"""Writes the map world demo's assets (F-079, I-1472).

Run from the repository root: python assets-src/demo-map-world/make_assets.py

Everything is original and written here: the tileset (wall, plank, back wall, door), the hero and coin sprites, six
room maps, the Tiled world file that places them, the prefabs, the input bindings and the manifest. The font is copied
unchanged from demo-level-saves.

The world (pixels, y down as Tiled writes it; open Tiled's World view on maps/castle.world):

    hall (0, 0) 20x12  | gallery (320, 0) 40x12, scrolls |  tower (960, 0) 20x24
                                                          |  (gallery meets its upper half;
    crypt (0, 480) 20x12 | vault (320, 480) 20x12           garden (1280, 192) 20x12 its lower right)

hall and crypt are joined by a door pair; vault and garden are dead ends.
"""
import json
import os
import shutil
import struct
import zlib

ROOT = os.path.join("demos", "demo-map-world", "core", "assets")
T = 16
WALL, PLANK, BACK, DOOR = 1, 2, 3, 4   # gids (firstgid 1)


def write(path, data, binary=False):
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "wb" if binary else "w", **({} if binary else {"newline": "\n"})) as f:
        f.write(data)


def write_json(path, data):
    write(path, json.dumps(data, indent=1) + "\n")


def png(width, height, pixels):
    """A minimal RGBA PNG: pixels[y][x] = (r, g, b, a)."""
    raw = b"".join(b"\x00" + b"".join(struct.pack("BBBB", *p) for p in row) for row in pixels)

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


PALETTE = {
    ".": (0, 0, 0, 0), "#": (24, 20, 30, 255),
    "w": (92, 84, 112, 255), "W": (128, 118, 150, 255), "m": (60, 54, 76, 255),
    "p": (150, 102, 60, 255), "P": (196, 144, 92, 255),
    "b": (40, 36, 54, 255), "B": (48, 44, 64, 255),
    "d": (104, 64, 40, 255), "D": (140, 92, 52, 255), "k": (230, 196, 90, 255),
    "s": (240, 200, 160, 255), "r": (196, 60, 72, 255), "R": (230, 96, 100, 255), "l": (60, 70, 120, 255),
    "y": (240, 196, 60, 255), "Y": (255, 240, 160, 255),
}

TILES = [
    # wall
    ["mmmmmmmmmmmmmmmm", "mWWWWWWmWWWWWWWm", "mWwwwwwmWwwwwwwm", "mWwwwwwmWwwwwwwm", "mmmmmmmmmmmmmmmm",
     "mWWWmWWWWWWmWWWm", "mwwwmWwwwwwmWwwm", "mwwwmWwwwwwmWwwm", "mmmmmmmmmmmmmmmm", "mWWWWWWmWWWWWWWm",
     "mWwwwwwmWwwwwwwm", "mWwwwwwmWwwwwwwm", "mmmmmmmmmmmmmmmm", "mWWWmWWWWWWmWWWm", "mwwwmWwwwwwmWwwm",
     "mmmmmmmmmmmmmmmm"],
    # plank (one-way)
    ["PPPPPPPPPPPPPPPP", "pppppppppppppppp", "p#p..........p#p", ".#............#.", ".#............#.",
     "................", "................", "................", "................", "................",
     "................", "................", "................", "................", "................",
     "................"],
    # back wall
    ["bbbbbbbbbbbbbbbb", "bBBBBBBbBBBBBBBb", "bBBBBBBbBBBBBBBb", "bbbbbbbbbbbbbbbb", "bBBBbBBBBBBbBBBb",
     "bBBBbBBBBBBbBBBb", "bbbbbbbbbbbbbbbb", "bBBBBBBbBBBBBBBb", "bBBBBBBbBBBBBBBb", "bbbbbbbbbbbbbbbb",
     "bBBBbBBBBBBbBBBb", "bBBBbBBBBBBbBBBb", "bbbbbbbbbbbbbbbb", "bBBBBBBbBBBBBBBb", "bBBBBBBbBBBBBBBb",
     "bbbbbbbbbbbbbbbb"],
    # door (drawn over the back wall, 1 tile; the door object is 2 x 3 tiles)
    ["################", "#dDDDDDDDDDDDDd#", "#dDddddddddddDd#", "#dDdDDDDDDDDdDd#", "#dDdDddddddDdDd#",
     "#dDdDdDDDDdDdDd#", "#dDdDdDddDdDdDd#", "#dDdDdDddDdDdkd#", "#dDdDdDddDdDdkd#", "#dDdDdDddDdDdDd#",
     "#dDdDdDDDDdDdDd#", "#dDdDddddddDdDd#", "#dDdDDDDDDDDdDd#", "#dDddddddddddDd#", "#dDDDDDDDDDDDDd#",
     "################"],
]

HERO = ["................", ".....######.....", "....#rrrrrr#....", "...#rRRRRRRr#...", "...#ssssssss#...",
        "...#s#ss#sss#...", "...#ssssssss#...", "....#ssssss#....", "...#rrrrrrrr#...", "..#rrRRRRRRrr#..",
        "..#rrRRRRRRrr#..", "..#ss#rrrr#ss#..", "....#llllll#....", "....#ll##ll#....", "...##l#..#l##...",
        "...###....###..."]
COIN = ["................", "................", "......####......", ".....#yyyy#.....", "....#yYYyyy#....",
        "....#yYyyyy#....", "...#yYyyyyyy#...", "...#yYyyyyyy#...", "...#yyyyyyyy#...", "...#yyyyyyyy#...",
        "....#yyyyyy#....", "....#yyyyyy#....", ".....#yyyy#.....", "......####......", "................",
        "................"]


def image(rows):
    return [[PALETTE[c] for c in row] for row in rows]


def tileset_png():
    pixels = [[] for _ in range(T)]
    for tile in TILES:
        img = image(tile)
        for y in range(T):
            pixels[y].extend(img[y])
    return png(T * len(TILES), T, pixels)


TSX = """<?xml version="1.0" encoding="UTF-8"?>
<tileset version="1.10" tiledversion="1.10.2" name="castle" tilewidth="16" tileheight="16" tilecount="4" columns="4">
 <image source="tiles.png" width="64" height="16"/>
 <tile id="0">
  <properties>
   <property name="solid" type="bool" value="true"/>
  </properties>
 </tile>
 <tile id="1">
  <properties>
   <property name="oneWay" type="bool" value="true"/>
  </properties>
 </tile>
</tileset>
"""


class Room:
    """A room of w x h tiles: a walled box with openings, planks, coins and doors (rows count from the bottom)."""

    def __init__(self, name, w, h):
        self.name, self.w, self.h = name, w, h
        self.ground = [[0] * w for _ in range(h)]   # [row from bottom][x]
        self.deco = [[0] * w for _ in range(h)]
        self.coins = []
        self.doors = []
        for x in range(w):
            self.ground[0][x] = WALL
            self.ground[h - 1][x] = WALL
        for y in range(h):
            self.ground[y][0] = WALL
            self.ground[y][w - 1] = WALL

    def open(self, side, start, end):
        """Removes the wall on a side over rows (left/right) or columns (up/down) start..end inclusive."""
        for i in range(start, end + 1):
            if side == "left":
                self.ground[i][0] = 0
            elif side == "right":
                self.ground[i][self.w - 1] = 0
            elif side == "up":
                self.ground[self.h - 1][i] = 0
            else:
                self.ground[0][i] = 0

    def fill(self, x0, x1, y, gid):
        for x in range(x0, x1 + 1):
            self.ground[y][x] = gid

    def coin(self, x, y):
        self.coins.append((x, y))

    def door(self, x, target):
        """A 2 x 3 door standing on the floor at tiles x, x + 1."""
        for dx in range(2):
            for dy in range(1, 4):
                self.deco[dy][x + dx] = DOOR
        self.doors.append((x, target))

    def tmx(self):
        def csv(grid):
            return ",\n".join(",".join(str(v) for v in grid[y]) for y in range(self.h - 1, -1, -1))

        back = [[BACK] * self.w for _ in range(self.h)]
        objects = []
        oid = 1
        for (x, y) in self.coins:
            objects.append('  <object id="%d" type="coin" x="%d" y="%d"><point/></object>'
                           % (oid, x * T + T // 2, (self.h - y) * T - T // 2))
            oid += 1
        markers = []
        for (x, target) in self.doors:
            markers.append(('  <object id="%d" name="door" x="%d" y="%d" width="32" height="48">\n'
                            '   <properties>\n    <property name="exit" value="%s"/>\n'
                            '    <property name="to" value="door"/>\n   </properties>\n  </object>')
                           % (oid, x * T, (self.h - 4) * T, target))
            oid += 1
        return ("""<?xml version="1.0" encoding="UTF-8"?>
<map version="1.10" tiledversion="1.10.2" orientation="orthogonal" renderorder="right-down" width="%d" height="%d" tilewidth="16" tileheight="16" infinite="0" nextlayerid="6" nextobjectid="%d">
 <tileset firstgid="1" source="tiles.tsx"/>
 <layer id="1" name="back" width="%d" height="%d">
  <data encoding="csv">
%s
</data>
 </layer>
 <layer id="2" name="ground" width="%d" height="%d">
  <data encoding="csv">
%s
</data>
 </layer>
 <layer id="3" name="deco" width="%d" height="%d">
  <data encoding="csv">
%s
</data>
 </layer>
 <objectgroup id="4" name="objects">
%s
 </objectgroup>
 <objectgroup id="5" name="markers">
  <properties>
   <property name="spawn" type="bool" value="false"/>
  </properties>
%s
 </objectgroup>
</map>
""" % (self.w, self.h, oid, self.w, self.h, csv(back), self.w, self.h, csv(self.ground), self.w, self.h,
       csv(self.deco), "\n".join(objects), "\n".join(markers)))


def rooms():
    hall = Room("hall", 20, 12)
    hall.open("right", 1, 3)
    hall.door(3, "crypt")
    hall.fill(8, 12, 4, PLANK)
    hall.coin(10, 5)
    hall.coin(15, 1)

    gallery = Room("gallery", 40, 12)
    gallery.open("left", 1, 3)
    gallery.open("right", 1, 3)
    for x0 in (6, 16, 26):
        gallery.fill(x0, x0 + 4, 4, PLANK)
        gallery.coin(x0 + 2, 5)
    gallery.fill(11, 13, 7, PLANK)
    gallery.fill(21, 23, 7, PLANK)
    gallery.coin(12, 8)
    gallery.coin(22, 8)

    tower = Room("tower", 20, 24)
    tower.open("left", 13, 15)      # the gallery meets the tower's upper half (its floor is the tower's row 12)
    tower.open("right", 1, 3)       # the garden meets the lower half
    tower.fill(1, 5, 12, WALL)      # the ledge the gallery's floor continues into
    for y, x0 in ((4, 8), (8, 13), (12, 8), (16, 13), (20, 8)):
        tower.fill(x0, x0 + 3, y, PLANK)
    tower.coin(10, 21)
    tower.coin(15, 5)

    garden = Room("garden", 20, 12)
    garden.open("left", 1, 3)
    garden.fill(6, 9, 4, PLANK)
    garden.fill(12, 15, 7, PLANK)
    garden.coin(13, 8)

    crypt = Room("crypt", 20, 12)
    crypt.open("right", 1, 3)
    crypt.door(3, "hall")
    crypt.fill(9, 14, 4, PLANK)
    crypt.coin(11, 5)

    vault = Room("vault", 20, 12)
    vault.open("left", 1, 3)
    vault.fill(5, 8, 4, PLANK)
    vault.fill(11, 14, 7, PLANK)
    for x in (6, 12, 13, 16):
        vault.coin(x, 8 if x in (12, 13) else 1)
    return [hall, gallery, tower, garden, crypt, vault]


PLACES = {"hall": (0, 0), "gallery": (320, 0), "tower": (960, 0), "garden": (1280, 192), "crypt": (0, 480),
          "vault": (320, 480)}

INPUT = {
    "version": 1,
    "contexts": {
        "gameplay": {
            "actions": {"jump": ["SPACE", "Z", "PAD_A"], "door": ["UP", "W", "PAD_UP", "PAD_Y"],
                        "save": ["F5", "PAD_START"], "new": ["N", "PAD_X"], "quit": ["ESCAPE", "BACK", "PAD_BACK"]},
            "axes": {"move": {"left": ["LEFT", "A", "PAD_LEFT", "PAD_LSTICK_LEFT"],
                              "right": ["RIGHT", "D", "PAD_RIGHT", "PAD_LSTICK_RIGHT"],
                              "up": ["UP", "W", "PAD_UP", "PAD_LSTICK_UP"],
                              "down": ["DOWN", "S", "PAD_DOWN", "PAD_LSTICK_DOWN"]}}},
        "ui": {"actions": {"ui_back": ["ESCAPE", "BACK", "PAD_B"], "ui_confirm": ["ENTER", "PAD_A"]},
               "axes": {"ui_nav": {"left": ["LEFT", "PAD_LEFT"], "right": ["RIGHT", "PAD_RIGHT"],
                                   "up": ["UP", "PAD_UP"], "down": ["DOWN", "PAD_DOWN"]}}}},
    "touchControls": {
        "opacity": 0.35,
        "joystick": {"axis": "move", "mode": "floating", "radius": 56, "deadZone": 0.2},
        "buttons": [{"action": "jump", "label": "A", "x": 80, "y": 80, "radius": 44},
                    {"action": "door", "label": "^", "x": 176, "y": 64, "radius": 34},
                    {"action": "save", "label": "S", "x": 48, "y": -48, "radius": 24}]}}


def main():
    os.makedirs(os.path.join(ROOT, "fonts"), exist_ok=True)
    for name in ("PressStart2P-Regular.ttf", "OFL.txt"):
        shutil.copy(os.path.join("demos", "demo-level-saves", "core", "assets", "fonts", name),
                    os.path.join(ROOT, "fonts", name))
    write("maps/tiles.png", tileset_png(), binary=True)
    write("maps/tiles.tsx", TSX)
    write("gfx/hero.png", png(16, 16, image(HERO)), binary=True)
    write("gfx/coin.png", png(16, 16, image(COIN)), binary=True)
    all_rooms = rooms()
    for r in all_rooms:
        write("maps/%s.tmx" % r.name, r.tmx())
    world = {"type": "world", "onlyShowAdjacentMaps": False, "maps": [
        {"fileName": "%s.tmx" % r.name, "x": PLACES[r.name][0], "y": PLACES[r.name][1], "width": r.w * T,
         "height": r.h * T} for r in all_rooms]}
    write_json("maps/castle.world", world)
    write_json("prefabs/hero.json", {"version": 1, "components": {
        "Sprite": {"regionId": "tex.hero", "origin": [8, 0], "z": 2},
        "Collider": {"box": {"x": -0.375, "y": 0, "width": 0.75, "height": 0.9375}},
        "Actor": {}, "PlatformerBody": {}}})
    write_json("prefabs/coin.json", {"version": 1, "components": {
        "Sprite": {"regionId": "tex.coin", "origin": [8, 8], "z": 1}}})
    write_json("input.json", INPUT)
    assets = [
        {"id": "font.pixel", "path": "fonts/PressStart2P-Regular.ttf", "type": "freetype", "group": "global",
         "font": {"size": 8, "mono": True, "shadowOffsetX": 1, "shadowOffsetY": 1, "shadowColor": "#000000A0"}},
        {"id": "input", "path": "input.json", "type": "json", "group": "global"},
        {"id": "tex.hero", "path": "gfx/hero.png", "type": "texture", "group": "global"},
        {"id": "tex.coin", "path": "gfx/coin.png", "type": "texture", "group": "global"},
        {"id": "hero", "path": "prefabs/hero.json", "type": "prefab", "group": "global"},
        {"id": "coin", "path": "prefabs/coin.json", "type": "prefab", "group": "global"},
        {"id": "world.castle", "path": "maps/castle.world", "type": "json", "group": "global"},
    ] + [{"id": "room.%s" % r.name, "path": "maps/%s.tmx" % r.name, "type": "map", "group": "room.%s" % r.name}
         for r in all_rooms]
    write("manifest.json", '{ "version": 1, "assets": [\n'
          + ",\n".join("  " + json.dumps(a) for a in assets) + "\n] }\n")
    write("ART-CREDITS.txt", "Map World Demo - asset credits\n\n"
          "fonts/PressStart2P-Regular.ttf and fonts/OFL.txt: Press Start 2P by CodeMan38, SIL Open Font License "
          "(copied unchanged from demo-level-saves).\n\n"
          "Everything else is original, written by assets-src/demo-map-world/make_assets.py: maps/tiles.png, "
          "maps/tiles.tsx, the six room maps, maps/castle.world, gfx/hero.png, gfx/coin.png, the prefabs, "
          "input.json and manifest.json.\n")


if __name__ == "__main__":
    main()
