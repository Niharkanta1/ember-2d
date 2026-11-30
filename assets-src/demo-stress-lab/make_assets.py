"""Copies the Stress Lab demo's art from the other demos and the Pixel Adventure pack, and writes its clip set and
bullet types (F-037). Run from the repository root:

    python assets-src/demo-stress-lab/make_assets.py

then add the new files to the manifest:  ./gradlew assetManifest -Pgame=demo-stress-lab
"""
import json
import os
import shutil

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
OUT = os.path.join(ROOT, 'demos', 'demo-stress-lab', 'core', 'assets')
SHOOTER = os.path.join(ROOT, 'demos', 'demo-shooter', 'core', 'assets')
PHYSICS = os.path.join(ROOT, 'demos', 'demo-physics-platformer', 'core', 'assets')
PACK = os.path.join(ROOT, 'assets', 'platformer-pixel-adventure')

COPIES = [
    # the shooter's atlas (bullets, the ship, enemies) and its particle effects: shooter-tiny pack and originals
    (SHOOTER, 'gfx/shooter.atlas', 'gfx/shooter.atlas'),
    (SHOOTER, 'gfx/characters.png', 'gfx/characters.png'),
    (SHOOTER, 'gfx/guns.png', 'gfx/guns.png'),
    (SHOOTER, 'gfx/player_bullets.png', 'gfx/player_bullets.png'),
    (SHOOTER, 'gfx/enemy_bullets.png', 'gfx/enemy_bullets.png'),
    (SHOOTER, 'gfx/enemies.png', 'gfx/enemies.png'),
    (SHOOTER, 'gfx/boss.png', 'gfx/boss.png'),
    (SHOOTER, 'gfx/splatter.png', 'gfx/splatter.png'),
    (SHOOTER, 'gfx/pickups.png', 'gfx/pickups.png'),
    (SHOOTER, 'fx/hit.p', 'fx/hit.p'),
    (SHOOTER, 'fx/dust.p', 'fx/dust.p'),
    (SHOOTER, 'fx/dot.png', 'fx/dot.png'),
    # crates and balls (Pixel Adventure, copied by the physics demo)
    (PHYSICS, 'gfx/props/crate.png', 'gfx/props/crate.png'),
    (PHYSICS, 'gfx/props/spiked-ball.png', 'gfx/props/spiked-ball.png'),
    (PHYSICS, 'gfx/props/lantern.png', 'gfx/props/lantern.png'),
    # runners for the sprite swarm (Pixel Adventure)
    (PHYSICS, 'gfx/frog/run.png', 'gfx/swarm/frog.png'),
    (PACK, 'Enemies/AngryPig/Run (36x30).png', 'gfx/swarm/pig.png'),
    (PACK, 'Enemies/Bunny/Run (34x44).png', 'gfx/swarm/bunny.png'),
    (PACK, 'Enemies/Chicken/Run (32x34).png', 'gfx/swarm/chicken.png'),
    (PACK, 'Enemies/Mushroom/Run (32x32).png', 'gfx/swarm/mushroom.png'),
]

# name: (frame width, frame height, frames)
RUNNERS = {'frog': (32, 32, 12), 'pig': (36, 30, 12), 'bunny': (34, 44, 12), 'chicken': (32, 34, 14),
           'mushroom': (32, 32, 16)}


def write_json(path, data):
    full = os.path.join(OUT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(data, f, indent=1)
        f.write('\n')


def main():
    for base, src, dst in COPIES:
        target = os.path.join(OUT, dst)
        os.makedirs(os.path.dirname(target), exist_ok=True)
        shutil.copyfile(os.path.join(base, src), target)
    write_json('anim/swarm.clips.json', {'version': 1, 'defaults': {'frameDuration': 0.05}, 'clips': {
        name: {'sheet': 'tex.swarm_' + name, 'frameWidth': w, 'frameHeight': h, 'frames': [0, n - 1]}
        for name, (w, h, n) in RUNNERS.items()}})
    write_json('bullets.json', {'version': 1, 'types': {
        'blue': {'region': 'atlas.shooter/orb.blue', 'radius': 0.16, 'lifetime': 7, 'graze': True},
        'red': {'region': 'atlas.shooter/orb.red', 'radius': 0.16, 'lifetime': 7, 'graze': True},
        'green': {'region': 'atlas.shooter/orb.green', 'radius': 0.16, 'lifetime': 7, 'graze': True},
        'magenta': {'region': 'atlas.shooter/orb.magenta', 'radius': 0.16, 'lifetime': 7, 'graze': True},
    }})
    # the storm's patterns: each runs until stopped (F-024 pattern files)
    patterns = {
        'spiral': {'type': 'spiral', 'bullet': 'blue', 'count': 6, 'speed': 2.2, 'repeat': 1000000,
                   'interval': 0.08, 'angleStep': 11},
        'ring': {'type': 'ring', 'bullet': 'red', 'count': 24, 'speed': 2.4, 'repeat': 1000000, 'interval': 0.7},
        'aimed': {'type': 'aimed', 'bullet': 'magenta', 'count': 5, 'spread': 40, 'speed': 3.2, 'repeat': 1000000,
                  'interval': 0.35},
        'wave': {'type': 'wave', 'bullet': 'green', 'count': 3, 'spread': 50, 'speed': 2.6, 'repeat': 1000000,
                 'interval': 0.12, 'amplitude': 30, 'frequency': 8},
    }
    for name, emit in patterns.items():
        write_json('patterns/%s.json' % name, {'version': 1, 'emit': emit})
    print('assets written to', OUT)


if __name__ == '__main__':
    main()
