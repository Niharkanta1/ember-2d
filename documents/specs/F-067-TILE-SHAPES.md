# F-067 — Per-Tile Collision, Occlusion and Navigation Shapes

- Status: Implemented (approved 2026-12-07; runtime slices 1 and 2 and the feature demo `demo-tile-shapes` done 2026-12-07; editor slice 3 done 2026-12-08)
- Phase: 7 (runtime slices land in `ember-core` and `ember-box2d`; the editor slice is part of editor Phase E)
- Module / package: `ember-core` package `dev.ember2d.tilemap` (shape data, nav grid) and `dev.ember2d.light`
  (occluder adapter); `ember-box2d` package `dev.ember2d.box2d` (static fixtures); `tools/editor` package
  `dev.ember2d.editor.map` (shape tool and overlay)
- Depends on: F-009 (Tiled maps, `TileMap`), F-006 (kinematic collision, `TileGrid`), F-006B (Box2D,
  `Box2dSystem.addTileGrid`), F-031 (lighting, `OccluderIndex`, `Occluders`), F-038 (`PathPlanner` in
  `kit-topdown`), F-056 (map canvas, tileset palette, round-trip gate)
- Tasks: I-1356 (in three slices, see "Tests")

## Goal
Let a tile carry **partial shapes**, not just "the whole cell is solid": a slope, a half block, a thin pillar,
a rounded rock, a ledge that only blocks part of the cell. Each shape says what it is for:

- **collision**: physics bodies collide with it;
- **occluder**: it casts 2D light shadows;
- **nav**: AI path finding treats the area as blocked.

Shapes are drawn once per tile in the tileset, and every placed copy of that tile gets them, turned and
mirrored with the cell's flip flags. This matches how Godot 4 attaches physics, occlusion and navigation
layers to tiles, and how Tiled's Tile Collision Editor stores shapes, so existing tilesets made in Tiled work
without changes.

## Scope
1. **Data (runtime, `ember-core`).** Read the objects Tiled stores inside a `<tile>` element (rectangles,
   polygons, polylines, ellipses; libGDX already loads them into `TiledMapTile.getObjects()`). Tag each one
   with a use: `collision`, `occluder` or `nav`. Place a copy at every cell that uses the tile, in world units,
   with horizontal, vertical and diagonal flips applied. Expose the result as `TileMap.shapes()`.
2. **Occlusion.** `Occluders.fromTileShapes(...)` adds every `occluder` shape to an `OccluderIndex`.
3. **Navigation.** `TileMap.navGrid(subdivisions)` builds a finer `TileGrid`. A sub-cell is blocked when its
   parent cell is solid, or its centre lies inside a `nav` shape (and optionally a `collision` shape).
   `PathPlanner` in `kit-topdown` uses this grid with no change, because it already works with any `TileGrid`.
4. **Box2D.** `Box2dSystem.addTileShapes(...)` creates static fixtures from `collision` shapes:
   - a rectangle becomes a box;
   - a convex polygon with up to 8 vertices becomes a `PolygonShape`;
   - a larger or concave polygon becomes a closed `ChainShape`;
   - a polyline becomes an open chain;
   - a circle (equal axes) becomes a `CircleShape`;
   - an ellipse becomes a closed chain of 12 to 32 segments.
   A `oneWay=true` property on a shape makes it a one-way fixture, as `addTileGrid` already does for cells.
5. **Editor (`tools/editor`).** A **Tile Shapes** mode in the Map tab's tileset palette. Select a tile, then
   draw rectangles, polygons and ellipses on an enlarged view of it, with snapping and a use selector.
   Shapes are saved into the tileset (`.tsx` or embedded) exactly as Tiled writes them. A canvas overlay,
   View › Tile Shapes, shows the shapes of every placed tile, coloured by use.

## Non-goals
- **Kinematic (`Collision`, `Actor`/`Solid`) collision against partial shapes, including slopes.** The kinematic
  engine stays cell-based (`TileGrid`). Slopes for the kinematic engine are a large change of their own
  (open question 1). Games that need partial collision today use Box2D (`ember-box2d`) or object-layer solids.
- A navigation **mesh** (polygon navigation). That needs a new dependency or a large algorithm, so it needs its
  own ADR. The finer grid covers half and quarter tiles.
- Godot-style *walkable* navigation polygons. Here a `nav` shape marks a **blocked** area (open question 3).
- Per-tile shapes on isometric or hexagonal maps (Ember2D renders orthogonal maps only).
- Changing `TileMap.collision()`. A tile with collision shapes and without `solid=true` does not make its cell
  solid in the kinematic grid.
