"""Writes the procedural levels demo's data (F-040, I-1260): room maps, tile source maps, pipelines, room sets,
the bitmask table and the terrain tileset.

Run from the repository root: python assets-src/demo-procgen/make_assets.py

Tilesets: maps/dungeon.tsx (copied from demo-shooter) for the dungeon and the town, maps/terrain.tsx (written here,
over Pixel Adventure's CC0 terrain.png) for the side-on stages; its grass block (columns 6 to 8, rows 0 to 2) is
solid and painted by tiles/grass.autotile.json (wang16).
"""
import json
import os
import random

ROOT = os.path.join("demos", "demo-procgen", "core", "assets")
T = 16

DUNGEON_FLOOR = [13, 13, 13, 12, 21, 22, 30, 31]
DUNGEON_WALL = [43, 44, 52, 54]
TERRAIN_COLUMNS = 22


def terrain_id(col, row):
    return row * TERRAIN_COLUMNS + col          # local id; the global id is this + 1


def write(path, text):
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "w", newline="\n") as f:
        f.write(text)


def write_json(path, data):
    write(path, json.dumps(data, indent=1) + "\n")


def csv(rows):
    return ",\n".join(",".join(str(v) for v in r) for r in rows)


def tmx(width, height, tileset, layers, properties=None, objects=None):
    """layers: [(name, rows of gids top first)]; objects: [(layer, xml)]."""
    out = ['<?xml version="1.0" encoding="UTF-8"?>',
           '<map version="1.10" tiledversion="1.11.0" orientation="orthogonal" renderorder="right-down" '
           'width="%d" height="%d" tilewidth="%d" tileheight="%d" infinite="0" nextlayerid="9" nextobjectid="99">'
           % (width, height, T, T)]
    if properties:
        out.append(' <properties>')
        for k, (t, v) in properties.items():
            out.append('  <property name="%s"%s value="%s"/>' % (k, ' type="%s"' % t if t else "", v))
        out.append(' </properties>')
    out.append(' <tileset firstgid="1" source="%s"/>' % tileset)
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
        lid += 1
        for xml in items:
            out.append('  ' + xml.replace("$ID", str(oid)))
            oid += 1
        out.append(' </objectgroup>')
    out.append('</map>')
    return "\n".join(out) + "\n"


def connector(side, x, y, w, h):
    """A connector rectangle in cells (x, y from the top-left as Tiled stores it)."""
    return ("connectors", '<object id="$ID" x="%d" y="%d" width="%d" height="%d"><properties>'
            '<property name="side" value="%s"/></properties></object>' % (x * T, y * T, w * T, h * T, side))


