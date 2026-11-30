# Procedural Levels

Shared kit `kit-procgen` (`kit.procgen`: `LevelGenerator`, `GenerationJob`, `GeneratedLevel`, `Pipeline`, `Step`,
`StepRegistry`, `GenContext`, `GenParams`, `RandomXS`, `ProcgenKit`; `kit.procgen.grid`, `gen`, `rooms`, `paint`,
`place`, `check`, `build`, `debug`) and `JumpReachability` in `kit-platformer`. Spec F-040. The full walkthrough is the
guide chapter `documents/guide/06-procgen.md`; the demo is `demos/demo-procgen`.

| Dungeon | Cave | Room grid | Town |
|---|---|---|---|
| ![Rooms and corridors](images/procgen-dungeon.png) | ![A side-on cave](images/procgen-cave.png) | ![Room templates](images/procgen-rooms.png) | ![Wave function collapse](images/procgen-town.png) |

---

## In a few lines
```java
StepRegistry steps = new StepRegistry();
ProcgenKit.register(steps);
LevelGenerator generator = new LevelGenerator(context.assets(), steps);
GeneratedLevel level = generator.generate("levelgen/dungeon", seed, new GenParams());
level.finish(context.renderer().pixelsPerUnit());
TileMap map = level.map();          // render, collide, spawn as with any Tiled map
```
For loading screens: `generateAsync(...)`, then `job.work(millis)` each frame until done.

## Steps
| Kind | Steps |
| --- | --- |
| Basics | `fill`, `border`, `rect`, `mark`, `connect` |
| Shapes | `cave`, `bsp`, `walk`, `noise`, `wfc` |
| Rooms | `rooms_graph`, `rooms_grid`, `rooms_chain` (room maps with `connectors`, room sets `rooms/<set>.rooms.json`) |
| Painting | `tiles`, `paint` (Tiled Wang sets from a `text` asset with the TSX), `autotile` (`wang16`/`blob47` tables), `decorate` |
| Content | `marks`, `place` (rules), `check` (reachability: `walk`, or `jump` from kit-platformer) |

Games add steps with `steps.step(name, factory)` and reachabilities with `steps.reach(name, r)`.

## Seeds
The same pipeline, seed and parameters give the same level everywhere (`GeneratedLevel.checksum()`; checked on the API
23 emulator). A failed check retries with derived seeds; `LevelGenerationException` lists them. Players can share
`ProcgenPanel.seedText(seed)` (XXXX-XXXX).

## Tools
- Dev tools (F1) > Panels > **Level** (`ProcgenPanel`): seed, attempts, checksum, step times, regenerate.
- `gradlew :demos:demo-procgen:core:seedSweep -Pseeds=1000`: every pipeline over many seeds, with timings.
- `GeneratedLevel.toTmx()`: the level as a Tiled map.

## Measured
Emulator (API 23, release): a 10-room dungeon 0.4 ms, a 64 x 36 cave with painting and placement 1.4 ms, a 4 x 4
room grid 0.3 ms, a 48 x 28 wave function collapse town 194 ms (about five attempts). Details in the guide chapter.
