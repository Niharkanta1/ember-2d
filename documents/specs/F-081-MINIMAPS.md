# F-081 — Minimaps: room-cell and tile maps, exploration state, corner minimap and full map

- Status: Implemented 2026-12-11 (I-1485, I-1486; spec written 2026-12-09 under the developer's standing approval
  for Phase I: "go with best recommended options", decisions 1A–6A below); spec and guide 06 §8d await review
- Phase: 6 (level generation framework, ADR-030 amendment 1, decisions 13A and 14A)
- Module / package: `kit-common`, new package `dev.ember2d.kit.common.minimap`; new feature demo `demos/demo-minimap`
- Depends on: F-009 (`TileMap`), F-079 (`MapWorld`, `RoomRunner`, `WorldProgress`), F-013 (`SaveData`, `SaveCodec`),
  F-017/F-062 (Scene2D UI, skins), F-063 (input: actions for the full map)
- Used by (planned): F-080 (the demo shows locked doors and keys on the map), F-082 (the editor's World view shows
  the same minimap through this code)
- Tasks: I-1485, I-1486
- Decision record: ADR-030 amendment 1 (13A, 14A)

## Goal
Players see where they are and where they have been: a small map in a corner of the screen and a full map screen
with pan, zoom and a legend. Two styles: **room cells** (a metroidvania map: one cell per screen-sized area, walls,
doors and icons, rooms unseen, seen or visited) and **tiles** (a top-down or cave map: one dot per tile or block of
tiles, revealed as the player explores). Exploration is saved with the game. The same code works for hand-made and
generated maps and worlds.

## Scope
1. **Map data** (`MinimapData`), built once per map or world, no rendering:
   - **From a `MapWorld`** (room cells): each room is cut into cells of a fixed size in world units (default: the
     game's virtual screen, `cellWidth`, `cellHeight`); each cell knows its room, its walls (a side with no exit and
     no neighbouring cell of the same room) and doors (an edge exit or a door object on that side). Rooms carry
     icons from their map properties (`mapIcon`: `save`, `boss`, `shop`, `exit` or any name the game styles) and
     from objects on `markers` layers with a `mapIcon` property (shown in the cell that holds them).
   - **From a `TileMap`** (tiles): one dot per block of `block x block` tiles (default 1); the dot's colour comes
     from the first non-empty tile from the top layer down: the tile property `mapColor` (`#RRGGBB`), otherwise solid
     tiles (collision) as walls, other tiles as floor; empty blocks are not drawn. Icons from `markers` objects with
     `mapIcon`.
   - **From a generated level** (tiles): the same from its `GeneratedLevel`'s grid by cell kind (`mapColor` per kind
     in the game's `MinimapStyle`), for levels without tile art (F-040 graphs before painting).
2. **Exploration** (`Exploration`): per room cell `UNSEEN`, `SEEN` (shown, not entered: neighbours of visited cells,
   or revealed by an item), `VISITED`; per tile block revealed or not, revealed in a radius around the player
   (`revealRadius` tiles, default 6) as it moves. `reveal(area)` for map items. `SaveCodec` (`Exploration.CODEC`):
   visited and seen cells as run-length bit strings per room or map, so a 64 x 64 tile map costs at most 1 KB.
3. **Widgets** (Scene2D, drawn with the UI batch, no per-frame allocation):
   - `MinimapWidget`: a corner minimap centred on the player (or on the room cell), fixed scale, clipped to its box,
     the player as an arrow or dot, icons, optional frame from the skin.
   - `FullMapView`: a full-screen panel: pan (drag, arrow keys, gamepad stick), zoom (wheel, pinch, shoulder
     buttons) between fitted and 4 x, the player, icons, a legend (icon and name per style entry), optional custom
     markers placed by the player (tap or confirm; up to 16; saved in `Exploration`).
   - `MinimapStyle`: colours (unseen hidden, seen dim, visited full; walls, doors, floor, player, background), the
     icon regions (atlas region IDs by icon name), cell size and line widths in UI pixels; a default style made of
     plain shapes so a game needs no art.
4. **Feature demo `demo-minimap`**: the F-079 world from `demo-map-world`'s asset script (copied, not shared) with a
   corner minimap and a full map on M (Select on gamepads, a button on phones), and a second scene with a top-down
   cave map from a level graph in the tile style; exploration saved and restored.

## Non-goals
- Fog of war on the game view itself (F-030 vision covers what the player sees in the world).
- Drawing the minimap from screenshots or render targets of the level (the data is drawn as shapes and icons).
- Map editing by players beyond custom markers; automatic route lines.
- Isometric maps.

