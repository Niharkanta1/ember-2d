# 08b — Tilesets and autotiling: which images work and how to use them

This guide covers three things:
- **Images:** the tile images Ember2D can use, and how to prepare them.
- **Autotiling:** the autotile layouts Ember2D supports, compared with Godot's (3.x autotiles and 4.x
  terrains).
- **A worked example:** taking a 47-tile "blob" sheet, such as `assets/stomp-quest/Dirt-Green-Tiles-1-Sharp.png`,
  all the way to painted maps.

It builds on chapter 08 (the editor, §9 Maps and §10 Autotile tables and terrain), on
`06-procgen.md` §5 Painting, and on chapter 02 (tile collision).

> Status: draft for the developer's review. Written 2026-12-07 from F-040, F-056 and F-057 as
> implemented.

---

## 1. How Ember2D uses tiles

Ember2D does not have a TileSet format of its own. Its tiles live in **Tiled** files:
- **Maps:** a map is a Tiled map, `.tmx` (or `.tmj`).
- **Tilesets:** a tileset is a Tiled tileset, `.tsx`. It points at one PNG image and says how that
  image is cut into tiles.
- **Tile data:** each tile can carry Tiled **properties**, and the game reads them:
  - `solid`: the tile blocks actors;
  - `oneWay`: the tile blocks actors only from above;
  - `terrain`: the terrain name used by autotiling;
  - anything else your game wants.
- **Autotiling:** Ember2D autotiles in one of two ways:
  - a **bitmask table**, `tiles/<id>.autotile.json`, which needs nothing from Tiled;
  - a **Tiled Wang set** stored in the `.tsx`.

  Both are applied by one runtime class, `TerrainPainter` (kit-procgen), so the editor, the procgen
  pipeline and a game that autotiles at load time all paint the same tiles.

You can make tilesets and maps either in Tiled or in the Ember2D editor (chapter 08 §9). Both write
the same files.

---

## 2. What images work

### 2.1 Format
- **Use PNG.** The editor's *New Tileset from Image* lists and copies PNG files, and Tiled maps in
  the demos all use PNG.
- **Colour:** 32-bit RGBA with transparency is fine. Indexed-colour PNGs also load.
- **Transparency:** fully transparent pixels are drawn as nothing. A tile can be partly
  transparent; tile 44 of the stomp-quest sheet, a grass overhang, is an example.

### 2.2 The grid
The image must be a regular grid of equal tiles:

| Setting | Meaning | Ember2D support |
| --- | --- | --- |
| Tile width × height | the size of each tile in pixels | any size; square or not |
| Margin | pixels around the whole sheet before the first tile | yes |
| Spacing | pixels between neighbouring tiles | yes |
| Columns × rows | how many tiles fit | worked out from the image |

- **Tile size and the map.** Use the map's own tile size. A 16 px tileset belongs in a 16 px map.
  Taller tiles (for example 16 × 32 trees) work as Tiled draws them: anchored at the bottom of the
  cell. They are best kept on their own layer.
- **Uneven images.** An image that does not divide evenly gives a warning in *New Tileset from
  Image*. The leftover pixels are ignored.
- **Empty slots.** Fully transparent slots in the grid are tiles that draw nothing. They are
  harmless; leave them, or fill them with extra tiles later. **Do not reorder the sheet** once maps
  use it, because tile ids are positions in the grid.

### 2.3 Thin lines between tiles (bleeding)
When the camera zooms or moves by fractions of a pixel, a filtered texture can pick up a sliver of
the neighbouring tile. That shows as thin lines at tile edges. If you see them:
1. Give the sheet **spacing** (1–2 px) and **extrude** each tile's edge pixels into that gap.
   Most sprite tools and Tiled's *Extrude Tileset* can do this.
2. Set the matching spacing and margin in the tileset.

Pixel-art games that snap the camera to whole pixels rarely need this.

### 2.4 One image per tileset
- **The Autotile tab** and **New Tileset from Image** work with tilesets made from **one image**,
  which is the normal case.
- **Image collections** (one PNG per tile) can be made in Tiled. The map editor shows them, but the
  Autotile tab cannot show their tiles.

