# F-057 — Editor Autotile Rule Setup and Terrain Painting

- Status: Implemented (expanded and approved 2026-12-07; I-1355 done 2026-12-07)
- Amended 2026-12-08 (developer request): built-in `demo-*` games are **editable but never saved**. Every edit,
  undo and preview works; Save, Ctrl+S and actions that create files are off, and demo edits never prompt on
  close or exit. See the F-045 amendment. Notes below that say "read-only" for demos record the earlier rule.
- Phase: 7 (editor Phase E)
- Module / package: `tools/editor`, package `dev.ember2d.editor.autotile` (rule tables) and
  `dev.ember2d.editor.map` (terrain brush, Re-autotile layer); uses `kits/kit-procgen`
  `TerrainPainter` and `RandomXS`
- Depends on: ADR-027, F-040 (bitmask tables `*.autotile.json`, Wang sets, `TerrainPainter`), F-056
  (map canvas; Implemented 2026-12-07)
- Tasks: I-1355 (second Phase E slice)

## Change request
- **Motivation:**
  - The Phase E plan asks for "autotile rule setup using a versioned, documented rule definition",
    starting "with a clearly specified Wang/bitmask workflow". It says to reuse "the existing
    `kit-procgen` concepts … rather than duplicating their runtime behavior".
  - F-040 already defines a versioned rule file, `tiles/<id>.autotile.json` (layouts `wang16` and
    `blob47`), and Tiled Wang-set painting. Both go through `TerrainPainter`.
  - Today these files are written by hand.
- **Requirement change:**
  1. **An Autotile tab for `*.autotile.json`:**
     - pick the tileset the ids refer to, and the layout;
     - see every mask as a small 3×3 neighbour picture;
     - assign tiles by clicking in the tileset, add variants with weights, and set `fill`;
     - see the missing masks highlighted;
     - try the table on a test pad.
  2. **Validation:**
     - The runtime parser itself, `TerrainPainter.fromBitmaskTable`, checks the table, and its
       problems are listed.
     - The editor also marks per mask:
       - masks that are missing;
       - tile ids outside the tileset;
       - weights that do not match their tiles.
  3. **A terrain brush on the map canvas (F-056).** It paints a terrain, rather than a tile, onto a
     tile layer, using a bitmask table:
     - The edited cell and its neighbours get the tiles `TerrainPainter` picks.
     - The result is deterministic.
     - One stroke is one undo step.
  4. **A "Re-autotile layer" command.** It does on the document what the runtime's
     `TerrainPainter.autotile` does on a loaded map: terrain layer → painted output layer, as one
     undo step. It works with a bitmask table or a Tiled Wang set.
- **Affected specifications:**
  - F-040: no format change; the editor writes its rule files.
  - F-056: a new brush and a new command.
- **Impacted data and APIs:**
  - The editor writes `tiles/<id>.autotile.json` in the F-040 format.
  - It uses `TerrainPainter`'s public API only: `fromBitmaskTable`, `fromWangSet`, `terrains`,
    `terrain`, `paint`. No runtime change.
  - **Module rule change (needs approval):** `tools/editor` may depend on `:kits:kit-procgen`
    (ARCHITECTURE.md rule 13 and `allowedModuleDependencies` in the root `build.gradle`).
- **Risks:**
  - The editor gains a kit dependency. The kit depends only on `ember-core`, so no new third-party
    code comes in.
  - `verifyModuleDependencies` checks the amended rule.

## Goal
Set up and test autotile rules visually, and paint terrain on maps. For single-tile masks the result
is exactly what the runtime's autotiler gives.

## Scope
### What the runtime does (verified in `kit-procgen`, 2026-12-07)
- **Problems.** `fromBitmaskTable(JsonValue, file)` throws `ProcgenDataException` listing every
  problem:
  - bad layout;
  - missing `terrain` or `tiles`;
  - a non-numeric key;
  - missing masks when there is no `fill`.

  It **ignores** keys it does not know (top level and inside `tiles`), and does not check tile ids
  against a tileset.
- **Mask lists.** `wang16Masks`, `blob47Masks` and `reduce` are package-private. The editor keeps its
  own copy of the two mask lists and the `reduce` rule; a test checks that copy against the parser
  (see Tests).
- **`paint(terrain, w, h, firstgid, out, rng)`:**
  - works on a whole grid, with rows **from the bottom**;
  - uses one `RandomXS` in cell order;
  - treats cells outside the grid as the same terrain as the cell;
  - table ids are **local** to the tileset, and `out` gets `id + firstgid`;
  - a table paints terrain 1 only.
