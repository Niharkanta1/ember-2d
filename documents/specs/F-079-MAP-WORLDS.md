# F-079 — Map worlds: Tiled `.world` files, rooms, exits and room transitions

- Status: Implemented 2026-12-09 (I-1470, I-1471, I-1472; written 2026-12-09 under the developer's standing approval
  for Phase I: "go with best recommended options"; decisions 1A–6A below); guide 06 §8c awaits review
- Phase: 6 (level generation framework, ADR-030 amendment 1, decisions 10A and 11A)
- Module / package: `ember-core` package `dev.ember2d.tilemap` (`MapWorld`, `WorldRoom`, `WorldExit`) and one method in
  `dev.ember2d.collision` (`Collision.removeTileGrid`); `kit-common` new package `dev.ember2d.kit.common.world`
  (`RoomRunner`, `RoomTransition`, `WorldProgress`); new feature demo `demos/demo-map-world`
- Depends on: F-009 (tile maps, `MapSpawner`, Tiled conventions), F-006 (collision), F-008 (assets, groups),
  F-010 (scenes, transitions), F-013 (`SaveData`), F-015 (`kit-platformer`, used by the demo only)
- Used by (planned): F-080 (progression checks run on a `MapWorld`; `rooms_world` writes a `.world`), F-081
  (minimaps are built from a `MapWorld`), F-082 (editor World view)
- Tasks: I-1470, I-1471, I-1472
- Decision record: ADR-030 amendment 1 (10A, 11A)

## Goal
A game made of many rooms: each room a Tiled map, laid out in a Tiled `.world` file (made in Tiled's World view, or
by hand, or later by the generator). The player walks off a room's edge into the room next to it (the screen
scrolls), or uses a door to a room anywhere in the world (the screen fades). Only the current room and its neighbours
are loaded. Which rooms the player has visited is saved.