- Moving or animated shapes. Shapes are built once when the map loads; an animated tile uses the shapes of
  the tile id that is placed, not of its current frame.
- Merging shapes across neighbouring tiles into one outline. Box2D seams are handled with chains (see Risks).

## User-facing behaviour

### Authoring in Tiled (works before the editor slice)
1. Open the tileset, select a tile, open **Tile Collision Editor**.
2. Draw a rectangle, polygon or ellipse.
3. Set the object's **Class** to `collision`, `occluder` or `nav`. Alternatively, give it a string property
   `use` with one or more comma-separated values (`collision,occluder`). An object with neither is treated as
   `collision`, because that is what Tiled's editor is named for.
4. Optional: a bool property `oneWay` (collision only), an int property `occluderLayers`, and a string property
   `occluderMode` (`behind` or `full`, as in `Occluders.fromMapObjects`).

### Authoring in the Ember2D editor (editor slice)
1. In a Map tab's tileset palette, switch the palette mode from **Paint** to **Tile Shapes**.
2. Click a tile. It opens enlarged, with existing shapes drawn on top.
3. Tools:
   - Rectangle (`R`), Polygon (`P`: click to add points, Enter or double-click to close), Ellipse (`E`);
   - Select/Move (`V`), which drags vertices or whole shapes; `Delete` removes a shape.
4. Snap: pixel, 1/2 tile, 1/4 tile or 1/8 tile (default pixel).
5. **Use** checkboxes: Collision, Occluder, Nav. Optional fields: One-way, Occluder layers, Occluder mode.
6. Copy shapes / Paste shapes between tiles, and **Full tile** (a whole-cell rectangle) as a quick start.
7. Changes are undoable, mark the tileset dirty, and are saved with the map (embedded tileset) or the `.tsx`
   (external tileset). The F-056 round-trip gate still applies: tilesets the gate cannot round-trip open
   read-only.
8. View › Tile Shapes overlays the shapes on the canvas: collision red, occluder yellow, nav blue.

### Using them in a game
```java
TileMap map = TileMap.load(assets, "maps/cave.tmx", 16f);

// Lighting: shadows from rocks and pillars drawn per tile.
Occluders.fromTileShapes(lighting.occluders(), map.shapes(), 1);

// Box2D: the ground and slopes.
box2d.addTileGrid(map.collision());        // full solid cells, as today
box2d.addTileShapes(map.shapes());         // partial shapes

// AI: a grid four times finer than the tiles; nav and collision shapes block.
TileGrid nav = map.navGrid(4, true);
PathPlanner planner = new PathPlanner(nav);
```

## API sketch
```java
package dev.ember2d.tilemap;

/** What a per-tile shape is for. */
@PublicApi
public enum TileShapeUse { COLLISION, OCCLUDER, NAV }

/** One per-tile shape placed in the world (world units, y up). */
@PublicApi
public final class TileShape {
    public enum Kind { RECTANGLE, POLYGON, POLYLINE, ELLIPSE }

    public Kind kind();
    public boolean has(TileShapeUse use);
    /** Outline as x, y pairs; an ellipse is returned as 12 to 32 points, as {@code Occluders} makes them. */
    public float[] vertices();
    /** Bounds; for ELLIPSE the bounding box of the ellipse. */
    public Rectangle bounds(Rectangle out);
    public boolean closed();                 // false only for POLYLINE
    public boolean oneWay();
    public int occluderLayers();             // -1 when the shape does not set it
    public String occluderMode();            // null when not set
    public int cellX();                      // the cell the shape came from
    public int cellY();
    public String layer();                   // the tile layer
    public MapProperties properties();       // the object's own properties, read-only by convention
}

/** All per-tile shapes of a map, built on first use. */
@PublicApi
public final class TileShapes {
    public int size();
    public int count(TileShapeUse use);
    public TileShape get(int index);
    /** Shapes whose cell is (x, y), on any layer. */
    public void inCell(int x, int y, TileShapeUse use, Array<TileShape> out);
    /** Whether a world point lies inside a closed shape with this use. */
    public boolean contains(float x, float y, TileShapeUse use);
}

public final class TileMap {
    // existing members unchanged
    /** Per-tile shapes of every tile layer, built on first use. */
    public TileShapes shapes();
    /**
     * A grid {@code subdivisions} times finer than the map (1, 2, 4 or 8). A sub-cell is solid when its parent
     * cell is solid in {@link #collision()}, or its centre lies inside a NAV shape, or (when
     * {@code collisionShapesBlock}) inside a COLLISION shape. One-way cells stay walkable.
     */
    public TileGrid navGrid(int subdivisions, boolean collisionShapesBlock);
}
```
```java
package dev.ember2d.light;

public final class Occluders {
    /** Adds every OCCLUDER shape; per-shape occluderLayers and occluderMode override the arguments. */
    public static int fromTileShapes(OccluderIndex index, TileShapes shapes, int layers);
    public static int fromTileShapes(OccluderIndex index, TileShapes shapes, int layers, OccluderMode mode);
}
```
```java
package dev.ember2d.box2d;

public final class Box2dSystem {
    /** Adds every COLLISION shape as a static fixture (one static body); returns the fixture count. */
    public int addTileShapes(TileShapes shapes);
}
```
Editor types (internal, not `@PublicApi`): `TileShapeDocument` (reads and writes the `<objectgroup>` of one
tile in the tileset model, undoable edits), `TileShapeTool` (the enlarged view and tools), and
`TileShapeOverlay` (canvas drawing).