def dungeon_room(name, rows, tags, doors, extra=None):
    """rows top first: '#' wall, '.' floor, ' ' nothing; doors: sides with a 1-wide door in the middle."""
    h = len(rows)
    w = len(rows[0])
    rng = random.Random(name)
    floor = [[rng.choice(DUNGEON_FLOOR) if c != ' ' else 0 for c in r] for r in rows]
    walls = [[rng.choice(DUNGEON_WALL) if c == '#' else 0 for c in r] for r in rows]
    objects = []
    for side in doors:
        if side == "left":
            objects.append(connector("left", 0, h // 2, 1, 1))
        elif side == "right":
            objects.append(connector("right", w - 1, h // 2, 1, 1))
        elif side == "up":
            objects.append(connector("up", w // 2, 0, 1, 1))
        else:
            objects.append(connector("down", w // 2, h - 1, 1, 1))
    for (layer, xml) in extra or []:
        objects.append((layer, xml))
    props = {"tags": (None, tags)} if tags else None
    write("rooms/%s.tmx" % name, tmx(w, h, "../maps/dungeon.tsx", [("floor", floor), ("walls", walls)], props,
                                      objects))


def cross(door_rows=7):
    return ["###.###", "#.....#", "#.....#", ".......", "#.....#", "#.....#", "###.###"]


def dungeon_rooms():
    dungeon_room("start", cross(), "start", ["left", "right", "up", "down"])
    dungeon_room("exit", cross(), "exit", ["left", "right", "up", "down"])
    dungeon_room("vault", cross(), "treasure", ["left", "right", "up", "down"],
                 [("objects", '<object id="$ID" type="pickup/heart" x="56" y="56"><point/></object>')])
    dungeon_room("cross", cross(), None, ["left", "right", "up", "down"])
    dungeon_room("hall", ["#########", "#.......#", ".........", "#.......#", "#########"], None,
                 ["left", "right"])
    dungeon_room("shaft", ["##.##", "#...#", "#...#", "#...#", "#...#", "#...#", "##.##"], None, ["up", "down"])
    dungeon_room("pillars", ["#####.#####", "#.........#", "#..#...#..#", "#.........#", "...........",
                             "#.........#", "#..#...#..#", "#.........#", "#####.#####"], None,
                 ["left", "right", "up", "down"])
    write_json("rooms/dungeon.rooms.json", {"version": 1, "rooms": [
        {"map": "room.start", "max": 1}, {"map": "room.exit", "max": 1}, {"map": "room.vault", "max": 1},
        {"map": "room.cross", "weight": 2}, {"map": "room.hall", "weight": 3}, {"map": "room.shaft", "weight": 2},
        {"map": "room.pillars", "weight": 1}]})


SLOT_W, SLOT_H = 10, 8


def slot(name, rows, doors, tags=None):
    """A side-on slot (rows top first): '#' rock, '.' air, '?' chance rock; doors as connector tuples."""
    assert len(rows) == SLOT_H and all(len(r) == SLOT_W for r in rows), name
    rock = terrain_id(7, 1) + 1
    ground = [[rock if c in "#?" else 0 for c in r] for r in rows]
    chance = [[rock if c == '?' else 0 for c in r] for r in rows]
    objects = [connector(*d) for d in doors]
    props = {"empty": (None, "floor")}
    if tags:
        props["tags"] = (None, tags)
    write("rooms/%s.tmx" % name, tmx(SLOT_W, SLOT_H, "../maps/terrain.tsx", [("terrain", ground),
                                                                              ("chance", chance)], props, objects))


LEFT = ("left", 0, 4, 1, 3)        # rows 4..6 from the top: a doorway 3 high above the floor
RIGHT = ("right", 9, 4, 1, 3)
UP = ("up", 4, 0, 2, 1)
DOWN = ("down", 4, 7, 2, 1)


def slots():
    slot("slot_lr", ["##########",
                     "#........#",
                     "#........#",
                     "#..??....#",
                     "..........",
                     "..........",
                     "..........",
                     "##########"], [LEFT, RIGHT])
    slot("slot_lrd", ["##########",
                      "#........#",
                      "#....??..#",
                      "#........#",
                      "..........",
                      "...##.....",
                      "..........",
                      "####..####"], [LEFT, RIGHT, DOWN])
    slot("slot_lru", ["####..####",
                      "#........#",
                      "#.##.....#",
                      "#........#",
                      "......##..",
                      "..........",
                      "..........",
                      "##########"], [LEFT, RIGHT, UP])
    slot("slot_all", ["####..####",
                      "#........#",
                      "#..?..##.#",
                      "#........#",
                      "..........",
                      "..##......",
                      "..........",
                      "####..####"], [LEFT, RIGHT, UP, DOWN])
    write_json("rooms/slots.rooms.json", {"version": 1, "rooms": [
        {"map": "room.slot_lr", "weight": 3}, {"map": "room.slot_lrd", "weight": 2},
        {"map": "room.slot_lru", "weight": 2}, {"map": "room.slot_all", "weight": 1}]})


def terrain_tsx():
    solid = [terrain_id(c, r) for r in range(3) for c in range(6, 9)]
    lines = ['<?xml version="1.0" encoding="UTF-8"?>',
             '<tileset version="1.10" tiledversion="1.11.0" name="terrain" tilewidth="16" tileheight="16" '
             'tilecount="242" columns="22">',
             ' <image source="terrain.png" width="352" height="176"/>']
    for i in solid:
        lines.append(' <tile id="%d"><properties><property name="solid" type="bool" value="true"/>'
                     '</properties></tile>' % i)
    lines.append('</tileset>')
    write("maps/terrain.tsx", "\n".join(lines) + "\n")
    tiles = {}
    for m in range(16):
        n, e, s, w = m & 1, m & 2, m & 4, m & 8
        row = 0 if not n else (2 if not s else 1)
        col = 6 if not w else (8 if not e else 7)
        tiles[str(m)] = terrain_id(col, row)
    write_json("tiles/grass.autotile.json", {"version": 1, "layout": "wang16", "terrain": "rock", "tiles": tiles})


def tile_sources():
    write("maps/tiles_dungeon.tmx", tmx(1, 1, "dungeon.tsx", [("tiles", [[13]])]))
    write("maps/tiles_terrain.tmx", tmx(1, 1, "terrain.tsx", [("tiles", [[terrain_id(7, 1) + 1]])]))


def pipelines():
    write_json("levelgen/dungeon.gen.json", {
        "version": 1, "size": [56, 40], "tileSize": 16, "kinds": ["empty", "floor", "wall"],
        "tiles": "map.tiles_dungeon", "attempts": 30,
        "steps": [
            {"step": "fill", "kind": "empty"},
            {"step": "rooms_graph", "rooms": "rooms/dungeon", "count": 7, "branches": 3, "special": ["treasure"],
             "corridor": [2, 4], "loops": 0.15, "floorTile": 13, "wallTile": 43, "floorLayer": "floor",
             "wallLayer": "walls"},
            {"step": "place", "rules": [
                {"prefab": "enemy/slime", "density": 3, "perDepth": 1, "minFromStart": 8, "minApart": 2},
                {"prefab": "pickup/coin", "density": 2, "path": "off"}]},
            {"step": "check", "minPath": 15, "rooms": ["treasure"], "objects": True}]})
    write_json("levelgen/cave.gen.json", {
        "version": 1, "size": [64, 36], "tileSize": 16, "kinds": ["empty", "air", "rock"],
        "tiles": "map.tiles_terrain", "attempts": 40,
        "steps": [
            {"step": "cave", "floor": "air", "wall": "rock", "fill": 0.47, "smooth": 5, "minRegion": 60,
             "tunnel": 3},
            {"step": "marks", "on": "air", "ground": True, "solid": ["rock"], "start": "leftmost"},
            {"step": "marks", "on": "air", "ground": True, "solid": ["rock"], "reach": "jump", "exit": "farthest"},
            {"step": "check", "reach": "jump", "minPath": 8},
            {"step": "autotile", "table": "tiles/grass", "kinds": ["rock"], "layer": "terrain"},
            {"step": "place", "reach": "jump", "solid": ["rock"], "rules": [
                {"prefab": "pickup/coin", "on": "air", "at": "ground", "density": 3, "minApart": 2},
                {"prefab": "enemy/slime", "on": "air", "at": "ground", "anchor": "bottom", "count": [3, 6],
                 "minFromStart": 12, "minApart": 4}]}]})
    write_json("levelgen/rooms.gen.json", {
        "version": 1, "size": [40, 32], "tileSize": 16, "kinds": ["empty", "air", "rock"],
        "tiles": "map.tiles_terrain", "attempts": 30,
        "steps": [
            {"step": "fill", "kind": "rock"},
            {"step": "rooms_grid", "rooms": "rooms/slots", "slots": [4, 4], "floor": "air", "wall": "rock"},
            {"step": "check", "reach": "jump"},
            {"step": "autotile", "table": "tiles/grass", "kinds": ["rock"], "layer": "terrain"},
            {"step": "place", "reach": "jump", "solid": ["rock"], "rules": [
                {"prefab": "pickup/coin", "on": "air", "at": "ground", "density": 4, "minApart": 2}]}]})
    town = ["####.######.####",
            "#..#.#....#.#..#",
            "#..#.#....#.#..#",
            "##.#.###.##.##.#",
            "................",
            "#.####.#.####.##",
            "#.#..#.#.#..#..#",
            "#.#..#...#..#..#",
            "#.####.#.####.##",
            "................"]
    write_json("levelgen/town.gen.json", {
        "version": 1, "size": [48, 28], "tileSize": 16, "kinds": ["empty", "floor", "wall"],
        "tiles": "map.tiles_dungeon", "attempts": 30,
        "steps": [
            {"step": "wfc", "out": "", "backtracks": 300, "context": True,
             "sample": {"rows": town, "tiles": {"#": 2, ".": 1}, "kinds": {"#": "wall", ".": "floor"}}},
            {"step": "border"},
            {"step": "connect"},
            {"step": "tiles", "layer": "floor", "tiles": {"floor": DUNGEON_FLOOR, "wall": DUNGEON_FLOOR}},
            {"step": "tiles", "layer": "walls", "tiles": {"wall": DUNGEON_WALL}},
            {"step": "marks", "start": "leftmost", "exit": "farthest"},
            {"step": "check", "minPath": 20},
            {"step": "place", "rules": [
                {"prefab": "enemy/slime", "density": 1.5, "minFromStart": 6, "minApart": 3},
                {"prefab": "pickup/coin", "density": 1, "at": "dead_end"}]}]})


def main():
    terrain_tsx()
    tile_sources()
    dungeon_rooms()
    slots()
    pipelines()
    print("wrote the procgen demo's data")


if __name__ == "__main__":
    main()
