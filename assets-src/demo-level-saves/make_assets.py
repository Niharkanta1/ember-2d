"""Writes the level saves demo's assets (F-073, I-1411).

Run from the repository root: python assets-src/demo-level-saves/make_assets.py

Copied unchanged from demo-level-graphs: the font, the dungeon tileset and its tile source map, the seven dungeon room
maps and the room set. Written here (original): the sprites (hero, coin, heart, chest, open chest), the level graph, the
changed room set, the prefabs, the input bindings and the manifest.
"""
import json
import os
import shutil
import struct
import zlib

SRC = os.path.join("demos", "demo-level-graphs", "core", "assets")
ROOT = os.path.join("demos", "demo-level-saves", "core", "assets")
T = 16
ROOMS = ["start", "exit", "vault", "cross", "hall", "shaft", "pillars"]
COPIED = (["fonts/PressStart2P-Regular.ttf", "fonts/OFL.txt", "maps/dungeon.tsx", "maps/dungeon.png",
           "maps/tiles_dungeon.tmx", "rooms/dungeon.rooms.json"] + ["rooms/%s.tmx" % r for r in ROOMS])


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


CLEAR = (0, 0, 0, 0)
INK = (24, 20, 30, 255)

# 16 x 16 sprites as text: one character per pixel
SPRITES = {
    "hero": [
        "................",
        "......####......",
        ".....#ssss#.....",
        ".....#s.s.#.....",
        ".....#ssss#.....",
        "......####......",
        ".....#bbbb#.....",
        "....#bbbbbb#....",
        "...#sbbbbbbs#...",
        "...#sbbbbbbs#...",
        "....#bbbbbb#....",
        ".....#bbbb#.....",
        ".....#l##l#.....",
        ".....#l#.#l#....",
        "....##l#.##.....",
        "................",
    ],
    "coin": [
        "................",
        "................",
        "......####......",
        ".....#yyyy#.....",
        "....#yYYYyy#....",
        "....#yYyyyy#....",
        "...#yYyyyyyy#...",
        "...#yYyyyyyy#...",
        "...#yyyyyyyy#...",
        "...#yyyyyyyy#...",
        "....#yyyyyy#....",
        "....#yyyyyy#....",
        ".....#yyyy#.....",
        "......####......",
        "................",
        "................",
    ],
    "heart": [
        "................",
        "................",
        "...###....###...",
        "..#rrr#..#rrr#..",
        ".#rRrrr##rrrrr#.",
        ".#rRrrrrrrrrrr#.",
        ".#rrrrrrrrrrrr#.",
        ".#rrrrrrrrrrrr#.",
        "..#rrrrrrrrrr#..",
        "...#rrrrrrrr#...",
        "....#rrrrrr#....",
        ".....#rrrr#.....",
        "......#rr#......",
        ".......##.......",
        "................",
        "................",
    ],
    "chest": [
        "................",
        "................",
        "................",
        "...##########...",
        "..#wwwwwwwwww#..",
        "..#wWWWWWWWWw#..",
        "..#wwwwwwwwww#..",
        "..############..",
        "..#wwwwyywwww#..",
        "..#wwwwyywwww#..",
        "..#wwwwwwwwww#..",
        "..#wWWWWWWWWw#..",
        "..#wwwwwwwwww#..",
        "..############..",
        "................",
        "................",
    ],
    "chest_open": [
        "................",
        "...##########...",
        "..#wwwwwwwwww#..",
        "..#wWWWWWWWWw#..",
        "..############..",
        "..#..........#..",
        "..#..........#..",
        "..############..",
        "..#wwwwwwwwww#..",
        "..#wwwwwwwwww#..",
        "..#wwwwwwwwww#..",
        "..#wWWWWWWWWw#..",
        "..#wwwwwwwwww#..",
        "..############..",
        "................",
        "................",
    ],
}
COLOURS = {".": CLEAR, "#": INK, "s": (238, 196, 160, 255), "b": (70, 120, 200, 255), "l": (60, 50, 70, 255),
           "y": (240, 200, 60, 255), "Y": (255, 245, 190, 255), "w": (150, 96, 52, 255), "W": (190, 130, 70, 255),
           "r": (210, 50, 60, 255), "R": (255, 170, 170, 255)}


def sprites():
    names = list(SPRITES)
    width = T * len(names)
    pixels = [[COLOURS[SPRITES[n][y][x]] for n in names for x in range(T)] for y in range(T)]
    write("gfx/saves.png", png(width, T, pixels), binary=True)
    atlas = "\nsaves.png\nsize: %d,%d\nformat: RGBA8888\nfilter: Nearest,Nearest\nrepeat: none\n" % (width, T)
    for i, n in enumerate(names):
        atlas += "%s\n  bounds: %d,0,16,16\n" % (n, i * T)
    write("gfx/saves.atlas", atlas)


def graph():
    """The dungeon: a room graph, coins off the main path, two or three chests away from the start."""
    write_json("levelgen/dungeon.graph.json", {
        "version": 1, "size": [56, 40], "tileSize": 16, "kinds": ["empty", "floor", "wall"],
        "tiles": "map.tiles_dungeon", "attempts": 30,
        "nodes": [
            {"id": "fill", "type": "fill", "kind": "empty"},
            {"id": "rooms", "type": "rooms_graph", "in": "fill", "rooms": "rooms/dungeon", "count": 7, "branches": 3,
             "special": ["treasure"], "corridor": [2, 4], "loops": 0.15, "floorTile": 13, "wallTile": 43,
             "floorLayer": "floor", "wallLayer": "walls"},
            {"id": "things", "type": "place", "in": "rooms", "rules": [
                {"prefab": "pickup/coin", "density": 3, "path": "off", "minApart": 1},
                {"prefab": "chest", "count": [2, 3], "minFromStart": 6, "minApart": 5, "required": True,
                 "properties": {"Chest.gold": 10}}]},
            {"id": "check", "type": "check", "in": "things", "minPath": 15, "rooms": ["treasure"], "objects": True},
            {"id": "out", "type": "output", "in": "check"},
        ]})


