# 08 — The editor

The Ember2D editor (`tools/editor`, ADR-027) is a desktop workbench beside your games. It works on
your source files and runs your games through Gradle. It does not replace Tiled, the in-game dev
tools (F1) or the Gradle commands in chapter 06, and none of its code ships in a game.

This chapter covers what the editor does today:
- the workspace and games;
- a scene's entities and components, with typed fields;
- the scene file the game loads;
- scene settings (map, camera, music);
- the Scene View: the scene drawn as the game draws it, with click to select and drag to move;
- maps: painting tiles, tileset collision flags, layer order, render layers and parallax, new maps
  and tilesets, with Tiled still able to open every file;
- autotile tables: setting up bitmask rules, a terrain brush, and re-autotiling a layer;
- animations: clip sets and state machines, checked by the game's own code, with a preview and a
  simulator that run the game's animation systems;
- playing the game with live reload;
- pausing, stepping and inspecting the running game, and applying a live value to the scene;
- undo and redo.

Prefab and other content tools and the release manager come in later Phase 7 tasks.

> Status: draft for the developer's review at the Phase 7 gate. Not approved yet. Covers I-1330 to
> I-1346 (F-042 to F-051), I-1354 (F-056, maps), I-1355 (F-057, autotile) and
> I-1361 (F-058, animation).

## 1. Start the editor
```sh
./gradlew :tools:editor:run
```
The editor remembers the repositories you opened in `~/.ember2d/editor/workspace.json`. Removing a
repository from Recent Projects only edits that file.