## Scope
1. **`MapWorld`** (`ember.tilemap`): reads Tiled's `.world` JSON (`{"type": "world", "maps": [{"fileName", "x", "y",
   "width", "height"}]}`, pixels, y down as Tiled writes it) through `Assets` (the world file is a `json` asset).
   Each room is a `WorldRoom`: name (the map's file name without extension), map asset ID (the manifest entry whose
   path is the map file, resolved against the world file's folder), position and size in pixels and in world units
   (y up, like the rest of the engine). Rooms may differ in size and need not fill a grid. `MapWorld.builder()` makes a
   world from rooms given in code (generated worlds, tests).
2. **Neighbours and edge exits:** two rooms whose edges touch over a length > 0 are neighbours; each touching segment
   is a `WorldExit` on both rooms (side `LEFT`/`RIGHT`/`UP`/`DOWN`, range along the edge in the room's local world
   units, target room). `world.roomAt(x, y)`, `world.exitAt(room, side, along)`, `world.toLocal(room, worldPoint)`
   and `toWorld` convert positions.
3. **Doors:** an object in a room map with property `exit` (target room name) and optionally `to` (the name of an
   object in the target room where the player arrives; default: the target's object named `arrive`, else its centre)
   and `transition` (`fade` default, `scroll`, `cut`). `MapWorld.doors(room, tileMap)` lists them with their
   rectangles. Door objects are on layers with `spawn = false` or have no `type`, so `MapSpawner` ignores them.
   Unknown target rooms or arrival names are reported when the room is entered (error naming the map and object).
4. **`Collision.removeTileGrid(grid)`:** removes a grid added with `addTileGrid` (rooms swap their collision).
5. **`RoomRunner`** (`kit-common`, package `world`): plays a world in one scene, rooms in their own local coordinates
   (decision 1A):
   - `enter(roomName, x, y)` loads the room (its asset group), builds its `TileMap`, adds its collision grid, spawns
     its objects with `MapSpawner` (the player entity, made once by the game, is kept), sets the camera bounds to the
     room and calls the game's `RoomListener.roomEntered`.
   - Every frame `update(playerX, playerY)` checks whether the player left the room through an edge exit (centre past
     the edge, inside an exit's range) and starts the transition to the neighbour, moving the player into the new
     room's coordinates (same world position) and keeping its velocity; `useDoor()` takes the door the player
     overlaps.
   - **Transitions** (`RoomTransition`): `scroll` (edge exits; game time paused, the camera slides from the old view
     to the new one over `scrollSeconds`, the old room's tiles drawn beside the new one through layer offsets, its
     entities already gone), `fade` (doors; a cover fades out, the room swaps, the cover fades in), `cut`. While a
     transition runs, `RoomRunner.busy()` is true and game time is paused.
   - **Preloading:** the groups of the current room's neighbours and door targets load in the background after a
     room is entered; groups of rooms more than one step away are unloaded (decision 2A: each room map in its own
     asset group, named by the room's map asset ID).
   - Entities spawned from a room are destroyed when it is left; the game keeps entities it marks persistent (tag
     `persistent`) or made itself.
6. **`WorldProgress`** (`kit-common`, package `world`): visited rooms (in order of first visit), the current room and
   the player's local position, with a `SaveCodec` (F-013). `RoomRunner` marks rooms visited on entry.
7. **Feature demo `demo-map-world`:** a small hand-made side-on world (six rooms of two sizes in a `.world`, one door
   pair, one dead end, a room twice as wide that scrolls) with `kit-platformer`'s hero; the HUD lists the current room
   and the visited count; Save, Quit and Continue; a debug line with load times. Maps written by the demo's asset
   script, openable in Tiled's World view.

## Non-goals
- Locks, keys and abilities on exits (F-080), minimaps (F-081), the editor's World view (F-082).
- Generated worlds: `MapWorld.builder()` and `RoomRunner`'s `RoomMaps` hook accept rooms whose maps come from code;
  the generator that lays rooms out and the per-room seeds and level states (`LevelWorld`) come with `rooms_world` in
  F-080 (decision 6A), where they are exercised.
- Tiled world `patterns` (regex-placed maps), infinite maps and isometric worlds: rejected with a message.
- Streaming inside a room, or drawing more than the current room plus the room being scrolled from.
- Keeping room entities alive while away (enemies reset on re-entry, as in most metroidvanias); games persist what
  matters with `WorldFlags` and `MapSpawner` property overrides as today.

## User-facing behaviour
- Tiled: open `maps/castle.world` in Tiled's World view, drag rooms; the game uses the new layout without code
  changes.
- Playing: walking off the right edge of the hall into the tower scrolls the screen in about 0.4 s and the hero
  keeps running; entering the cellar door fades out and in; the HUD shows "Tower — 3 of 6 rooms visited".
- After Save, Quit and Continue, the hero is in the same room at the same place, and the visited rooms are kept.
- A `.world` that names a map missing from the manifest fails at load with the map's path and the world file.

## API sketch
```java
// ember-core, dev.ember2d.tilemap
public final class MapWorld {
    public static MapWorld load(Assets assets, String worldAssetId, float pixelsPerUnit);   // .world through Assets
    public static MapWorld parse(JsonValue world, String worldPath, Assets assets, float pixelsPerUnit);
    public static Builder builder(float pixelsPerUnit);
    public List<WorldRoom> rooms();
    public WorldRoom room(String name);                       // null if unknown
    public WorldRoom roomAt(float worldX, float worldY);      // null outside every room
    public List<WorldExit> exits(WorldRoom room);             // edge exits, in edge order
    public WorldExit exitAt(WorldRoom room, WorldExit.Side side, float along);   // null if the edge is closed there
    public List<WorldRoom> neighbours(WorldRoom room);
    public Vector2 toWorld(WorldRoom room, float localX, float localY, Vector2 out);
    public Vector2 toLocal(WorldRoom room, float worldX, float worldY, Vector2 out);
    public static List<WorldDoor> doors(WorldRoom room, TileMap map);   // objects with an "exit" property
    public static final class Builder { Builder room(String name, String mapAssetId, int x, int y, int w, int h);
        MapWorld build(); }
}
public record WorldRoom(String name, String mapId, int pixelX, int pixelY, int pixelWidth, int pixelHeight,
        float x, float y, float width, float height) { }     // x, y: bottom-left in world units, y up
public record WorldExit(WorldRoom from, Side side, float start, float end, WorldRoom to) {
    public enum Side { LEFT, RIGHT, UP, DOWN }
}
public record WorldDoor(String name, Rectangle area, String target, String arrive, String transition) { }

// ember-core, dev.ember2d.collision
public boolean removeTileGrid(TileGrid grid);   // Collision