- **`autotile(TiledMap, terrainLayer, outLayer, firstgid, rng)`:**
  - reads the tile property `terrain` (a name) of each tile on the terrain layer;
  - paints the whole grid into the output layer, created if missing;
  - hides the terrain layer, at run time only.

### `AutotileTableDocument` (package `autotile`)
- **Loading.** The file is read through the lossless `io.JsonTree`.
- **Fields:**
  - `version` (must be 1);
  - `layout` (`wang16` or `blob47`);
  - `terrain`;
  - `fill` (optional);
  - `tiles`: mask → one of:
    - an id, written as a number;
    - a list of ids, written as an array;
    - `{tiles, weights}`.
- **Unknown keys are kept** and listed as a warning, *"not used by the runtime"*. This matches the
  runtime, which ignores them. Nothing is lost on save.
- **Saving:**
  - `tiles` keys are written in mask order;
  - an entry keeps the form it was read in unless its tiles changed;
  - one-space indent, as the demo file;
  - written through a temporary file in the same folder, then moved into place (as
    `MapFiles.writeAll` does; `autotile` keeps its own copy because `map` depends on `autotile`, and
    the reverse would make a package cycle);
  - an unchanged document writes the same bytes, line endings kept.
- **Immutable.** Edits return a new document.
- **History.** Bounded to 100 steps, as F-048. A tile click is one step; typing a weight is one step
  when the field loses focus.

### The table's tileset
- The F-040 file does not name its tileset: a generator or game supplies `firstgid`.
- The editor remembers the tileset per table in the workspace file (editor-only, like the preview
  resolution): table path → TSX path.
- **First open.** The editor picks a TSX of the same name in the game (for example `cave.tsx` for
  `cave.autotile.json`), otherwise the user picks one.
- **On a map**, the brush and Re-autotile use the map tileset whose file is the remembered TSX.
  Otherwise the user picks one of the map's tilesets.

### The Autotile tab (package `autotile`)
- **Opening.** `File › Open Autotile Table` lists the `*.autotile.json` of the game.
  `File › New Autotile Table…` asks for:
  - the id (file `tiles/<id>.autotile.json`);
  - the layout;
  - the terrain name;
  - the tileset.

  Creating one runs `assetManifest`, as for new maps, so it gets its manifest id.