## 2. The layout
| Place | Panel | What it is for |
| --- | --- | --- |
| Left | **Workspace** / **World** tabs | Repositories and games; the open scene's entities |
| Centre | **Scene** / **Scene View** / **Map** tabs | The open scene: file, state, Play/Stop, Scene Settings; the scene drawn as the game draws it; one tab per open map (§9) |
| Right | **Inspector** | The selected entity: name, tags, prefab, position, components |
| Bottom | **Task Output** / **Problems** tabs | Gradle output (and the running game's log); everything that needs fixing |
| Bottom edge | Status bar | Saved/unsaved, problem count, task status |

View › Reset Layout puts every panel back.

## 3. Workspace: repositories and games
1. **Open a repository.** Type its path in the Workspace panel and press **Open Repository**, or
   click it under Recent Projects. Every game under `demos/` is listed:
   - `built-in demo` for `demo-*` games;
   - `generated` for games made with `newGame`.
2. **Run a game.** **Run** starts `:demos:<game>:desktop:run`, the dev launcher with hot reload
   and the F1 dev tools. Task Output shows its log, and **Cancel Task** stops it.
3. **Create a game.** Fill in name, package and title, pick a template and press **Create Game**.
   This runs `newGame` (chapter 06 §1). Problems lists every invalid input together, and nothing is
   written.
4. **Remove a generated game.** Use the **…** button beside the game, then **Move to Recycle
   Bin…**:
   - The confirmation shows the exact `demos/<game>` folder.
   - The editor removes the game's lines from `settings.gradle` and moves the folder to the
     Recycle Bin.
   - It never deletes permanently. If the Recycle Bin is not available, it reports an error.
   - Built-in demos have no such action.

## 4. A scene's entities
Press **Open ECS World** beside a game. The World tab lists the entities of the game's scene file,
`core/assets/scenes/main.scene.json`. If there is no file yet, the list is empty and nothing is
written until you save.

- **World panel:**
  - **Add Entity** adds an entity, and **Remove Entity** or `Delete` removes the selected one.
  - The filter box matches name or ID; `tag:<text>` matches tags.
  - Entities are a flat list: the editor shows no parent/child relationships or system order.
- **Inspector**, for the selected entity:
  - **Name** and **Tags** (comma-separated).
  - **Prefab**: the manifest ID of a prefab, or none for an inline entity.
  - **Position**.
  - **Components**: pick a component in **Choose component** (or type its name: `Text`, `Sprite`,
    your own `Health`…) and press **Add Component**. Select a component to edit its fields.
- **Typed fields.** Each field gets a widget for its type: a number box, a checkbox, a text box, a
  list for enums, a colour picker, two or four numbers for vectors and rectangles, and a list for
  float arrays.
  - **Greyed fields are defaults.** They are not in the file. The value shown is the component's
    default, or the prefab's value for a prefab entity. Changing a field writes it to the file and
    shows an **x** that resets it.
  - **Raw JSON** switches a component type to the plain JSON view, and **Typed** switches back:
    ```json
    {"text": "Hi from the editor", "font": "font.pixel", "align": "CENTER"}
    ```
    Both views edit the same data.
  - **Wrong values are shown in red,** with the reason, and listed in Problems as *Component fields:
    Entity &lt;name&gt;: Type.field: reason*. A field the component does not have (a typo such as
    `txet`) gets a **Remove** button; the editor never drops it on its own.
  - **Entity references** (an `EntityRef` field) cannot be set from a scene file. They come from a
    Tiled object reference or from code, so the row is read-only.
- **The component schema.** The editor learns your components' fields by running
  `./gradlew :demos:<game>:core:componentSchema` when you open a game whose schema is missing or
  older than its code or prefabs. The result is `core/build/ember/component-schema.json`. After you
  change a component class in a kit, press **Refresh schema** in the Inspector. While there is no
  schema, components are edited as JSON.
- **Save** with `Ctrl+S` or File › Save Scene. The status bar says *Unsaved changes* until you do.
  - The first save creates the file and runs `assetManifest` for the game, which adds `scene.main`
    to its manifest.
  - If that task fails, Problems says so and gives the command to run by hand.
- **Close and delete:**
  - **File › Close Scene** asks before discarding unsaved changes.
  - **Scene › Delete Saved Scene…** shows the exact file and deletes only it.
- **Built-in demos can be edited but are never saved.** Add, remove and edit anything to see how
  it works; Save and `Ctrl+S` are off and the Scene panel says *Built-in demo: changes are never
  saved*. Closing, switching games or exiting drops the edits without asking. Create a game to
  author a scene you keep. This holds for every tab: maps, autotile tables and animations too.

## 5. The scene file
The editor writes the same format the runtime reads (F-045 and F-046). Here is
`demo-scene-settings`' scene, annotated:
```json
{
"version": 1,                                   // required, always 1
"settings": {                                   // optional; omitted when nothing is set
	"map": "map.level1",                        // a Tiled map's manifest ID
	"camera": { "position": [ 10, 7 ],          // camera start (optional)
	            "bounds": "map" },              // "map", or [x, y, width, height]; "zoom": n > 0 also allowed
	"music": { "id": "music.theme", "fade": 1.5 }   // "loop" defaults to true, "fade" to 0
},
"entities": [
	{
		"id": "5a1f0c2e-7b3d-4e8a-9c61-2d4b8f0e1a01",   // unique; for tools and error messages
		"name": "Player",
		"tags": [ "player" ],
		"prefab": "player",                       // spawned like PrefabLibrary.spawn
		"position": [ 6, 2.6 ]                     // [x, y] or {"x":…, "y":…}; default (0, 0)
	},
	{
		"id": "9e3b7d14-0c5a-4f2e-8b97-6a1c3d5e7f02",
		"name": "Sign",                           // no prefab: an inline entity with a Transform
		"position": [ 10, 7.5 ],
		"components": {
			"Text": { "font": "font.pixel", "text": "Walk right: parallax", "align": "CENTER" }
		}
	}
]
}
```
(The real file has no comments; JSON comments are shown here only to explain.)

- **Components on a prefab entity** override only the fields you give. A component the prefab
  lacks is added.
- **`Transform` is not allowed in `components`**: use `position`.
- **Unknown keys are errors**, at every level.

## 6. Loading the scene in your game
There are two ways, depending on whether the file has `settings`:

```java
// Entities only (demo-scene-data):
IntArray spawned = new SceneSpawner(context.prefabs(), context.assets()).spawn(world, "scene.main");

// Everything, including map, camera and music (demo-scene-settings, and new games from the blank template):
LoadedScene level = new SceneLoader(context.assets(), context.prefabs(), context.renderer(), context.audio(),
        context.time()).load(world, "scene.main", sprites);
```
`SceneLoader` does the following in order:
1. checks the whole file;
2. loads the map and spawns the map's Tiled objects;
3. spawns the scene's entities;
4. attaches the map renderer to your `SpriteRenderSystem`;
5. sets the camera position and zoom;
6. gives the bounds to every `CameraFollow` that has none yet;
7. starts the music.

`LoadedScene` returns the map, the map's entities, the scene's entities and the camera bounds.

**Errors are reported together.** An invalid file throws one `SceneDataException` listing every
problem, with file, entity and field, and nothing is spawned.

**New games load the scene by themselves.** A game created with the blank template (§3) calls
`SceneLoader` in its `MainScene` when the manifest contains `scene.main`. Until then it shows its
title.

## 7. Scene Settings: map, camera, music
Scene Settings is a section of the Scene panel. Its fields:
- **Map**: the game's `map` IDs from its manifest. With a map selected you also see:
  - its **asset group**, with the exact line to put in your scene:
    ```java
    @Override
    protected String assetGroup() {
        return "level1";   // asset tools put each map in a group named after it
    }
    ```
  - an **Edit map** button, which opens the map in a Map tab (§9);
  - a table of the map's layers: name, kind (tiles, image, objects, group), effective parallax and
    offset. Change them in the Map tab, or in Tiled.
- **Camera**: start position and zoom (each with its own checkbox), and **Bounds**: none, `map` or
  custom `x, y, width, height`.
- **Music**: the game's `music` IDs, with fade-in seconds and loop.

`demo-scene-settings` shows the result: a 64-tile map with a sky at parallax 0.15 and hills at 0.5,
a camera that follows the player and stops at the map's edges, and music. Run it with
`./gradlew :demos:demo-scene-settings:desktop:run`.

## 8. The Scene View
The **Scene View** tab, beside Scene, draws the open scene with the engine's own map renderer: the
map's tile and image layers in Tiled order, then each entity's `Sprite` and `Text`. A prefab entity
shows the prefab's sprite or text with the scene's fields on top (this uses the component schema,
§4). An entity with nothing to draw is a green cross with its name.

| To | Do |
| --- | --- |
| Pan | Middle-drag, or hold `Space` and drag |
| Zoom | Mouse wheel (around the cursor) |
| Select an entity | Click it; clicking empty space clears the selection |
| Move the selected entity | Drag it; hold `Ctrl` to snap to the map's tile size (1 unit without a map) |
| Frame the selection | `F` |
| Back to the scene camera start | `Home`, or the **Home** button |

- **Moving is a normal edit.** One drag is one undo step, *Undo Move Entity*, and the Inspector shows
  the new position while you drag. Built-in demos can be viewed and selected, not moved.
- **Parallax matches the game.** Each layer sits where the game camera, centred where the view is
  centred, would draw it. Pan sideways and a layer at parallax 0.5 moves at half the speed of the
  ground.
- **Overlays** (toolbar checkboxes): **Frame** is the game camera's view at the scene camera start
  (virtual resolution x zoom); **Bounds** is the camera bounds (`map` or custom); **Grid** is the
  map's tiles; **Markers** shows the crosses.
- **Resolution.** The editor does not run your game's code, so it reads the virtual size and pixels
  per unit from the first plain `config.virtualWidth = 480;`-style lines in your sources, or uses
  320 x 180 at 16. Change them in the toolbar if your game computes them; the editor remembers them
  per game in `~/.ember2d/editor/workspace.json`.
- **Missing assets** draw a magenta box. Problems lists the entity and the asset ID the manifest does
  not have.
- **Refresh** reloads the map, textures and fonts from disk after you change them in another tool.
- **What it does not show:** systems, animation playback, particles, lights, post-processing and the
  camera code of your game (for example a camera that follows the player). It is a still picture of
  what the scene file says. Play (`F5`) shows the real game.

## 9. Maps
The editor edits Tiled maps (TMX and TMJ) and their tilesets in place. Tiled can open every file
the editor writes, and the editor writes back everything it does not edit unchanged.

**Opening a map.** `File › Open Map` lists every map in the game's assets; Scene Settings has
**Edit map** for the scene's map. Each map opens in its own **Map** tab beside Scene View. The tab
title shows `*` while the map has unsaved changes.

**Read-only maps.** When a map is opened, the editor writes it in memory without changes and
compares the result with the file. If anything other than formatting differs, the map opens
read-only. The banner names the feature, for example an infinite map, an isometric map or zstd
compression. **Open in Tiled** edits it there. Built-in demo maps can be edited but never saved.

### The canvas
The canvas draws the map with the game's own map renderer. Parallax, offsets and opacity look as
they do in the game, as in the Scene View.

| To | Do |
| --- | --- |
| Pan | Middle-drag, or hold `Space` and drag |
| Zoom | Mouse wheel |
| Paint | **Brush** (`B`): click or drag; one drag is one undo step |
| Erase | **Eraser** (`E`): clears the cells the brush covers |
| Fill a rectangle | **Rectangle** (`R`): drag; the brush repeats across it |
| Fill an area | **Bucket** (`G`): fills the connected cells that hold the same tile |
| Pick a tile from the map | **Picker** (`I`), or `Alt`+click with any tool |
| Select | **Select** (`M`): drag; `Esc` clears |
| Copy, cut, paste, delete | `Ctrl+C`, `Ctrl+X`, `Ctrl+V` (the clipboard becomes the brush), `Delete` |
| Flip or rotate the brush | `X`, `Y`, `Z` |
| Back to the whole map | `Home` |

- **Painting goes to the selected layer** in the Layers panel. Hidden, locked and non-tile layers
  are not painted. The line under the canvas tells you why.
- **Parallax and painting.** A layer at parallax 0.5 is drawn where the game would draw it, and the
  brush paints the cell drawn under the cursor. **Parallax off** draws every layer at factor 1 while
  you paint. The file is not changed.
- **Overlays:** **Grid** shows the selected layer's cells. **Collision** tints the cells the game
  makes solid (red) or one-way (yellow), from the `collision` layer and the tile flags. **Animate**
  plays animated tiles.

### Tileset palette
- **Choosing tiles.** Pick a tileset, then click a tile, or drag over several tiles to paint them
  as a block.
- **Tile details.** The selected tile shows:
  - its `solid` and `oneWay` checkboxes, which are the tile properties the game reads (chapter 02);
    collision is per whole cell. Partial shapes (slopes, half blocks, occluders, nav blockers) are
    drawn per tile in Tiled's Tile Collision Editor and read by the game (`08-tilesets-and-autotile.md`
    §3.1). A Tile Shapes mode in this palette is planned (spec F-067, editor slice);
  - its animation frames;
  - its other properties, read-only.
