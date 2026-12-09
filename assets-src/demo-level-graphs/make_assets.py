"""Writes the level graphs demo's own data (F-072, I-1401): the water tileset, the flooded tile source map, the
platformer chain rooms, and the three level graphs.

Run from the repository root: python assets-src/demo-level-graphs/make_assets.py

Everything else in the demo's assets (room maps, the four pipelines, tilesets, prefabs) is copied unchanged from
demo-procgen, so the converted pipelines can be compared with demo-procgen's stored checksums.
"""
import json
import os
import struct
import sys
import zlib

sys.dont_write_bytecode = True   # no __pycache__ left in assets-src
sys.path.insert(0, os.path.join("assets-src", "demo-procgen"))
import make_assets as procgen  # noqa: E402  (the tmx and connector writers, the terrain ids)

ROOT = os.path.join("demos", "demo-level-graphs", "core", "assets")
procgen.ROOT = ROOT
T = 16
WATER_FIRST_GID = 73   # after dungeon.tsx's 72 tiles in tiles_flooded.tmx
WATER = [WATER_FIRST_GID + i for i in range(4)]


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


def water_tiles():
    """Four 16 x 16 water tiles (deep blue with lighter ripples at different places), original art."""
    deep = (38, 74, 128, 255)
    mid = (52, 98, 160, 255)
    light = (120, 170, 220, 255)
    pixels = []
    for y in range(T):
        row = []
        for tile in range(4):
            for x in range(T):
                wave = (x + 2 * y + 5 * tile) % 11
                if wave == 0 and (y + tile) % 4 == 1:
                    c = light
                elif (x * 3 + y * 5 + tile * 7) % 9 < 3:
                    c = mid
                else:
                    c = deep
                row.append(c)
        pixels.append(row)
    write("maps/water.png", png(4 * T, T, pixels), binary=True)
    write("maps/water.tsx", "\n".join([
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<tileset version="1.10" tiledversion="1.11.0" name="water" tilewidth="16" tileheight="16" tilecount="4" '
        'columns="4">',
        ' <image source="water.png" width="64" height="16"/>',
        '</tileset>']) + "\n")
    # the flooded dungeon's tile source: dungeon.tsx (gids 1-72) and water.tsx (gids 73-76)
    write("maps/tiles_flooded.tmx", "\n".join([
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<map version="1.10" tiledversion="1.11.0" orientation="orthogonal" renderorder="right-down" width="1" '
        'height="1" tilewidth="16" tileheight="16" infinite="0" nextlayerid="9" nextobjectid="99">',
        ' <tileset firstgid="1" source="dungeon.tsx"/>',
        ' <tileset firstgid="%d" source="water.tsx"/>' % WATER_FIRST_GID,
        ' <layer id="1" name="tiles" width="1" height="1">',
        '  <data encoding="csv">', '13', '</data>', ' </layer>', '</map>']) + "\n")


def chain_rooms():
    """Side-on chain segments for the platformer stage: a start (door right), an exit (doors left and right, out onto the hills); the middle
    segments are demo-procgen's slots with left and right doors (slot_lr, and slot_lru open to the sky)."""
    procgen.slot("chain_start", ["##########",
                                 "#........#",
                                 "#........#",
                                 "#........#",
                                 "#.........",
                                 "#.........",
                                 "#.........",
                                 "##########"], [procgen.RIGHT], "start")
    procgen.slot("chain_exit", ["##########",
                                "#........#",
                                "#.....#...",
                                "#.........",
                                "..........",
                                "....##....",
                                "..........",
                                "##########"], [procgen.LEFT, procgen.RIGHT], "exit")
    write_json("rooms/chain.rooms.json", {"version": 1, "rooms": [
        {"map": "room.chain_start"}, {"map": "room.chain_exit"},
        {"map": "room.slot_lr", "weight": 3}, {"map": "room.slot_lru", "weight": 2}]})


def converted(pipeline_path):
    """PipelineGraphs.convert in Python (the demo's tests check this file against the Java conversion)."""
    with open(os.path.join(ROOT, pipeline_path)) as f:
        p = json.load(f)
    graph = {k: p[k] for k in p if k != "steps"}
    nodes = []
    previous = None
    for i, step in enumerate(p["steps"]):
        node_id = "%d:%s" % (i, step["step"])
        node = {"id": node_id, "type": step["step"]}
        if previous:
            node["in"] = previous
        node.update({k: v for k, v in step.items() if k != "step"})
        node["editor"] = {"x": 220 * i, "y": 0}
        nodes.append(node)
        previous = node_id
    nodes.append({"id": "out", "type": "output", "in": previous, "editor": {"x": 220 * len(p["steps"]), "y": 0}})
    graph["nodes"] = nodes
    return graph