## User-facing behaviour
- Entering a room colours its cells as visited; rooms beside it appear dimmed; the save room shows its icon.
- In a cave, the map reveals the area around the hero as it walks; walls dark, floor light, water blue from the
  tileset's `mapColor`.
- M opens the full map; drag or stick to pan, wheel or pinch to zoom; the legend lists the icons; M or Back closes it.
- After Save, Quit and Continue, the map shows the same explored areas and markers.

## API sketch
```java
// kit-common, dev.ember2d.kit.common.minimap
public final class MinimapData {
    public static MinimapData ofWorld(MapWorld world, float cellWidth, float cellHeight, RoomMaps maps);
    public static MinimapData ofTileMap(TileMap map, int block);
    public static MinimapData ofColours(int[] colours, int columns, int rows, float cellWidth, float cellHeight);
    public Kind kind();                        // ROOM_CELLS or TILES
    public int columns(); public int rows();   // cells or blocks
    public int cellAt(float worldX, float worldY);   // index, or -1
    public int walls(int cell);                // bit mask of sides (room cells)
    public int doors(int cell);
    public String room(int cell);
    public int colour(int cell);               // RGBA8888 (tiles), 0 = nothing
    public List<MapIcon> icons();
}
public record MapIcon(String icon, int cell, float x, float y, String label) { }
public final class Exploration {
    public static final SaveCodec<Exploration> CODEC;
    public Exploration(MinimapData data);
    public void visit(float worldX, float worldY);        // room cells: the cell; tiles: the radius
    public void reveal(Rectangle worldArea);
    public State state(int cell);                          // UNSEEN, SEEN, VISITED
    public List<Marker> markers(); public void addMarker(float x, float y, String icon);
}
public final class MinimapStyle { public static MinimapStyle plain(); ... }
public final class MinimapWidget extends Widget { public MinimapWidget(MinimapData d, Exploration e, MinimapStyle s);
    public void setPlayer(float worldX, float worldY, float angle); }
public final class FullMapView extends Table { public FullMapView(MinimapData d, Exploration e, MinimapStyle s,
    Input input); public void open(); public void close(); public boolean isOpen(); }
```
For `MapWorld` worlds the world positions passed in are world coordinates (`MapWorld.toWorld(room, local)`); the
F-079 `RoomRunner` gives the current room and local position.

## Data model
- Map property `mapIcon` (string) on a room map; object property `mapIcon` on `markers` objects; tile property
  `mapColor` (`#RRGGBB` or `#RRGGBBAA`) in TSX files (documented in the tilesets guide).
- Save (`Exploration.CODEC`): `v` 1, `kind`, `cols`, `rows`, `seen` and `visited` as run-length text of bits
  (`"12*0,3*1,..."`), `markers` list (`x`, `y`, `icon`).

## Dependencies
`kit-common` → `ember-core` only. `ofGrid` would need `kit-procgen` types, which `kit-common` may not use (rule 6):
instead `kit-procgen` gets `MinimapGrids.of(GeneratedLevel, colours)` returning a plain `int[]` colour grid, and
`MinimapData.ofColours(int[] colours, int columns, int rows, float cellWidth, float cellHeight)` takes it
(decision 5A). No new libraries.

## Lifecycle/resource ownership
The data and exploration are plain objects. Widgets use the skin's white region for shapes and atlas regions for
icons (owned by the assets). Nothing to dispose.

## Error handling
- A bad `mapColor` value: a warning naming the tileset and tile, the tile treated as floor.
- An icon with no style entry: drawn as a plain dot, logged once per name.
- A save for a different map size: `IllegalArgumentException` from the codec naming both sizes (the game starts the
  exploration fresh).

## Performance considerations
- Built once: a 6-room world in under 1 ms, a 128 x 128 tile map in under 5 ms on desktop (measured in the demo).
- Drawing: one draw call per visible cell or dot block through the batch; the corner minimap draws at most its box
  (about 30 x 20 cells); measured on the emulator (target: under 1 ms a frame).

## Worked example
```java
MinimapData data = MinimapData.ofWorld(world, 30f, 16.875f, rooms::mapOf);
Exploration explored = save.get("map", Exploration.CODEC, null);
if (explored == null) explored = new Exploration(data);
MinimapWidget mini = new MinimapWidget(data, explored, MinimapStyle.plain());
ui.root().add(mini).size(96, 64).top().right();
// every frame
Vector2 p = world.toWorld(rooms.room(), heroX, heroY, tmp);
explored.visit(p.x, p.y);
mini.setPlayer(p.x, p.y, 0f);
```

## Acceptance criteria
1. Room-cell data of the demo world: cells per room, walls, doors at edge exits and door objects, icons, neighbours
   seen after a visit; tile data of the demo cave: colours from `mapColor`, solid and floor fallback, empty skipped.