- **Shared tilesets.** Ticking a flag changes the tileset file, so every map that uses the tileset
  is affected. If other maps use it, saving first asks *This tileset is used by N maps*.

### Layers panel
- **The list.** The top of the list is drawn last, as in Tiled.
- **Eye and lock.** These hide or lock a layer in the editor only. Neither is saved.
- **Changing the order.**
  - Drag a layer onto another layer to put it just in front of that layer.
  - Drag a layer onto a group to put it in the group.
  - The arrow buttons move a layer up or down; **Out** moves it out of its group.
- **Adding and removing.** **+ Tiles**, **+ Group**, **Duplicate** and **Remove** work on the selected
  layer.
- **Settings of the selected layer:**
  - **Name.**
  - **Render layer.** This is the `renderLayer` property: the layer is drawn just before the sprites
    of that render layer. The list holds the names already used in the map and the open scene, plus
    `world`; you can also type a name. A group's value is inherited and shown as *(inherited)*.
  - **Parallax**, with the presets 1, 0.5, 0.25 and 0. 1 moves with the camera; 0 stays fixed.
  - **Offset, opacity and tint.**

  Values equal to Tiled's defaults are removed from the file, as Tiled does.

### Draw Order
The **Draw Order** section lists the order the game draws in: each render layer, the map layers
drawn on it (with their parallax), then *(sprites)*.

