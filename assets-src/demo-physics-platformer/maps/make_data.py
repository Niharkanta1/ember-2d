"""Writes the physics platformer demo's tileset, item clips and prefabs (F-036). Run from the repository root:

    python assets-src/demo-physics-platformer/maps/make_data.py

After that the files are ordinary data: edit them by hand (or in Tiled), and run this again only to start over.
"""
import json
import os

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..', '..'))
ASSETS = os.path.join(ROOT, 'demos', 'demo-physics-platformer', 'core', 'assets')

# Terrain sets (tile ids, 0-based): top row a..a+2, middle a+22.., bottom a+44..
SETS = {'grass': 6, 'dusk': 94, 'stone': 100}
PLANKS = [39, 40, 41, 61, 62, 63]


def write(path, data):
    full = os.path.join(ASSETS, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, 'w', encoding='utf-8', newline='\n') as f:
        if isinstance(data, str):
            f.write(data)
        else:
            json.dump(data, f, indent=1)
            f.write('\n')


def tileset():
    solid = sorted(a + r * 22 + c for a in SETS.values() for r in range(3) for c in range(3))
    lines = ['<?xml version="1.0" encoding="UTF-8"?>',
             '<tileset version="1.10" tiledversion="1.11.0" name="terrain" tilewidth="16" tileheight="16" '
             'tilecount="242" columns="22">',
             ' <image source="terrain.png" width="352" height="176"/>']
    for t in solid:
        lines.append(' <tile id="%d"><properties><property name="solid" type="bool" value="true"/></properties></tile>'
                     % t)
    for t in PLANKS:
        lines.append(' <tile id="%d"><properties><property name="oneWay" type="bool" value="true"/></properties></tile>'
                     % t)
    lines.append('</tileset>')
    write('maps/terrain.tsx', '\n'.join(lines) + '\n')


def clips():
    def clip(sheet, frames, **extra):
        c = {'sheet': sheet, 'frameWidth': 32, 'frameHeight': 32, 'frames': [0, frames - 1]}
        c.update(extra)
        return c
    write('anim/items.clips.json', {'version': 1, 'defaults': {'frameDuration': 0.05}, 'clips': {
        'apple': clip('tex.items_apple', 17),
        'orange': clip('tex.items_orange', 17),
        'collected': clip('tex.items_collected', 6, mode='once'),
    }})


def prefab(name, components):
    write('prefabs/%s.json' % name, {'version': 1, 'components': components})


def body(**kw):
    b = {'type': 'DYNAMIC'}
    b.update(kw)
    return b


