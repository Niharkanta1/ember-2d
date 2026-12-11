"""Writes the assets of demos/demo-metroidvania-gen (F-080, I-1482).

The rooms are generated in the game (RoomsWorld), so the only maps are a one-tile map that carries the tileset.
Original art written here: the pickup sprites (boots for the double jump, an orb for the dash, the red key) and the
goal flag. Copied unchanged from demo-minimap: the castle tileset (tile 1 solid, tile 2 one-way), the hero sprite and
the Press Start 2P font. Run from the repository root: python assets-src/demo-metroidvania-gen/make_assets.py
"""
import json
import os
import shutil
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "demos", "demo-metroidvania-gen", "core", "assets")
FROM = os.path.join(ROOT, "demos", "demo-minimap", "core", "assets")


def write(path, data, binary=False):
    full = os.path.join(OUT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "wb" if binary else "w", **({} if binary else {"encoding": "utf-8", "newline": "\n"})) as f:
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
    "r": (196, 60, 72, 255), "R": (240, 110, 110, 255),
    "b": (50, 110, 210, 255), "B": (140, 200, 255, 255),
    "g": (60, 160, 90, 255), "G": (140, 230, 150, 255),
    "y": (240, 196, 60, 255), "Y": (255, 240, 160, 255), "w": (230, 230, 240, 255), "d": (120, 90, 60, 255),
}

SPRITES = {
    "key": [
        "................", "................", "...####.........", "..#RRRR#........", ".#RR..RR#.......",
        ".#R....R########", ".#R....RRRRRRRR#", ".#RR..RR#r#r#rr#", "..#RRRR#.#.#.##.", "...####.........",
        "................", "................", "................", "................", "................",
        "................"],
    "orb": [
        "................", ".....######.....", "....#BBBBBb#....", "...#BwwBBbbb#...", "..#BwwBBBbbbb#..",
        "..#BBBBBBbbbb#..", "..#BBBBBbbbbb#..", "..#BBBBbbbbbb#..", "..#bBBbbbbbbb#..", "..#bbbbbbbbbb#..",
        "...#bbbbbbbb#...", "....#bbbbbb#....", ".....######.....", "................", "................",
        "................"],
    "boots": [
        "................", "...####..####...", "...#GG#..#GG#...", "...#GG#..#GG#...", "...#GG#..#GG#...",
        "...#gG#..#gG#...", "...#gG#..#gG#...", "..##gG#.##gG#...", ".#GGgG#.#GGgG#..", ".#gggg#.#gggg#..",
        ".######.######..", "................", ".G..G....G..G...", "..G..G....G..G..", "................",
        "................"],
    "goal": [
        "..##............", "..#d#YYYYYYY....", "..#d#yYYYYYYY...", "..#d#yyYYYYYYY..", "..#d#yyyYYYYYY..",
        "..#d#yyyyyyyy...", "..#d#yyyyyy.....", "..#d#...........", "..#d#...........", "..#d#...........",
        "..#d#...........", "..#d#...........", "..#d#...........", "..#d#...........", ".#####..........",
        "#######........."],
}


def sprite(rows):
    return png(16, 16, [[PALETTE[c] for c in row] for row in rows])


