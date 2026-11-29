"""Writes the physics platformer demo's three levels (F-036) as ordinary Tiled maps, plus their sidecars (lighting,
post-processing and weather). Run from the repository root:

    python assets-src/demo-physics-platformer/maps/make_levels.py

After that Tiled is the editor: run this again only to start over.

Rows count from the top (row 0); an object is placed by its cell, at the cell's bottom centre (its feet), or with
``at='centre'`` at the cell's centre (physics props). Physics props are prefabs from make_data.py.
"""
import json
import os

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..', '..'))
OUT = os.path.join(ROOT, 'demos', 'demo-physics-platformer', 'core', 'assets', 'maps')
H = 18
TILE = 16
SETS = {'grass': 6, 'dusk': 94, 'stone': 100}


class Level:
    def __init__(self, number, title, width, terrain, background):
        self.number = number
        self.title = title
        self.width = width
        self.terrain = SETS[terrain]
        self.background = background
        self.solid = [[False] * width for _ in range(H)]
        self.plank = [[False] * width for _ in range(H)]
        self.objects = []

    # ---- terrain ----

    def block(self, c0, c1, r0, r1=H - 1):
        for r in range(r0, r1 + 1):
            for c in range(c0, c1 + 1):
                self.solid[r][c] = True

    def clear(self, c0, c1, r0, r1=H - 1):
        for r in range(r0, r1 + 1):
            for c in range(c0, c1 + 1):
                self.solid[r][c] = False

    def planks(self, c0, c1, r):
        for c in range(c0, c1 + 1):
            self.plank[r][c] = True

    # ---- objects ----

    def obj(self, type_, col, row, name=None, props=None, at='feet', dx=0.0, dy=0.0, rotation=0, ref=None):
        """Returns the object's id (for object references). ``ref``: {property: other object id}."""
        oid = len(self.objects) + 1
        x = (col + 0.5) * TILE + dx * TILE
        y = ((row + 1) * TILE if at == 'feet' else (row + 0.5) * TILE) - dy * TILE
        self.objects.append({'id': oid, 'name': name or '%s_%d' % (type_.split('/')[-1], oid), 'type': type_,
                             'x': x, 'y': y, 'props': props or {}, 'refs': ref or {}, 'rotation': rotation})
        return oid

    def row_of_ground(self, col):
        for r in range(H):
            if self.solid[r][col]:
                return r
        return H

    def grass(self, c0, c1, every=1):
        for c in range(c0, c1 + 1, every):
            r = self.row_of_ground(c) - 1
            if r >= 0:
                self.obj('deco/grass', c, r, dx=((c * 7) % 5 - 2) * 0.1)

    def apples(self, c0, c1, row, every=2):
        for c in range(c0, c1 + 1, every):
            self.obj('items/apple', c, row, at='centre')

    def spikes(self, c0, c1, row):
        for c in range(c0, c1 + 1):
            self.obj('hazard/spikes', c, row)

    def rope(self, anchor_col, anchor_row, to=None, segments=8, slack=1.0, segment='props/chain', length=0):
        props = {'RopeAnchor.segments': segments, 'RopeAnchor.slack': slack, 'RopeAnchor.segment': segment}
        if length:
            props['RopeAnchor.length'] = length
        return self.obj('props/anchor', anchor_col, anchor_row, at='centre', props=props,
                        ref={'RopeAnchor.to': to} if to else None)

    def lamp_on_chain(self, col, ceiling_row, links=5):
        lamp = self.obj('props/lamp', col, ceiling_row + links, at='centre', dx=0.6)
        self.rope(col, ceiling_row, to=lamp, segments=links)
        return lamp

    # ---- output ----

    def gid(self, r, c):
        a = self.terrain
        if self.solid[r][c]:
            top = r == 0 or not self.solid[r - 1][c]
            left = c > 0 and not self.solid[r][c - 1]
            right = c < self.width - 1 and not self.solid[r][c + 1]
            base = a + 1 if top else a + 23
            return base if left and not right else base + 2 if right and not left else base + 1
        if self.plank[r][c]:
            left = c == 0 or not self.plank[r][c - 1]
            right = c == self.width - 1 or not self.plank[r][c + 1]
            return 40 if left and not right else 42 if right and not left else 41
        return 0

    def tmx(self):
        rows = [','.join(str(self.gid(r, c)) for c in range(self.width)) + (',' if r < H - 1 else '')
                for r in range(H)]
        objects = []
        player = next(o['id'] for o in self.objects if o['type'] == 'player')
        for o in self.objects:
            props = dict(o['props'])
            lines = []
            for k, v in props.items():
                kind = 'bool' if isinstance(v, bool) else 'int' if isinstance(v, int) else \
                    'float' if isinstance(v, float) else 'string'
                value = str(v).lower() if isinstance(v, bool) else str(v)
                lines.append('<property name="%s" type="%s" value="%s"/>' % (k, kind, value))
            for k, target in o['refs'].items():
                lines.append('<property name="%s" type="object" value="%d"/>' % (k, target))
            x, y = o['x'], o['y']
            if o['type'] == 'camera':
                x, y = 0, 0
                lines.append('<property name="CameraFollow.target" type="object" value="%d"/>' % player)
            rot = ' rotation="%g"' % o['rotation'] if o['rotation'] else ''
            body = ('\n   <properties>%s</properties>' % ''.join(lines)) if lines else ''
            objects.append('  <object id="%d" name="%s" type="%s" x="%g" y="%g"%s>%s\n   <point/>\n  </object>'
                           % (o['id'], o['name'], o['type'], x, y, rot, body))
        return '''<?xml version="1.0" encoding="UTF-8"?>
<map version="1.10" tiledversion="1.11.0" orientation="orthogonal" renderorder="right-down" width="%(w)d" height="%(h)d" tilewidth="16" tileheight="16" infinite="0" nextlayerid="4" nextobjectid="%(next)d">
 <properties>
  <property name="title" value="%(title)s"/>
 </properties>
 <tileset firstgid="1" source="terrain.tsx"/>
 <imagelayer id="1" name="sky" parallaxx="0.3" parallaxy="0.3" repeatx="1" repeaty="1">
  <properties><property name="renderLayer" value="background"/></properties>
  <image source="%(bg)s" width="64" height="64"/>
 </imagelayer>
 <layer id="2" name="ground" width="%(w)d" height="%(h)d">
  <data encoding="csv">
%(csv)s
</data>
 </layer>
 <objectgroup id="3" name="objects">
%(objects)s
 </objectgroup>
</map>
''' % {'w': self.width, 'h': H, 'next': len(self.objects) + 1, 'title': self.title, 'bg': self.background,
       'csv': '\n'.join(rows), 'objects': '\n'.join(objects)}

    def save(self, sidecar):
        with open(os.path.join(OUT, 'level%d.tmx' % self.number), 'w', encoding='utf-8', newline='\n') as f:
            f.write(self.tmx())
        with open(os.path.join(OUT, 'level%d.json' % self.number), 'w', encoding='utf-8', newline='\n') as f:
            json.dump(sidecar, f, indent=1)
            f.write('\n')