def prefabs():
    # The hero: the platformer kit on Box2D (F-032). The body's centre is above the feet (the entity's position).
    prefab('player', {
        'Sprite': {'regionId': 'tex.frog_jump', 'origin': [16, 0], 'z': 2},
        'RigidBody': body(width=0.875, height=1.375, offset=[0, 0.6875], category=2, fixedRotation=True),
        'PlatformerBody': {},
        'RopeGrab': {'handY': 1.2},
        'Animator': {'clipSet': 'anim.frog', 'clip': 'idle'},
        'AnimationStateMachine': {'definition': 'asm.frog'},
    })
    crate = {'Sprite': {'regionId': 'tex.props_crate', 'origin': [14, 12], 'z': 1}}
    prefab('props/crate', dict(crate, RigidBody=body(width=1.25, height=1.25, friction=0.6, density=1)))
    prefab('props/crate-heavy', {'Sprite': {'regionId': 'tex.props_crate-heavy', 'origin': [14, 12], 'z': 1},
                                 'RigidBody': body(width=1.25, height=1.25, friction=0.6, density=3)})
    prefab('props/crate-light', {'Sprite': {'regionId': 'tex.props_crate-light', 'origin': [14, 12], 'z': 1},
                                 'RigidBody': body(width=1.25, height=1.25, friction=0.6, density=0.45)})
    # A seesaw: a 4-unit plank on a hinge at its centre (F-033).
    prefab('props/seesaw', {
        'Transform': {'scale': [2, 1]},
        'Sprite': {'regionId': 'tex.props_plank', 'origin': [16, 4], 'z': 1},
        'RigidBody': body(width=4, height=0.5, friction=0.8, density=1),
        'RevoluteJoint': {'limit': True, 'lower': -18, 'upper': 18},
    })
    prefab('props/board', {
        'Sprite': {'regionId': 'tex.props_plank', 'origin': [16, 4], 'z': 1},
        'RigidBody': {'type': 'STATIC', 'width': 2, 'height': 0.5},
        'Breakable': {'threshold': 30, 'shardPrefab': 'props/shard', 'shards': 6},   # a dropped heavy crate (~59), not the hero (<=25)
    })
    prefab('props/shard', {
        'Sprite': {'regionId': 'tex.props_shard', 'origin': [4, 3], 'z': 1},
        'RigidBody': body(width=0.5, height=0.375, density=0.5, category=8, mask=1),
        'Shard': {},
    })
    # Rope pieces: chain links do not collide with the hero (category 2) and can be grabbed; bridge planks carry it.
    prefab('props/chain', {
        'Sprite': {'regionId': 'tex.props_chain', 'origin': [4, 4], 'z': 1},
        'RigidBody': body(width=0.5, height=0.25, density=0.6, category=4, mask=1, angularDamping=0.4),
        'Grabbable': {},
    })
    prefab('props/bridge', {
        'Sprite': {'regionId': 'tex.props_plank-grey', 'origin': [16, 4], 'z': 1},
        'RigidBody': body(height=0.35, density=1, friction=0.9),
    })
    prefab('props/post', {'RigidBody': {'type': 'STATIC', 'width': 0.3, 'height': 0.3, 'sensor': True}})
    prefab('props/anchor', {'RopeAnchor': {}})
    prefab('props/lamp', {
        'Sprite': {'regionId': 'tex.props_lantern', 'origin': [6, 8], 'z': 1},
        'RigidBody': body(width=0.75, height=1, density=1, category=4, mask=1, angularDamping=0.2),
        'Light': {'color': '#ffcc88', 'radius': 7, 'intensity': 1.1, 'castShadows': True, 'sourceRadius': 0.25},
    })
    prefab('props/water', {'Water': {}, 'Buoyancy': {'density': 1.2, 'linearDrag': 2.5}})
    prefab('props/door', {
        'Sprite': {'regionId': 'tex.props_door', 'origin': [8, 24], 'z': 1},
        'RigidBody': body(width=1, height=3, density=2, fixedRotation=True),
        'PrismaticJoint': {'axis': [0, 1], 'limit': True, 'lower': 0, 'upper': 3, 'motor': True, 'motorSpeed': -2,
                           'maxMotorForce': 600},
    })
    prefab('props/plate', {
        'Sprite': {'regionId': 'tex.props_plank-grey', 'origin': [16, 0], 'z': 0},
        'Collider': {'box': {'x': -1, 'y': 0, 'width': 2, 'height': 0.6}, 'trigger': True},
        'Plate': {},
    })
    prefab('props/ball', {
        'Sprite': {'regionId': 'tex.props_spiked-ball', 'origin': [14, 14], 'z': 1},
        'RigidBody': body(shape='CIRCLE', radius=0.8, density=2, friction=0.9),
        'Hazard': {},
    })
    prefab('props/ramp', {
        'Transform': {'scale': [6.8, 1.5]},
        'Sprite': {'regionId': 'tex.props_plank-grey', 'origin': [16, 4], 'z': 0},
        'RigidBody': {'type': 'STATIC', 'width': 13.6, 'height': 0.6, 'friction': 0.4},
    })
    prefab('props/spawner', {'Spawner': {'prefab': 'props/ball', 'interval': 6, 'max': 3, 'velocityX': -4}})
    prefab('items/apple', {
        'Sprite': {'regionId': 'tex.items_apple', 'origin': [16, 16], 'z': 1},
        'Collider': {'box': {'x': -0.4, 'y': -0.4, 'width': 0.8, 'height': 0.8}, 'trigger': True},
        'Fruit': {},
        'Animator': {'clipSet': 'anim.items', 'clip': 'apple'},
    })
    prefab('items/key', {
        'Sprite': {'regionId': 'tex.items_orange', 'origin': [16, 16], 'z': 1, 'tint': '#ffe066'},
        'Collider': {'box': {'x': -0.5, 'y': -0.5, 'width': 1, 'height': 1}, 'trigger': True},
        'Fruit': {'key': True, 'points': 5},
        'Animator': {'clipSet': 'anim.items', 'clip': 'orange'},
        'Light': {'color': '#ffd060', 'radius': 2.5, 'intensity': 0.9, 'castShadows': False},
    })
    prefab('fx/firefly', {
        'Light': {'color': '#d8ff70', 'radius': 1.6, 'intensity': 1.6, 'castShadows': False, 'sourceRadius': 0},
        'Firefly': {},
    })
    prefab('deco/grass', {
        'Sprite': {'regionId': 'tex.props_grass', 'origin': [8, 0], 'z': -0.5, 'materialId': 'material.wind'},
    })
    prefab('props/lift', {
        'Sprite': {'regionId': 'tex.props_plank-grey', 'origin': [16, 4], 'z': 1},
        'Transform': {'scale': [1.5, 1]},
        'RigidBody': {'type': 'KINEMATIC', 'width': 3, 'height': 0.5, 'friction': 0.8},
        'Mover': {'dy': 6, 'speed': 2},
    })
    prefab('deco/waterfall-tall', {
        'Transform': {'scale': [1, 6]},
        'Sprite': {'regionId': 'tex.props_waterfall', 'origin': [8, 0], 'z': -1, 'materialId': 'material.scroll',
                   'params': {'u_speedX': 0, 'u_speedY': -1.2, 'u_wave': 0.02}},
    })
    prefab('deco/waterfall', {
        'Sprite': {'regionId': 'tex.props_waterfall', 'origin': [8, 0], 'z': -1, 'materialId': 'material.scroll',
                   'params': {'u_speedX': 0, 'u_speedY': -1.2, 'u_wave': 0.02}},
    })


if __name__ == '__main__':
    tileset()
    clips()
    prefabs()
    print('data written to', ASSETS)