It is the *assumed order*: the map's render layers in Tiled order, then `world`, then the ones only
the scene's sprites use. A game that calls `renderer.setLayers(...)` with another order draws in that
order instead.

### Map properties
- **Size.** Set the width and height in tiles and choose an anchor. The anchor is the part of the
  map that stays in place, for example the top-left corner or the centre.
- **Objects.** Objects move with the tiles.
- **Tile size.** Shown only; it cannot be changed here.
- **Custom properties.** These are a table: add, edit or remove string, bool, int and float
  properties. Other types are kept and shown read-only.

### New maps and tilesets
- **`File › New Map…`** asks for:
  - a name (lower case);
  - the size in tiles and the tile size;
  - one of the game's TSX tilesets;
  - a layer preset:
    - *Empty*: `ground`.
    - *Side view*: `sky` (parallax 0.25), `far` (0.5) on `background`, `ground` on `world`,
      `front` on `foreground`, and `collision`.
    - *Top down*: `floor`, `walls`, `above`, `collision`.

  It writes `assets/maps/<name>.tmx`, runs the `assetManifest` task so the map gets its
  `map.<name>` ID, and opens it.
- **`File › New Tileset from Image…`** (also a button in New Map) works like this:
  1. Pick a PNG in the game's assets, or copy one in.
  2. Set the tile size, margin and spacing.
  3. The grid is drawn over the image, with the tile count. An image that does not divide evenly
     gives a warning.

  It writes `<name>.tsx` beside the image. Set collision flags in the palette afterwards.

### Saving, undo and Tiled
- **Saving.** `Ctrl+S` or **Save** saves the map that has focus, with every tileset you changed. Each
  file is written to a temporary file first. If any write fails, no file is replaced.
- **Live reload.** A running game reloads the map, as it does after a save in Tiled.
- **Undo.** `Ctrl+Z` and `Ctrl+Y` undo and redo in the focused Map tab. The editor keeps 100 steps
  per map. One stroke, one fill or one layer change is one step.
- **Unsaved changes.** Closing a Map tab, or the editor, with unsaved changes asks you to save,
  discard or cancel.
- **Open in Tiled.** This starts `tiled` from your `PATH`. If Tiled is not found, type its path in
  the Map tab. The editor remembers it in `~/.ember2d/editor/workspace.json`.
- **Not in the editor.** Placing and editing Tiled objects, Wang sets and infinite maps stay in
  Tiled.

## 10. Autotile tables and terrain
An autotile table (`tiles/<id>.autotile.json`, used by the procgen `autotile` step of
`06-procgen.md`) says which tile to draw for a terrain cell, given which of its neighbours are the
same terrain. The editor sets these tables up, checks them with the game's own `TerrainPainter`, and
paints with them.

Which images and autotile layouts work, how they compare with Godot's autotiles and terrains, and
a worked example for a 47-tile sheet, are in `08-tilesets-and-autotile.md`.

### The Autotile tab
**Opening a table.**
- `File › Open Autotile Table` lists the game's `*.autotile.json` files.
- `File › New Autotile Table…` asks for:
  - an id (the file becomes `tiles/<id>.autotile.json`);
  - the layout;
  - the terrain name;
  - the tileset.

  It writes an empty table and runs the `assetManifest` task.
- Built-in demo tables can be edited but not saved. A file that is not valid JSON opens read-only
  with the error.

