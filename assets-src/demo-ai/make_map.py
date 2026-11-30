"""Writes the AI demo's squad room (F-038, I-1050): maps/squad.tmx with the dungeon tileset.

Run from the repository root: python assets-src/demo-ai/make_map.py

ROOM below is the room, top row first: '#' walls and crates (solid), '.' floor, 'P' the player, 'S' a soldier,
'E' the exit marker (on the "markers" layer, spawn = false, read by the scene). The headless scenario tests read the
same map (SquadScenarioTest), so change both together.
"""
import os
import random

OUT = os.path.join("demos", "demo-ai", "core", "assets", "maps")
T = 16

ROOM = [
    "##############################",
    "#............................#",
    "#............................#",
    "#...##.......##.......##.....#",
    "#...##.......##.......##.....#",
    "#............................#",
    "#......S.....................#",
    "#.........##.....##..........#",
    "E.....S...##.....##.......P..#",
    ".............................#",
    "#.....S......................#",
    "#....##...........##.........#",
    "#....##...........##.........#",
    "#.......S....................#",
    "#..........##................#",
    "#..........##................#",
    "#............................#",
    "##############################",
]
FLOOR = [13, 13, 13, 12, 21, 22, 30, 31]
WALL = [43, 44, 52, 54]


def main():
    random.seed(38)
    h = len(ROOM)
    w = len(ROOM[0])
    assert all(len(r) == w for r in ROOM)
    floor = []
    walls = []
    objects = []
    next_id = 1
    soldiers = 0
    for row, line in enumerate(ROOM):
        frow = []
        wrow = []
        for col, c in enumerate(line):
            frow.append(random.choice(FLOOR))
            wrow.append(random.choice(WALL) if c == "#" else 0)
        floor.append(frow)
        walls.append(wrow)
    entities = []
    markers = []
    player_done = False
    for row, line in enumerate(ROOM):
        for col, c in enumerate(line):
            x = col * T + T // 2
            y = row * T + T // 2
            if c == "P" and not player_done:
                player_done = True
                entities.append((next_id, "player", "player", x, y + T // 2, ""))
                next_id += 1
            elif c == "S":
                soldiers += 1
                entities.append((next_id, "soldier%d" % soldiers, "soldier", x, y, ""))
                next_id += 1
            elif c == "E":
                markers.append((next_id, "exit", x, y + T // 2))
                next_id += 1
    entities.append((next_id, "camera", "camera", 24, 32,
                     '<properties><property name="CameraFollow.target" type="object" value="%d"/></properties>'
                     % [e for e in entities if e[2] == "player"][0][0]))
    next_id += 1

    def csv(rows):
        return ",\n".join(",".join(str(v) for v in r) for r in rows)

    out = ['<?xml version="1.0" encoding="UTF-8"?>',
           '<map version="1.10" tiledversion="1.11.0" orientation="orthogonal" renderorder="right-down" '
           'width="%d" height="%d" tilewidth="%d" tileheight="%d" infinite="0" nextlayerid="5" nextobjectid="%d">'
           % (w, h, T, T, next_id),
           ' <properties>', '  <property name="title" value="Squad room"/>', ' </properties>',
           ' <tileset firstgid="1" source="dungeon.tsx"/>',
           ' <layer id="1" name="floor" width="%d" height="%d">' % (w, h),
           '  <properties><property name="renderLayer" value="floor"/></properties>',
           '  <data encoding="csv">', csv(floor), '</data>', ' </layer>',
           ' <layer id="2" name="walls" width="%d" height="%d">' % (w, h),
           '  <properties><property name="renderLayer" value="floor"/></properties>',
           '  <data encoding="csv">', csv(walls), '</data>', ' </layer>',
           ' <objectgroup id="3" name="entities">']
    for (oid, name, cls, x, y, props) in entities:
        out.append('  <object id="%d" name="%s" type="%s" x="%d" y="%d">%s<point/></object>'
                   % (oid, name, cls, x, y, props))
    out.append(' </objectgroup>')
    out.append(' <objectgroup id="4" name="markers">')
    out.append('  <properties><property name="spawn" type="bool" value="false"/></properties>')
    for (oid, name, x, y) in markers:
        out.append('  <object id="%d" name="%s" x="%d" y="%d"><point/></object>' % (oid, name, x, y))
    out.append(' </objectgroup>')
    out.append('</map>')
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, "squad.tmx"), "w", newline="\n") as f:
        f.write("\n".join(out) + "\n")
    print("wrote squad.tmx: %d x %d, %d soldiers" % (w, h, soldiers))


if __name__ == "__main__":
    main()