def sunset_woods():
    """Dusk: a low sun with long shadows, swaying grass, fireflies; crates, a seesaw, a rope bridge, a swing."""
    L = Level(1, 'Sunset Woods', 150, 'dusk', 'bg-dusk.png')
    L.block(0, 149, 14)
    L.obj('player', 4, 13, name='player')
    L.obj('camera', 0, 0, name='camera')
    L.obj('level/start', 7, 13)
    L.grass(2, 22)
    L.apples(9, 15, 11)
    # crates to push, and a ledge too high to jump without one
    L.obj('props/crate', 14, 13, at='centre', dy=-0.12)
    L.obj('props/crate-heavy', 18, 13, at='centre', dy=-0.12)
    L.block(24, 34, 10)
    L.grass(24, 34, 2)
    L.apples(26, 32, 8)
    # a seesaw over a dip
    L.clear(37, 46, 14, 15)
    L.obj('props/seesaw', 41, 12, at='centre', dx=0.5)
    L.obj('props/crate-light', 39, 10, at='centre')
    L.grass(47, 52)
    L.obj('level/checkpoint', 52, 13)
    # a rope bridge over a pit of spikes
    L.clear(55, 68, 14)
    L.spikes(55, 68, 16)
    L.block(55, 68, 17)
    right = L.obj('props/post', 69, 13, at='centre', dx=-0.3, dy=0.4)
    L.rope(54, 13, to=right, segments=12, slack=1.06, segment='props/bridge')
    L.apples(58, 66, 10, 3)
    # one-way canopy and fireflies
    L.planks(74, 80, 10)
    L.planks(82, 86, 7)
    L.apples(75, 85, 6, 2)
    for i, c in enumerate(range(72, 100, 4)):
        L.obj('fx/firefly', c, 9 + i % 3, at='centre')
    # a rope to swing across a wide pit
    L.clear(96, 108, 14)
    L.spikes(96, 108, 16)
    L.block(96, 108, 17)
    L.rope(102, 2, segments=9, length=8)
    L.grass(109, 118)
    L.obj('level/checkpoint', 112, 13)
    L.obj('enemy/pig', 120, 13)
    L.obj('enemy/pig', 128, 13)
    L.block(134, 140, 10)
    L.obj('items/key', 137, 8, at='centre')
    L.grass(141, 146)
    L.obj('level/goal', 145, 13)
    L.save({
        'ambient': [0.55, 0.38, 0.45], 'sun': {'color': [1.0, 0.62, 0.35], 'intensity': 0.9, 'angle': 200,
                                               'shadowLength': 7, 'spread': 1.4},
        'post': [{'type': 'Bloom', 'threshold': 0.72, 'intensity': 1.2},
                 {'type': 'ColorGrade', 'temperature': 0.45, 'saturation': 1.12, 'contrast': 1.05},
                 {'type': 'Vignette', 'intensity': 0.35}],
        'weather': 'none', 'heroLight': False, 'background': [0.32, 0.18, 0.28],
    })