**The header.**
- **Tileset.** The table's tile ids are local to one tileset, but the file does not say which. The
  editor remembers your choice in `~/.ember2d/editor/workspace.json`. The first time, it picks the
  TSX with the table's name (`cave.tsx` for `cave.autotile.json`), if there is one. If the table
  uses tile ids past the end of the chosen tileset, a red line says so (*This table uses tiles up to
  48, but edge16.tsx has 20 tiles*), with a button for the TSX named like the table.
- **Layout.**
  - `wang16` looks at the four edges: 16 masks.
  - `blob47` also looks at the corners. A corner counts only when both its edges do, which leaves
    47 masks.

  Changing the layout drops the masks the new layout does not have.
- **Terrain.** The name of the terrain the table paints.
- **Fill.** Click **Pick fill**, then a tile. The game uses the fill tile for masks that have no
  tiles; with a fill, the game accepts a table with missing masks.

**The masks.** Each mask is shown as a 3×3 picture: the orange centre is the cell, and light
squares are neighbours of the same terrain. Its tiles are shown beside the picture.

| Colour | Meaning |
| --- | --- |
| Red | No tiles and no fill: the game refuses the table |
| Amber | No tiles but the fill is used, or a warning (hover to read it) |
| Green | Assigned |

**Assigning tiles.**
1. Click a mask.
2. Click a tile in the tileset: it replaces the mask's tiles. `Shift`+click adds it as a variant.
3. With several variants, the game picks one at random, by weight. Edit the weights under the
   masks.
4. **Remove** drops one variant; `Delete` clears the mask.

**Checks.**
- **"Missing N"** counts the masks without tiles.
- **"The game will refuse this table: …"** lists the problems the game's own parser reports, for
  example *tiles: 3 mask(s) missing and no "fill": [5, 7, 13]*. You can still save; the save asks
  first.
- **Warnings** do not stop the game:
  - keys the game does not use (they are kept in the file);
  - tile ids outside the tileset;
  - weights that do not match their tiles.

**Test pad.** A 16 × 10 grid painted by the game's `TerrainPainter` from the unsaved table, with a
fixed seed. Left-drag turns terrain on, right-drag turns it off.

**Saving and undo.** These work as in the Map tab: `Ctrl+S`, `Ctrl+Z` and `Ctrl+Y` act on the
focused tab, with 100 steps, and the unsaved-changes prompts apply. The file keeps its form: an
unchanged table saves byte for byte, and keys the game does not use stay.

### The Terrain brush
The **Terrain** tool (`T`) in a Map tab paints a terrain instead of a tile.
1. Pick a bitmask table in the **Terrain** section.
2. If the map has more than one tileset, pick the one the table's ids refer to. The tileset you
   chose for the table in the Autotile tab is preselected.
3. Drag on the canvas to draw the terrain; `Shift`+drag removes it. The cell and its neighbours get
   the tiles the game's painter would give them. One drag is one undo step.

Good to know:
- A tile from the table counts as the terrain. Any other tile is left alone, and its neighbours
  treat it as "not this terrain". Painting over it replaces it.
- For masks with one tile, the result is exactly what the game's autotile gives. For masks with
  variants, each cell keeps the same variant every time you paint it.
- The brush paints only tile layers that are not locked, hidden or read-only.
- The brush works with bitmask tables. Wang sets are painted in Tiled, or with Re-autotile.

### Re-autotile a layer
**Layers › Re-autotile…** does in the editor what the game's `TerrainPainter.autotile` does at load
time:
- **Inputs:**
  - **Terrain layer.** Each tile's `terrain` property names its terrain.
  - **Output layer.** It is created after the terrain layer if it is missing.
  - **Painter.** A bitmask table with its tileset, or a Wang set from one of the map's TSX
    tilesets.
  - **Seed.**
- **Result.** The output layer is repainted, exactly as the game would paint it with the same seed.
  This is one undo step, and the terrain layer is not changed.

## 11. Animations
The Animation tab edits the two animation files of chapter 02:
- clip sets (`anim/<name>.clips.json`): which frames each clip shows, for how long, and its events;
- state machines (`anim/<name>.asm.json`): parameters, states and transitions.

The editor checks both with the game's own `AnimationLibrary` and `AsmLibrary`, and the preview and
the simulator run the game's own `AnimationSystem` and `AsmSystem`. What you see is what the game
does.

### Opening and creating
- `File › Open Animation` lists the game's `*.clips.json` and `*.asm.json` files.
- `File › New Animation…` makes a state machine for a clip set:
  1. Pick the clip set and a name.
  2. **Create** writes `<name>.asm.json` beside the clip set, with one state per clip, the first one
     initial, and no transitions.
  3. It runs the `assetManifest` task and opens the file.
- `File › Make Clips…` (also a button in the tab) runs the `makeClips` task of chapter 06 on
  - a folder of PNG strips (one clip per image; the frame size from `run (32x32).png`, or from
    **Frame**), or
  - an Aseprite JSON export (one clip per tag).

  **From** is relative to the game's assets (`gfx/hero` or `gfx/hero.json`). The dialog shows the
  file it will write and refuses to overwrite one. When the task ends, the editor updates the
  manifest and opens the new clip set.
