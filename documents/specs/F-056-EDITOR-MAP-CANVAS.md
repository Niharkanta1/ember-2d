# F-056 — Editor Map Canvas (New Maps and Tilesets, Layer Order and Parallax, TMX/TMJ Tile Editing)

- Status: Implemented (approved 2026-12-07, as amended the same day: new maps, new tilesets, layer order
  and parallax; I-1354 done 2026-12-07)
- Phase: 7 (editor Phase E)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-009 (Tiled maps, `TileMap`, `TileMapRenderer`), F-050 (preview renderer),
  F-048 (history pattern). F-054 (asset browser) is not needed: maps open from a Maps list and from
  Scene Settings; the asset browser adds another way in when it lands.
- Tasks: I-1354 (first Phase E slice; moved ahead of F-053 to F-055 on 2026-12-07)

## Change request
- **Motivation:** The Phase E plan asks for "a map canvas for selecting tilesets, painting/erasing,
  selecting regions, managing layers, collision properties and map metadata". It keeps TMX/TMJ as
  the source of truth. And: "If direct Tiled-compatible writing cannot preserve the supported
  format safely, keep Tiled as the editor of record".
- **Requirement change:**
  1. **Map editor document:** opening a map from the Maps list (`File › Open Map`, the game's
     `maps/` folder) or from Scene Settings ("Edit map") opens it in a Map Editor document beside
     the scene.
  2. **Painting tools** on tile layers: brush (one tile or a stamp of tiles), eraser, rectangle
     fill, bucket fill, picker, and rectangle select with copy, cut, paste and delete.
  3. **Tileset palette:** shows the map's tilesets and their tiles, including animated tiles. It
     shows each tile's properties read-only, plus `solid` / `oneWay` as editable checkboxes;
     these are the tile properties F-009 reads (`TileMap.SOLID`, `TileMap.ONE_WAY`).
  4. **Layers panel: order, render layer and parallax** (amended 2026-12-07):
     - visibility and lock (editor only, not saved);
     - add, remove, rename, duplicate tile layers; add and rename group layers;
     - **draw order:** move a layer up or down, drag it to a new place, into or out of a group;
       object and image layers can be moved too (they are kept, not edited);
     - **render layer:** a combo for the `renderLayer` property of a tile, image or group layer
       (F-009: the layer is drawn before the sprites of that render layer). It lists the names
       already used in the map and the game's scenes, plus free text. "Inherited from group"
       is shown when a group sets it;
     - **parallax:** X and Y factors, with presets (1 = moves with the camera, 0.5, 0.25, 0 =
       fixed); offset X/Y; opacity; tint;
     - a **Draw Order** view: the order the game will draw in, as render layer → its map layers
       (Tiled order) → that render layer's sprites, with each layer's parallax. See Risks for the
       sort mode of each render layer.
  8. **New Map** (amended 2026-12-07): `File › New Map…` asks for a name, width and height in
     tiles, tile width and height, and a starting tileset (one of the game's tilesets, or "New
     Tileset from Image…"). It offers a layer preset:
     - *Empty*: one tile layer `ground` (render layer `world`);
     - *Side view*: `sky` (image or tile layer, parallax 0.25, render layer `background`),
       `far` (parallax 0.5, `background`), `ground` (`world`), `front` (`foreground`) and a
       `collision` layer (never drawn, F-009);
     - *Top down*: `floor` (`floor`), `walls` (`world`), `above` (`foreground`), `collision`.
     It writes an orthogonal, finite TMX (CSV encoding, external TSX) under the game's
     `assets/maps/`, that Tiled 1.10–1.11 opens without changes. Saving runs the `assetManifest`
     task (as for new scenes, F-047) so the map gets its `map.<name>` id, and the map opens in a
     Map tab. It passes the round-trip gate by construction (tested).
  9. **New Tileset from Image** (amended 2026-12-07): pick a PNG in the game's assets (or copy
     one in), set tile width and height, margin and spacing; the editor shows the grid over the
     image, the tile count, and warns when the image size does not divide evenly. It writes an
     external TSX beside the image (`<tileset>` with `<image>`, columns and tile count; no Wang
     sets, no per-tile images). Collision flags and animations are then set in the palette.
  5. **Map properties:** size (resize with an anchor), tile size shown read-only, and custom
     properties as a key/value table.
  6. **Round-trip gate:** a map opens for editing only if the editor can write it back unchanged.
     When the map is loaded, it is written in memory without edits and compared with the file.
     - If anything differs except formatting, the map opens read-only with "Edit this map in Tiled
       (it uses features the editor cannot write safely: …)" and an "Open in Tiled" button.
  7. Every change is undoable (bounded history, as in F-048). Painting is deterministic.
