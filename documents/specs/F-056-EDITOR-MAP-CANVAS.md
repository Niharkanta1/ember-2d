# F-056 — Editor Map Canvas (TMX/TMJ Tile Editing with a Round-trip Gate)

- Status: Draft (awaiting approval; I-1354)
- Phase: 7 (editor Phase E)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-009 (Tiled maps, `TileMap`, `TileMapRenderer`), F-050 (preview renderer),
  F-048 (history pattern), F-054 (asset browser)
- Tasks: I-1354 (first Phase E slice)

## Change request
- **Motivation:** The Phase E plan asks for "a map canvas for selecting tilesets, painting/erasing,
  selecting regions, managing layers, collision properties and map metadata". It keeps TMX/TMJ as
  the source of truth. And: "If direct Tiled-compatible writing cannot preserve the supported
  format safely, keep Tiled as the editor of record".
- **Requirement change:**
  1. **Map editor document:** opening a map from Assets or Scene Settings opens it in a Map
     Editor document beside the scene.
  2. **Painting tools** on tile layers: brush (one tile or a stamp of tiles), eraser, rectangle
     fill, bucket fill, picker, and rectangle select with copy, cut, paste and delete.
  3. **Tileset palette:** shows the map's tilesets and their tiles, including animated tiles. It
     shows each tile's properties read-only, plus `collision` / `oneWay` as editable checkboxes;
     these are the tile properties F-009 reads.
  4. **Layers panel:** visibility (editor only), lock (editor only), add/remove/rename/reorder
     tile layers, and opacity, offset and parallax fields.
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
- **Rollout:** editor only. Built-in demo maps are read-only, as for scenes.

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
- No new tilesets from images (use Tiled). No Wang set editing (F-057 covers rule setup). No
  infinite-map support.
- No new map format.

## User-facing behaviour
- **Opening `map.main` of a generated game:** a Map tab opens with the tile layers listed. Pick a
  grass tile, paint a row, `Ctrl+Z` removes the row, `Ctrl+S` saves. Opening the file in Tiled
  shows the same row, and Tiled reports no changes beyond it.
- **A map with an infinite layer:** "Read-only: infinite maps are not supported by the editor.
  Open in Tiled". The view still renders and pans.
- **Collision:** ticking `collision` on a tile in the palette updates the TSX. The canvas tints
  those tiles, and the game treats them as solid after reload.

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
3. Tick `collision` on the wall tile. Save.
4. Open the map in Tiled: the edits are there, nothing else changed, and Tiled saves without
   complaint.
5. Press F5: walls block the player.

## Acceptance criteria
- Every map in the repository's demos and fixtures either passes the gate (written unchanged) or
  is read-only with a correct reason. Test enumerates them.
- Painting tools, layer operations, properties and undo work as listed. Saved maps open in Tiled
  and load in the runtime with the same tiles, layers, animation and collision.
- No supported map loses data in a round trip.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `MapDocumentRoundTripTest`: every demo and fixture map, TMX and TMJ, all encodings present; the
  unchanged write is equal under the gate's rules.
- `TilePaintTest`: rectangle, bucket (4-way, stops at other gids), stamp clipping, flip and rotate
  bits.
- `MapHistoryTest`: stroke merging, the limit, the saved marker.
- `TilesetPropertiesTest`: collision flags written to an external TSX; other tile properties kept.
- Manual: the worked example with Tiled installed.

## Risks/open questions
- **Go/no-go:** if the round-trip test shows that common maps cannot pass the gate, this task stops
  after the gate and the read-only canvas. Tiled stays the editor of record, as the plan allows. A
  report with the reasons comes back to you first.
- **Object editing** (moving Tiled objects and editing their properties) is often wanted. It is
  left out to keep the first slice safe. Add later?
- **Tiled versions:** files from Tiled older than 1.10, or newer than 1.11, may contain attributes
  the gate has not seen. They then open read-only.