### 2.5 Size on Android
A tileset is one texture. To stay safe on older Android GPUs, keep each sheet at **2048 × 2048 or
smaller**, and split bigger sets into several tilesets.

### 2.6 Map types
Ember2D edits and renders **orthogonal** maps: a square or rectangular grid.
- Isometric, staggered and hexagonal maps open **read-only** in the editor, with the reason shown.
- Infinite maps also open read-only. Turn *Infinite* off in Tiled to edit them in Ember2D.

---

## 3. What a tile can carry

| Feature | How in Ember2D | Notes |
| --- | --- | --- |
| Collision | tile property `solid` (bool) | the whole cell blocks; or put tiles on a layer named `collision` |
| One-way platform | tile property `oneWay` (bool) | blocks only from above |
| Flip and rotate | brush `X`, `Y`, `Z` in the Map tab, or Tiled's flips | stored in the map as Tiled flip bits |
| Animation | Tiled tile animation (frames + durations) | played by the game; **Animate** previews it in the Map tab |
| Random variants | several tiles per mask with weights (autotile tables), or tile `probability` (Wang sets) | see §4 |
| Custom data | any Tiled tile property | read by your game; shown read-only in the editor |
| Draw order | per **layer**: Tiled order and the `renderLayer` property, plus parallax | not per tile |
| Terrain for load-time autotiling | tile property `terrain` = a name | see §4.4 |
| Minimap colour | tile property `mapColor` = `#RRGGBB` or `#RRGGBBAA` | the tile's dot on tile-style minimaps (F-081, guide 06 §8d); without it solid tiles are wall colour, others floor |
| Partial shapes: collision, occluder, nav | shapes drawn on the tile in the editor's **Tile Shapes** mode or Tiled's **Tile Collision Editor** | see §3.1 |

Not available per tile:
- **Kinematic collision with partial shapes:** the built-in (non-Box2D) collision stays per whole cell,
  solid or one-way. Per-tile shapes reach Box2D, lighting and path finding (§3.1); for the kinematic
  engine use a finer grid (§3.2).
- **Scene tiles:** there are no tiles that place a scene. Use Tiled objects or scene entities for
  things that need behaviour.

### 3.1 Per-tile shapes (F-067)
Draw a shape once on a tile, and every placed copy of that tile gets it, mirrored and turned with the
cell's flips (`X`, `Y`, `Z` in the Map tab, or Tiled's flips).

**Drawing them in the Ember2D editor** (Map tab, chapter 08 §9):
1. In the **Tileset** panel, switch from **Paint** to **Tile Shapes**, then click a tile. It opens
   enlarged under the palette, and the palette outlines the shapes every tile already has.
2. Pick a tool:
   - **Rectangle** (`R`) and **Ellipse** (`E`): drag;
   - **Polygon** (`P`): click to add points; `Enter`, a double-click or a click on the first point
     closes it;
   - **Select/Move** (`V`): drag a shape to move it, or a white handle to reshape it.

   `Delete` removes the selected shape. `Esc` drops an unfinished polygon.
3. **Snap** to pixels or to 1/2, 1/4 or 1/8 of the tile.
4. Tick **Collision**, **Occluder** and **Nav**. With no shape selected, the boxes set the uses of new
   shapes. A selected shape also shows **One-way**, **Occluder layers** and **Occluder mode**.
5. **Full tile** adds a whole-tile rectangle. **Copy shapes** and **Paste shapes** copy every shape of a
   tile to another tile.
6. Every change is one undo step. Shapes are saved with the map: into the `.tsx` for an external
   tileset, or into the map for an embedded one. The file is written as Tiled writes it.
7. Turn on **View › Tile Shapes** (or the **Tile Shapes** box over the canvas) to see the shapes of
   every placed tile, flipped as the cell is: collision red, occluder yellow, nav blue.

A polygon needs at least 3 points: closing one with fewer saves nothing, and the tool says why.
Point and text objects from Tiled are kept but not edited. Turned shapes can be moved but not
reshaped.

**Drawing them in Tiled:**
1. Open the tileset, select a tile, and open **Tile Collision Editor**.
2. Draw a rectangle, polygon, polyline or ellipse. Rotated shapes work.
3. Say what the shape is for, in one of two ways:
   - set the object's **Class** to `collision`, `occluder` or `nav`;
   - add a string property `use` with a comma list, such as `collision,occluder` (it wins over the class).

   A shape with neither counts as `collision`.