def graphs():
    write_json("levelgen/dungeon_graph.graph.json", converted("levelgen/dungeon.gen.json"))
    # A dungeon with flooded caves: the room-graph dungeon and a cave branch merged where the dungeon has floor,
    # the water painted after the merge, then enemies placed on dry floor and the level checked.
    write_json("levelgen/flooded_dungeon.graph.json", {
        "version": 1, "size": [56, 40], "tileSize": 16, "kinds": ["empty", "floor", "wall", "water"],
        "tiles": "map.tiles_flooded", "attempts": 30,
        "params": [
            {"name": "rooms", "type": "int", "default": 7, "min": 4, "max": 10},
            {"name": "loops", "type": "float", "default": 0.15, "min": 0, "max": 0.5},
            {"name": "lakes", "type": "float", "default": 0.56, "min": 0.45, "max": 0.7}],
        "nodes": [
            {"id": "base", "type": "fill", "kind": "empty", "editor": {"x": 0, "y": 0}},
            {"id": "dungeon", "type": "rooms_graph", "in": "base", "rooms": "rooms/dungeon", "count": {"$": "rooms"},
             "branches": 3, "special": ["treasure"], "corridor": [2, 4], "loops": {"$": "loops"},
             "floorTile": 13, "wallTile": 43, "floorLayer": "floor", "wallLayer": "walls",
             "editor": {"x": 220, "y": 0}},
            {"id": "caves", "type": "cave", "fill": {"$": "lakes"}, "smooth": 4, "minRegion": 0, "floor": "water",
             "wall": "empty", "editor": {"x": 220, "y": 160}},
            {"id": "flood", "type": "merge", "in": {"a": "dungeon", "b": "caves"}, "mode": "kinds",
             "kinds": ["water"], "where": ["floor"], "tiles": "keep", "editor": {"x": 440, "y": 60}},
            {"id": "water", "type": "tiles", "in": "flood", "layer": "floor", "tiles": {"water": WATER},
             "editor": {"x": 640, "y": 60}},
            {"id": "enemies", "type": "place", "in": "water", "rules": [
                {"prefab": "enemy/slime", "density": 3, "perDepth": 1, "minFromStart": 8, "minApart": 2,
                 "on": "floor"},
                {"prefab": "pickup/coin", "density": 2, "path": "off", "on": "floor"}],
             "editor": {"x": 840, "y": 60}},
            {"id": "playable", "type": "check", "in": "enemies", "minPath": 15, "rooms": ["treasure"],
             "objects": True, "editor": {"x": 1040, "y": 60}},
            {"id": "out", "type": "output", "in": "playable", "editor": {"x": 1240, "y": 60}}]})
    # A platformer stage: a chain of room segments from the left, rolling hills from a noise branch merged into
    # everything around them; the last segment opens onto the hills, the exit is the farthest spot a jump reaches.
    write_json("levelgen/platformer.graph.json", {
        "version": 1, "size": [64, 36], "tileSize": 16, "kinds": ["empty", "air", "rock"],
        "tiles": "map.tiles_terrain", "attempts": 30,
        "params": [
            {"name": "segments", "type": "int", "default": 4, "min": 2, "max": 5},
            {"name": "hills", "type": "float", "default": 0.42, "min": 0.35, "max": 0.5},
            {"name": "roughness", "type": "float", "default": 0.22, "min": 0.0, "max": 0.3}],
        "nodes": [
            {"id": "chain", "type": "rooms_chain", "rooms": "rooms/chain", "count": {"$": "segments"},
             "floor": "air", "wall": "rock", "editor": {"x": 0, "y": 0}},
            {"id": "hills", "type": "noise", "ground": "rock", "air": "air", "base": {"$": "hills"},
             "amplitude": {"$": "roughness"}, "scale": 9, "editor": {"x": 0, "y": 160}},
            {"id": "terrain", "type": "merge", "in": {"a": "chain", "b": "hills"}, "where": ["empty"],
             "editor": {"x": 220, "y": 60}},
            {"id": "frame", "type": "border", "in": "terrain", "kind": "rock", "editor": {"x": 440, "y": 60}},
            {"id": "exit", "type": "marks", "in": "frame", "on": "air", "ground": True, "solid": ["rock"],
             "reach": "jump", "exit": "farthest", "editor": {"x": 640, "y": 60}},
            {"id": "playable", "type": "check", "in": "exit", "reach": "jump", "minPath": 6,
             "editor": {"x": 840, "y": 60}},
            {"id": "paint", "type": "autotile", "in": "playable", "table": "tiles/grass", "kinds": ["rock"],
             "layer": "terrain", "editor": {"x": 1040, "y": 60}},
            {"id": "pickups", "type": "place", "in": "paint", "reach": "jump", "solid": ["rock"], "rules": [
                {"prefab": "pickup/coin", "on": "air", "at": "ground", "density": 4, "minApart": 2},
                {"prefab": "enemy/slime", "on": "air", "at": "ground", "anchor": "bottom", "count": [3, 6],
                 "minFromStart": 4, "minApart": 3}], "editor": {"x": 1240, "y": 60}},
            {"id": "out", "type": "output", "in": "pickups", "editor": {"x": 1440, "y": 60}}]})


def manifest():
    path = os.path.join(ROOT, "manifest.json")
    with open(path) as f:
        data = json.load(f)
    ids = {a["id"] for a in data["assets"]}
    extra = [
        {"id": "map.tiles_flooded", "path": "maps/tiles_flooded.tmx", "type": "map", "group": "global"},
        {"id": "rooms/chain", "path": "rooms/chain.rooms.json", "type": "json", "group": "global"},
        {"id": "room.chain_start", "path": "rooms/chain_start.tmx", "type": "map", "group": "global"},
        {"id": "room.chain_exit", "path": "rooms/chain_exit.tmx", "type": "map", "group": "global"},
        {"id": "levelgen/dungeon_graph", "path": "levelgen/dungeon_graph.graph.json", "type": "json",
         "group": "global"},
        {"id": "levelgen/flooded_dungeon", "path": "levelgen/flooded_dungeon.graph.json", "type": "json",
         "group": "global"},
        {"id": "levelgen/platformer", "path": "levelgen/platformer.graph.json", "type": "json", "group": "global"}]
    data["assets"] += [e for e in extra if e["id"] not in ids]
    lines = ['{ "version": 1, "assets": [']
    for i, a in enumerate(data["assets"]):
        lines.append("  " + json.dumps(a) + ("," if i < len(data["assets"]) - 1 else ""))
    lines.append("] }")
    write("manifest.json", "\n".join(lines) + "\n")


def main():
    water_tiles()
    chain_rooms()
    graphs()
    manifest()
    print("wrote the level graphs demo's data")


if __name__ == "__main__":
    main()