- **Affected specifications:** F-009 (no runtime change; the editor writes Tiled's formats), F-054
  (open maps), F-046 (Scene Settings "Edit map").
- **Impacted data and APIs:**
  - The editor writes TMX and TMJ files and external TSX files for tile properties.
  - Every element, attribute and key the editor does not edit is kept unchanged, which is checked
    by the gate.
- **Risks:** this is the largest Phase 7 item. Tiled has many features (infinite maps, chunks,
  Wang sets, templates, compression types). The gate lets the editor support a subset safely.
- **Tests:**
  - `MapDocumentRoundTripTest` over every map in the repository's demos and test fixtures;
  - `TilePaintTest`, `MapHistoryTest`, `TilesetPropertiesTest`;
  - a manual Tiled round trip.
- **Rollout:** editor only. Built-in demo maps are read-only, as for scenes. **Amended 2026-12-08:** they
  are editable but never saved (see the F-045 amendment); maps that fail the round-trip gate stay read-only.

## Goal
Make the common map edits (painting tiles, managing tile layers, collision flags) without leaving
the editor, while Tiled can always open and keep editing the same files.

## Scope
- **`MapDocument`: a lossless model.**
  - **TMX:** a `javax.xml` DOM of the file plus the referenced external TSX DOMs. Tile layer data
    is decoded into an `int[]` of global ids, including the flip bits. On write, only the changed
    `<data>` elements, attributes and properties are replaced, using the encoding and compression
    the layer already has: CSV, base64, or base64 with zlib or gzip.
  - **TMJ:** the libGDX `JsonValue` tree, edited in place in the same way.
- **Supported for editing** (the gate checks these):
  - orthogonal, finite maps;
  - CSV, base64, zlib and gzip layer encodings (zstd is read-only);
  - embedded and external tilesets;
  - group layers (their tile layers can be edited);
  - object, image and group layers are shown and kept, but not edited.
- **Read-only, with a reason shown:** infinite maps (chunks), isometric, staggered and hexagonal
  maps, zstd compression, and unknown elements in a layer's `<data>`.
- **New maps and tilesets** (`NewMap`, `NewTileset`): pure writers producing TMX and TSX text from
  small records. Fixed attribute order and Tiled's own element order; `version="1.10"`,
  `tiledversion` left out. A new map is checked by loading it through the runtime `TileMap`
  loader (headless) and through `MapDocument.check()` in tests.
- **Layer order, render layer and parallax** (`LayerOps`):
  - Moves are DOM moves of the layer element (TMX) or array moves (TMJ), including into and out
    of `<group>`. Layer ids are kept; `nextlayerid` is updated when a layer is added.
  - `renderLayer` is a string property on the layer element; setting it to the inherited value
    removes it. `parallaxx` / `parallaxy` / `offsetx` / `offsety` / `opacity` / `tintcolor` are
    written as Tiled attributes, and removed when they equal Tiled's default (1, 0, 1, none), as
    Tiled does.
  - **Draw Order view** (`DrawOrder.of(map, renderLayerNames)`): a pure function that lists, per
    render layer in the given order, the map layers F-009 draws on it (resolving group
    inheritance, skipping the `collision` layer and hidden layers), so the view and the runtime
    cannot disagree. The render layer order is the one F-050 uses: the map's own names in Tiled
    order, then `world`, then names only sprites use (see Risks).
  - The canvas shows parallax exactly as the Scene View does (F-050 `ParallaxMatch`): panning
    the map moves `far` at half speed. A "Parallax off" toggle draws every layer at factor 1 for
    painting; painting always hits the cell under the cursor in the layer's own (parallax)
    space.
- **Canvas:**
  - Rendering reuses the F-050 renderer with the real `TileMapRenderer`, so parallax, opacity,
    offsets and tile animation match the game.
  - Overlays: a grid, the current tool's preview, the selection, and collision tiles tinted.
- **Tools:** brush (B), eraser (E), rectangle (R), bucket (G), picker (I or Alt+click), select (M).
  - `X` and `Y` flip the brush horizontally and vertically, and `Z` rotates it.
  - Copy, cut, paste and delete act on the selection, on the current layer.
- **History:**
  - `MapHistory` stores tile changes per stroke as compact diffs (layer, index, old gid, new gid).
    Layer and property changes are stored as before/after snapshots of the small element.
  - At most 100 steps, and one stroke is one step.
- **Save:**
  - Atomic writes of the map and every changed TSX.
  - After saving, the running game (F-047) hot-reloads the map, as when Tiled saves it.
- **Open in Tiled:** starts the `tiled` executable found on `PATH`, or the configured path in the
  workspace settings.

## Non-goals
- No object editing (placing, moving or editing Tiled objects). Scene entities (F-045) and Tiled
  stay the tools for that. See open questions.
- No Wang set editing (F-057 covers rule setup). No infinite-map support. Tilesets are single
  images on a grid; image-collection tilesets are kept but not created.
- No change to the runtime: render layers and their sort modes (none, z, y-sort) stay set by the
  game's code (`renderer.setLayers`); see Risks for a data option.
- No new map format.

## User-facing behaviour
- **Opening `map.main` of a generated game:** a Map tab opens with the tile layers listed. Pick a
  grass tile, paint a row, `Ctrl+Z` removes the row, `Ctrl+S` saves. Opening the file in Tiled
  shows the same row, and Tiled reports no changes beyond it.
- **A map with an infinite layer:** "Read-only: infinite maps are not supported by the editor.
  Open in Tiled". The view still renders and pans.
- **Collision:** ticking `solid` on a tile in the palette updates the TSX. The canvas tints
  those tiles, and the game treats them as solid after reload.
- **New side-view map:** `File › New Map…`, 60×20 tiles of 16×16, tileset `tiles.tsx`, preset
  *Side view*. A Map tab opens with sky, far, ground, front and collision. Painting hills on
  `far` and panning shows them moving at half speed; the Draw Order view lists
  `background: sky, far` → `world: ground, (sprites)` → `foreground: front`.
- **Moving a layer:** dragging `front` above `ground` but keeping render layer `world` draws it
  before the world's sprites, so the player walks in front of it; setting its render layer to
  `foreground` puts it back in front of the player. The Draw Order view updates at once.

## API sketch
```java
// tools/editor (package-private)
final class MapDocument {
    static MapDocument load(Path mapFile) throws IOException;        // TMX or TMJ (+ TSX)
    RoundTrip check();                                               // write unchanged, compare
    List<TileLayerRef> tileLayers();
    int gid(TileLayerRef layer, int x, int y);
    MapDocument.Change setTiles(TileLayerRef layer, int[] indices, int[] gids);   // returns the diff
    void apply(Change change, boolean undo);
    Map<Path, byte[]> write();                                       // map + changed TSX files
}
record RoundTrip(boolean safe, List<String> reasons) { }
record TileLayerRef(String path, int width, int height) { }        // e.g. "ground" or "bg/far"
// amended 2026-12-07
record NewMapSpec(String name, int width, int height, int tileWidth, int tileHeight,
                  Path tileset, LayerPreset preset) { }
enum LayerPreset { EMPTY, SIDE_VIEW, TOP_DOWN }
final class NewMap { static String tmx(NewMapSpec spec, String tilesetSource, int firstGid); }
record NewTilesetSpec(String name, Path image, int imageWidth, int imageHeight,
                      int tileWidth, int tileHeight, int margin, int spacing) { }
final class NewTileset { static String tsx(NewTilesetSpec spec); static List<String> problems(NewTilesetSpec spec); }
final class LayerOps {                                               // on MapDocument, undoable
    Change move(String layerPath, String newParentPath, int index);
    Change setRenderLayer(String layerPath, String renderLayer);     // null = inherit / default
    Change setParallax(String layerPath, float x, float y);
    Change setOffset(String layerPath, float x, float y);
    Change setOpacity(String layerPath, float opacity);
    Change add(String parentPath, int index, String name, LayerKind kind);
    Change remove(String layerPath); Change rename(String layerPath, String name);
}
record DrawOrderEntry(String renderLayer, List<String> mapLayers, boolean sprites) { }
final class DrawOrder { static List<DrawOrderEntry> of(MapDocument map, List<String> renderLayers); }
final class TilePaint {                                              // pure, tested
    static int[] rectangle(int x0, int y0, int x1, int y1, int width);
    static int[] bucket(int[] gids, int width, int height, int x, int y);
    static int[] stamp(int[][] brush, int x, int y, int width, int height);
    static int flipH(int gid); static int flipV(int gid); static int rotate(int gid);
}
final class MapHistory { /* record(Change), undo(), redo(), LIMIT = 100, markSaved, dirty */ }
```

## Data model
- **Files:** TMX/TMJ maps and TSX/TSJ tilesets, as written by Tiled 1.10–1.11.
- **"Same file" in the gate** means:
  - the same element and attribute names, values and order;
  - the same layer data (as decoded gids);
  - the same properties;
  - formatting and whitespace may differ.
- Comparing byte for byte is too strict: Tiled itself rewrites the formatting.

## Dependencies
None new. `javax.xml` (DOM and transformer) is part of the JDK. The editor is desktop-only, so the
Android rules on `java.xml` do not apply to it. `java.util.zip` handles zlib and gzip.

## Lifecycle/resource ownership
- The map document, its history and the canvas GL resources live while the Map tab is open.
- Closing a tab with unsaved changes goes through the exit guard (F-044).

## Error handling
- A parse error opens nothing and reports the file and line.
- A gate failure opens the map read-only with the reasons.
- A failed save leaves the old files.
- A TSX shared by several maps: the editor warns "This tileset is used by N maps" before saving
  property changes.

## Performance considerations
- Paint operations touch only changed indices.
- The canvas redraws on change. Maps up to 512×512 tiles are a target to measure in the
  implementation report.

## Worked example
1. Open a generated game and its map. The gate passes.
2. Paint, fill a rectangle and bucket-fill a gap, then undo and redo.
3. Tick `solid` on the wall tile. Save.
4. Open the map in Tiled: the edits are there, nothing else changed, and Tiled saves without
   complaint.
5. Press F5: walls block the player.
6. `File › New Tileset from Image…` on a 128×64 PNG with 16×16 tiles (32 tiles), then
   `File › New Map…` with the *Side view* preset. Paint `far`, `ground` and `front`, move `front`
   into `world` and back to `foreground`, set `far` to parallax 0.5. Save, open in Tiled (no
   changes reported), press F5: the game draws the same order and parallax as the canvas.

## Acceptance criteria
- Every map in the repository's demos and fixtures either passes the gate (written unchanged) or
  is read-only with a correct reason. Test enumerates them.
- Painting tools, layer operations, properties and undo work as listed. Saved maps open in Tiled
  and load in the runtime with the same tiles, layers, animation and collision.
- No supported map loses data in a round trip.
- A new map and a new tileset open in Tiled 1.10–1.11 unchanged, load through `TileMap` in the
  runtime, and pass the gate.
- Layer moves, render layer and parallax edits are written as Tiled writes them, undo in one step
  each, and the Draw Order view matches the runtime's drawing order (`DrawOrderTest` against a
  recording batch, as F-009's render tests do).
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `MapDocumentRoundTripTest`: every demo and fixture map, TMX and TMJ, all encodings present; the
  unchanged write is equal under the gate's rules.
- `TilePaintTest`: rectangle, bucket (4-way, stops at other gids), stamp clipping, flip and rotate
  bits.
- `MapHistoryTest`: stroke merging, the limit, the saved marker.
- `TilesetPropertiesTest`: `solid` / `oneWay` flags written to an external TSX; other tile properties kept.
- `NewMapTest`: each preset writes TMX that the runtime loads headless (`TileMap`), with the
  expected layers, render layers, parallax and collision layer; it passes `MapDocument.check()`.
- `NewTilesetTest`: columns and tile count from image size, margin and spacing; uneven sizes
  reported; the TSX loads in the runtime.
- `LayerOpsTest`: moves within and across groups, defaults removed, `renderLayer` inheritance,
  undo of each change.
- `DrawOrderTest`: for maps with groups, hidden layers and a `collision` layer, the view's order
  equals the order a recording batch sees from `TileMapRenderer` + `SpriteRenderSystem`.
- Manual (developer, look and feel only): the worked example with Tiled installed; the canvas
  and parallax look right while panning.

## Risks/open questions
- **Go/no-go:** if the round-trip test shows that common maps cannot pass the gate, this task stops
  after the gate and the read-only canvas. Tiled stays the editor of record, as the plan allows. A
  report with the reasons comes back to you first.
- **Object editing** (moving Tiled objects and editing their properties) is often wanted. It is
  left out to keep the first slice safe. Add later?
- **Tiled versions:** files from Tiled older than 1.10, or newer than 1.11, may contain attributes
  the gate has not seen. They then open read-only.
- **Render layer order and sort modes live in code.** A game's real render layers, their order
  and their sort mode (`NONE`, `Z`, `Y_SORT`) are set by `renderer.setLayers(...)` in the scene's
  code, which the editor does not run. The Draw Order view therefore uses F-050's rule and labels
  it "assumed order". **Option (needs your decision, not in this task):** a small runtime change,
  a `renderLayers` list (name + sort mode) in the scene file applied by `SceneLoader` when the
  game does not call `setLayers`, edited in Scene Settings. The editor would then show the exact
  order and sort mode. It is a separate spec (F-046 amendment), because it changes the runtime.
- **Parallax in pixel-perfect mode** shimmer (F-009 risk) is the same in the canvas as in the game.