- **Header:**
  - the tileset combo (the game's TSX files);
  - layout (`wang16` or `blob47`);
  - terrain name;
  - `fill`: a tile picker, or none.
- **Mask grid:**
  - 16 or 47 cells, each a 3×3 neighbour picture (centre plus the neighbours that are the same
    terrain) beside its tile or tiles;
  - **red** = missing (no tile, and no `fill` to fall back on);
  - **amber** = missing but covered by `fill`, or a problem with the entry;
  - **green** = assigned.
- **Assigning tiles:**
  - click a mask, then a tile in the tileset view: that tile replaces the mask's tiles;
  - `Shift`+click adds a variant;
  - each variant's weight is edited inline;
  - `Delete` clears the mask.
- **Status line:**
  - "Missing N";
  - the runtime parser's problems;
  - unknown-key warnings.
- **Test pad:**
  - a 16 × 10 grid on which the user turns terrain on (left drag) or off (right drag);
  - painted live with `TerrainPainter.paint` (fixed seed) from the current, unsaved table;
  - a table the parser rejects shows the problems instead.
- **Read-only cases.** Built-in demo tables are read-only (amended 2026-12-08: editable, never saved). A file that is not valid JSON, or not an
  object, opens read-only with the error.
- **Exit guard.** Unsaved tables go through the exit and tab-close guards (as F-056).

### Terrain brush (package `map`, F-056 canvas)
- **The tool.** **Terrain** (`T`) in the Map tab:
  - a combo picks the game's bitmask table;
  - left drag turns terrain on, `Shift`+drag turns it off;
  - the brush is one cell.
- **Terrain grid:**
  - one per (layer, table), kept while the map is open;
  - seeded from the layer by reverse lookup:
    - **1** — the cell holds a tile listed in the table or `fill`, flip bits ignored;
    - **0** — the cell is empty;
    - **foreign** — another tile. A foreign cell counts as "not this terrain" for its neighbours,
      is never repainted, and painting over it makes it terrain 1.
- **Painting a cell:**
  1. Change the terrain grid.
  2. Repaint that cell and its 8 neighbours (only those that are terrain 1 or turned off).
  3. Each repainted cell takes the tile that `paint` gives the centre of a 3×3 window. The window is
     copied from the grid, with cells outside the map equal to the centre, as the runtime does.
     This cell gets its own `RandomXS(seed(map file name, layer path, x, y))`.
  4. A cell turned off becomes empty (gid 0).

  The gids go through `MapDocument.setTiles` on the stroke's undo key.
- **What this guarantees:**
  - a single-tile mask gives exactly the tile `paint` gives on the whole grid;
  - a mask with variants gives one of its variants, the same every time for that cell, and
    independent of stroke order.
- **Limits.** Only on a tile layer that is not locked, hidden or read-only (F-056 rules). Bitmask
  tables only (Wang sets: see Risks).

### Re-autotile layer (package `map`)
- **Inputs:**
  - the terrain layer and the output layer (both tile layers of the map; the output is created by
    `LayerOps.add` if missing);
  - the painter: a bitmask table, or a Wang set read from one of the map's TSX tilesets with
    `fromWangSet`;
  - its tileset;
  - a seed (default 1).
- **What it does:**
  - each terrain-layer tile's `terrain` property is mapped through `painter.terrain(name)`;
  - the whole grid is painted with `paint` and `RandomXS(seed)`;
  - the output layer's gids are replaced, flipping rows between Tiled (top-down) and `paint`
    (bottom-up);
  - all of it is one undo step;
  - the terrain layer's file visibility is not changed.
- **Equality.** The result equals `TerrainPainter.autotile` on the runtime-loaded map with the same
  seed.

## Non-goals
- No Wang-set editing: colours and Wang ids live in Tiled.
- No terrain brush for Wang sets in this task (Risks).
- No new rule format; no runtime change.
- No editing of the procgen recipe (`*.procgen.json`) steps that use tables.

## User-facing behaviour
- **New table:** `File › New Autotile Table…`, id `cave`, layout `wang16`, terrain `rock`, tileset
  `maps/cave.tsx`.
  1. The tab opens with 16 red masks.
  2. Click mask 15, then the solid rock tile: it turns green, and the test pad shows a filled area.
  3. Assign the rest: "Missing 0".
  4. `Ctrl+S` writes `tiles/cave.autotile.json`. The procgen `autotile` step (`{"step": "autotile", "table": …}`), or
     `TerrainPainter.autotile`, uses it unchanged.
- **Unfinished table:**
  - With masks missing and no `fill`, the parser problem *"tiles: 3 mask(s) missing and no
    "fill": [5, 7, 13]"* shows. Save is still allowed, with a warning that the game will refuse
    the table.
  - Setting `fill` makes it valid.
- **Terrain brush with `cave`:**
  - Dragging across the map draws rock whose edges and corners pick the right tiles.
  - `Shift`+drag cuts a tunnel, and the neighbours re-shape.
  - `Ctrl+Z` undoes the stroke.
- **Re-autotile:** on a map with a `terrain` layer (tiles with a `terrain` property), Map tab ›
  Layers › **Re-autotile…** with output `ground`, the table and seed 1 repaints `ground` in one undo
  step.

## API sketch
```java
// tools/editor — package dev.ember2d.editor.autotile (package-private unless used by app)
record WeightedTile(int tile, float weight) { }
final class AutotileTableDocument {                       // immutable; lossless over io.JsonTree
    static AutotileTableDocument load(Path file) throws IOException;
    static AutotileTableDocument create(String layout, String terrain);
    String layout(); String terrain(); Integer fill(); int version();
    List<WeightedTile> tiles(int mask);                   // empty when unassigned
    AutotileTableDocument withTiles(int mask, List<WeightedTile> tiles);
    AutotileTableDocument withLayout(String layout);       // keeps tiles of masks the new layout has
    AutotileTableDocument withTerrain(String terrain);
    AutotileTableDocument withFill(Integer fill);
    List<Integer> missingMasks();                          // of the layout, no tile assigned
    List<String> problems();                               // fromBitmaskTable's messages; empty when accepted
    List<String> warnings();                               // unknown keys, weights/tiles mismatch, ids >= tileCount
    TerrainPainter painter();                              // null when problems() is not empty
    String toJson();                                       // bytes written on save (line endings kept)
}
final class Masks {                                        // the editor's copy of the F-040 mask rules
    static int[] of(String layout);                        // 16 or 47 masks, ascending
    static int reduce(int blobMask);
    static boolean[][] picture(String layout, int mask);   // 3x3, [row from top][column]; centre true
}
final class TableHistory { /* record(doc, label, mergeKey), undo, redo, LIMIT = 100, markSaved, dirty */ }
public final class AutotilePanel implements Disposable { /* the tab: header, mask grid, tileset view, test pad */ }
public final class NewAutotileTableDialog { /* id, layout, terrain, tileset */ }

// tools/editor — package dev.ember2d.editor.map
final class TerrainBrush {
    TerrainBrush(MapDocument doc, MapDocument.TileLayerRef layer, AutotileTableDocument table, int firstGid);
    MapDocument.TileChange paint(int x, int y, boolean on, String label);   // Tiled coords; already applied
    int terrainAt(int x, int y);                           // 1, 0, or FOREIGN
    static long seed(String mapName, String layerPath, int x, int y);
}
final class Reautotile {
    static MapDocument.Change run(MapDocument doc, String terrainLayer, String outLayer,
                                  TerrainPainter painter, int firstGid, long seed);
}

// tools/editor — project.WorkspaceStore.WorkspaceState: + Map<String, String> autotileTilesets
```

**As implemented (I-1355):**
- `AutotileTableDocument`, `WeightedTile` and `Masks` are public, because `map` uses them.
- Signature changes:
  - `create(layout, terrain, source)`: `source` names the file in the parser's messages;
  - `warnings(tileCount)` and `maskWarnings(mask, tileCount)`: pass -1 when the tileset is unknown.
- Added methods:
  - for the tab's edits: `withVariant`, `withWeight`, `withoutVariant`;
  - `assignedMasks`, `allTiles` (the brush's reverse lookup), `sameAs` and `save`.
- Helpers:
  - `AutotileFiles`: the game's tables and TSX files, the same-name tileset guess, and New Autotile
    Table;
  - `TestPad`: the pad, painted with `TerrainPainter.paint`;
  - `TilesetImage`: TSX tile geometry and the texture the tab owns.
- `Reautotile.Compound` makes layer creation plus the tile change one undo step.
- `TerrainBrush` rebuilds its terrain grid whenever the document changed by anything but its own
  strokes (undo, redo, other tools, structure).
- Turning terrain off on a foreign cell does nothing, so foreign tiles survive `Shift`+drag.

## Data model
The F-040 format is unchanged:
```json
{ "version": 1, "layout": "wang16", "terrain": "rock", "fill": 6,
  "tiles": { "0": 6, "1": 50, "5": [28, 29], "15": { "tiles": [29, 31], "weights": [3, 1] } } }
```
- **Masks.** `wang16` uses N 1, E 2, S 4, W 8. `blob47` uses N 1, NE 2, E 4, SE 8, S 16, SW 32,
  W 64, NW 128; a corner counts only with both its edges.
- **Ids.** Tile ids are local to the tileset.
- **Workspace file (editor-only).** It gains an optional `autotileTilesets` object: absolute table
  path → absolute TSX path.

## Dependencies
- **`:kits:kit-procgen`** becomes a project dependency of `tools/editor`. It is internal; the kit
  needs only `ember-core`.
- **Rule updates:**
  - ARCHITECTURE.md rule 13: "may depend on `ember-desktop`, `tools:new-game` and the shared kit
    `kit-procgen` (F-057)";
  - the `:tools:editor` entry of `allowedModuleDependencies`.
- No third-party dependency is added.

## Lifecycle/resource ownership
- **Autotile tab.** A table document and its history live while its tab is open. The tab owns the
  tileset preview texture and frees it on close.
- **Terrain grids.** They live in the Map tab while the map is open. They are rebuilt from the layer
  after any change that is not a tile edit (F-056 `structure` counter) and after undo or redo.
- **Workspace.** The table → tileset choice is saved in the workspace file when it changes.

## Error handling
- **A broken file.** JSON that cannot be parsed, or a root that is not an object, opens read-only
  with the error (file and line), and saving is disabled.
- **A table the runtime rejects** can be edited and saved. The tab and the save button warn
  *"The game will refuse this table: …"*, with the parser's messages. The terrain brush and
  Re-autotile need a table the parser accepts.
- **Ids outside the tileset** and weights that do not match their tiles are warnings, shown per
  mask.
- **A failed save** leaves the old file.
- **Re-autotile:**
  - a terrain name the painter does not know paints nothing there, as the runtime does;
  - a missing terrain layer is an error message, and nothing changes.

## Performance considerations
- **A brush cell** repaints at most 9 cells, each from a 3×3 window: constant time.
- **Re-autotile** is one whole-grid `paint`, the runtime's measured step (about 2 ms for 64×36,
  F-040).
- **The test pad** repaints 160 cells per change.

## Worked example
1. Open `demo-procgen` (read-only) and its `tiles/grass.autotile.json`.
   - The tileset is guessed as `maps/terrain.tsx` (or picked).
   - Every mask is green, and the test pad paints correctly.
   - Edits are disabled.
2. In a generated game, create a `wang16` table for its tileset, assign all 16 masks, and save.
   - The file loads with `fromBitmaskTable`.
   - The table is in the manifest after `assetManifest`.
3. Open the game's map. Pick **Terrain** with that table and paint a blob; undo it, redo it, and
   save.
4. Press F5: the map shows the painted terrain.

## Acceptance criteria
- Tables load and save in the F-040 format.
  - An unchanged table saves byte for byte.
  - Unknown keys survive.
  - The runtime parser accepts every table the editor reports as valid.
- Missing masks, per-mask warnings and the parser's problems are shown.
- The terrain brush, for tables without variants, produces exactly the gids `TerrainPainter.paint`
  gives on the whole terrain grid (tested on random grids). With variants it is stable per cell and
  picks only that mask's variants (tested).
- Re-autotile equals `TerrainPainter.autotile` on the runtime-loaded map with the same seed, for a
  table and for a Wang set (tested).
- Strokes, table edits and Re-autotile each undo and redo as one step.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `AutotileTableDocumentTest`:
  - the demo table round-trips byte for byte;
  - all three value forms, variants and weights;
  - unknown keys are kept and warned about;
  - missing masks for both layouts;
  - `withLayout` keeps shared masks;
  - parser problems for a table without `fill`.
- `MasksTest`:
  - for each layout, a table with every editor mask is accepted with no `fill`;
  - removing any one mask makes the parser report exactly that mask;
  - `reduce` agrees with the parser: a `blob47` table whose tiles encode their own mask, painted on
    random grids, never falls back to `fill`;
  - 3×3 pictures for sample masks.
- `TableHistoryTest`: merge keys, the limit and the saved marker.
- `TerrainBrushTest`:
  - random strokes on a fixture map equal whole-grid `paint`, without variants;
  - variants are stable under repeated and reordered strokes;
  - foreign tiles are kept;
  - undo restores the layer.
- `ReautotileTest`:
  - against `TerrainPainter.autotile` on a headless-loaded map, for a bitmask table and for a Wang
    set (a small TSX fixture with a corner Wang set, written by the test; the demos' TSX files have
    none);
  - one undo step;
  - a missing output layer is created.
- `WorkspaceStoreTest`: `autotileTilesets` round trip.
- **Manual** (look and feel only):
  - the worked example;
  - mask pictures and colours are readable;
  - the test pad and brush feel right while dragging.

## Risks/open questions
- **Terrain brush with Wang sets (decision).** Recommended: not in this task.
  - Why it is harder: Wang terrain is per corner and edge, so the brush's reverse lookup (tile →
    terrain grid) is ambiguous for mixed and corner sets.
  - What covers it now: Tiled's own terrain brush paints Wang sets, and Re-autotile supports Wang
    sets.
  - It can follow as its own spec if wanted.