4. Optional properties:
   - `oneWay` (bool): a one-way collision shape;
   - `occluderLayers` (int) and `occluderMode` (`BEHIND` or `FULL`): as for `Occluders.fromMapObjects`.

Point and text objects are ignored, with a warning in the log.

**Using them in a game:**
```java
TileMap map = TileMap.load(assets, "maps/cave.tmx", 16f);

Occluders.fromTileShapes(lighting.occluders(), map.shapes(), 1);   // shadows from per-tile shapes
physics.addTileGrid(map.collision());                              // Box2D: whole solid cells, as before
physics.addTileShapes(map.shapes());                               // Box2D: slopes, half blocks, round rocks
PathPlanner planner = new PathPlanner(map.navGrid(4, true));       // AI: a grid 4x finer than the tiles
```

| Use | Read by | Result |
| --- | --- | --- |
| `collision` | `Box2dSystem.addTileShapes` | static fixtures: rectangles and convex polygons of up to 8 points become polygons, circles become circles, everything else becomes a chain |
| `occluder` | `Occluders.fromTileShapes` | shadow outlines; a shape's own `occluderLayers` and `occluderMode` win |
| `nav` | `TileMap.navGrid(n, ...)` | sub-cells whose centres lie inside the shape are blocked |

`navGrid(n, collisionShapesBlock)` makes a grid `n` times finer than the map (1, 2, 4 or 8). A sub-cell
is blocked when:
- its tile is solid;
- its centre is inside a `nav` shape;
- or, when you pass `true`, its centre is inside a `collision` shape that is not one-way.

A finer grid makes A* slower: 4× finer means 16× the cells. Use 2 on large maps.

Points to know:
- A `nav` shape marks **blocked** area. In Godot, a navigation polygon marks **walkable** area, so this
  is the opposite.
- Shapes do not change `map.collision()`. A tile with a half-height collision shape and no `solid`
  property does not block the kinematic engine.
- The class must be saved as the object's `type` attribute, as Tiled 1.10 and later do. Files saved by
  Tiled 1.9 write `class=`, which the map loader cannot see. For those, use the `use` property.
- An animated tile uses the shapes of the tile that is placed, for every frame.
- Neighbouring shapes are not merged. A Box2D body sliding along a row of shaped tiles can catch on a
  seam. Use whole solid cells for long flat ground.
- `map.shapes().contains(x, y, TileShapeUse.NAV)` and `inCell(x, y, use, out)` answer questions in your
  own code.
- Stacked occluder shapes (a pillar several tiles tall) are separate outlines, so each tile can shade the
  face of the one next to it. For a tall wall, a solid cell or one object-layer rectangle looks cleaner.

**The demo.** `demos/demo-tile-shapes` is one room built only from shaped tiles: slopes (one of them
flipped), half blocks, a round rock, a one-way plank and thin pillars.
- Crates fall and tumble in Box2D.
- A lamp flies on a grid four times finer than the tiles, round the pillars, which cast thin shadows.
- Click or tap to send the lamp somewhere, press Space to drop a crate, press N to show the nav cells that
  shapes block, and press F3 to show the Box2D bodies.
- Run it with `./gradlew :demos:demo-tile-shapes:desktop:run`. Its `RoomTest` loads the same map headless.

### 3.2 Without per-tile shapes: draw them on an object layer
Shapes can also be drawn **on the map**, on object layers, instead of on the tiles. You draw them once
per place, not once per tile. This is the way to give the kinematic engine half blocks, and to add a
shape in one place only. Use one object layer per purpose:

| Layer (your choice of name) | Purpose | How the game uses it |
| --- | --- | --- |
| `occluders` | light shadows | `Occluders.fromMapObjects(lighting.occluders(), map, "occluders", 1)`: rectangles, polygons, lines and ellipses; per-object `occluderMode` and `occluderLayers` |
| `fine-collision` | half blocks, thin walls (kinematic engine) | a finer `TileGrid` added with `collision.addTileGrid(grid, layer)` (code below) |
| `nav-blockers` | areas AI must walk round | the same finer `TileGrid`, passed to `PathPlanner` |
| `physics` | Box2D slopes and odd shapes | one `STATIC` `RigidBody` entity per object, a `BOX` or a `CIRCLE` |

