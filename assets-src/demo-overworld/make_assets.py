"""Writes the overworld demo's data (F-078, I-1461): a 256 x 256 overworld graph whose lake, forest and two towns are
made by their own graphs (subgraph nodes over regions the overworld marks out), the tile source map and the manifest.

Run from the repository root: python assets-src/demo-overworld/make_assets.py

Copied unchanged from demo-room-terrain (and listed in ART-CREDITS.txt): maps/terrain.png, maps/terrain.tsx,
maps/water.png, maps/water.tsx, gfx/*, prefabs/enemy/slime.json, prefabs/pickup/*.json and fonts/.

Tiles (one "ground" layer): water from water.tsx (first GID 243); from terrain.tsx the flattest tiles of each colour:
sand, the grass block's top, the teal stone for forest, grey metal for rock, plain dirt for roads, red brick for
houses.
"""
import json
import os

ROOT = os.path.join("demos", "demo-overworld", "core", "assets")
T = 16
TERRAIN_COLUMNS = 22
WATER_FIRST = 243


def gid(col, row):
    return row * TERRAIN_COLUMNS + col + 1


WATER = [WATER_FIRST + i for i in range(4)]
SAND = [gid(7, 9)]
GRASS = [gid(6, 0), gid(7, 0), gid(8, 0)]
FOREST = [gid(1, 8), gid(0, 9)]
ROCK = [gid(13, 5), gid(14, 5)]
ROAD = [gid(7, 1)]
HOUSE = [gid(18, 5), gid(20, 5)]
SOLID = ["water", "forest", "rock", "house"]


def write(path, text):
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "w", newline="\n") as f:
        f.write(text)


def write_json(path, data):
    write(path, json.dumps(data, indent=1) + "\n")


def nodes(*items):
    """Nodes in a chain (each one's input the previous one unless it names its own), laid out left to right."""
    out = []
    for i, n in enumerate(items):
        n = dict(n)
        n["editor"] = {"x": 200 * i, "y": 0 if "in" not in n or not isinstance(n["in"], dict) else 120}
        out.append(n)
    return out


def chain(first, *rest):
    out = [first]
    prev = first["id"]
    for n in rest:
        n = dict(n)
        n.setdefault("in", prev)
        out.append(n)
        prev = n["id"]
    return out


def town():
    write_json("levelgen/town.graph.json", {
        "version": 1, "size": [20, 16], "tileSize": T, "kinds": ["empty", "grass", "road", "house"],
        "tiles": "map.tiles_overworld", "attempts": 10,
        "params": [{"name": "houses", "type": "float", "default": 0.45, "min": 0.3, "max": 0.55}],
        "nodes": nodes(*chain(
            {"id": "ground", "type": "fill", "kind": "road"},
            {"id": "blocks", "type": "cave", "fill": {"$": "houses"}, "smooth": 2, "minRegion": 0, "tunnel": 2,
             "floor": "road", "wall": "house"},
            {"id": "plaza", "type": "rect", "x": 7, "y": 5, "w": 6, "h": 6, "kind": "road"},
            {"id": "edge", "type": "border", "kind": "grass", "width": 1},
            {"id": "square", "type": "mark", "name": "square", "x": 10, "y": 8},
            {"id": "paint", "type": "tiles", "layer": "ground",
             "tiles": {"grass": GRASS, "road": ROAD, "house": HOUSE}},
            {"id": "out", "type": "output"}))})


def forest():
    write_json("levelgen/forest.graph.json", {
        "version": 1, "size": [16, 16], "tileSize": T, "kinds": ["empty", "grass", "forest"],
        "tiles": "map.tiles_overworld", "attempts": 10,
        "nodes": nodes(*chain(
            {"id": "trees", "type": "cave", "fill": 0.5, "smooth": 4, "minRegion": 20, "tunnel": 2,
             "floor": "grass", "wall": "forest"},
            {"id": "glade", "type": "mark", "name": "glade", "x": 8, "y": 8},
            {"id": "paint", "type": "tiles", "layer": "ground", "tiles": {"grass": GRASS, "forest": FOREST}},
            {"id": "out", "type": "output"}))})