- **Variants versus whole-grid painting.** `paint` draws variants from one random sequence over the
  whole grid. A brush that repaints only a few cells cannot reproduce that sequence, so it seeds
  each cell on its own. Variant choices can therefore differ from a whole-map `paint` with the same
  seed; the mask, and so the shape, always agrees.
- **The editor's copy of the mask rules** could drift from the kit. `MasksTest` checks it against
  the parser on every build. Making `TerrainPainter`'s mask helpers public instead would be a
  runtime API change: not proposed.
- **Module rule.** The editor depending on a shared kit is a new allowed edge (rule 13). If not
  approved, the tables can still be validated, but only by duplicating the parser, which the plan
  forbids. The task would then shrink to a read-only viewer.

## Amendment: tileset mismatch warning (2026-12-08)
A table's tile ids are local to a tileset the file does not name, so picking the wrong TSX made the masks
and test pad unreadable (bare tile numbers, amber masks). When the highest id the table uses (masks and
`fill`) is not below the chosen tileset's tile count, the header now shows a red line, for example *This
table uses tiles up to 48, but edge16.tsx has 20 tiles: is it the right tileset? The table's name matches
blob47.tsx.*, with a **Use blob47.tsx** button when a TSX named like the table exists. Tested by
`AutotileDemoTest.idsPastTheTilesetsEndAreCalledOut`.