**Occlusion** needs no code beyond that one line. It already accepts every shape Tiled draws.

**A finer grid for collision and navigation.** The kinematic engine (`Collision`) and `PathPlanner` both
work on a `TileGrid`, and `Collision` accepts several grids of different cell sizes. Build a grid two or
four times finer than the map, and mark the sub-cells that the rectangles on an object layer cover:
```java
static TileGrid fineGrid(TileMap map, String objectLayer, int s, boolean copySolidCells) {
    TileGrid tiles = map.collision();
    TileGrid fine = new TileGrid(tiles.width() * s, tiles.height() * s,
            tiles.cellWidth() / s, tiles.cellHeight() / s);
    if (copySolidCells) {
        for (int y = 0; y < fine.height(); y++) {
            for (int x = 0; x < fine.width(); x++) {
                fine.setSolid(x, y, tiles.solid(x / s, y / s));
            }
        }
    }
    float scale = map.tileWidth() / map.tiled().getProperties().get("tilewidth", 16, Integer.class);
    for (MapObject o : map.tiled().getLayers().get(objectLayer).getObjects()) {
        if (!(o instanceof RectangleMapObject r)) {
            continue;                                  // rectangles only in this sketch
        }
        Rectangle b = r.getRectangle();                // pixels, y up
        for (int y = 0; y < fine.height(); y++) {
            for (int x = 0; x < fine.width(); x++) {
                float cx = (x + 0.5f) * fine.cellWidth() / scale;
                float cy = (y + 0.5f) * fine.cellHeight() / scale;
                if (b.contains(cx, cy)) {
                    fine.setSolid(x, y, true);
                }
            }
        }
    }
    return fine;
}

// Kinematic: whole solid cells as today, plus half-tile blocks from the object layer.
collision.addTileGrid(map.collision(), 0);
collision.addTileGrid(fineGrid(map, "fine-collision", 2, false), 0);

// AI: solid cells and the nav blockers, at quarter-tile resolution.
PathPlanner planner = new PathPlanner(fineGrid(map, "nav-blockers", 4, true));
```
Limits of the workaround:
- the kinematic engine collides with boxes only, so a slope becomes **steps**;
- the shapes are drawn per place, so moving a tile does not move its shapes;
- a finer grid makes A* slower (4× finer means 16× the cells). Use 2 on large maps.

**Box2D** handles slopes and round shapes. Place one static body per object: a `BOX` (`width`,
`height`) or a `CIRCLE` (`radius`) `RigidBody` with `type = BodyType.STATIC` (see `06-box2d.md` §5).
Polygon bodies are not available yet.

---

## 4. Autotiling: the layouts Ember2D supports

### 4.1 The idea
Autotiling picks a tile for each cell of a terrain from which **neighbours are the same terrain**.
The layouts differ in which neighbours they look at:

```
 NW  N  NE        wang16 looks at N, E, S, W                          (16 cases)
 W   ■  E         blob47 looks at all 8, a corner only if both
 SW  S  SE               of its edges are the same terrain            (47 cases)
                  Tiled corner/edge/mixed Wang sets: per corner or edge colour
```

### 4.2 Bitmask tables (`*.autotile.json`)
A bitmask table belongs to one tileset and paints one terrain. It says which tile to use for each
**mask**: a number made by adding up the bits of the neighbours that are the same terrain.

| Layout | Bits | Masks | Tiles you need |
| --- | --- | --- | --- |
| `wang16` | N 1, E 2, S 4, W 8 | 0 – 15 | 16 |
| `blob47` | N 1, NE 2, E 4, SE 8, S 16, SW 32, W 64, NW 128; a corner counts only when both its edges are set | 47 values between 0 and 255 | 47 |

What else a table can hold:
- **Variants:** a mask may list several tiles, with weights:
  `"15": {"tiles": [29, 31], "weights": [3, 1]}`.
- **`fill`:** a tile used for any mask that has no tiles. With a fill, an unfinished table still
  works.
- **Tile ids:** ids are local to the tileset (0 is its first tile), counted left to right, top to
  bottom.

