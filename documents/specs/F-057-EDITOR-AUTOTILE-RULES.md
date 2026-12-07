# F-057 — Editor Autotile Rule Setup and Terrain Painting

- Status: Draft (awaiting approval; I-1355)
- Phase: 7 (editor Phase E)
- Module / package: `tools/editor` (uses `kits/kit-procgen` `TerrainPainter`)
- Depends on: ADR-027, F-040 (bitmask tables `*.autotile.json`, Wang sets, `TerrainPainter`), F-056
  (map canvas)
- Tasks: I-1355 (second Phase E slice; needs F-056)

## Change request
- **Motivation:** The Phase E plan asks for "autotile rule setup using a versioned, documented rule
  definition", starting "with a clearly specified Wang/bitmask workflow", reusing "the existing
  `kit-procgen` concepts … rather than duplicating their runtime behavior". F-040 already defines
  a versioned rule file, `tiles/<id>.autotile.json` (layouts `wang16` and `blob47`). It also
  defines Tiled Wang-set painting, both through `TerrainPainter`. They are written by hand today.
- **Requirement change:**
  1. An **Autotile Rules** editor for `*.autotile.json`:
     - pick the tileset and layout;
     - see every mask as a small 3×3 neighbour picture;
     - assign tiles by clicking in the tileset;
     - add variants with weights, and set `fill`;
     - see the missing masks highlighted.
  2. **Validation** uses `TerrainPainter.fromBitmaskTable`, the runtime parser itself. Its listed
     problems are shown per mask.
  3. **Terrain brush** on the map canvas (F-056):
     - paint a terrain (rather than a tile) onto a tile layer, with a rule table or a Tiled Wang
       set;
     - the editor recomputes the affected cell and its neighbours with
       `TerrainPainter.paint`/`autotile`, using a fixed seed, so the result is deterministic;
     - one stroke is one undo step.
  4. A **"Re-autotile layer"** command runs the same `autotile` step the runtime uses (F-040)
     on a whole layer.
- **Affected specifications:** F-040 (no format change; the editor writes its rule files), F-056
  (new brush).
- **Impacted data and APIs:**
  - Writes `tiles/<id>.autotile.json` in the F-040 format.
  - Uses `TerrainPainter`'s public API. If a needed method is missing (for example painting only a
    region), the change is listed for approval first.
- **Risks:** the editor gains a dependency on `kits/kit-procgen`. The tools layer may depend on
  kits; `verifyModuleDependencies` confirms it.
- **Tests:** `AutotileTableDocumentTest`, `TerrainBrushTest` (the editor's result equals
  `TerrainPainter` on the same grid), and manual painting.
- **Rollout:** editor only.

## Goal
Set up and test autotile rules visually, and paint terrain on maps with exactly the result the
runtime's autotiler gives.

## Scope
- **`AutotileTableDocument`:**
  - Load and save the F-040 JSON: `version`, `layout`, `terrain`, `fill`, and `tiles` keyed by
    mask. A value is a tile id, a list of ids, or `{tiles, weights}`.
  - Unknown keys are rejected, as by the runtime.
  - Writes are atomic, and keys are kept in mask order.
- **Rule editor panel:**
  - **Header:** tileset (a combo of the game's tilesets, read from TSX files or the maps' embedded
    tilesets), layout (`wang16` or `blob47`) and terrain name.
  - **Mask grid:** the 16 or 47 masks, each drawn as a 3×3 neighbour pattern beside its assigned
    tile or tiles.
  - **Assigning tiles:** click a mask, then click a tile in the tileset view. `Shift`+click adds a
    variant, and the weight is edited inline.
  - **Status:** a "Missing" count, a "Fill" tile picker, and the problems from
    `fromBitmaskTable`.
  - **Test pad:** a small grid where the user draws terrain on and off to see the painted result
    live.
- **Terrain brush** (map canvas, F-056):
  - The source is a rule table or a Wang set of one of the map's tilesets.
  - **Brush state:** each painted layer keeps a hidden, in-memory terrain grid. It is seeded from
    the layer by reverse lookup: tile to terrain, using the table or Wang set.
  - **Painting:** each stroke changes terrain cells, then repaints the bounding box plus one cell
    with `TerrainPainter.paint` and a fixed seed, writing gids through `MapDocument.setTiles`.
  - **Variant tiles:** the seed is `hash(map path, layer, cell)`, so repainting the same cell is
    stable.
