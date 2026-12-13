"""Writes the seamless rooms demo's data (F-077, I-1451): room maps with a terrain layer and markers, a room graph
that generates cave rooms, the tile source map with two tilesets, the two pipelines (pasted and seamless) and the
room set.

Run from the repository root: python assets-src/demo-room-terrain/make_assets.py

Copied unchanged from demo-level-graphs (and listed in ART-CREDITS.txt): maps/terrain.png, maps/terrain.tsx,
maps/water.png, maps/water.tsx, tiles/grass.autotile.json, gfx/*, prefabs/*, input.json and fonts/.

Tilesets: maps/terrain.tsx (first GID 1, 242 tiles) and maps/water.tsx (first GID 243). Walls are terrain.tsx's
grass block, drawn on each room's "terrain" layer with the wang16 table tiles/grass, as the terrain brush would draw
them in Tiled for the room alone: so pasted rooms show their edges where corridors and other rooms join; with the
stitcher's "terrain" parameter the level is painted again in one pass and the seams disappear.
"""
import json
import os
import random

ROOT = os.path.join("demos", "demo-room-terrain", "core", "assets")
T = 16
TERRAIN_COLUMNS = 22
WATER_FIRST = 243


def terrain_id(col, row):
    return row * TERRAIN_COLUMNS + col          # local id; the global id is this + 1


SAND = [terrain_id(7, 9) + 1, terrain_id(7, 10) + 1]
ROCK = terrain_id(7, 1) + 1                   # the grass block's middle: corridor walls when pasted
WATER = [WATER_FIRST + i for i in range(4)]


def grass_mask_tile(n, e, s, w):
    """The wang16 table's tile (global id) for a wall with walls to the north, east, south and west."""
    row = 0 if not n else (2 if not s else 1)
    col = 6 if not w else (8 if not e else 7)
    return terrain_id(col, row) + 1


def write(path, text):
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "w", newline="\n") as f:
        f.write(text)


def write_json(path, data):
    write(path, json.dumps(data, indent=1) + "\n")


def csv(rows):
    return ",\n".join(",".join(str(v) for v in r) for r in rows)


def tmx(width, height, tilesets, layers, properties=None, objects=None):
    """tilesets: [(firstgid, source)]; layers: [(name, rows of gids top first)]; objects: [(layer, xml)]."""
    out = ['<?xml version="1.0" encoding="UTF-8"?>',
           '<map version="1.10" tiledversion="1.11.0" orientation="orthogonal" renderorder="right-down" '
           'width="%d" height="%d" tilewidth="%d" tileheight="%d" infinite="0" nextlayerid="9" nextobjectid="99">'
           % (width, height, T, T)]
    if properties:
        out.append(' <properties>')
        for k, v in properties.items():
            out.append('  <property name="%s" value="%s"/>' % (k, v))
        out.append(' </properties>')
    for firstgid, source in tilesets:
        out.append(' <tileset firstgid="%d" source="%s"/>' % (firstgid, source))
    lid = 1
    for name, rows in layers:
        out += [' <layer id="%d" name="%s" width="%d" height="%d">' % (lid, name, width, height),
                '  <data encoding="csv">', csv(rows), '</data>', ' </layer>']
        lid += 1
    groups = {}
    for layer, xml in objects or []:
        groups.setdefault(layer, []).append(xml)
    oid = 1
    for layer, items in groups.items():
        out.append(' <objectgroup id="%d" name="%s">' % (lid, layer))
        if layer == "markers":
            out.append('  <properties>\n   <property name="spawn" type="bool" value="false"/>\n  </properties>')
        lid += 1
        for xml in items:
            out.append('  ' + xml.replace("$ID", str(oid)))
            oid += 1
        out.append(' </objectgroup>')
    out.append('</map>')
    return "\n".join(out) + "\n"


def connector(side, x, y):
    return ("connectors", '<object id="$ID" x="%d" y="%d" width="%d" height="%d"><properties>'
            '<property name="side" value="%s"/></properties></object>' % (x * T, y * T, T, T, side))


def marker(name, x, y):
    return ("markers", '<object id="$ID" name="%s" x="%d" y="%d"><point/></object>' % (name, x * T + 8, y * T + 8))