Where tables are used:
- **The Autotile tab:** set up and test tables (chapter 08 §10).
- **The Terrain brush (`T`):** paint with them on a map.
- **Layers › Re-autotile…:** repaint a whole layer from a terrain layer.
- **The procgen step:** `{"step": "autotile", "table": "tiles/<id>", "kinds": [...], "layer": ...}`.
- **Load time:** `TerrainPainter.fromBitmaskTable(...)` followed by `autotile(map, ...)`.

### 4.3 Tiled Wang sets (in the `.tsx`)
You draw Wang sets in Tiled's Terrain Sets panel. Ember2D reads three types:

| Wang set type | What a tile describes | Full set for 2 terrains |
| --- | --- | --- |
| **Corner** | the terrain at each of the 4 corners | 16 tiles |
| **Edge** | the terrain on each of the 4 sides | 16 tiles |
| **Mixed** | corners and sides | up to 256 tiles |

- **Several terrains** in one set (grass, dirt, water…) are supported, and so are transitions
  between them. Where terrains meet at a corner, **later colours win**: list walls after floors.
- **Variants:** tiles with the same pattern are variants. Tiled's tile `probability` and colour
  `probability` set how often each appears.
- **Where Wang sets are used:**
  - the procgen `paint` step;
  - **Layers › Re-autotile…** in the editor;
  - `TerrainPainter.fromWangSet(...)` at load time.
- **The Terrain brush does not paint Wang sets.** Paint them with Tiled's own terrain brush, or
  paint a terrain layer and use Re-autotile.

### 4.4 Painting a whole layer from a terrain layer
This is the "terrain layer" workflow, done at load time or with **Re-autotile…** in the editor:
1. Make one plain tile per terrain, and give it the property `terrain = <name>`.
2. Paint the rough shape with those tiles on a layer, for example `terrain`.
3. The painter turns that layer into the finished tiles on another layer, for example `ground`.

This is the easiest way to redraw a level's shape later: edit the rough `terrain` layer, then
re-autotile.

---

## 5. Compared with Godot

### 5.1 Godot 3.x autotile (bitmask modes)

| Godot 3.x | Tiles | Ember2D equivalent | Supported |
| --- | --- | --- | --- |
| Single tile | 1 | a tile in a tileset | yes |
| Atlas (with priority = random weight) | any | a tileset; random weights come from table variants or Wang probability | yes |
| Autotile **2×2** (corner bits) | up to 15 (16 with the empty one) | Tiled **corner** Wang set | yes: Re-autotile, procgen `paint`, load time; not the Terrain brush |
| Autotile **3×3 minimal** | 47 (or 16 using "ignore" bits) | **`blob47`** table (or `wang16` for the 16-tile kind) | yes: everywhere, including the Terrain brush |
| Autotile **3×3** (full) | up to 256 | none exactly | **no** (see below) |
| Collision shapes per tile | — | `solid` / `oneWay` per cell | partly: whole cells only |
| Occlusion, navigation per tile | — | — | no |
| Icon tile | — | — | not needed |
| Priority among matching tiles | — | weights on variants | yes |
| `_is_tile_bound` (bind autotiles together) | — | several terrains in one Wang set | partly |

**Why the full 3×3 mode is missing.** Godot's full 3×3 mode treats a diagonal neighbour as mattering
even when its edges are not set. That gives up to 256 different tiles. Ember2D's `blob47` follows the
3×3 minimal rule instead: a corner counts only when both its edges do. **Any 3×3 tileset still works
as a 47-tile set:** use the 47 tiles that match the minimal masks. The extra tiles of a 256 set only
change the art of a few cases, such as a lone diagonal neighbour.

A Tiled **mixed** Wang set can describe 256 patterns. However, Ember2D resolves a shared corner by
terrain order ("later colour wins"), not as "this diagonal cell only", so it is not an exact
replacement for Godot's full 3×3.

### 5.2 Godot 4.x terrains (the current docs)
Godot 4 replaced autotiles with **terrain sets** on ordinary atlas tiles. A terrain set has one of
three modes.