- Built-in demo animations can be edited and simulated but not saved. A file that is not valid
  JSON opens read-only with the parser's message.
- **Show in Files** opens the file's folder in Explorer, Finder or the Linux file manager.

### Problems
Above the editor, **The game will refuse this file (N)** lists what the game would say about your
unsaved edits, for example *transitions[1].when: unknown parameter "groundd"*. The field each
problem is about gets a red underline; hover it to read the message.
- A state machine is checked against its clip set as the game would load it, including your
  unsaved edits to that clip set if it is open in another tab.
- **Save** on a file with problems asks first: **Save anyway** or **Cancel**.

### Clip sets
- **Default frame duration.** Used by clips without their own; empty means 0.1 s.
- **Clips.** The list on the left, with **Add**, **Duplicate**, **Rename** and **Delete**; the up and down
  arrows move the selected clip.
- **Source.** Where the frames come from:

  | Source | Fields |
  | --- | --- |
  | Sheet | the texture, the frame size, and the first and last frame (counted left to right, top to bottom) |
  | Atlas | the atlas and its region names, in order |
  | Aseprite | the export, its texture and the tag; frame durations come from the Aseprite file |

  Switching the source removes the old source's fields.
- **Frame duration** and **Mode** (`loop`, `once` or `pingpong`).
- **Events.** A name fired when the clip reaches a frame. **Add event** adds one; `x` removes it.

**The preview** plays the selected clip as the game's `AnimationSystem` does:
- **Play/Pause**; **Step** (one 1/60 s update); **Restart**; speed 0.25x to 4x;
- **Grid**, **Onion** (the previous frame at 30 % behind the current one) and **Checker**;
- zoom **Fit** or 1x to 8x.

The strip under it shows every frame. Click one to hold it.

### State machines
**The header.** The **Clip set** the machine uses, and its **Initial** state.

**Parameters.** A name and a type: `bool`, `int`, `float` or `trigger`. Renaming a parameter
rewrites every condition and `speedParam` that uses it. Deleting one leaves its conditions, which
then show a problem.

**States.**

| Column | Meaning |
| --- | --- |
| Name | Renaming rewrites `initial` and every transition's `from` and `to` |
| Clip | A clip of the clip set |
| Speed, x Param | The clip plays at `speed`, times the absolute value of the parameter if one is set |
| Exit | `exitOnFinish`: when a `once` clip finishes, go back to the initial state |

Deleting a state also deletes its transitions.

**Transitions.**
- **From** is a state or `*` (any state; it never re-enters the current state).
- **When** is a condition: `name`, `!name` or `name > 0.5` (`>` `>=` `<` `<=` `==` `!=`), joined
  by `&&`.
- **Prio** decides between transitions that are valid at the same time; on a tie the first one in
  the list wins, so the order matters. The arrows on each row move it up or down.
- **Min t** (`minTime`): seconds in the state before the transition may fire.
- **Exit t** (`exitTime`): fire only after this much of the clip (0 to 1), or when it has finished.

**The graph** draws the states as boxes and the transitions as arrows:
- the initial state has a green border, `*` has its own box, and states and transitions with a
  problem are red;
- the state the simulator is in is highlighted, and the arrow it took flashes;
- click a box or an arrow to select its row in the tables;
- drag boxes to arrange them, right-drag to pan, **Recenter** to bring them back.

Box positions are not part of the game's file. The editor keeps them in
`~/.ember2d/editor/workspace.json`.

**The simulator** runs the machine with the game's `AsmSystem` and `AnimationSystem`, at 60 updates
a second:
- Set the parameters on the left: a checkbox for `bool`, a drag field for `int` and `float` (`0`
  resets a float), and a button for `trigger`. A trigger lasts one update, as in the game.
- Under them: the state, the time in it, the clip and frame, the clip speed, and the last
  transition, for example *idle -> run (transitions[2])*.
- **Log** lists every state change and clip event with its time.
- The preview on the right shows the frame the game would draw.

Every edit takes effect at once, like the game's hot reload. While the file has problems, the
simulator keeps running the last valid version, as the game does.

### Saving and undo
These work as in the Map and Autotile tabs:
- `Ctrl+S`, `Ctrl+Z` and `Ctrl+Y` act on the focused tab;
- the editor keeps 100 steps;
- the unsaved-changes prompts apply.

An unchanged file saves byte for byte. Edits keep the file's indentation, line endings and
one-line arrays, and keys the game does not use stay.

If the file changes on disk (Make Clips, another editor), the tab reloads when you return to it.
If the tab has unsaved edits, it asks: **Reload (lose my edits)** or **Keep mine**.

## 12. Play from the editor
| Action | Shortcut | What happens |
| --- | --- | --- |
| Scene › Play, or **Play** | `F5` | Saves the scene if it has unsaved changes (and, the first time, waits for the manifest update), then starts the game's dev launcher |
| Scene › Stop, or **Stop** | `Shift+F5` | Ends the game |
| Save while playing | `Ctrl+S` | The running game reloads the file and restarts its current scene |