def changed_rooms():
    """The room set as a later version of the game might ship it: other weights, the pillars room gone."""
    write_json("rooms/dungeon_changed.rooms.json", {"version": 1, "rooms": [
        {"map": "room.start", "max": 1}, {"map": "room.exit", "max": 1}, {"map": "room.vault", "max": 1},
        {"map": "room.cross", "weight": 3}, {"map": "room.hall", "weight": 1}, {"map": "room.shaft", "weight": 4}]})


def data():
    write_json("prefabs/hero.json", {"version": 1, "components": {
        "Sprite": {"regionId": "atlas.saves/hero", "origin": [8, 8]}}})
    write_json("prefabs/pickup/coin.json", {"version": 1, "components": {
        "Sprite": {"regionId": "atlas.saves/coin", "origin": [8, 8]}}})
    write_json("prefabs/pickup/heart.json", {"version": 1, "components": {
        "Sprite": {"regionId": "atlas.saves/heart", "origin": [8, 8]}}})
    write_json("prefabs/chest.json", {"version": 1, "components": {
        "Chest": {"gold": 10, "open": False},
        "Sprite": {"regionId": "atlas.saves/chest", "origin": [8, 8]}}})
    write_json("input.json", {"version": 1, "contexts": {
        "gameplay": {"actions": {
            "left": ["LEFT", "A", "PAD_LEFT"], "right": ["RIGHT", "D", "PAD_RIGHT"],
            "up": ["UP", "W", "PAD_UP"], "down": ["DOWN", "S", "PAD_DOWN"],
            "dig": ["X", "SPACE", "PAD_A"], "save": ["F5"], "quit": ["ESCAPE", "BACK", "PAD_BACK"]}, "axes": {}},
        "ui": {"actions": {"ui_back": ["ESCAPE", "BACK", "PAD_B"], "ui_confirm": ["ENTER", "PAD_A"]}, "axes": {
            "ui_nav": {"left": ["LEFT", "PAD_LEFT"], "right": ["RIGHT", "PAD_RIGHT"], "up": ["UP", "PAD_UP"],
                       "down": ["DOWN", "PAD_DOWN"]}}}}})
    assets = [
        {"id": "font.pixel", "path": "fonts/PressStart2P-Regular.ttf", "type": "freetype", "group": "global",
         "font": {"size": 8, "mono": True, "shadowOffsetX": 1, "shadowOffsetY": 1, "shadowColor": "#000000A0"}},
        {"id": "input", "path": "input.json", "type": "json", "group": "global"},
        {"id": "atlas.saves", "path": "gfx/saves.atlas", "type": "atlas", "group": "global"},
        {"id": "hero", "path": "prefabs/hero.json", "type": "prefab", "group": "global"},
        {"id": "pickup/coin", "path": "prefabs/pickup/coin.json", "type": "prefab", "group": "global"},
        {"id": "pickup/heart", "path": "prefabs/pickup/heart.json", "type": "prefab", "group": "global"},
        {"id": "chest", "path": "prefabs/chest.json", "type": "prefab", "group": "global"},
        {"id": "map.tiles_dungeon", "path": "maps/tiles_dungeon.tmx", "type": "map", "group": "global"},
        {"id": "rooms/dungeon", "path": "rooms/dungeon.rooms.json", "type": "json", "group": "global"},
        {"id": "rooms/dungeon_changed", "path": "rooms/dungeon_changed.rooms.json", "type": "json",
         "group": "global"}]
    assets += [{"id": "room." + r, "path": "rooms/%s.tmx" % r, "type": "map", "group": "global"} for r in ROOMS]
    assets.append({"id": "levelgen/dungeon", "path": "levelgen/dungeon.graph.json", "type": "json",
                   "group": "global"})
    write("manifest.json", "{ \"version\": 1, \"assets\": [\n"
          + ",\n".join("  " + json.dumps(a) for a in assets) + "\n] }\n")
    write("ART-CREDITS.txt", """Level Saves Demo - asset credits

Copied unchanged from demo-level-graphs (and before that demo-procgen): maps/dungeon.png comes from demo-shooter: it
is from the developer's "shooter-tiny" asset pack, whose licence the developer confirmed on 2026-11-27 allows
including it in this project. maps/dungeon.tsx, maps/tiles_dungeon.tmx, the room maps in rooms/ and
rooms/dungeon.rooms.json are original, written by assets-src/demo-procgen/make_assets.py.

New in this demo, original, written by assets-src/demo-level-saves/make_assets.py: gfx/saves.png and gfx/saves.atlas
(hero, coin, heart, chest, open chest), levelgen/dungeon.graph.json, rooms/dungeon_changed.rooms.json, the prefabs, input.json
and manifest.json. levels/ holds a level exported by the demo's Export TMX button (desktop dev runs).

The font in fonts/ is Press Start 2P (SIL Open Font License, see fonts/OFL.txt).
""")


def main():
    for path in COPIED:
        dst = os.path.join(ROOT, path)
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copyfile(os.path.join(SRC, path), dst)
    sprites()
    graph()
    changed_rooms()
    data()


if __name__ == "__main__":
    main()