| Godot 4.x | Looks at | Ember2D equivalent | Supported |
| --- | --- | --- | --- |
| Match Corners and Sides | all 8 neighbours | `blob47` table (one terrain on empty), or a Tiled **mixed** Wang set (several terrains) | yes |
| Match Corners | 4 corners | Tiled **corner** Wang set | yes (not the Terrain brush) |
| Match Sides | 4 sides | `wang16` table, or a Tiled **edge** Wang set | yes |
| Several terrains with transitions | — | Tiled Wang set with several colours | yes (Re-autotile, procgen, load time) |
| Paint mode **Connect** | joins existing terrain | the Terrain brush | yes |
| Paint mode **Path** | joins only this stroke | — | no |
| Alternative tiles (flip H/V, transpose) | — | flip bits on the cell (`X`, `Y`, `Z` on the brush) | yes for placed tiles; autotile results are not flipped |
| Per-tile probability | — | table weights, Wang `probability` | yes |
| Per-tile z-index, y-sort origin, modulate, material | — | per layer: render layer, opacity, tint | per layer only |
| Physics layers (polygons) | — | per-tile `collision` shapes (§3.1) for Box2D; `solid` / `oneWay` per cell for the kinematic engine | yes with Box2D; whole cells for the kinematic engine |
| Occlusion, navigation layers | — | per-tile `occluder` and `nav` shapes (§3.1): `Occluders.fromTileShapes`, `TileMap.navGrid` | yes; nav shapes mark blocked area, and paths use a finer grid, not a navmesh |
| Custom data layers | — | Tiled tile properties | yes |
| Patterns | — | multi-tile brush and copy/paste in the Map tab | yes, but not saved in the tileset |
| Scene tiles | — | Tiled objects / scene entities | no (by design) |
| Square tiles | — | orthogonal maps | yes |
| Isometric, half-offset, hexagon | — | — | no (opens read-only) |
| Texture padding against bleeding | — | spacing + extruded edges in the image | manual (§2.3) |

**In short:** everything a 2D tile game needs for square grids is covered:
- single tiles and atlases;
- 16-tile edge sets, 16-tile corner sets and 47-tile blob sets;
- several terrains with transitions, through Tiled Wang sets;
- random variants, animated tiles, flips;
- per-cell collision.

Not covered:
- Godot's full 256-tile 3×3 mode;
- Path paint mode;
- partial collision shapes for the kinematic engine (Box2D has them; §3.1, §3.2), and a navigation mesh;
- non-square grids.

---

## 6. Recognise your tileset's layout

Count the full tiles of one terrain, without decorations:

| You have | It is | Use |
| --- | --- | --- |
| 16 tiles: corners, sides, ends of 1-wide lines, a single tile, no inner corners | edges only | `wang16` |
| 16 tiles where every corner is either "in" or "out" (2×2 / corner style) | corners | Tiled corner Wang set |
| **47 tiles** including inner corners and every mix of them | **blob** (3×3 minimal) | **`blob47`** |
| about 256 tiles | full 3×3 | `blob47` with the 47 minimal tiles |
| a 3×3 block + a few inner corners (about 13–20 tiles) | "RPG Maker / simple" style | `blob47` with variants reused, or `wang16` + `fill` |

**Finding a tile's mask.** Look at the tile's four sides and four corners:
1. A side whose terrain reaches the tile's edge means that neighbour is the same terrain: add its
   bit.
2. A corner whose terrain fills the very corner means the diagonal neighbour is also the same
   terrain: add its bit, but only if both edges beside it are set.

In the Autotile tab every mask is drawn as that 3×3 picture, so you can match tiles to pictures by
eye.

---

## 7. Worked example: `assets/stomp-quest/Dirt-Green-Tiles-1-Sharp.png`

### 7.1 What the sheet is
- **Image:** 176 × 80 px PNG; **16 × 16** tiles, **11 columns × 5 rows**; no margin, no spacing.
- **Tiles:** 47 full tiles, plus tile 44 (a partial grass overhang, for decoration) and 7 empty slots
  (10, 21, 45, 46, 47, 53, 54).
- **Terrain:** brown **dirt** framed by a mossy rim with a dark outline. The rim is inside the dirt
  cells, so cells that are not dirt stay empty and show whatever is behind them: a background
  layer, sky or another terrain.
- **Layout:** exactly the **47-tile blob** (`blob47`). Each of the 47 tiles has one distinct mask,
  derived from the pixels, so the table needs no variants and no `fill`.

