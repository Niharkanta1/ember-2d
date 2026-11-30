"""Writes the climate demo's map (F-039, I-1150): maps/meadow.tmx and maps/terrain.tsx.

Run from the repository root: python assets-src/demo-climate/make_map.py

A 20 x 13 meadow: grass along the ground, a mound on the right, a small brick house (its bricks are solid, so they
cast sun shadows), trees, street lamps and grass tufts as prefab objects. The tileset is Pixel Adventure's terrain
(CC0) with the property seasonal = true, so the season swaps it for terrain_winter and terrain_autumn.
"""
import os

OUT = os.path.join("demos", "demo-climate", "core", "assets", "maps")
W, H, T = 20, 13, 16
COLUMNS = 22


def gid(col, row):
    return row * COLUMNS + col + 1


GRASS_L, GRASS, GRASS_R = gid(6, 0), gid(7, 0), gid(8, 0)
DIRT = gid(7, 1)
BRICK = gid(18, 5)
GROUND_ROW = 9
MOUND = range(12, 17)
HOUSE_COLS, HOUSE_ROWS = range(3, 6), range(6, 9)


def tiles():
    rows = [[0] * W for _ in range(H)]
    for x in range(W):
        rows[GROUND_ROW][x] = DIRT if x in MOUND else GRASS
        for y in range(GROUND_ROW + 1, H):
            rows[y][x] = DIRT
    for x in MOUND:
        rows[GROUND_ROW - 1][x] = GRASS_L if x == MOUND[0] else GRASS_R if x == MOUND[-1] else GRASS
    for x in HOUSE_COLS:
        for y in HOUSE_ROWS:
            rows[y][x] = BRICK
    return rows


def objects():
    ground = GROUND_ROW * T
    mound = (GROUND_ROW - 1) * T
    out = []
    for i, (kind, x, y) in enumerate([
            ("tree", 24, ground), ("tree", 138, ground), ("tree", 222, mound), ("tree", 300, ground),
            ("lamp", 104, ground), ("lamp", 178, ground), ("lamp", 290, ground),
            ("tuft", 10, ground), ("tuft", 60, ground), ("tuft", 92, ground), ("tuft", 120, ground),
            ("tuft", 160, ground), ("tuft", 196, ground), ("tuft", 206, mound), ("tuft", 244, mound),
            ("tuft", 280, ground), ("tuft", 312, ground)], start=1):
        out.append(f'  <object id="{i}" name="{kind}_{i}" type="{kind}" x="{x}" y="{y}">\n   <point/>\n  </object>')
    return out


def main():
    os.makedirs(OUT, exist_ok=True)
    data = ",\n".join(",".join(str(v) for v in row) for row in tiles())
    objs = objects()
    tmx = f"""<?xml version="1.0" encoding="UTF-8"?>
<map version="1.10" tiledversion="1.11.0" orientation="orthogonal" renderorder="right-down" width="{W}" height="{H}" tilewidth="{T}" tileheight="{T}" infinite="0" nextlayerid="3" nextobjectid="{len(objs) + 1}">
 <tileset firstgid="1" source="terrain.tsx"/>
 <layer id="1" name="ground" width="{W}" height="{H}">
  <properties><property name="renderLayer" value="ground"/></properties>
  <data encoding="csv">
{data}
</data>
 </layer>
 <objectgroup id="2" name="objects">
{chr(10).join(objs)}
 </objectgroup>
</map>
"""
    with open(os.path.join(OUT, "meadow.tmx"), "w", newline="\n") as f:
        f.write(tmx)
    solid = "\n".join(
        f' <tile id="{gid(c, r) - 1}"><properties><property name="solid" type="bool" value="true"/></properties></tile>'
        for c, r in [(17, 5), (18, 5), (19, 5)])
    tsx = f"""<?xml version="1.0" encoding="UTF-8"?>
<tileset version="1.10" tiledversion="1.11.0" name="terrain" tilewidth="16" tileheight="16" tilecount="242" columns="{COLUMNS}">
 <properties>
  <property name="seasonal" type="bool" value="true"/>
 </properties>
 <image source="terrain.png" width="352" height="176"/>
{solid}
</tileset>
"""
    with open(os.path.join(OUT, "terrain.tsx"), "w", newline="\n") as f:
        f.write(tsx)
    print("Wrote", OUT)


if __name__ == "__main__":
    main()