- **Re-autotile layer:** for maps that use F-040's terrain-layer convention, it runs `autotile`
  for the whole layer, as one undo step.

## Non-goals
- No Wang-set editing (colours and Wang ids live in Tiled).
- No new rule formats beyond F-040's.
- No runtime change.

## User-facing behaviour
- **New Autotile Table `tiles/cave.autotile.json`** (layout `wang16`, tileset `cave`): 16 empty
  masks show red. Assigning tiles turns them green. The test pad shows the shapes. Save writes the
  file. The demo-procgen generator, or the runtime `autotile` step, uses it unchanged.
- **Terrain brush with `cave`:** dragging across the map draws walls whose edges and corners pick
  the right tiles. `Ctrl+Z` undoes the stroke.

## API sketch
```java
// tools/editor (package-private)
record AutotileTableDocument(int version, String layout, String terrain, Integer fill,
                             SortedMap<Integer, List<WeightedTile>> tiles) {
    static AutotileTableDocument load(Path file) throws IOException;
    String toJson();
    List<Integer> missingMasks();                                 // from the layout
    List<String> problems();                                      // TerrainPainter.fromBitmaskTable messages
}
record WeightedTile(int tile, int weight) { }
final class TerrainBrush {
    TerrainBrush(TerrainPainter painter, int firstgid, long seedBase);
    MapDocument.Change stroke(MapDocument map, TileLayerRef layer, List<int[]> cells, int terrain);
}
final class MaskPictures { static boolean[][] neighbours(String layout, int mask); }   // 3x3 pattern
```

## Data model
F-040 format, unchanged:
```json
{ "version": 1, "layout": "wang16", "terrain": "rock", "fill": 6,
  "tiles": { "0": 6, "1": 50, "5": [28, 29], "15": { "tiles": [29, 31], "weights": [3, 1] } } }
```

## Dependencies
New project dependency for `tools/editor`: `:kits:kit-procgen`. This is internal and registered,
with no third-party dependency added.

## Lifecycle/resource ownership
- Table documents live while their tab is open, with a history like F-048's.
- The brush's terrain grid lives while its map is open.

## Error handling
- Invalid tables open with the parser's problems listed per mask. Saving is allowed only when
  `fromBitmaskTable` accepts the table; an unfinished table can stay unsaved, or be saved after
  adding `fill`.
- If a reverse lookup finds tiles that belong to no terrain, those cells count as "other terrain"
  and are not repainted.

## Performance considerations
- A stroke repaints a small box per cell, so painting stays interactive.
- The whole-layer re-autotile is the runtime's measured step (about 2 ms for 64×36 in F-040).

## Worked example
1. Open `demo-procgen` (read-only) and open `tiles/grass.autotile.json`. Every mask is green, and
   the test pad paints correctly.
2. In a generated game, create a `wang16` table for its tileset, fill all masks, and save.
3. Open the game's map, pick the terrain brush with that table, and paint a blob. Undo it, redo
   it, and save.
4. Press F5: the map shows the painted terrain.

## Acceptance criteria
- Tables load and save in the F-040 format, and the runtime accepts every saved table.
- Missing masks and the parser's problems are shown per mask.
- The brush's tiles equal `TerrainPainter.paint` on the same terrain grid and seed (tested).
- Strokes undo and redo as one step each.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `AutotileTableDocumentTest`:
  - round trip of the demo table;
  - variants and weights;
  - missing masks for both layouts;
  - unknown key rejected.
- `TerrainBrushTest`: a stroke on a fixture map gives the same gids as `TerrainPainter.paint` on
  the whole grid; stability with the seed.
- `MaskPicturesTest`: the 3×3 patterns for sample masks of both layouts.
- Manual: the worked example.

## Risks/open questions
- **Wang-set terrain brush:** Wang sets are read from TSX by `fromWangSet`. Mixed and corner sets
  need corner-based terrain grids, so the brush's reverse lookup is more complex. Option: ship
  bitmask tables first and Wang sets second, inside this task, if the tests can show both match
  Tiled.
- **Depends on F-056.** If F-056 ends read-only (its go/no-go), this task delivers only the rule
  editor and test pad.