def main():
    for name, rows in SPRITES.items():
        write("gfx/%s.png" % name, sprite(rows), binary=True)
    for path in ["maps/tiles.png", "maps/tiles.tsx", "gfx/hero.png", "fonts/PressStart2P-Regular.ttf",
                 "fonts/OFL.txt"]:
        os.makedirs(os.path.dirname(os.path.join(OUT, path)), exist_ok=True)
        shutil.copyfile(os.path.join(FROM, path), os.path.join(OUT, path))
    write("maps/gen_tiles.tmx", """<?xml version="1.0" encoding="UTF-8"?>
<map version="1.10" tiledversion="1.10.2" orientation="orthogonal" renderorder="right-down" width="1" height="1" \
tilewidth="16" tileheight="16" infinite="0" nextlayerid="2" nextobjectid="1">
 <tileset firstgid="1" source="tiles.tsx"/>
 <layer id="1" name="tiles" width="1" height="1">
  <data encoding="csv">
1
</data>
 </layer>
</map>
""")
    write_json("prefabs/hero.json", {"version": 1, "components": {
        "Sprite": {"regionId": "tex.hero", "origin": [8, 0], "z": 2},
        "Collider": {"box": {"x": -0.375, "y": 0, "width": 0.75, "height": 0.9375}},
        "Actor": {}, "PlatformerBody": {}}})
    for name in ["key", "orb", "boots", "goal"]:
        write_json("prefabs/%s.json" % name, {"version": 1, "components": {
            "Sprite": {"regionId": "tex." + name, "origin": [8, 0] if name == "goal" else [8, 8], "z": 1}}})
    assets = [
        {"id": "font.pixel", "path": "fonts/PressStart2P-Regular.ttf", "type": "freetype", "group": "global",
         "font": {"size": 8, "mono": True, "shadowOffsetX": 1, "shadowOffsetY": 1, "shadowColor": "#000000A0"}},
        {"id": "input", "path": "input.json", "type": "json", "group": "global"},
        {"id": "map.gen_tiles", "path": "maps/gen_tiles.tmx", "type": "map", "group": "global"},
        {"id": "tex.hero", "path": "gfx/hero.png", "type": "texture", "group": "global"},
        {"id": "hero", "path": "prefabs/hero.json", "type": "prefab", "group": "global"},
    ]
    for name in ["key", "orb", "boots", "goal"]:
        assets.append({"id": "tex." + name, "path": "gfx/%s.png" % name, "type": "texture", "group": "global"})
        assets.append({"id": name, "path": "prefabs/%s.json" % name, "type": "prefab", "group": "global"})
    write("manifest.json", "{ \"version\": 1, \"assets\": [\n" + ",\n".join(
        "  " + json.dumps(a) for a in assets) + "\n] }\n")
    keys = lambda *k: list(k)
    write_json("input.json", {"version": 1, "contexts": {
        "gameplay": {
            "actions": {
                "jump": keys("SPACE", "Z", "PAD_A"), "dash": keys("X", "L_SHIFT", "PAD_B"),
                "save": keys("F5", "PAD_START"), "new": keys("N", "PAD_X"), "list": keys("L", "TAB", "PAD_BACK"),
                "quit": keys("ESCAPE", "BACK")},
            "axes": {"move": {
                "left": keys("LEFT", "A", "PAD_LEFT", "PAD_LSTICK_LEFT"),
                "right": keys("RIGHT", "D", "PAD_RIGHT", "PAD_LSTICK_RIGHT"),
                "up": keys("UP", "W", "PAD_UP", "PAD_LSTICK_UP"),
                "down": keys("DOWN", "S", "PAD_DOWN", "PAD_LSTICK_DOWN")}}},
        "ui": {
            "actions": {"ui_back": keys("ESCAPE", "BACK", "PAD_B"), "ui_confirm": keys("ENTER", "PAD_A")},
            "axes": {"ui_nav": {"left": keys("LEFT", "PAD_LEFT"), "right": keys("RIGHT", "PAD_RIGHT"),
                                "up": keys("UP", "PAD_UP"), "down": keys("DOWN", "PAD_DOWN")}}}},
        "touchControls": {
            "opacity": 0.35,
            "joystick": {"axis": "move", "mode": "floating", "radius": 56, "deadZone": 0.2},
            "buttons": [
                {"action": "jump", "label": "A", "x": 80, "y": 80, "radius": 44},
                {"action": "dash", "label": "B", "x": 176, "y": 64, "radius": 34},
                {"action": "save", "label": "S", "x": 48, "y": -48, "radius": 24},
                {"action": "list", "label": "L", "x": 112, "y": -48, "radius": 24},
                {"action": "new", "label": "N", "x": 176, "y": -48, "radius": 24}]}})
    write("ART-CREDITS.txt", """Generated Metroidvania Demo - asset credits

fonts/PressStart2P-Regular.ttf and fonts/OFL.txt: Press Start 2P by CodeMan38, SIL Open Font License (copied \
unchanged from demo-minimap).

maps/tiles.png, maps/tiles.tsx and gfx/hero.png: original, copied unchanged from demo-minimap \
(assets-src/demo-minimap/make_assets.py).

Everything else is original, written by assets-src/demo-metroidvania-gen/make_assets.py: gfx/key.png, gfx/orb.png, \
gfx/boots.png, gfx/goal.png, maps/gen_tiles.tmx, the prefabs, input.json and manifest.json. The rooms are generated \
in the game.
""")


if __name__ == "__main__":
    main()