def lake():
    write_json("levelgen/lake.graph.json", {
        "version": 1, "size": [12, 10], "tileSize": T, "kinds": ["empty", "water", "sand", "grass"],
        "tiles": "map.tiles_overworld", "attempts": 10,
        "nodes": nodes(*chain(
            {"id": "pond", "type": "cave", "fill": 0.35, "smooth": 5, "minRegion": 0, "connect": False,
             "floor": "water", "wall": "sand"},
            {"id": "shore", "type": "border", "kind": "grass", "width": 2},
            {"id": "paint", "type": "tiles", "layer": "ground",
             "tiles": {"water": WATER, "sand": SAND, "grass": GRASS}},
            {"id": "out", "type": "output"}))})


def overworld(size=256, name="overworld"):
    """The overworld; the 128 x 128 one (timed by scripted runs) has smaller zones and fewer slimes and coins."""
    big = size >= 256
    kinds = ["empty", "water", "sand", "grass", "forest", "rock", "road", "house"]
    land = [
        {"id": "land", "type": "noise", "mode": "map", "scale": 40, "octaves": 4,
         "bands": [{"below": 0.38, "kind": "water"}, {"below": 0.42, "kind": "sand"},
                   {"below": 0.57, "kind": "grass"}, {"below": 0.65, "kind": "forest"},
                   {"below": 1.01, "kind": "rock"}]},
        {"id": "riverbed", "type": "fill", "kind": "empty"},
        {"id": "rivers", "type": "walk", "in": "riverbed", "walkers": 3, "fill": 0.02, "turn": 0.12,
         "branch": 0.004, "maxWalkers": 4, "width": 2, "floor": "water", "wall": "empty"},
        {"id": "wet", "type": "merge", "in": {"a": "land", "b": "rivers"}, "mode": "kinds", "kinds": ["water"]},
    ]
    rest = chain(
        {"id": "townZones", "type": "regions", "in": "wet", "tag": "town", "size": [28, 24], "count": 2, "on": ["grass", "sand"],
         "coverage": 0.85, "gap": 16 if big else 6, "margin": 8 if big else 3},
        {"id": "forestZone", "type": "regions", "tag": "forest", "size": [40, 36] if big else [24, 20], "on": ["grass", "forest"],
         "coverage": 0.8, "gap": 8, "margin": 4},
        {"id": "lakeZone", "type": "regions", "tag": "lake", "size": [30, 24] if big else [18, 14], "on": ["grass", "sand", "forest"],
         "coverage": 0.8, "gap": 8, "margin": 4},
        {"id": "ground", "type": "tiles", "layer": "ground",
         "tiles": {"water": WATER, "sand": SAND, "grass": GRASS, "forest": FOREST, "rock": ROCK, "road": ROAD,
                   "house": HOUSE}},
        {"id": "lake", "type": "subgraph", "graph": "levelgen/lake", "region": "lake"},
        {"id": "forest", "type": "subgraph", "graph": "levelgen/forest", "region": "forest"},
        {"id": "towns", "type": "subgraph", "graph": "levelgen/town", "region": "town",
         "params": {"houses": {"$": "houses"}}},
        {"id": "start", "type": "marks", "on": "grass", "start": "center"},
        {"id": "roads", "type": "road", "from": "start", "to": ["town#0.square", "town#1.square"], "kind": "road",
         "costs": {"grass": 2, "sand": 2, "road": 1, "forest": 5, "rock": 9, "water": 12, "house": 40}},
        {"id": "roadTiles", "type": "tiles", "layer": "ground", "tiles": {"road": ROAD}},
        {"id": "people", "type": "place", "reach": "hike", "solid": SOLID, "rules": [
            {"prefab": "enemy/slime", "count": [30, 50] if big else [8, 12], "on": "grass", "minFromStart": 20 if big else 10, "minApart": 6},
            {"prefab": "pickup/coin", "count": [40, 60] if big else [10, 15], "on": "road"}]},
        {"id": "playable", "type": "check", "reach": "hike", "marks": ["town#0.square", "town#1.square"],
         "solid": SOLID},
        {"id": "out", "type": "output"})
    write_json("levelgen/%s.graph.json" % name, {
        "version": 1, "size": [size, size], "tileSize": T, "kinds": kinds, "tiles": "map.tiles_overworld",
        "attempts": 20,
        "params": [{"name": "houses", "type": "float", "default": 0.45, "min": 0.3, "max": 0.55}],
        "nodes": nodes(*(land + rest))})