## Data model
The tileset format is Tiled's own. Nothing new is added beyond the class names and properties listed above.
```xml
<tileset version="1.10" name="cave" tilewidth="16" tileheight="16" tilecount="64" columns="8">
  <image source="cave.png" width="128" height="128"/>
  <!-- tile 9: a 45° slope rising to the right; blocks movement, casts a shadow, blocks AI -->
  <tile id="9">
    <objectgroup draworder="index">
      <object id="1" type="collision" x="0" y="16">
        <properties><property name="use" value="collision,occluder,nav"/></properties>
        <polygon points="0,0 16,-16 16,0"/>
      </object>
    </objectgroup>
  </tile>
  <!-- tile 12: a thin pillar in the middle; only light and AI care, the player walks behind it -->
  <tile id="12">
    <objectgroup draworder="index">
      <object id="1" type="occluder" x="6" y="0" width="4" height="16">
        <properties><property name="occluderMode" value="full"/></properties>
      </object>
      <object id="2" type="nav" x="6" y="8" width="4" height="8"/>
    </objectgroup>
  </tile>
  <!-- tile 20: a one-way platform on the top quarter of the cell -->
  <tile id="20">
    <objectgroup draworder="index">
      <object id="1" type="collision" x="0" y="0" width="16" height="4">
        <properties><property name="oneWay" type="bool" value="true"/></properties>
      </object>
    </objectgroup>
  </tile>
</tileset>
```
Rules:
- Tiled 1.9+ writes `class=`; older files write `type=`. Both are read. When `use` is present it wins over the
  class.
- Coordinates are tile pixels with y down from the tile's top-left. They are converted to world units with the
  map's `pixelsPerUnit`, with y flipped, then mirrored for the cell's flips. Tiled's flip order is used:
  diagonal first, then horizontal, then vertical.
- Points, text and tile objects inside a tile's object group are ignored, with one log warning per tileset.
- Unknown class names (anything other than the three uses) are ignored, with one log warning per tileset.

## Dependencies
No new libraries.
- `ember-core` already depends on libGDX's Tiled loader, which reads the per-tile object groups.
- `ember-box2d` depends on `ember-core`, so it can take `TileShapes`.
- `kit-topdown` gains no code; `PathPlanner` takes the finer `TileGrid`.
- `tools/editor` uses the map model from F-056.

Package rules (ARCHITECTURE.md): `light` already uses `tilemap` (`Occluders.fromMapObjects`); `tilemap` already
uses `collision` (`TileGrid`). No new package edge is needed.

## Lifecycle / resource ownership
- `TileShapes` is built lazily by `TileMap.shapes()` and owned by the `TileMap`. It holds no native resources
  and is garbage once the map is unloaded.
- Each `navGrid` call returns a new `TileGrid` that the caller owns. After changing solid cells (doors), the
  game rebuilds it or edits it, then calls `PathPlanner.refresh()`.
- Box2D fixtures belong to the `Box2dSystem`'s world and are freed with it, like `addTileGrid`'s bodies.
- Hot reload: a map reload builds a new `TileMap`. The game re-adds occluders and fixtures, as it does for
  `addTileGrid` and `fromTileGrid` today.

## Error handling
| Case | Result |
| --- | --- |
| Polygon with fewer than 3 points, or a polyline with fewer than 2 | Skipped; one warning naming tileset and tile id |
| Self-intersecting polygon | Kept for occluders and nav; for Box2D it becomes a chain, with a warning |
| Shape outside its tile's bounds | Kept (Tiled allows it); the overlay shows it; no warning |
| `navGrid(subdivisions)` not 1, 2, 4 or 8 | `IllegalArgumentException` |
| `addTileShapes` on a closed system | `IllegalStateException`, like `addTileGrid` |
| Non-orthogonal map | `shapes()` returns an empty set and logs one warning |
| Editor: invalid polygon (under 3 points) when closing | Not saved; the status bar says why |