def flooded_mine():
    """Underground: the hero's lantern, swinging chain lamps, water that floats crates, boards that break, a door."""
    L = Level(2, 'Flooded Mine', 150, 'stone', 'bg-mine.png')
    L.block(0, 149, 0, 1)             # the ceiling
    L.block(0, 149, 14)
    L.obj('player', 4, 13, name='player')
    L.obj('camera', 0, 0, name='camera')
    L.obj('level/start', 7, 13)
    L.obj('deco/waterfall-tall', 13, 13)
    L.apples(9, 13, 10)
    L.lamp_on_chain(18, 1)
    # a flooded pit: light crates float, the hero swims
    L.clear(22, 42, 14, 16)
    water = L.obj('props/water', 32, 16, at='feet', props={'Water.width': 21.0, 'Water.height': 3.2})
    L.objects[water - 1]['name'] = 'pool'
    for c in (26, 31, 36):
        L.obj('props/crate-light', c, 13, at='centre')
    L.lamp_on_chain(32, 1, links=6)
    L.obj('level/checkpoint', 46, 13)
    # boards over a pit: the heavy crate on the ledge breaks them (the hero does not)
    L.block(50, 54, 9, 13)
    L.obj('props/crate-heavy', 53, 8, at='centre', dy=-0.12)
    L.clear(56, 62, 14, 16)
    for c in (57, 59, 61):
        L.obj('props/board', c, 13, at='centre', dy=-0.2)
    L.apples(57, 61, 15, 2)
    L.planks(63, 66, 12)
    # a rope swing and the light shafts from a crack in the ceiling
    L.clear(68, 82, 14, 16)
    L.spikes(68, 82, 16)
    L.block(68, 82, 17)
    L.rope(75, 1, segments=10, length=8.5)
    L.obj('fx/firefly', 75, 3, at='centre', name='crack', props={'Light.radius': 5.0, 'Light.color': '#a8d8ff',
                                                              'Light.intensity': 1.4})
    L.lamp_on_chain(88, 1)
    L.obj('deco/waterfall-tall', 92, 13)
    L.obj('enemy/pig', 96, 13)
    L.obj('level/checkpoint', 100, 13)
    # a door held open by weight on the plate: push a crate onto it
    L.obj('props/crate', 103, 13, at='centre', dy=-0.12)
    door = L.obj('props/door', 114, 12, at='centre', dy=0.5)
    L.obj('props/plate', 108, 13, ref={'Plate.door': door})
    L.block(115, 116, 2, 10)          # the wall the door closes
    L.lamp_on_chain(124, 1)
    L.obj('items/key', 130, 12, at='centre')
    L.obj('enemy/pig', 134, 13)
    L.obj('level/goal', 145, 13)
    L.save({
        'ambient': [0.12, 0.12, 0.18], 'sun': None,
        'post': [{'type': 'GodRays', 'density': 0.9, 'weight': 0.05, 'threshold': 0.55, 'follow': 'crack'},
                 {'type': 'Bloom', 'threshold': 0.7, 'intensity': 1.3},
                 {'type': 'ColorGrade', 'temperature': -0.1, 'saturation': 0.95},
                 {'type': 'Vignette', 'intensity': 0.5}],
        'weather': 'drips', 'heroLight': True, 'lampShadows': True, 'background': [0.08, 0.07, 0.07],
    })