Tile ids, as Tiled and Ember2D count them:

```
 0  1  2 |  3 |  4  5  6  7 |  8  9 [10]
11 12 13 | 14 | 15 16 17 18 | 19 20 [21]
22 23 24 | 25 | 26 27 28 29 | 30 31 32
33 34 35 | 36 | 37 38 39 40 | 41 42 43
44 [45 46 47] | 48 49 50 51 | 52 [53 54]
```
Reading the sheet:
- 0–24 (the left 3 × 3 block): the outer corners, edges and centre (12) of a big area.
- 3 / 14 / 25: the top end, middle and bottom end of a vertical 1-wide path.
- 33 / 34 / 35: the left end, middle and right end of a horizontal path.
- 36: a single dirt cell.
- Everything else: inner corners and their mixes.

### 7.2 The ready-made table
This table was derived from the image and checked with the game's parser. The parser accepted it:
0 missing masks, no problems. The test pad painted it seamlessly. Save it as
`assets/tiles/dirt.autotile.json` in your game:

```json
{
 "version": 1,
 "layout": "blob47",
 "terrain": "dirt",
 "tiles": {
  "0": 36,
  "1": 25,
  "4": 33,
  "5": 37,
  "7": 22,
  "16": 3,
  "17": 14,
  "20": 4,
  "21": 48,
  "23": 15,
  "28": 0,
  "29": 26,
  "31": 11,
  "64": 35,
  "65": 40,
  "68": 34,
  "69": 41,
  "71": 39,
  "80": 7,
  "81": 51,
  "84": 8,
  "85": 52,
  "87": 42,
  "92": 6,
  "93": 31,
  "95": 50,
  "112": 2,
  "113": 29,
  "116": 5,
  "117": 32,
  "119": 20,
  "124": 1,
  "125": 30,
  "127": 28,
  "193": 24,
  "197": 38,
  "199": 23,
  "209": 18,
  "213": 43,
  "215": 19,
  "221": 9,
  "223": 17,
  "241": 13,
  "245": 49,
  "247": 16,
  "253": 27,
  "255": 12
 }
}
```

The same mapping, read the other way round (tile → mask) for checking by eye:

| Tile | Mask | Same-terrain neighbours |
| --- | --- | --- |
| 0 | 28 | E, SE, S (top-left corner) |
| 1 | 124 | E, SE, S, SW, W (top edge) |
| 2 | 112 | S, SW, W (top-right corner) |
| 11 | 31 | N, NE, E, SE, S (left edge) |
| 12 | 255 | all eight (centre) |
| 13 | 241 | N, S, SW, W, NW (right edge) |
| 22 | 7 | N, NE, E (bottom-left corner) |
| 23 | 199 | N, NE, E, W, NW (bottom edge) |
| 24 | 193 | N, W, NW (bottom-right corner) |
| 36 | 0 | none (a single cell) |
| 9 | 221 | all four sides, SE and NW only |

### 7.3 Step by step in the editor
1. **Create a game** (or open yours) and select it in the Workspace.
2. **Make the tileset:** `File › New Tileset from Image…`.
   1. Pick or copy in `Dirt-Green-Tiles-1-Sharp.png`.
   2. Set tile size **16 × 16**, margin **0**, spacing **0**. The grid shows 11 × 5 = 55 tiles.
   3. Name it **`dirt`**, so the file is `dirt.tsx`. The editor then guesses the tileset for
      `dirt.autotile.json` by itself.
3. **Collision (if dirt is ground):** in a Map tab's tileset palette, tick **`solid`** on the 47
   dirt tiles, or only on the ones your game should collide with. For a top-down game where dirt
   is a path, leave them unticked.
4. **Make the table.** Choose one:
   - `File › New Autotile Table…`: id `dirt`, layout **blob47**, terrain `dirt`, tileset `dirt.tsx`.
     Then assign the 47 masks in the Autotile tab: click a mask, then its tile.
   - **Or** save the JSON from §7.2 as `assets/tiles/dirt.autotile.json`, then run
     `./gradlew assetManifest -Pgame=<game>` so the manifest knows the table.