## Performance considerations
- Building shapes visits each non-empty cell once and copies only the tiles that have objects. For a 200×100
  map with 2,000 shaped tiles, that is about 2,000 small float arrays, done once.
- `TileShapes` keeps a per-cell index (an int array of first-shape offsets), so `inCell` and `contains` do no
  allocation.
- `navGrid(4)` on a 200×100 map makes an 800×400 grid (320,000 cells, the size of `TileGrid`'s arrays).
  A* cost grows with the cell count, so the guide recommends 2 for large maps and 4 for small ones.
- Box2D: one static body; rectangles that share a full edge are not merged. Thousands of shaped tiles are
  fine for static bodies.
- Android: no per-frame cost; no reflection; no new libraries.

## Worked example
A cave with rocks, a 45° slope and thin pillars. The slope tile (id 9 above) is placed 6 times, twice flipped
horizontally to make the slope going down.

- `map.shapes().count(COLLISION) == 6`; the flipped copies' triangles go up to the left.
- `Occluders.fromTileShapes(lighting.occluders(), map.shapes(), 1)` adds 6 triangles from the slopes and 4 rectangles from
  the 4 pillars. A light next to a pillar casts a thin shadow, not a full-cell one.
- `map.navGrid(4, true)`: each pillar cell blocks a 1-wide, 2-tall block of sub-cells, so an enemy walks round
  the pillar instead of round the whole tile.
- In Box2D, a ball rolls down the slope and comes to rest against the full solid cells at its foot.

## Acceptance criteria
1. A Tiled tileset with per-tile rectangles, polygons, polylines and ellipses loads. `TileMap.shapes()`
   returns one placed shape per shaped tile per cell, with world coordinates equal to a hand-computed fixture
   (to within 1e-4).
2. All eight flip combinations (H, V, D) give the vertices Tiled shows for the same cell (fixture made in
   Tiled).
3. Uses are read from `class`, `type` and `use`; untagged objects count as `collision`.
4. `Occluders.fromTileShapes` adds the occluder shapes; per-shape `occluderLayers` and `occluderMode` override
   the arguments.
5. `navGrid(n)` marks exactly the sub-cells whose centres are inside nav shapes (and collision shapes when
   asked), plus all sub-cells of solid cells. `PathPlanner` finds a path through a half-blocked cell that the
   1× grid reports as blocked.
6. `addTileShapes` produces the expected fixture types and counts. A dynamic box dropped on a slope tile
   slides down it in a headless Box2D step test.
7. Editor: drawing, moving and deleting shapes in Tile Shapes mode, with undo and redo. Saving writes an
   object group that Tiled opens and that the runtime parser reads back identically (round-trip test).
8. Editor: View › Tile Shapes draws the overlay for placed and flipped tiles.
9. `./gradlew :ember-android:assembleRelease` still builds; `verifyModuleDependencies` passes.
10. Guide `08-tilesets-and-autotile.md` §3 and the chapters for lighting, Box2D and AI describe the feature
    with these code samples.

## Tests
- **Slice 1, runtime data, occluders, nav grid (ember-core):**
  - `TileShapesTest`: uses, kinds, coordinates, the flip matrix and warnings, with a fixture `.tmx`/`.tsx`
    under test resources;
  - `TileMapNavGridTest`;
  - `OccludersTileShapesTest`;
  - a `kit-topdown` `PathPlannerNavGridTest` that runs the planner on `navGrid(2)`.
- **Slice 2, Box2D (`ember-box2d`):**
  - `Box2dTileShapesTest`: fixture counts and types, one-way, a box sliding down a slope (headless).
- **Slice 3, editor (`tools/editor`):**
  - `TileShapeDocumentTest`: add, move, delete, undo, and lossless write of `<objectgroup>`;
  - an extension of the round-trip gate tests with a shaped tileset;
  - a test that the runtime parser reads back the editor's output.
- **Manual checklist (not automatable, listed in the report):** the overlay's look; how drawing polygons
  feels; a Tiled round trip by eye; a light's shadow from a pillar in a feature demo.
- **Demo:** a new small feature demo (existing demos are not edited), for example
  `demos/feature-tile-shapes`, with a slope, pillars, a light and a chasing enemy.

## Risks / open questions
1. **Kinematic slopes.** Should the kinematic engine (`kit-platformer` and `Collision`) learn slopes from
   these shapes? This is a separate spec, because it changes movement code and the feel of every platformer.
   **Proposed:** no in F-067; write it as its own spec if a game needs it.
2. **Untagged objects default to `collision`.** This matches Tiled's naming, but a tileset made for another
   engine may carry shapes meant for something else. **Alternative:** ignore untagged objects. Decision needed.
3. **Meaning of `nav`.** Here a nav shape is **blocked** area. Godot's navigation polygons are **walkable** area.
   Blocked is simpler on a grid and lets most tiles carry nothing. **Proposed:** blocked; the guide calls this
   out for Godot users.
4. **Box2D seams.** Bodies can catch on the seam between two neighbouring shaped tiles, for example two slope
   tiles in a row. Mitigation in this spec: none beyond chains. Merging collinear edges across cells, or ghost
   vertices, could follow if a demo shows the problem.
5. **Editor slice order.** The editor slice needs F-056's tileset model to write `<tile><objectgroup>`.
   **Proposed:** runtime slices 1 and 2 first (Tiled can author shapes already), editor slice 3 after I-1361.
6. **Animated tiles.** The shapes of the placed tile id are used for every frame. If frames need different
   shapes, that is out of scope.

## Implementation notes (slices 1 and 2, 2026-12-07)
- The libGDX map loader reads only the object `type` attribute. Tiled 1.9's `class=` on tile objects is
  not visible, so such files need the `use` property (Tiled 1.10+ writes `type`).
- libGDX rejects polygons with fewer than 3 points and polylines with fewer than 2 when loading, so those
  error rows cannot happen. Zero-size rectangles and ellipses are skipped with a warning instead.
- `TileMap` already refuses non-orthogonal maps, so `shapes()` never sees one.
- Ellipses use 12 to 32 points, rounded down to a multiple of 4, so the bounds are exact.
- Warnings are grouped per reason per map, listing the tile gids.
- Feature demo `demos/demo-tile-shapes` (made with `newGame`): one room of shaped tiles, Box2D crates, a lamp on a 4x nav grid (6-pixel pillars, so a sub-cell centre falls inside them), occluder shapes; `RoomTest` runs it headless. Stacked per-tile occluders shade each other's faces (shapes are not merged, as risk 4).

## Implementation notes (slice 3, editor, 2026-12-08)
- Types as sketched: `TileShapeDocument` (read and write one tile's object group in TSX, embedded TMX and
  TMJ tilesets), `TileShapeTool` (the enlarged tile, tools, snapping, uses and options; editing logic in tile
  pixels without ImGui) and `TileShapeOverlay` (placed shapes with the cell's flips, for the canvas).
- **Palette mode.** The Tileset palette has **Paint** / **Tile Shapes** radio buttons. In Tile Shapes mode a
  click opens the tile, the palette outlines every tile's shapes, and the tool keys (`R`, `P`, `E`, `V`,
  `Delete`, `Enter`, `Esc`, `Ctrl+C`, `Ctrl+V`) go to the shape tool instead of the map tools.
- **Overlay.** View › Tile Shapes (in the main View menu while a Map tab is active) and a **Tile Shapes**
  checkbox in the Map tab's toolbar. Hidden layers are left out; each layer uses its own parallax shift.
- **Writing.** Objects are matched by id. Unchanged objects are left byte for byte; changed ones are updated
  in place, keeping their other attributes and properties. A new shape gets the next free id in the tile.
  The first use goes into `type` (or `class`, if the object already uses `class`). A `use` property lists
  the uses when there is more than one, when the object uses `class`, or when it already had one.
  An emptied object group, and then an emptied `<tile>`, are removed.
- **Not edited:** point, text and tile objects are listed and kept, not edited. Turned (rotated) shapes can
  be moved but have no handles. Shapes of an unknown class are listed as ignored.
- **Errors.** Closing a polygon with fewer than 3 points, or a zero-size rectangle or ellipse, saves nothing
  and the tool says why. A shape needs at least one use.
- **TMJ.** Saving a TMJ map re-lays out its `data` arrays (existing F-056 writer behaviour); values are
  unchanged.
- **Demo games** follow the F-045 amendment: shapes can be edited and tried, never saved.
- **Tests:** `TileShapeDocumentTest` (9 tests):
  - reading as the runtime does;
  - a no-op write changes no byte;
  - the tool's add, move, reshape and delete with undo and redo, and the exact TSX text;
  - polygon closing, the 3-point error and snapping;
  - uses and options as written;
  - embedded TMX and TMJ tilesets, passing the round-trip gate;
  - the runtime reading the editor's output in all 8 flips;
  - the overlay against `TileMap.shapes()` on `shapes.tmx` (all 8 flips, a turned rectangle, a polyline,
    an ellipse);
  - number formatting.