The line beside Play shows *Playing … – saving reloads the scene*, *Saved; updating the asset
manifest …* or *Stopped (exit code N)*.

**Live reload in a session:**
1. Press F5. The game window opens with your scene.
2. Move an entity in the Inspector and press `Ctrl+S`. The game shows it in its new place.

   Task Output logs:
   ```text
   [assets] Reloaded scene.main (scenes/main.scene.json) in 0 ms
   [hotreload] Restarting the current scene for the changed scene
   ```

**Rules:**
- The restart happens in dev runs only. A scene that overrides `onAssetReloaded` and returns true
  for the scene file handles it itself.
- If a save or the manifest update fails, the game does not start, and Problems says why.
- Built-in demos play without saving.
- Closing the game window or exiting the editor also ends the game.
- The game runs in its own window; a preview inside the editor comes later.

## 13. The running game: pause, step and live values
When Play starts the game, the game's dev tools connect back to the editor. The connection is local
to your machine and protected by a random token. The status bar then shows **Linked · running ×1.0**.
Games started any other way (a terminal, the Workspace panel's Run button) are not linked.

| Control | Shortcut | What happens |
| --- | --- | --- |
| **Pause** / **Resume** | `F6` | Freezes or continues game time |
| **Step** | `F7` | Runs one frame while paused |
| **time ×** slider | | Time scale from 0.1 to 4 (slow motion or fast forward) |

The shortcuts work while the editor window has focus. In the game window, `F1` still opens its own
dev tools.

**Live entities.** The World panel has two tabs:
- **Scene** is the scene file, as before.
- **Live** lists the running game's entities: index, name, tags and components, refreshed every
  second. The filter matches any of these.

Select a live entity and the Inspector shows **LIVE - not saved**, with the component values the
game has now, refreshed ten times a second. The values are read-only. To change a value while the
game runs, use the game's F1 Inspector.

**Apply to scene.** Each live component has an **Apply to scene** button. It copies the live values
into the scene entity with the same name:
- **Transform** applies the position.
- **Other components** write only the fields whose live value differs from what the scene already
  gives the entity. If the component came only from the entity's prefab, it is added to the entity.

The change is one normal edit (*Undo Apply Live Transform*). The scene becomes *Unsaved*: save to
keep it, or `Ctrl+Z` to take it back.

**Worked example:**
1. Press F5 on a game whose scene has an entity named Player. Wait for *Linked*.
2. Press `F6`, then `F7` a few times. The game moves one frame each time.
3. In World › Live, select Player. Its Transform shows where it stands.
4. Click **Apply to scene** on Transform. The Inspector reads *Applied Transform to scene entity
   Player*; the scene's Player has the live position.
5. Press `Shift+F5`. The link closes and the Live tab shows *The game is not running*.

**When Apply is off,** the Inspector says why:
- the live entity has no name;
- no scene entity has that name, or several do;
- the component schema does not know the component.

If the values already match, Apply says *Nothing applied: the scene already has these values*.

**When the link is not connected,** the game still runs and Stop still works:
- **Link not connected:** the game has not connected (yet).
- **Link lost:** the game closed the connection.

Task Output shows why.

## 14. Undo and redo
Every edit of the open scene can be taken back. This covers adding or removing entities and
components, every Inspector field and every Scene Settings field.

| Action | Shortcut |
| --- | --- |
| Edit › Undo *&lt;what&gt;* | `Ctrl+Z` |
| Edit › Redo *&lt;what&gt;* | `Ctrl+Y` or `Ctrl+Shift+Z` |

- **Steps match what you did.** Typing "Hello" into Name and clicking elsewhere is one step,
  *Undo Edit Name*. A typed component field works the same way (*Undo Edit Text.align*). Each
  button press, combo choice or checkbox is its own step.
- **Selection follows.** Undoing reselects the entity and component the edit was about, and the
  Inspector shows the restored values.
- **"Unsaved" follows the content.** If you undo back to what you last saved, the status bar shows
  *Saved* again, and exiting or switching games does not ask.
- **Inside a text field**, `Ctrl+Z` / `Ctrl+Y` undo your typing in that field, as in any text box.
  Click outside the field, or use the Edit menu, to undo scene edits.
- **Limits:**
  - the editor keeps the last 100 steps;
  - opening, closing or deleting a scene starts a new history (saving does not);
  - removing a game and Delete Saved Scene cannot be undone, which is why they ask first;
  - built-in demos have no history.

**Nothing in the file is lost.** Load and save keep every value of every component, including
fields no game uses. A scene file with a key the format does not know (for example from a newer
editor) does not open: Problems shows why, and the file is left untouched.

## 15. Shortcuts
| Shortcut | Action |
| --- | --- |
| `Ctrl+S` | Save the scene, or the focused map, autotile table or animation |
| `Ctrl+Z` | Undo (outside text fields) |
| `Ctrl+Y`, `Ctrl+Shift+Z` | Redo (outside text fields) |
| `Delete` | Remove the selected entity (World panel focused) |
| `F`, `Home` | Scene View: frame the selection; back to the camera start |
| `B` `E` `R` `G` `I` `M` `T` | Map tab: brush, eraser, rectangle, bucket, picker, select, terrain |
| `X`, `Y`, `Z` | Map tab: flip the brush horizontally, vertically; rotate it |
| `Ctrl+C` / `Ctrl+X` / `Ctrl+V`, `Delete` | Map tab: copy, cut, paste, delete the selection |
| `Alt`+click | Map tab: pick the tile under the cursor |
| `Ctrl` while dragging | Scene View: snap to the grid |
| `F5` | Play |
| `Shift+F5` | Stop |
| `F6` | Pause or resume the linked game |
| `F7` | Step one frame (paused) |
| `F1` (in the game) | In-game dev tools |

Exiting the editor with unsaved changes always asks you to save, discard or cancel. This applies to
File › Exit, the window's close button and `Alt+F4`.

## 16. Common mistakes
- **"Map map.level1 of scene scene.main is not loaded: return its asset group from assetGroup()".**
  The scene names a map, but the scene's `assetGroup()` does not return the map's group. Copy the
  line shown in Scene Settings into your scene class.
- **The game shows its title, not your scene.** This happens in two cases:
  - The manifest has no `scene.main`. Save once more, or run
    `./gradlew assetManifest -Pgame=<game>`.
  - The game was created before I-1342. Older games, and the demos, load their scenes in their own
    code. Add the `SceneLoader` call from §6.
- **`SceneDataException: … unknown component "Helth"`.** The component name in the Inspector does
  not match a registered component. Check the spelling and the game's `…Components` class.
- **A new field does not appear in the Inspector.** The schema is older than your change. Press
  **Refresh schema**; Task Output shows any compile error that stops it.
- **The Scene View's frame is a different size from the game window's view.** The game sets its
  resolution in code that the editor could not read. Type the values in the Scene View toolbar.
- **A `Text` entity shows nothing in the game.** Its `font` is unset, or its position is outside the
  camera's view (the camera starts at 0, 0). Set `font` to a font ID from the manifest, such as
  `font.pixel`.
- **Saving has no effect on a game started from a terminal.** Live reload needs the dev launcher
  (`desktop:run`), which F5 and Run use. A packaged or release game does not reload.
- **Save is greyed out on a demo.** Built-in `demo-*` games can be edited but never saved, by
  design. Create a game (or use `newGame`) to keep your work.
- **An autotile table shows numbers instead of tiles.** The wrong tileset is picked: the table's ids
  point past its end. Pick the right TSX in the Tileset box, or press the **Use …** button the red
  line offers.
- **Pause and Step stay greyed out.** The game is not linked. It was started outside Play, or it
  has no dev tools (a release build). Task Output shows *Refused a link connection* when the token
  did not match.
- **Apply to scene does nothing for an entity spawned by code.** Only entities placed in the scene
  have a scene entity to apply to; match them by giving them a unique name.
- **A map opens read-only.** The banner names the reason. Edit it in Tiled, or save it from Tiled
  without the feature the editor cannot write (for example, uncheck *Infinite*).
- **Painting does nothing.** The selected layer is locked, hidden or not a tile layer; the line
  under the canvas says which. Select a tile layer in the Layers panel.
- **A new map is not in the Scene Settings list.** The `assetManifest` task has not finished or
  failed; see Task Output, or run `./gradlew assetManifest -Pgame=<game>`.
- **The Terrain brush does nothing.** The table is refused by the game (the Terrain section shows
  why), no tileset is picked, or the layer cannot be painted. Fix the table in its Autotile tab.
- **The terrain shows the wrong tiles.** The table's tileset is not the one its ids refer to. Pick
  the right tileset in the Autotile tab header, or in the Terrain section.
- **The simulator does not leave a state.** Check the transition's **Min t** and **Exit t**, and
  its priority: an earlier or higher-priority transition may win. The log shows which transition
  fired, as *idle -> run (transitions[2])*.
- **A trigger seems to do nothing.** A trigger lasts one update. If no transition from the current
  state uses it in that update, it is gone, as in the game.
- **`Ctrl+Z` only removes a letter.** A text field still has focus, so the shortcut undoes typing in
  that field. Click an empty spot, or use Edit › Undo.

## 17. When something breaks
- **Problems panel:** save failures, manifest task failures, Scene Settings problems (bounds "map"
  without a map), component schema failures, wrong or unknown component fields, Scene View asset
  problems, maps that could not be opened or saved, and Play failures.
- **Task Output:** the Gradle output and the running game's log (`[hotreload]`, `[assets]`,
  `[scene]` lines and exceptions).
- **In the game:** F1 opens the dev tools (entity inspector, logs), as in chapter 02.
- **The scene file itself:** it is plain JSON in `core/assets/scenes/main.scene.json`. If the editor
  cannot open it, it shows the error and does not overwrite the file.