5. **Check it:** `File › Open Autotile Table › tiles/dirt.autotile.json`.
   - All 47 masks should be green and the status should read *Missing 0*.
   - Drag on the **test pad** to try shapes: blocks, 1-wide paths, holes, diagonals.
6. **Paint a map:**
   1. Open or create a 16 px map that uses `dirt.tsx`.
   2. Select the tile layer to paint, for example `ground`.
   3. Press **`T`** (Terrain) and pick `dirt.autotile.json` in the Terrain section.
   4. Drag to draw dirt and `Shift`+drag to remove it. Each drag is one undo step.
7. **Save** (`Ctrl+S`) and press **F5**: the game shows exactly these tiles.

### 7.4 Using the table outside the editor
- **Procgen** (`06-procgen.md`): in a pipeline whose `tiles` map uses `dirt.tsx`, add
  `{"step": "autotile", "table": "tiles/dirt", "kinds": ["dirt"], "layer": "ground"}`.
- **Hand-made rough maps:**
  1. Add one plain "dirt" tile with the property `terrain = dirt`. For example, draw it in empty
     slot 10.
  2. Paint the rough shape with it on a `terrain` layer.
  3. Either use **Layers › Re-autotile…** with the table (output `ground`), or at load time call
     `TerrainPainter.fromBitmaskTable(json, file).autotile(map, "terrain", "ground", firstgid, rng)`.

### 7.5 Variations
- **More looks for big areas:** draw a second centre tile, for example in slot 21. In the Autotile
  tab, click mask 255 and `Shift`+click the new tile. Give it a lower weight if it should be rarer.
- **Ground under the dirt:** this sheet has no plain grass tile. If you want grass everywhere
  around the dirt, draw a plain tile into an empty slot and fill a layer *below* the dirt layer
  with it.
- **Other sheets in the same layout:** sheets drawn on the same 11 × 5 template (other colours of
  this pack) can reuse the table unchanged. Copy it under a new id and pick their tileset.

---

## 8. Drawing your own 47-tile sheet

A checklist:
1. **Size:** pick a tile size and keep it for the whole game (16 px here).
2. **What to draw:** the centre, 4 edges, 4 outer corners, 4 inner corners, the end pieces and
   middles of 1-wide paths, the single cell, and the mixed inner-corner cases. That is 47 in total.
3. **Edges:** draw the terrain's edge *inside* the tile and keep the tile's outer pixels consistent
   on every side. A side that continues must touch the tile edge with the same pixels on both
   tiles.
4. **Grid:** keep the tiles on a strict grid. Add 1–2 px spacing with extruded edges if you see
   seams (§2.3).
5. **Saving:** save as PNG and import with *New Tileset from Image*.
6. **The table:** make it in the Autotile tab, then test every shape on the test pad before
   painting maps.

---

## 9. Limits and troubleshooting

| Symptom | Cause | Fix |
| --- | --- | --- |
| Masks red, *The game will refuse this table* | masks without tiles and no `fill` | assign them, or set **Pick fill** |
| Wrong tiles everywhere | the table's tileset is not the one its ids refer to | pick the right tileset in the Autotile tab header and the Terrain section |
| Shapes look broken at diagonals | a tile assigned to the wrong mask | compare the tile with the mask's 3×3 picture; check on the test pad |
| A corner tile appears where an inner corner was expected | the sheet is a full 3×3 (256) set used as `blob47` | expected: only the 47 minimal cases are told apart |
| The Terrain brush does nothing | refused table, no tileset picked, or a locked/hidden layer | see the Terrain section's message |
| Wang set not offered in Re-autotile | the tileset is embedded in the map, or has no Wang sets | use an external `.tsx` with a Wang set made in Tiled |
| Thin lines between tiles | texture bleeding | spacing + extruded edges (§2.3) |
| Map opens read-only | isometric/hex/infinite map, or a feature the editor cannot write | edit in Tiled, or save it orthogonal and finite |
| Shapes drawn in Tiled's Tile Collision Editor do nothing | the game never calls `addTileShapes`, `fromTileShapes` or `navGrid`; or the class is unknown or saved as `class=` by Tiled 1.9 (see the log); or you expect the kinematic engine to use them | call the adapters (§3.1); use a `use` property; for kinematic half blocks use §3.2 |