def tile_source():
    write("maps/tiles_overworld.tmx", "\n".join([
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<map version="1.10" tiledversion="1.11.0" orientation="orthogonal" renderorder="right-down" width="1" '
        'height="1" tilewidth="16" tileheight="16" infinite="0" nextlayerid="2" nextobjectid="1">',
        ' <tileset firstgid="1" source="terrain.tsx"/>',
        ' <tileset firstgid="%d" source="water.tsx"/>' % WATER_FIRST,
        ' <layer id="1" name="tiles" width="1" height="1">',
        '  <data encoding="csv">', str(GRASS[0]), '</data>', ' </layer>', '</map>']) + "\n")


def extras():
    write_json("prefabs/hero.json", {"version": 1, "components": {
        "Sprite": {"regionId": "atlas.procgen/slime", "origin": [8, 0], "z": 2}}})
    write_json("input.json", {"version": 1, "contexts": {
        "gameplay": {"actions": {"quit": ["ESCAPE", "BACK", "PAD_BACK"]},
                     "axes": {"move": {"left": ["LEFT", "A", "PAD_LEFT"], "right": ["RIGHT", "D", "PAD_RIGHT"],
                                       "up": ["UP", "W", "PAD_UP"], "down": ["DOWN", "S", "PAD_DOWN"]}}},
        "ui": {"actions": {"ui_back": ["ESCAPE", "BACK", "PAD_B"], "ui_confirm": ["ENTER", "SPACE", "PAD_A"]},
               "axes": {"ui_nav": {"left": ["LEFT", "PAD_LEFT"], "right": ["RIGHT", "PAD_RIGHT"],
                                   "up": ["UP", "PAD_UP"], "down": ["DOWN", "PAD_DOWN"]}}}}})


def manifest():
    assets = [
        {"id": "font.pixel", "path": "fonts/PressStart2P-Regular.ttf", "type": "freetype", "group": "global",
         "font": {"size": 8, "mono": True, "shadowOffsetX": 1, "shadowOffsetY": 1, "shadowColor": "#000000A0"}},
        {"id": "input", "path": "input.json", "type": "json", "group": "global"},
        {"id": "atlas.procgen", "path": "gfx/procgen.atlas", "type": "atlas", "group": "global"},
        {"id": "enemy/slime", "path": "prefabs/enemy/slime.json", "type": "prefab", "group": "global"},
        {"id": "pickup/coin", "path": "prefabs/pickup/coin.json", "type": "prefab", "group": "global"},
        {"id": "pickup/heart", "path": "prefabs/pickup/heart.json", "type": "prefab", "group": "global"},
        {"id": "hero", "path": "prefabs/hero.json", "type": "prefab", "group": "global"},
        {"id": "map.tiles_overworld", "path": "maps/tiles_overworld.tmx", "type": "map", "group": "global"}]
    for name in ["overworld", "overworld128", "town", "forest", "lake"]:
        assets.append({"id": "levelgen/" + name, "path": "levelgen/%s.graph.json" % name, "type": "json",
                       "group": "global"})
    write("manifest.json", '{ "version": 1, "assets": [\n' + ",\n".join(
        "  " + json.dumps(a) for a in assets) + "\n] }\n")


def main():
    town()
    forest()
    lake()
    overworld()
    overworld(128, "overworld128")
    tile_source()
    extras()
    manifest()


if __name__ == "__main__":
    main()
