# F-073 — Level files and level state: export generated levels as Tiled maps, save and restore them in play

- Status: Implemented 2026-12-09 (I-1410 and I-1411; written 2026-12-09 under the developer's standing approval for
  Phase I: "go with best recommended options"; decisions 1A–7A below); guide 06 §8b awaits review
- Phase: 6 (level generation framework, ADR-030 decisions 4A and 6A)
- Module / package: `kit-procgen`, new package `dev.ember2d.kit.procgen.state`; small additions in the root package
  (`LevelGenerator`, `GeneratedLevel`) and `build` (`MapBuilder`, `TmxWriter`); one word in `ember-core`'s
  `MapSpawner` (decision 5); an editor test in `tools/editor`; new feature demo `demos/demo-level-saves`
- Depends on: F-040 (generation, `GeneratedLevel`, `toTmx`), F-072 (graphs, `genId`, `GraphRun`), F-013 (`SaveData`,
  `SaveCodec`), F-009 (`MapSpawner`), F-056 (the editor's round-trip gate)
- Used by (planned): F-076 (Bake to Map and pinned edits use the export and the change format), F-079 (a level state
  per visited room of a world), F-078 (snapshots of large worlds)
- Tasks: I-1410, I-1411
- Decision record: ADR-030 (4A, 6A)

## Goal
A generated level can leave the generator in two ways:
1. **As a map file:** a Tiled TMX (TMJ on request) that refers to the project's own TSX tilesets, so it opens in Tiled
   and the editor's Map tab, passes the editor's round-trip gate, and records the graph or pipeline, seed and
   parameters it came from.
2. **As a small save:** the recipe (source ID, seed, attempt seed, parameters), a fingerprint, and the changes made in
   play (tiles, objects removed, moved or changed, objects added), optionally with a full snapshot. Restoring rebuilds
   the same level without rerunning the failed attempts, applies the changes, and says plainly when the game's
   generator data changed since the save.

## Scope
1. **Export** (`state.LevelExport`): `tmx(level, tilesets)` and `tmj(level, tilesets)` as text (files stay out of the
   kits). `tilesets` names each tileset of the tile source map by its first GID and its TSX path relative to the file
   the caller will write; the editor and dev tools read them from the tile source map's own `<tileset>` entries
   (`LevelExport.tilesetsOf(tmxText, relativeTo)` parses them, for callers with file access). Layers keep their names,
   order and properties (`renderLayer`, `parallax`, `solid` tiles come from the TSX); objects keep their layer, class
   (`type`), name, position, properties and `genId`. Map properties: `ember.level.source`, `ember.level.seed`,
   `ember.level.attemptSeed` (16 hex digits), `ember.level.checksum`, and `ember.level.param.<name>` per parameter
   value given. `GeneratedLevel.toTmx()` (embedded tilesets, F-040) is unchanged.
2. **Level state** (`state.LevelState`): source ID, seed, attempt seed, parameter values (`GenParams`: values, depth,
   difficulty), fingerprint, `LevelChanges`, optional `LevelSnapshot`. `LevelState.of(level, params)` starts one
   for a generated level; `LevelState.CODEC` is a `SaveCodec<LevelState>` (F-013), so games store it under any key of
   their `SaveData`.
3. **Changes made in play** (`state.LevelChanges`): `setTile(layer, x, y, gid)` (0 clears), `removeObject(genId)`,
   `moveObject(genId, x, y)` (cells, as placed), `setProperty(genId, key, value)` (string, int, float or bool),
   `addObject(type, layer, x, y)` returning a new ID `"+<k>"` usable with the other calls. Later calls replace earlier
   ones for the same cell or object; removing an added object forgets it.
4. **Fingerprint:** the checksum of the level as generated, before changes (decision 2A). On restore the regenerated
   level's checksum must equal it.
5. **Snapshot** (`state.LevelSnapshot`, optional, decision 4A): the generated level's grid (run-length encoded), marks,
   tile layers (run-length encoded, with their properties) and objects, before changes; stored when the game calls
   `state.keepSnapshot(level)`. Used when the fingerprint no longer matches.
6. **Restore** (`LevelGenerator.restore(LevelState)`): regenerates one attempt from the attempt seed (graph or
   pipeline, `GraphRun.attempts(1)` semantics; the failed attempts are not rerun), compares the checksum, and returns a
   `LevelRestore`: `level()` (changes applied, ready for `finish`), `outcome()`:
   - `EXACT`: the fingerprint matched; changes applied;
   - `SNAPSHOT`: it did not match and a snapshot was stored: the level is rebuilt from the snapshot, changes applied;
   - `DATA_CHANGED`: it did not match and there is no snapshot: `level()` is a fresh generation of the saved seed and
     parameters (all attempts), **changes not applied**; the game decides (decision 3A). The log says which.
   A source ID that no longer exists throws `ProcgenDataException` (as `generate` does).
7. **Generated objects to entities** (`state.LevelEntities`): after `MapSpawner.spawn`, `LevelEntities.of(level,
   map, spawned)` maps `genId` to entity and back (spawned objects keep map order; `MapBuilder` writes each object's
   `genId` property, which `MapSpawner` now ignores like `id`, decision 5A). Games use it to record changes:
   `changes.removeObject(entities.genId(entity))`.
8. **Feature demo `demo-level-saves`** (game-driven; existing demos are not edited): a top-down dungeon from a level
   graph; a hero walks it (keys, touch), picks up coins (objects removed), opens chests (a property), and digs through
   a wall (tiles set). Save, Quit and Continue (restore) buttons; "Export TMX" on desktop dev runs writes the level
   next to the demo's maps. A debug toggle switches the room set to a changed copy, to show `SNAPSHOT` and
   `DATA_CHANGED`.

## Non-goals
- Pinned designer edits in `*.level.json` and Bake to Map in the editor (F-076; they reuse this format).
- Saving entity state beyond the map (health, AI state): the game's own `SaveData` keys, as today.
- Multi-level runs and worlds (F-079 keeps one `LevelState` per room).
- Changes to cell kinds (the grid): play changes the map (tiles, objects); the grid is generation data. Games that
  need walkability after digging update their own collision from the tiles, as with hand-made maps.
- A binary or compressed save format: `SaveData` JSON, with run-length encoded snapshots.

## User-facing behaviour
- A dev tool or the editor writes a generated level as `dungeon_7F3A21C9.tmx` next to the project's maps; it opens in
  Tiled and the Map tab with the project's tilesets, and its map properties name the graph, seed and parameters.
- A game saves `LevelState` with its other save data; Continue restores the same level with the coins taken, the
  chests opened and the dug wall, without waiting for the failed attempts again.
- After an update that changed the room set, an old save restores from its snapshot (if the game kept one) or tells
  the game the data changed (the demo shows "The dungeon changed since this save: a new level from the same seed").

## API sketch
Package `dev.ember2d.kit.procgen.state` (`@PublicApi`) unless noted.

```java
/** Generated levels as Tiled map text that refers to the project's tilesets. */
public final class LevelExport {
    /** One tileset of the tile source map: its first GID and its TSX path relative to the written file. */
    public record Tileset(int firstGid, String source) { }

    /** The tilesets of a TMX file's text, their paths made relative to {@code relativeTo} (a folder path). */
    public static List<Tileset> tilesetsOf(String tmxText, String tmxFolder, String relativeTo);

    /** @param level finished ({@link GeneratedLevel#finish}) or not (the export reads the generated data) */
    public static String tmx(GeneratedLevel level, List<Tileset> tilesets, GenParams params);
    public static String tmj(GeneratedLevel level, List<Tileset> tilesets, GenParams params);
}

/** What a save needs to bring a generated level back. */
public final class LevelState {
    public static final SaveCodec<LevelState> CODEC;

    /** A state for a level just generated with these parameters (null = none). */
    public static LevelState of(GeneratedLevel level, GenParams params);

    public String source(); public long seed(); public long attemptSeed(); public long fingerprint();
    public GenParams params();                   // a copy
    public LevelChanges changes();               // the live record; the game adds to it
    public LevelState keepSnapshot(GeneratedLevel level);   // stores the level as generated (call before changes)
    public boolean hasSnapshot();
}

/** Changes made in play, by layer cell and by generated object ID. */
public final class LevelChanges {
    public void setTile(String layer, int x, int y, int gid);   // gid 0 clears the cell
    public void removeObject(String genId);
    public void moveObject(String genId, float x, float y);     // cells, as placed (y up)
    public void setProperty(String genId, String key, String value);
    public void setProperty(String genId, String key, int value);
    public void setProperty(String genId, String key, float value);
    public void setProperty(String genId, String key, boolean value);
    public String addObject(String type, String layer, float x, float y);   // returns "+<k>"
    public boolean isEmpty();
    public int size();                           // recorded changes (for the demo and tests)
    /** Applies the changes to a generated level's data (before {@link GeneratedLevel#finish}). */
    public void applyTo(GeneratedLevel level);
}

/** The result of {@link LevelGenerator#restore}. */
public final class LevelRestore {
    public enum Outcome { EXACT, SNAPSHOT, DATA_CHANGED }
    public GeneratedLevel level();
    public Outcome outcome();
    public String message();                     // one line for the log or the player
}

/** Generated object IDs and the entities MapSpawner made from them. */
public final class LevelEntities {
    /** @param spawned what {@code MapSpawner.spawn(world, level.map())} returned */
    public static LevelEntities of(GeneratedLevel level, IntArray spawned);
    public int entity(String genId);             // -1 when not spawned (removed, or no prefab)
    public String genId(int entity);             // null when not from this level
}

// LevelGenerator (root package), addition
public LevelRestore restore(LevelState state);

// GeneratedLevel (root package), additions
public String sourceId();                        // the graph or pipeline ID (pipeline() keeps its F-040 meaning)
public long attemptSeed();                       // exists today package-private; becomes public
```

`ember-core` `MapSpawner`: `genId` joins the reserved object properties (`id`, `x`, `y`, ...), so maps that carry it
spawn as before. Internal: the package-private root-package class `LevelState` (F-072's evaluator state) is renamed
`WorkState` (decision 1A), so the public name is free.

## Data model
`LevelState` in `SaveData` (`LevelState.CODEC`):

| Key | Type | Meaning |
| --- | --- | --- |
| `v` | int | format version, 1 |
| `source` | string | graph or pipeline asset ID |
| `seed`, `attempt`, `fingerprint` | string | 16 hex digits each (`SaveData` has no long) |
| `depth`, `difficulty` | int, float | `GenParams` |
| `params` | child | parameter name to string value |
| `tiles` | string | `layer:x,y=gid;...` (layer names escaped), in recording order, one entry per cell |
| `objects` | list of child | `{id, op: remove/move/set/add, x, y, key, value, valueType, type, layer}` |
| `snapshot` | child, optional | `w`, `h`, `kinds` (names), `grid` (run-length `count*value,...`), `marks` (`name:x,y;...`), `layers` (list: `name`, `props` child, `gids` run-length), `objects` (list: `genId`, `type`, `layer`, `name`, `x`, `y`, `props` child) |

A 56 x 40 dungeon with 20 changes saves in about 1 KB; its snapshot adds about 2 to 4 KB.

Export: TMX as `TmxWriter` writes today (CSV layers, object groups) with `<tileset firstgid source>` references
instead of embedded tilesets, map `<properties>` as listed in scope 1, objects with `class="<type>"` and a `genId`
property. TMJ: the same content in Tiled's JSON format (`"tilesets": [{"firstgid", "source"}]`).

## Dependencies
`kit-procgen` → `ember-core` only (rule 6). `SaveData`/`SaveCodec` (`ember.save`), `IntArray` (libGDX). The editor
test reads `MapDocument` (package-private) from the editor's own test sources. No new library.

## Lifecycle/resource ownership
- `LevelState` and `LevelChanges` are plain data the game owns; `LevelEntities` holds int maps only (no world).
- `LevelRestore.level()` is a `GeneratedLevel` the caller finishes and disposes, as with `generate`.
- `LevelExport` returns strings; the caller writes files (rule 11).

## Error handling
- `restore`: unknown source → `ProcgenDataException`; a parameter value now invalid (a changed declaration) →
  `ProcgenDataException`; the regenerated attempt failing its checks (data changed) counts as a fingerprint mismatch.
- `LevelState.CODEC.read`: a missing or newer `v`, or malformed tile or snapshot text → `IllegalArgumentException`
  naming the key (the game's save loader reports it as a corrupt slot, F-013).
- `applyTo`: a change for a layer or `genId` the level does not have is skipped and logged once per change (a changed
  room set without a snapshot never reaches here; with a snapshot the IDs are the snapshot's).
- `tilesetsOf`: a tileset without `source` (embedded) → `IllegalArgumentException` ("embed nothing: the export refers
  to TSX files").

## Performance considerations
- Restore costs one attempt plus applying the changes (no failed attempts): the demo's dungeon about 0.1 ms on
  desktop; measured on the emulator in I-1411 with the save size.
- Snapshot encode and decode: run-length text, about 1 ms for 128 x 128 with three layers on desktop (measured).
- No allocation per cell beyond the encoded strings.

## Worked example
```java
// generate and play
GenParams params = new GenParams();
GeneratedLevel level = generator.generate("levelgen/dungeon", seed, params);
LevelState state = LevelState.of(level, params).keepSnapshot(level);
level.finish(ppu);
IntArray spawned = new MapSpawner(prefabs).spawn(world, level.map());
LevelEntities ids = LevelEntities.of(level, spawned);
// a coin picked up, a chest opened, a wall dug
state.changes().removeObject(ids.genId(coinEntity));
state.changes().setProperty(ids.genId(chestEntity), "Chest.open", true);
state.changes().setTile("walls", 12, 7, 0);
save.put("level", state, LevelState.CODEC);

// continue
LevelState saved = save.get("level", LevelState.CODEC, null);
LevelRestore r = generator.restore(saved);
if (r.outcome() == LevelRestore.Outcome.DATA_CHANGED) {
    hud.toast(r.message());
}
GeneratedLevel again = r.level();   // changes applied unless DATA_CHANGED
again.finish(ppu);
```

## Acceptance criteria
1. An exported TMX of each `demo-level-saves` graph and of the four `demo-procgen` pipelines (seed 7F3A21C9) refers to
   the project's TSX files, passes the editor's round-trip gate (`MapDocument.check()`), loads with libGDX's
   `TmxMapLoader` with the same tiles and objects as the built map, and carries the source, seed, attempt seed,
   checksum and parameters in its map properties; the TMJ export holds the same content.
2. `LevelState` written with `CODEC` and read back is equal (source, seeds, fingerprint, parameters, every change,
   snapshot).
3. Restore of an unchanged level gives `EXACT` and the same checksum as the level after the same changes were applied
   directly, for 200 seeds of each demo graph and with 20 random changes each; no failed attempt is rerun (attempts
   1).
4. With the room set changed after the save: with a snapshot `SNAPSHOT` and the saved level (snapshot checksum plus
   the changes) exactly; without one `DATA_CHANGED` with no changes applied and a message.
5. A save, a separate JVM process and a restore give the same level and changes (separate-process test).
6. `LevelEntities` maps every spawned generated object to its entity and back; removed objects are not spawned after
   restore; changed properties reach the components through `MapSpawner`.
7. Maps with a `genId` object property spawn as before (MapSpawner test); `kit-procgen` still depends only on
   `ember-core`; no reflection; the demo's Android release build runs and restores a save on the API 23 emulator with
   the desktop checksum.

## Tests
- Unit (`kit-procgen`): export text (tilesets, properties, layers, objects, TMJ); `tilesetsOf` with relative paths;
  `LevelChanges` (replacement, removal of an added object, every value type); codec round trip; snapshot encode and
  decode; restore outcomes on hand-built graphs with a changed asset; `LevelEntities`.
- `ember-core`: `MapSpawner` ignores `genId`.
- Editor (`tools/editor` tests): exported TMX and TMJ pass `MapDocument.check()`.
- Demo (`demo-level-saves` core): 200-seed restore sweep with random changes (criterion 3), changed room set with and
  without a snapshot (criterion 4), separate-process save and restore (criterion 5), stored checksums, architecture.
- Emulator: the demo restores a save written on the emulator with the desktop checksum (logcat, intent extras as in
  F-072).
- Manual (developer; not run by the agent): play the demo, save, quit, continue; open an exported TMX in Tiled.

## Risks/open questions
- Changed parameter declarations (a new `min`) can make an old save's values invalid: `restore` throws with the
  parameter's name; games catch it like a corrupt slot. Documented.
- The fingerprint is the level's checksum, so a change that does not alter this seed's level (a room never picked)
  restores `EXACT`: intended, the saved level is the same.
- Very large snapshots (256 x 256 worlds) are measured in F-078.

## Decisions (standing approval 2026-12-09: the recommended option of each)
1. **Public name:** **1A** `state.LevelState` as planned, the internal evaluator class renamed `WorkState` / 1B a
   different public name (`LevelSave`).
2. **Fingerprint:** **2A** the generated level's checksum (exact: any data change that alters this level shows,
   nothing else does; no need to know which files a step read) / 2B a hash of the generator files and every asset
   they read (needs tracking asset reads; flags changes that do not alter the level).
3. **Data changed, no snapshot:** **3A** return a fresh level of the same seed with outcome `DATA_CHANGED` and no
   changes applied, so the game decides / 3B throw / 3C apply the changes anyway (could leave walls dug in the wrong
   place).
4. **Snapshot:** **4A** optional, the game calls `keepSnapshot` / 4B always (bigger saves).
5. **`genId` on spawned objects:** **5A** `MapBuilder` writes a `genId` property and `MapSpawner` reserves it (one
   word in `ember-core`, maps without it unchanged); `LevelEntities` pairs them by spawn order / 5B no property,
   pairing by order only (breaks when a game spawns some objects itself) / 5C a `GenId` component (a component in a
   kit that every prefab would need).
6. **Export input:** **6A** the caller passes the tilesets (`Tileset` records; `tilesetsOf` parses them from the tile
   source map's text) so the kit reads no files / 6B the kit reads the tile source map through `Assets` (no TSX paths
   there: libGDX resolves them away).
7. **Feature demo:** **7A** a new `demo-level-saves` with a walking hero / 7B tests only.

## Tasks
- **I-1410** `kit-procgen` package `state`: `LevelExport` (TMX, TMJ, `tilesetsOf`), `LevelState` with `CODEC`,
  `LevelChanges`, `LevelSnapshot`, `LevelRestore`, `LevelEntities`; `LevelGenerator.restore`; `GeneratedLevel`
  `sourceId()` and public `attemptSeed()`; `MapBuilder` writes `genId`; `MapSpawner` reserves `genId`; internal
  rename to `WorkState`; unit tests, the MapSpawner test and the editor round-trip test.
- **I-1411** Feature demo `demo-level-saves` (hero, coins, chests, digging; Save, Quit, Continue; Export TMX on
  desktop dev runs; changed-room-set toggle), restore sweeps, changed-data tests, separate-process test, stored
  checksums, emulator restore; guide `06-procgen.md` section "Saving and exporting levels"; wiki page
  Procedural-Levels.

## Implementation notes (I-1410, 2026-12-09)
Differences from the sketch above, each kept small:
- **`type=` instead of `class`.** Exported objects carry `type="..."` (Tiled 1.10+). `MapSpawner` rejects the Tiled
  1.9 `class` attribute (`MapSpawnerTest.tiled19ClassAttributesAreRejected`), so `type` is the only choice.
- **No `TmxWriter` in `build`.** `LevelExport` writes TMX and TMJ itself; the existing `toTmx` is unchanged.
- **TMJ needs TSJ tilesets.** `LevelExport.tmj` refuses a `.tsx` tileset with a message: the editor's round-trip gate
  (and libGDX's TMJ loader) expect a JSON map to refer to JSON tilesets. TMX is the default export.
- **Existing accessors.** `GeneratedLevel.attemptSeed()` was already public and `pipeline()` already returned the
  graph ID; `sourceId()` was added as the name the state uses, with `tilesId()` and `tileSize()` for the snapshot.
- **Restore.** `LevelGenerator.restore` runs the saved attempt seed with one attempt (`GenerationJob.limitAttempts`,
  package-private) and relabels the result with the original seed and attempt count 1. A saved attempt that now
  fails, or a different checksum, counts as changed data (SNAPSHOT, else DATA_CHANGED with a fresh level of the
  saved seed and the changes not applied).
- **Save text.** Seeds, attempt seeds and fingerprints are 16 hex digits (`SaveData` has no long). Object property
  values keep their type (`s`, `i`, `f`, `b`). Names in the compact `tiles` and `marks` strings escape `\ ; : , =`.
- **`LevelEntities`** pairs IDs with entities in `MapSpawner`'s spawn order (object layers, groups included, layers
  with `spawn = false` skipped, objects with a type), and checks the counts match.
- Tests: `LevelStateTest` (15, kit), `MapSpawnerTest.aGenIdPropertyIsNotAComponentField` (ember-core),
  `GeneratedLevelExportTest` (editor: the TMX and TMJ exports pass `MapDocument.check()`).

## Implementation notes (I-1411, 2026-12-09)
- **Demo `demos/demo-level-saves`:** a 56 x 40 room-graph dungeon (`levelgen/dungeon.graph.json`: rooms, coins off
  the main path, two or three chests with `Chest.gold`, checked). The hero moves a cell per step (`Play`, no physics);
  the vault room's heart is taken like a coin (5 gold). The game logic is in `Play`, without drawing, so the tests
  drive it; the scene changes the map cells and entities in place. Title switches: **Rooms: changed** (the generator
  reads `rooms/dungeon_changed`, other weights and no pillars room) and **Saves keep a snapshot**. Export TMX is a
  `LevelFiles` hook the desktop dev launcher sets (the shared code touches no files, rule 9).
- **Measured:** save 952 bytes, with snapshot 7,250 bytes; restore 0.24 ms on desktop (generate 0.26 ms, 200 seeds);
  API 23 emulator (release): first restore after start 1.8 to 2.8 ms, reading the save included.
- **Emulator:** `--es script save` then `--es script restore` logs generated `f07d270f09140fe5` and restored
  `cac42344d8eb82e7` (EXACT), the stored desktop values; with `--ez changed true` the restore is SNAPSHOT with the same
  checksum. `DATA_CHANGED` was run on desktop only (the scripted save keeps a snapshot).
- **Deviations from the acceptance criteria:**
  - Criterion 1 covers the demo's own graph: the stored export `assets/levels/dungeon_7F3A21C9.tmx` passes the
    editor's round-trip test (`MapDocumentRoundTripTest` checks every demo map) and reads back with the built map's
    tiles and objects. The four `demo-procgen` pipelines are not exported here (existing demos are not edited);
    pipelines and graphs share `LevelExport`. The read-back uses the demo's headless TMX reader, not libGDX's
    `TmxMapLoader` (which needs textures). The TMJ export is checked by the editor test with a TSJ tileset, since the
    demo's tileset is TSX.
  - Criterion 3: the 200-seed sweep restores random changes of every kind (tiles, removals, moves, typed properties,
    added objects), compared by checksum plus every object's ID, layer, position and properties.