// kit-common, dev.ember2d.kit.common.world
public final class RoomRunner {
    public RoomRunner(EngineContext context, World world, Collision collision, MapWorld map, int player,
            RoomListener listener);
    public RoomRunner maps(RoomMaps maps);           // default: TileMap.load(assets, room.mapId(), ppu)
    public RoomRunner scrollSeconds(float s);        // 0.4 default
    public RoomRunner fadeSeconds(float s);          // 0.3 out + 0.3 in default
    public void enter(String room, float localX, float localY);
    public void update(float unscaledDelta);         // call every frame (also while time is paused)
    public boolean useDoor();                        // false if the player overlaps no door
    public boolean busy();
    public WorldRoom room();
    public TileMap map();
    public WorldProgress progress();
    public void dispose();
}
public interface RoomListener { void roomEntered(WorldRoom room, TileMap map); default void roomLeft(WorldRoom r) {} }
public interface RoomMaps { TileMap map(WorldRoom room); }
public final class WorldProgress {
    public static final SaveCodec<WorldProgress> CODEC;
    public List<String> visited(); public boolean visited(String room);
    public String room(); public float x(); public float y();
}
```

## Data model
- `.world` (Tiled 1.10+): `type` must be `world`; `maps[]` with `fileName` (relative to the world file), `x`, `y`,
  `width`, `height` in pixels; `onlyShowAdjacentMaps` ignored; `patterns` rejected.
- Room positions are converted to world units with y up: `x = pixelX / ppu`, `y = -(pixelY + pixelHeight) / ppu`
  (Tiled's y grows down), so the room above another has a larger `y`.
- Edge exit ranges are in the room's local world units (0 at its left or bottom). Touching means equal edge
  coordinates in pixels (no tolerance; Tiled snaps maps to its grid).
- Door object properties: `exit` (string, room name), `to` (string, object name), `transition` (string).
- Save (`WorldProgress.CODEC`): `v` 1, `visited` (names joined by `\n`), `room`, `x`, `y`.

## Dependencies
No new libraries. `ember.tilemap` already depends on `assets` and `collision`; `kit-common` depends on `ember-core`
only. The demo depends on `kit-common` and `kit-platformer`.

## Lifecycle/resource ownership
`RoomRunner` owns the current room's `TileMap`, its `TileMapRenderer` (attached to the game's `SpriteRenderSystem`
through the listener), its collision grid and its spawned entities, and the asset groups it loaded; `dispose()` (scene
exit) removes and unloads them. The old room's map is kept until its scroll ends.

## Error handling
- Malformed `.world`, a map not in the manifest, a missing room, `patterns`: `TileMapException` naming the world file
  and the entry.
- A door to an unknown room or arrival object: `TileMapException` when the room with the door is entered (dev builds
  fail fast; the message names the map and the object).
- An edge with no neighbour is a wall: the player is not moved; the game's collision keeps them in.

## Performance considerations
- Entering a room: building the `TileMap` and spawning, measured in the demo (target under 4 ms for a 40 x 23 room on
  the API 23 emulator); neighbours preload in the background so the swap does not wait for files.
- `update` allocates nothing per frame.

## Worked example
```java
MapWorld map = MapWorld.load(context.assets(), "world.castle", ppu);
RoomRunner rooms = new RoomRunner(context, world, collision, map, player, (room, tiles) -> {
    new TileMapRenderer(tiles, context.renderer(), context.time()).attachTo(sprites);
    hud.setRoom(room.name());
});
WorldProgress saved = save.get("world", WorldProgress.CODEC, null);
rooms.enter(saved != null ? saved.room() : "hall", saved != null ? saved.x() : 3f, saved != null ? saved.y() : 2f);
// every frame
Transform t = world.get(player, Transform.class);
rooms.update(context.time().unscaledDelta());
if (input.justPressed("up")) rooms.useDoor();
```

## Acceptance criteria
1. `MapWorld` reads the demo's `.world` and a Tiled-written fixture: rooms, sizes, world positions (y up), neighbours
   and edge exits (partial overlaps, rooms of different sizes, corners that only touch at a point are not exits).
2. Malformed worlds and missing maps fail with the file and entry named.
3. Leaving through an edge exit moves the player into the neighbour at the same world position; leaving where the edge
   is closed does not; doors take the player to the named arrival object; unknown targets fail with the object named.
4. Only the current room's collision grid is active after a change (`removeTileGrid`); entities spawned from the old
   room are destroyed, persistent ones kept.
5. Asset groups: the neighbours are requested after entry, rooms two steps away unloaded.
6. `WorldProgress` written and read back is equal; Continue puts the player in the saved room and place.
7. The demo runs on desktop and the API 23 emulator (release): a scripted walk through every room logs each room
   entry, the visited count and the entry time; no frame over 33 ms at a room change on the emulator (logged).
8. `ember-core` and `kit-common` dependency rules hold; no reflection; Android-safe APIs only.

## Tests
- `ember-core`: `MapWorldTest` (parse, conversion, neighbours, exits, errors, builder, doors from a map),
  `CollisionTest` (remove a grid).
- `kit-common`: `RoomRunnerTest` headless (a three-room world built with the builder and small maps in code: edge
  change, closed edge, door, entity cleanup, groups requested and unloaded, transition timing with paused time),
  `WorldProgressTest`.
- Demo: the stored `.world` parses; every door's target and arrival exist; a scripted walk visits all rooms headless;
  architecture.
- Emulator: `adb shell am start ... --ez walk true` logs the scripted walk (room entries, times).
- Manual (developer; not run by the agent): play the demo; open `castle.world` in Tiled's World view.

## Risks/open questions
- Scroll transitions draw the old room's tiles only (its sprites are gone): acceptable for the classic look; a full
  two-room scroll would need world coordinates (decision 1B).
- Rooms whose edges touch but whose tiles leave no gap for the player still count as exits: the map's walls decide.
- Very large rooms: entering costs the map build; measured in F-078.

## Decisions (standing approval 2026-12-09: the recommended option of each)
1. **Coordinates:** **1A** each room in its own local coordinates, swapped on exit / 1B world coordinates with
   offset collision grids and renderers (engine changes in collision and rendering).
2. **Loading:** **2A** one asset group per room map (named by its map asset ID), neighbours preloaded / 2B all rooms
   loaded with the scene.
3. **Doors:** **3A** door objects with an `exit` property, used by the game (`useDoor()`) / 3B automatic on touch.
4. **Transitions:** **4A** scroll for edges, fade for doors, `transition` property to override / 4B fade only.
5. **Saves:** **5A** `WorldProgress` (visited rooms, current room, local position) / 5B the game's own keys.
6. **Generated worlds:** **6A** builder and `RoomMaps` hook now; `LevelWorld` (per-room seeds and level states) with
   `rooms_world` in F-080 / 6B `LevelWorld` here without a generator to test it with.

## Tasks
- **I-1470** `ember-core`: `MapWorld`, `WorldRoom`, `WorldExit`, `WorldDoor`, `Collision.removeTileGrid`; tests.
- **I-1471** `kit-common` package `world`: `RoomRunner`, `RoomTransition`, `RoomListener`, `RoomMaps`,
  `WorldProgress`; headless tests.
- **I-1472** Feature demo `demo-map-world` (six rooms, doors, scroll and fade, save and continue, scripted walk),
  emulator run, guide section (chapter `06-procgen.md` "Map worlds"), wiki.

## Implementation notes (I-1470 to I-1472, 2026-12-09)
- `ember-core`: `MapWorld`, `WorldRoom`, `WorldExit`, `WorldDoor` in `dev.ember2d.tilemap`; `Collision.removeTileGrid`.
  `MapWorldTest` (7) and `CollisionTest.aRemovedGridNoLongerBlocks`.
- `kit-common` `dev.ember2d.kit.common.world`: `RoomRunner`, `RoomListener`, `RoomMaps`, `RoomTransition`,
  `WorldProgress` as sketched, plus small additions found necessary: `RoomSpawner` (what spawns a room's objects;
  the `EngineContext` constructor uses `MapSpawner`, the parts constructor spawns nothing unless one is set),
  `camera(CameraRig, CameraFollow)` (bounds per room, the camera slide during scrolls; without a camera, scrolls
  cut), `manageGroups(boolean)`, `collisionLayer(int)`, `doorAtPlayer()`, `doors()`, `spawned()`, `cover()` (the
  fade's opacity, drawn by the game), `restore(WorldProgress)` and `loadedGroups()`. `RoomListener.roomLeft` also gets
  the map, so the game can detach its renderer. `RoomRunnerTest` (11), `WorldProgressTest` (3).
- Deviation: a door's arrival object (`to`) is checked when the door is used, not when the room with the door is
  entered, because the target map may still be loading at that point. Unknown target rooms and unknown transition
  names are still reported on entry.
- Arrival point: the bottom centre of the named rectangle (a point object: the point). Without `to`, an object named
  `arrive`, else the room's centre.
- Edge exits use the player's `Transform` position (the feet in kit-platformer prefabs).
- Demo `demo-map-world`: assets from `assets-src/demo-map-world/make_assets.py`; `WorldDataTest` (4: rooms, exits,
  doors, wall gaps only at exits), `WalkTest` (the scripted walk headless, with save and continue), architecture (6).
- Emulator (API 23, release, scripted walk, fresh boot): 6 of 6 rooms, 8 entries, each room change 0.09 to 0.68 ms,
  longest frame after any change 19.1 ms (criterion 7 met). On an emulator that had run for a long time, ordinary
  frames were about 31 ms and frames after a change reached 47 ms; recorded in the guide.