def night_storm():
    """Night and rain, lightning; spiked balls roll down a ramp; boards over a gap; lamps swinging on chains."""
    L = Level(3, 'Night Storm', 150, 'grass', 'bg-storm.png')
    L.block(0, 149, 14)
    L.obj('player', 4, 13, name='player')
    L.obj('camera', 0, 0, name='camera')
    L.obj('level/start', 7, 13)
    L.grass(2, 20, 2)
    L.lamp_on_chain(14, 4)
    # a hill with a ramp: spiked balls roll down it
    L.block(28, 40, 6)
    L.obj('props/spawner', 38, 4, at='centre')
    # a ramp from the hill's edge (28, 12) down to the ground on the left: 13.6 units at 35 degrees
    L.obj('props/ramp', 21, 9, at='centre', rotation=-35, dx=0.97, dy=-0.37)
    L.apples(10, 16, 9, 2)
    L.obj('level/checkpoint', 44, 13)
    # boards across a gap
    L.clear(50, 58, 14, 16)
    L.spikes(50, 58, 16)
    L.block(50, 58, 17)
    for c in (51, 53, 55, 57):
        L.obj('props/board', c, 13, at='centre', dy=-0.2)
    L.obj('props/crate-heavy', 48, 13, at='centre', dy=-0.12)
    L.lamp_on_chain(62, 4)
    L.obj('enemy/pig', 68, 13)
    L.obj('enemy/pig', 76, 13)
    L.grass(64, 84, 2)
    # a lift up to the high road
    L.obj('props/lift', 90, 13, at='centre', dy=-0.3)
    L.block(93, 120, 8)
    L.apples(96, 116, 6, 3)
    L.lamp_on_chain(104, 1)
    L.obj('items/key', 118, 6, at='centre')
    L.obj('level/checkpoint', 124, 13)
    L.obj('props/crate', 130, 13, at='centre', dy=-0.12)
    L.obj('enemy/pig', 136, 13)
    L.obj('level/goal', 145, 13)
    L.save({
        'ambient': [0.16, 0.18, 0.3], 'sun': {'color': [0.55, 0.65, 1.0], 'intensity': 0.35, 'angle': 250,
                                              'shadowLength': 4, 'spread': 0.8},
        'post': [{'type': 'Bloom', 'threshold': 0.75, 'intensity': 1.0},
                 {'type': 'ColorGrade', 'temperature': -0.5, 'saturation': 0.8, 'contrast': 1.1},
                 {'type': 'Vignette', 'intensity': 0.55},
                 {'type': 'ChromaticAberration', 'strength': 0.006, 'amount': 0}],
        'weather': 'storm', 'heroLight': True, 'background': [0.06, 0.07, 0.12],
    })


if __name__ == '__main__':
    sunset_woods()
    flooded_mine()
    night_storm()
    print('levels written to', OUT)
