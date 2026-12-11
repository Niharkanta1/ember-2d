# F-080 — Progression: locks, keys and abilities; generated room worlds

- Status: Implemented 2026-12-11 (I-1480 to I-1482; spec written 2026-12-09 under the developer's standing approval
  for Phase I: "go with best recommended options", decisions 1A–7A below); spec and guide 06 §8e await review
- Phase: 6 (level generation framework, ADR-030 amendment 1, decision 12A; F-077's multi-level runs, ADR-030 7A)
- Module / package: `kit-procgen` new package `dev.ember2d.kit.procgen.world` (`ProgressionCheck`, `AbilityProfiles`,
  `RoomsWorldStep`, `WorldExport`) and `state.LevelWorld`; `kit-platformer` (`JumpReachability.profiles`);
  `kit-common` package `world` (`Gates`, runtime gating for `RoomRunner`); feature demo `demos/demo-metroidvania-gen`
- Depends on: F-040 (steps, reachability, room maps), F-072 (graphs), F-073 (`LevelState`, export), F-079
  (`MapWorld`, `RoomRunner`, `WorldProgress`), F-015 (`PlatformerBody` abilities), F-013 (`WorldFlags`)
- Used by (planned): F-081 (locks and keys as map icons), F-082 (the editor's World view shows the check's problems)
- Tasks: I-1480, I-1481, I-1482
- Decision record: ADR-030 amendment 1 (12A); lifts the F-040 non-goal "lock-and-key puzzles beyond tags"

## Goal
Worlds that open up as the player finds keys and abilities (a red key opens red doors; double jump reaches high
ledges; dash crosses wide gaps), checked so that every world can be finished: a **progression check** that works on
hand-made and generated worlds and says what is unreachable with which abilities, and a **generator** that lays rooms
out on a screen-cell grid with a main path, side branches and loops, and puts each key before its lock.

## Scope
1. **Gating data (Tiled properties, hand-made and generated alike):**
   - On exits: door objects (F-079) and edge connectors get `requires` (comma separated names: `key:red`,
     `ability:double_jump`; all must hold). An edge between two rooms is gated by a `gate` object on that edge in
     either room's map (`requires` on it).
   - On pickups: objects with `grants` (`key:red`, `ability:dash`); keys are consumed by default (`consumes = true`
     on the lock), abilities are kept.
   - Inside a room: cells or tiles that need an ability to pass are handled by the ability profiles (below), not by
     properties.
2. **Ability profiles** (`AbilityProfiles`): named reachabilities, one per combination the world uses, built by the
   game: `kit-platformer`'s `JumpReachability.profiles(body, abilities...)` makes profiles from a `PlatformerBody`
   with and without `airJumps` (double jump), `dash` (gap width from `dashSpeed * dashTicks`) and `wallJump` (climb
   between facing walls); top-down games use walk reachability with named passable kinds (`swim`: water).
3. **Progression check** (`ProgressionCheck`), on a `MapWorld` with the room maps (or a generated world):
   - Simulates play from the start: reachable cells per room with the current profile, exits whose `requires` hold,
     pickups in reached cells add their grants, repeated until nothing changes.
   - Result: reached rooms and pickups in order (the intended order of discovery), what stays unreachable with the
     reason (`room "tower": needs ability:double_jump, never granted`; `key:red used twice, one key`), soft locks (a
     consumed key used on an optional door before the needed one: reported when two locks of the same colour are
     reachable with one key), the number of backtracking steps.
   - Available as a graph or pipeline step (`progression`, for generated worlds: rejects the attempt) and as a
     library call (hand-made worlds, tests, the editor's World view).
4. **`rooms_world` step** (generator): lays rooms out on a grid of screen cells (`cells` [w, h] per world, rooms of
   1 x 1 to 3 x 2 cells from a room set with `size` tags): a main path of `length` rooms from `start` to `goal`,
   `branches` side paths, `loops` extra joins; places `locks` (ordered list such as `["ability:double_jump",
   "key:red"]`): each lock on an exit of the main path, the item that opens it in a room reachable before that exit
   (branch ends preferred), checks with `progression`; writes one map per room (F-073 export, connectors as edge
   exits) and a `.world` (decision 3A), or builds the `MapWorld` in memory for run-time worlds.
5. **Multi-level runs** (`state.LevelWorld`, moved here from F-077 by ADR-030 amendment 1): a world seed, a derived
   seed per room key (`seed(key)`, stable when rooms are added), a `LevelState` per visited room, the
   `WorldProgress`, all saved together with one codec; `RoomRunner` gets generated rooms through its `RoomMaps` hook.
6. **Run-time gating** (`kit-common` `world.Gates`): `RoomRunner` refuses gated exits and doors whose `requires` the
   game's state does not meet (`WorldFlags` keys `key:red` etc., counted for keys), raising `ExitBlocked` events the
   game shows ("Locked: red key"); picking up a `grants` object sets the flags (`Granted` event).
7. **Feature demo `demo-metroidvania-gen`:** generated side-on worlds of 10 to 16 rooms with double jump, dash and a
   red key; New seed; the progression result listed (order of discovery); 1,000-seed sweep (every world finishable,
   every lock after its key, times); play with `kit-platformer`; save and continue (`LevelWorld`).

## Non-goals
- Combat difficulty, enemy placement tuning beyond existing `place` rules.
- Shortcuts that open from one side only (one-way doors): `oneWay = true` on a door is reported by the check, no
  generator support.
- Item tracking UI beyond the demo's list.

## User-facing behaviour
- Tiled: put `requires = key:red` on a door, `grants = key:red` on a key object; the check (test or editor) lists the
  world as finishable, or "room vault: needs key:red; the only red key is in vault".
- The game: a red door shows "Locked: red key" until the key is taken; the dash ability lets the hero cross the gap
  the check said needed it.
- Generated: each seed gives a different world whose rooms open in order; the sweep reports 1,000 of 1,000 finishable.

## API sketch
```java
// kit-procgen, dev.ember2d.kit.procgen.world
public final class AbilityProfiles {
    public AbilityProfiles add(String abilitiesKey, Reachability reach);   // "" = none, "double_jump+dash"
    public Reachability forAbilities(Set<String> abilities);
}
public final class ProgressionCheck {
    public static Result run(MapWorld world, RoomGrids rooms, AbilityProfiles profiles, String startRoom,
            float startX, float startY);
    public record Result(boolean finishable, List<String> order, List<String> problems, int backtracks,
            Set<String> unreachableRooms) { }
}
public interface RoomGrids { IntGrid grid(WorldRoom room); CellKinds kinds(WorldRoom room);
    List<PlacedObject> objects(WorldRoom room); }   // from TileMaps (collision) or generated levels
public final class WorldExport { public static String world(List<WorldRoom> rooms); }   // .world JSON text
// kit-procgen, dev.ember2d.kit.procgen.state
public final class LevelWorld {
    public static final SaveCodec<LevelWorld> CODEC;
    public LevelWorld(String source, long seed);
    public long seed(String roomKey);
    public LevelState state(String roomKey);   // null until visited
    public void put(String roomKey, LevelState s);
    public WorldProgress progress();
}
// kit-platformer
public static AbilityProfiles profiles(PlatformerBody body, float cellSize, String... solidKinds);   // JumpReachability
// kit-common, dev.ember2d.kit.common.world
public final class Gates { public Gates(WorldFlags flags); public boolean open(String requires);
    public void grant(String grants); }
public record ExitBlocked(String requires, String room) { }
public record Granted(String grants) { }
```

## Data model
- Properties: `requires` (string, comma separated), `grants` (string), `consumes` (bool, default true for `key:`),
  `oneWay` (bool, reported only). Names: `key:<name>`, `ability:<name>`, or any `flag:<name>` the game sets.
- `rooms_world` parameters: `cells` [w, h], `rooms` (room set ID; rooms tagged `size:1x1`, `size:2x1`, ...),
  `length`, `branches`, `loops`, `locks` (list), `start`, `goal` (room tags), `profiles` (the game's registered
  profile set name).
- Save (`LevelWorld.CODEC`): `v`, `source`, `seed`, `rooms` (key → `LevelState`), `progress` (`WorldProgress`).

## Dependencies
`kit-procgen` → `ember-core` (uses `MapWorld`, `WorldRoom` from `ember.tilemap`); `kit-platformer` → `ember-core` and
`kit-procgen` (already, for `JumpReachability`); `kit-common` → `ember-core`. No new libraries.

## Lifecycle/resource ownership
The check and the generator are pure; `RoomRunner` owns the room maps as in F-079; `LevelWorld` is plain data.

## Error handling
- A `requires` name nobody grants: a check problem (not an exception), listed with the room and object.
- Malformed names (`key:`): `ProcgenDataException` at load naming the map and object.
- The generator failing to place a lock before its key within the attempts: `LevelGenerationException` with the node
  and reason, as other steps.

## Performance considerations
- The check reruns reachability per profile per room: a 16-room world in under 5 ms on desktop (measured); a
  `rooms_world` world of 16 rooms with maps in under 20 ms on desktop and 60 ms on the emulator (measured in the
  sweep); generation spread over frames with `GenerationJob`.

## Worked example
```java
AbilityProfiles profiles = JumpReachability.profiles(heroBody, 1f, "wall");
ProgressionCheck.Result r = ProgressionCheck.run(world, RoomGrids.fromMaps(rooms), profiles, "start", 2f, 2f);
if (!r.finishable()) r.problems().forEach(LOG::warn);
```

## Acceptance criteria
1. Hand-made fixture worlds: finishable, a key behind its own lock, an ability never granted, two locks for one key
   (soft lock), a gated edge; each reported exactly.
2. `JumpReachability.profiles` matches the body: with double jump the check reaches ledges the hero reaches in the
   kit-platformer simulation test (same body, scripted jumps) and not without.
3. `rooms_world`: 1,000 seeds of the demo world all finishable, every lock after its item in the discovery order,
   room counts within bounds, stored checksums equal on desktop and the emulator.
4. Run-time gating: locked exits refuse with `ExitBlocked`, grants set flags, consumed keys decrease.
5. `LevelWorld` round trip; derived seeds stable when a room key is added.
6. Dependency rules; no reflection; Android-safe.

## Tests
- `kit-procgen`: `ProgressionCheckTest`, `RoomsWorldStepTest` (layout invariants, locks), `LevelWorldTest`,
  `WorldExportTest` (the `.world` parses with `MapWorld`).
- `kit-platformer`: `AbilityProfilesTest` (against `PlatformerSystem` simulations).
- `kit-common`: `GatesTest`, `RoomRunner` gating tests.
- Demo: 1,000-seed sweep, stored checksums, separate-process save and restore, architecture; emulator checksums.
- Manual (developer; not run): play a generated world to the end.

## Risks/open questions
- Reachability on the grid approximates the hero's physics: profiles are checked against simulations (criterion 2),
  margins documented.
- Worlds that are finishable but tedious (long backtracking): `backtracks` reported, `maxBacktrack` parameter.

## Decisions (standing approval 2026-12-09: the recommended option of each)
1. **Where gating lives:** **1A** properties on Tiled objects (`requires`, `grants`) / 1B a separate gating file.
2. **Check scope:** **2A** one check for hand-made and generated worlds (library call and step) / 2B generated only.
3. **Generated output:** **3A** one map per room plus a `.world` (same as hand-made) / 3B one big map.
4. **Ability profiles:** **4A** from `PlatformerBody` tuning in `kit-platformer` / 4B hand-written numbers.
5. **Run-time gating:** **5A** `kit-common` `Gates` on `WorldFlags`, used by `RoomRunner` / 5B left to games.
6. **Multi-level runs:** **6A** `LevelWorld` here (amendment 1 moves it from F-077) / 6B in F-077.
7. **Feature demo:** **7A** new `demo-metroidvania-gen` / 7B extend `demo-map-world` (existing demos not edited).

## Tasks
- **I-1480** Gating properties, `AbilityProfiles`, `JumpReachability.profiles`, `ProgressionCheck` (library and
  `progression` step), `kit-common` `Gates` and `RoomRunner` gating; tests on hand-made fixture worlds.
- **I-1481** `rooms_world` step, `WorldExport`, `LevelWorld`; tests.
- **I-1482** Feature demo `demo-metroidvania-gen`, sweeps, stored checksums, emulator run, guide section (chapter
  `06-procgen.md` "Progression and generated worlds"), wiki.

## Implementation notes (I-1480 to I-1482, 2026-12-11)
- `kit-procgen` `dev.ember2d.kit.procgen.world`: `Requirements` (the gating names), `RoomObject`, `RoomGrids`
  (`fromMaps`, `MAP_KINDS`), `AbilityProfiles`, `ProgressionCheck` (+ `Result.clean()`), `RoomsWorld` (`Params`,
  `PlannedRoom`, `Connection`), `GeneratedWorld`, `WorldExport`; `state.LevelWorld`. `Reachability.rise()` (default
  0) lets the check climb through ceiling holes. `kit-platformer`: `JumpReachability.profiles(body, cellSize, solid)`
  and `rise()`. `kit-common` `world`: `Gates`, `ExitBlocked`, `Granted`, `RoomListener.exitBlocked` / `granted`,
  `RoomRunner.gates(...)`. `ember-core` `MapSpawner` reserves `requires`, `grants` and `consumes` (not copied onto
  spawned components).
- Tests: kit-procgen `ProgressionCheckTest` (11), `RoomGridsTest` (1), `RoomsWorldTest` (5: layout invariants, locks
  and their items, same seed same world, objects, the `.world` export read back, bad parameters), `LevelWorldTest`
  (2); kit-platformer `AbilityProfilesTest` (3, against `PlatformerSystem` simulations), `RoomsWorldSweepTest` (2:
  200 seeds with the body's profiles; a raised doorway stops the hero without the double jump even with its gate
  removed); kit-common `RoomRunnerGatingTest` (5); demo `GenSweepTest` (3: 1,000 seeds, stored checksums),
  `GenRunTest` (3: map collision equals the grids, the scripted run, every locked edge holds the hero),
  `SeparateProcessTest` (1), `AssetsTest` (2), `ArchitectureTest`.
- Deviations:
  - `rooms_world` is a generator API (`RoomsWorld.generate(params, seed, profiles)`), not a pipeline step: pipelines
    have one grid size, and rooms here have their own sizes. Rooms are carved (border, floor, doorways, one-way stairs)
    rather than taken from room sets, so there are no `rooms`, `start`, `goal` or `profiles` parameters; the check is
    a library call (no `progression` step).
  - `LevelWorld.progress()` is a `SaveData` for the game's data: kit-procgen cannot depend on kit-common's
    `WorldProgress`. The demo stores `WorldProgress` and the `WorldFlags` there.
  - `ExitBlocked(requires, missing, room)` and `Granted(grants, room, object)` carry more than the sketch;
    `RoomGrids.objects` returns `RoomObject`s (cells, y up), not `PlacedObject`s.
  - Doors are one way in the check (each door object leads from its room); `oneWay` is not reported separately.
  - Wall jumps are not modelled in the profiles. Gates are tested through `RoomRunnerGatingTest` (no separate
    `GatesTest`); `WorldExportTest` is part of `RoomsWorldTest`.
  - The demo worlds have 13 or 14 rooms (10 main path rooms, 4 side rooms when they fit), within the 10 to 16 asked.
- Measured: 1,000 seeds, 1.2 ms a world on desktop, 1.5 ms (worst 8.7 ms) on the API 23 emulator (release; 3.9 ms
  in a debug build), up to 11 attempts; the combined checksum `bc635225f4cc0adc` and the first world's
  `9b4844c2e8e0751c` are equal on both. The first world's 14 room maps build in 0.5 ms on the emulator.