def room(name, rows, tags, doors, weight=None, maxi=None):
    """rows top first: '#' wall, '.' floor, '~' water, 'E' an enemy_spot marker, 'P' a poi marker (both on floor);
    doors: sides with a 1-wide door in the middle of the edge."""
    h = len(rows)
    w = len(rows[0])
    assert all(len(r) == w for r in rows), name
    rng = random.Random(name)

    def wall(x, y):
        return 0 <= x < w and 0 <= y < h and rows[y][x] == '#'

    terrain = [[grass_mask_tile(wall(x, y - 1), wall(x + 1, y), wall(x, y + 1), wall(x - 1, y))
                if rows[y][x] == '#' else 0 for x in range(w)] for y in range(h)]
    floor = [[rng.choice(WATER) if c == '~' else rng.choice(SAND) if c != '#' else 0 for c in r] for r in rows]
    objects = []
    for side in doors:
        x, y = {"left": (0, h // 2), "right": (w - 1, h // 2), "up": (w // 2, 0), "down": (w // 2, h - 1)}[side]
        assert rows[y][x] != '#', (name, side)
        objects.append(connector(side, x, y))
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c == 'E':
                objects.append(marker("enemy_spot", x, y))
            elif c == 'P':
                objects.append(marker("poi", x, y))
    props = {}
    if tags:
        props["tags"] = tags
    tilesets = [(1, "../maps/terrain.tsx")]
    if any('~' in r for r in rows):
        tilesets.append((WATER_FIRST, "../maps/water.tsx"))
    write("rooms/%s.tmx" % name, tmx(w, h, tilesets, [("floor", floor), ("terrain", terrain)], props, objects))
    entry = {"map": "room." + name}
    if weight is not None:
        entry["weight"] = weight
    if maxi is not None:
        entry["max"] = maxi
    return entry


CROSS = ["###.###",
         "#.....#",
         "#.....#",
         ".......",
         "#.....#",
         "#.....#",
         "###.###"]


def rooms():
    entries = [
        room("start", CROSS, "start", ["left", "right", "up", "down"], maxi=1),
        room("exit", CROSS, "exit", ["left", "right", "up", "down"], maxi=1),
        room("pool", ["####.####",
                      "#.......#",
                      "#.~~~~~.#",
                      "#.~~~~~.#",
                      "...~P~...",
                      "#.~~~~~.#",
                      "#.~~~~~.#",
                      "#.......#",
                      "####.####"], None, ["left", "right", "up", "down"], weight=1, maxi=1),
        room("hall", ["###########",
                      "#..E...E..#",
                      "...........",
                      "#.........#",
                      "###########"], None, ["left", "right"], weight=3),
        room("shaft", ["##.##",
                       "#...#",
                       "#.E.#",
                       "#...#",
                       "#...#",
                       "#...#",
                       "#.E.#",
                       "#...#",
                       "##.##"], None, ["up", "down"], weight=2),
        room("crypt", ["####.####",
                       "#E.....E#",
                       "#.##.##.#",
                       "#.#...#.#",
                       "....P....",
                       "#.#...#.#",
                       "#.##.##.#",
                       "#E.....E#",
                       "####.####"], None, ["left", "right", "up", "down"], weight=2),
    ]
    entries.append({"graph": "levelgen/cave_room", "count": 2, "weight": 2})
    write_json("rooms/caverns.rooms.json", {"version": 1, "rooms": entries})


def cave_room():
    """A 9 x 9 room graph: a drunkard walk inside walls, a cross to the four door cells, walls painted with the same
    table as the hand-made rooms (on its own, so pasted it shows its edges like them)."""
    write_json("levelgen/cave_room.graph.json", {
        "version": 1, "size": [9, 9], "tileSize": 16, "kinds": ["empty", "floor", "wall"],
        "tiles": "map.tiles_caverns", "room": {"weight": 2},
        "nodes": [
            {"id": "walls", "type": "fill", "kind": "wall", "editor": {"x": 0, "y": 0}},
            {"id": "carve", "type": "walk", "in": "walls", "fill": 0.45, "turn": 0.4, "floor": "floor",
             "wall": "wall", "editor": {"x": 200, "y": 0}},
            {"id": "across", "type": "rect", "in": "carve", "x": 0, "y": 4, "w": 9, "h": 1, "kind": "floor",
             "editor": {"x": 400, "y": 0}},
            {"id": "down", "type": "rect", "in": "across", "x": 4, "y": 0, "w": 1, "h": 9, "kind": "floor",
             "editor": {"x": 600, "y": 0}},
            {"id": "join", "type": "connect", "in": "down", "editor": {"x": 800, "y": 0}},
            {"id": "sand", "type": "tiles", "in": "join", "layer": "floor", "tiles": {"floor": SAND},
             "editor": {"x": 1000, "y": 0}},
            {"id": "rock", "type": "autotile", "in": "sand", "table": "tiles/grass", "kinds": ["wall"],
             "layer": "terrain", "editor": {"x": 1200, "y": 0}},
            {"id": "doors", "type": "connectors", "in": "rock", "width": 1, "editor": {"x": 1400, "y": 0}},
            {"id": "out", "type": "output", "in": "doors", "editor": {"x": 1600, "y": 0}}]})


def pipeline(name, seamless):
    stitch = {"step": "rooms_graph", "rooms": "rooms/caverns", "count": 8, "branches": 2, "corridor": [2, 4],
              "loops": 0.15, "floorTile": SAND[0], "wallTile": ROCK, "floorLayer": "floor", "wallLayer": "terrain"}
    if seamless:
        stitch["terrain"] = {"layer": "terrain", "table": "tiles/grass", "kind": "wall"}
    write_json("levelgen/%s.gen.json" % name, {
        "version": 1, "size": [64, 44], "tileSize": 16, "kinds": ["empty", "floor", "wall"],
        "tiles": "map.tiles_caverns", "attempts": 30,
        "steps": [
            {"step": "fill", "kind": "empty"},
            stitch,
            {"step": "place", "rules": [
                {"prefab": "enemy/slime", "at": "marker:enemy_spot", "count": [2, 5], "minFromStart": 6},
                {"prefab": "pickup/coin", "density": 2, "path": "off"}]},
            {"step": "check", "minPath": 15, "objects": True}]})


def tile_source():
    write("maps/tiles_caverns.tmx", tmx(1, 1, [(1, "terrain.tsx"), (WATER_FIRST, "water.tsx")],
                                        [("tiles", [[SAND[0]]])]))


def manifest():
    assets = [
        {"id": "font.pixel", "path": "fonts/PressStart2P-Regular.ttf", "type": "freetype", "group": "global",
         "font": {"size": 8, "mono": True, "shadowOffsetX": 1, "shadowOffsetY": 1, "shadowColor": "#000000A0"}},
        {"id": "input", "path": "input.json", "type": "json", "group": "global"},
        {"id": "atlas.procgen", "path": "gfx/procgen.atlas", "type": "atlas", "group": "global"},
        {"id": "enemy/slime", "path": "prefabs/enemy/slime.json", "type": "prefab", "group": "global"},
        {"id": "pickup/coin", "path": "prefabs/pickup/coin.json", "type": "prefab", "group": "global"},
        {"id": "pickup/heart", "path": "prefabs/pickup/heart.json", "type": "prefab", "group": "global"},
        {"id": "map.tiles_caverns", "path": "maps/tiles_caverns.tmx", "type": "map", "group": "global"},
        {"id": "tiles/grass", "path": "tiles/grass.autotile.json", "type": "json", "group": "global"},
        {"id": "rooms/caverns", "path": "rooms/caverns.rooms.json", "type": "json", "group": "global"}]
    for name in ["start", "exit", "pool", "hall", "shaft", "crypt"]:
        assets.append({"id": "room." + name, "path": "rooms/%s.tmx" % name, "type": "map", "group": "global"})
    for name in ["cave_room.graph", "pasted.gen", "seamless.gen"]:
        assets.append({"id": "levelgen/" + name.split(".")[0], "path": "levelgen/%s.json" % name, "type": "json",
                       "group": "global"})
    write("manifest.json", '{ "version": 1, "assets": [\n' + ",\n".join(
        "  " + json.dumps(a) for a in assets) + "\n] }\n")


def main():
    rooms()
    cave_room()
    for name, seamless in (("pasted", False), ("seamless", True)):
        pipeline(name, seamless)
    tile_source()
    manifest()


if __name__ == "__main__":
    main()