2. Exploration round trip through the codec equal; a 64 x 64 map save under 1 KB; a wrong-size save rejected.
3. Widgets draw headless without errors (a recorded batch in tests): the right number of cells for a known
   exploration state; pan and zoom limits; markers.
4. Demo on desktop and the API 23 emulator (release): minimap and full map open and close with keys, touch and the
   gamepad mapping; draw time logged under 1 ms a frame on the emulator.
5. `kit-common` dependency rules hold; no reflection; Android-safe.

## Tests
- `kit-common`: `MinimapDataTest` (world and tile maps built in code), `ExplorationTest` (visit, reveal, radius, codec,
  size check), `MinimapWidgetTest` (drawing into a counting batch, clipping), `FullMapViewTest` (pan and zoom limits,
  markers, input actions).
- `kit-procgen`: `MinimapGridsTest` (colours per kind).
- Demo: data of the stored world and cave, a scripted walk revealing cells, save and restore; architecture.
- Emulator: scripted run logs explored counts and draw time.
- Manual (developer; not run): look of the minimap and full map, legibility on a phone.

## Risks/open questions
- Screen-sized cells assume rooms are multiples of the cell size; other sizes round up (the cell shows the part of the
  room it covers). Documented.
- `mapColor` is a new tile property convention (tilesets guide).

## Decisions (standing approval 2026-12-09: the recommended option of each)
1. **Package:** **1A** `kit-common` `minimap` (ADR-030 13A) / 1B `ember.ui`.
2. **Styles:** **2A** both room cells and tiles (14A) / 2B room cells only.
3. **Drawing:** **3A** shapes and icons through the UI batch / 3B render the level into a texture.
4. **Exploration save:** **4A** run-length bit strings in `SaveData` / 4B a list of visited room names only.
5. **Generated grids:** **5A** `kit-procgen` turns a level into a colour grid, `kit-common` reads colour grids (no
   kit-to-kit dependency) / 5B `kit-common` depends on `kit-procgen`.
6. **Feature demo:** **6A** a new `demo-minimap` with a world and a cave / 6B add the minimap to `demo-map-world`
   (existing demos are not edited).

## Tasks
- **I-1485** `kit-common` package `minimap`: `MinimapData`, `MapIcon`, `Exploration`, `MinimapStyle`,
  `MinimapWidget`, `FullMapView`; `kit-procgen` `MinimapGrids`; tests.
- **I-1486** Feature demo `demo-minimap`, emulator run, guide section (chapter `06-procgen.md` "Minimaps"), the
  `mapColor` convention in the tilesets guide, wiki.

## Implementation notes (I-1485, I-1486, 2026-12-11)
- `kit-common` `dev.ember2d.kit.common.minimap`: `MinimapData`, `MapIcon`, `Exploration`, `MinimapStyle`,
  `MinimapWidget`, `FullMapView`, plus a package-private `MinimapPainter` shared by both widgets. `kit-procgen`:
  `MinimapGrids.of(level, colours)`, `of(grid, kinds, colours)` and `defaults()`.
- Tests: `MinimapDataTest` (5), `ExplorationTest` (6), `DrawingTest` (3: the painter into a recording batch, the
  corner box, the full map's fit, pan, zoom limits, markers and input) in kit-common; `MinimapGridsTest` (1);
  demo `MapDataTest` (3), `CastleWalkTest` (1), `ArchitectureTest` (6).
- Deviations from the API sketch:
  - The save codec is `Exploration.codec(MinimapData)`, not a constant `CODEC`: reading a save needs the map.
  - `setPlayer(x, y)` without an angle: the player is drawn as a dot (no arrow).
  - `MinimapStyle.plain(TextureRegion white)` takes the white region: the pixel skin's `white` is tinted with the
    palette's text colour, so the game passes a plain white region.
  - `FullMapView(data, exploration, style)` takes the input in `update(input, delta)`, not in the constructor; the
    action and axis names are fields (`panAxis` "move", `zoomInAction`, `zoomOutAction`).
  - Room cells are counted from the world's top-left corner (Tiled's layout); rooms off the grid are drawn in the
    cells their bottom-left corner falls in. Door objects become `door` icons rather than door sides of cells.
  - Added: `addIcons(room, map)` (icons for worlds built without maps), `addIcon`, `seeRoom(name)`,
    `revealRadius`, `changes()`, `removeMarker`, `toggleMarker`, `drawnCells()`.
- Demo: `demo-minimap` copies demo-map-world's asset script (crypt and vault moved onto the cell grid, `mapIcon`
  on hall, vault, garden and the tower's chest) and adds a 128 x 128 top-down cave from the level graph
  `levelgen/cave` with a `mapColor` tileset. Measurements are in guide 06 §8d.
