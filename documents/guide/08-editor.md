# 08 — The editor

The Ember2D editor (`tools/editor`, ADR-027) is a desktop workbench beside your games. It works on
your source files and runs your games through Gradle. It does not replace Tiled, the in-game dev
tools (F1) or the Gradle commands in chapter 06, and none of its code ships in a game.

This chapter covers what the editor does today:
- the workspace and games;
- a scene's entities and components, with typed fields;
- the scene file the game loads;
- scene settings (map, camera, music, lighting);
- the Scene View: the scene drawn as the game draws it, with click to select and drag to move, and
  with the game's lighting, light gizmos and a Lighting panel;
- maps: painting tiles, tileset collision flags, layer order, render layers and parallax, new maps
  and tilesets, with Tiled still able to open every file;
- autotile tables: setting up bitmask rules, a terrain brush, and re-autotiling a layer;
- animations: clip sets and state machines, checked by the game's own code, with a preview and a
  simulator that run the game's animation systems;
- prefabs: creating, renaming and editing them with typed fields, checked against the game's
  components;
- assets: browsing the game's files beside its manifest, previewing them, importing new files,
  running the asset tasks, following references both ways, Project Health, and renaming an asset
  safely;
- playing the game with live reload;
- pausing, stepping and inspecting the running game, and applying a live value to the scene;
- undo and redo.

The release manager comes in a later Phase 7 task.

> Status: draft for the developer's review at the Phase 7 gate. Not approved yet. Covers I-1330 to
> I-1346 (F-042 to F-051), I-1354 (F-056, maps), I-1355 (F-057, autotile) and
> I-1361 (F-058, animation), I-1362 (F-059, materials), I-1363 (F-060, lighting), I-1351 (F-053, prefabs), I-1352 (F-054, assets) and I-1353 (F-055, references and health).
> Section "Worlds" (F-082, I-1441) added 2026-12-13 from the World tab and `demo-world-view`; waiting for review.

## 1. Start the editor
```sh
./gradlew :tools:editor:run
```
The editor remembers the repositories you opened in `~/.ember2d/editor/workspace.json`. Removing a
repository from Recent Projects only edits that file. The same file keeps the theme, the UI scale,
the open panels and Verbose Logging; the dock layout is kept beside it in `layout.ini`.

## 2. The layout
| Place | Panel | What it is for |
| --- | --- | --- |
| Left | **Workspace** / **World** / **Prefabs** / **Assets** tabs | Repositories and games; the open scene's entities; the game's prefabs (§12); the game's files (§13) |
| Centre | **Scene** / **Scene View** / **Map** tabs, **Asset Preview** | The open scene: file, state, Play/Stop, Scene Settings; the scene drawn as the game draws it; one tab per open map (§9), material (§11a) or particle effect (§11c); the selected file (§13) |
| Right | **Inspector** | The selected entity (name, tags, prefab, position, components), or the selected prefab |
| Bottom | **Task Output** / **Problems** / **Project Health** tabs | Gradle output (and the running game's log); problems in the open documents; the whole game's broken references, unused assets and build prerequisites (§13) |
| Top | Toolbar | Save, Undo, Redo (for the scene, map, table, animation or prefab you are working on); Play, Pause, Step, Stop; the open game and the running task |
| Bottom edge | Status bar | Saved/unsaved, problem count, task status |

The editor reopens with the panels where you left them. View › Reset Layout puts every panel back.

### Theme and size
- **View › Theme:** Dark (the default) or Light. Warnings, errors and the orange accent come from
  the theme, so both themes stay readable.
- **View › UI Scale:** 80 to 150 %. `Ctrl+=` and `Ctrl+-` step through the sizes, `Ctrl+0` goes
  back to 100 %. Text, spacing and the toolbar grow together.
- The editor uses Inter for text, JetBrains Mono for code, and Lucide icons on tabs, the toolbar,
  asset rows and the status bar. The fonts ship with the editor under their licences (SIL OFL 1.1
  and ISC). If they are missing, the editor uses the system font and shows text without icons.

## 3. Workspace: repositories and games
1. **Open a repository.** Type its path in the Workspace panel and press **Open Repository**, or
   click it under Recent Projects. Every game under `demos/` and `projects/` is listed under **Games**:
   - **Projects** (`generated`, made with `newGame`) first, then **Demos** (`built-in demo`, the `demo-*` games);
     each group folds open and shut;
   - the list is a box that scrolls; drag its lower edge to make it taller. **Recent Projects**, **Games** and
     **Create Game** are sections that fold too.
2. **Run a game.** **Run** starts `:projects:<game>:desktop:run` (`:demos:<game>:...` for a built-in demo; the same
   holds for every task path in this chapter), the dev launcher with hot reload
   and the F1 dev tools. Task Output shows its log, and **Cancel Task** stops it.
3. **Find a game.** Type in **Search games** to match names, or press **Tags** and tick tags: the list shows the
   games with any of the ticked tags. A game's tags show under its name; click one to filter by it (click again,
   or its `x` in the Showing row, to take it out).
4. **Tag a game.** Use the **…** button beside the game, then **Tags**:
   - Tick or untick **Demo**, **Platformer**, **Shooter**, **RPG**, **Custom**, or a custom tag another game has.
   - Type a new tag and press **Add** (or Enter). Tags are up to 24 characters; `rpg` is stored as `RPG`.
   - **Reset to defaults** goes back to the tags the editor gives a game you never tagged: demos get **Demo** and
     the genre in their name (`demo-platformer` gets **Platformer**, `demo-rpg` **RPG**, `demo-shooter`
     **Shooter**); generated games get **Custom**.
   - Tags are kept in `~/.ember2d/editor/game-tags.json`, beside `workspace.json`, by game folder. The games
     (and the demos) are not changed.
5. **Create a game.** Fill in name, package and title, pick a template and press **Create Game**.
   This runs `newGame` (chapter 06 §1). Problems lists every invalid input together, and nothing is
   written.
6. **Remove a generated game.** Use the **…** button beside the game, then **Move to Recycle
   Bin…**:
   - The confirmation shows the exact `projects/<game>` folder.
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
  `./gradlew :projects:<game>:core:componentSchema` when you open a game whose schema is missing or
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

## 6a. Several scenes per game
A game can have any number of scene files: a title screen, a town, every level. Each file in
`core/assets/scenes/` gets its own manifest ID from its path (F-070):

| File | Manifest ID |
| --- | --- |
| `scenes/main.scene.json` | `scene.main` |
| `scenes/town.scene.json` | `scene.town` |
| `scenes/levels/forest.scene.json` | `scene.levels.forest` |

The editor shows one scene at a time. The **Scene** panel's header has the list and the commands:

```text
ECS World: demo-scenes
[scene.forest ▼]  New...  Duplicate...  Rename...  Delete
```

- **Open another scene:** pick it in the list, or use **File › Open Scene**, or double-click a
  scene file in the Assets panel (**Open in World**). If the open scene has unsaved changes, the
  editor asks first: **Save and Switch**, **Discard and Switch** or **Cancel**. Each scene starts
  with a fresh undo history.
- **New Scene…** (File menu or **New...**): type a name such as `forest` or `levels/forest`
  (lower-case letters, digits, `-` and `_`; `/` makes folders). The dialog shows the file and the ID
  before you create it. **Empty** starts with no entities but keeps the open scene's Scene Settings
  (map, camera, music), so a level in the same map starts out set; **Copy of …** copies everything.
  The editor writes the file, updates the asset manifest and opens the new scene. Save or discard
  your edits first: the new scene opens in place of the current one.
- **Duplicate…** is New Scene with **Copy of …**, under a suggested name like `town-copy`.
- **Rename…** moves the file (and its ID) and updates the manifest. The scene stays open with its
  undo history.
- **Delete** moves the file to the Recycle Bin, updates the manifest and opens another scene.
- **A list entry marked `(not in manifest)`** is a file the manifest does not list yet; the game
  cannot load it until **Tasks › Update Asset Manifest** has run (New and Rename do this for you).

**The editor never changes your Java code.** Your game decides which scene comes next, usually
with the ID as a string:

```java
context().scenes().replace(new LevelScene("scene.levels.forest"), Transition.fade(0.3f));
```

After **Rename** or **Delete**, Problems lists every line in `core/src` that still has the old ID
in quotes, for example:

```text
Scene: core/src/main/java/com/example/TownScene.java:42 still names "scene.forest" (now "scene.woods"); fix the code by hand.
```

IDs built at run time (`"scene." + name`) are not found; search for those yourself. Problems also
warns when two files give the same ID (`scenes/a/b.scene.json` and `scenes/a.b.scene.json`).

**When you open a game,** the editor opens the scene you had open last time, else `scene.main`,
else the first scene file, else a new unsaved `main`.

**Built-in demos:** every scene opens and can be edited, but nothing is saved, so New, Duplicate,
Rename and Delete are off.

**One scene class, many files.** A game does not need a Java class per scene file. The blank
template's `MainScene` takes the scene ID in its constructor, so `new MainScene("scene.town")` shows
`scenes/town.scene.json`. `demo-scenes` does the same with `AreaScene`: three files (town, forest,
cave), each with an `Area` entity (title and ground colour) and `Door` entities whose `target` names
the next scene file; walking into a door replaces the scene with a fade.

## 7. Scene Settings: map, camera, music, lighting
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
- **Lighting**: the scene's lighting block (§11b); **Add lighting block** creates it.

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
- **What it does not show:** systems, animation playback, post-processing and the camera code of your
  game (for example a camera that follows the player). It is a still picture of what the scene file
  says. Lights show with **Lighting** on (§11b), particle sources with **Particles** on (§11c). Play
  (`F5`) shows the real game.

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

**The side panel** (Layers, Tileset and the rest) sits left of the canvas. Drag the bar between
them to make it wider or narrower; double-click the bar to reset it. Its width is not saved.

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
- **Overlays:**
  - **Grid** shows the selected layer's cells.
  - **Collision** tints the cells the game makes solid (red) or one-way (yellow), from the
    `collision` layer and the tile flags.
  - **Tile Shapes** (also View › Tile Shapes) outlines the per-tile shapes of every placed tile,
    flipped as the cell is: collision red, occluder yellow, nav blue.
  - **Animate** plays animated tiles.

### Tileset palette
- **Choosing tiles.** Pick a tileset, then click a tile, or drag over several tiles to paint them
  as a block.
- **Tile details.** The selected tile shows:
  - its `solid` and `oneWay` checkboxes, which are the tile properties the game reads (chapter 02);
    collision is per whole cell;
  - its animation frames;
  - its other properties, read-only.
- **Tile Shapes mode.** Switch the palette from **Paint** to **Tile Shapes** to draw partial shapes
  on a tile: slopes, half blocks, round rocks, thin occluders, nav blockers. Click a tile; it opens
  enlarged with **Rectangle** (`R`), **Polygon** (`P`), **Ellipse** (`E`) and **Select/Move** (`V`),
  snapping, the **Collision** / **Occluder** / **Nav** boxes, **Full tile**, and **Copy shapes** /
  **Paste shapes**. While this mode is on, those keys, `Delete`, `Enter` and `Esc` work on the shapes,
  not the map. The steps and what the game does with the shapes are in
  `08-tilesets-and-autotile.md` §3.1.
- **Shared tilesets.** Ticking a flag or editing shapes changes the tileset file, so every map that
  uses the tileset is affected. If other maps use it, saving first asks *This tileset is used by N
  maps*.

### Layers panel
- **The list.** The top of the list is drawn last, as in Tiled.
- **Eye and lock.** These hide or lock a layer in the editor only. Neither is saved.
- **Changing the order.**
  - Drag a layer onto another layer to put it just in front of that layer.
  - Drag a layer onto a group to put it in the group.
  - The arrow buttons move a layer up or down; **Out** moves it out of its group.
- **Adding and removing.** **+ Tiles**, **+ Objects**, **+ Group**, **Duplicate** and **Remove** work
  on the selected layer.
- **Settings of the selected layer:**
  - **Name.**
  - **Render layer.** This is the `renderLayer` property: the layer is drawn just before the sprites
    of that render layer. The list holds the names already used in the map and the open scene, plus
    `world`; you can also type a name. A group's value is inherited and shown as *(inherited)*.
  - **Parallax**, with the presets 1, 0.5, 0.25 and 0. 1 moves with the camera; 0 stays fixed.
  - **Offset, opacity and tint.**

  Values equal to Tiled's defaults are removed from the file, as Tiled does.
- **Spawn objects** (object layers only). Turning it off writes `spawn = false`: `MapSpawner` then
  skips the layer. Use it for markers, room connectors and notes. The list shows such a layer as
  *(not spawned)*.

### Map objects
Select an object layer in the Layers panel and the Map tab edits its objects. The toolbar shows the
object tools, and an **Objects** section replaces the tileset palette.

- **What you see.** Every visible object layer is drawn: rectangles as outlines, points as small
  circles, each with its name and type. When the game's component schema is built, an object whose
  type is a prefab with a `Sprite.regionId` also shows that sprite, at the spawn position (the
  middle of a rectangle's bottom edge, or the point). Objects on the other layers are drawn faint.
- **Tools.**
  - **Select** (`S`): click an object, drag a box, or Shift+click to add or remove. Drag selected
    objects to move them. Drag a handle of one selected rectangle to resize it.
  - **Point** (`P`): click to place a point.
  - **Rectangle** (`R`): drag to draw a rectangle.

  New objects get the type chosen in **New objects** on the toolbar (a prefab, or none).
- **Snapping.** Moving, resizing and drawing snap to the tile grid; points snap to half tiles. Hold
  `Ctrl` for whole pixels.
- **Keys.** The arrows move the selection one tile (`Ctrl`: one pixel). `Delete` deletes it,
  `Ctrl+D` duplicates it one tile down and right, `Esc` clears it.
- **Copy and paste.** `Ctrl+C`, `Ctrl+X` and `Ctrl+V` work between maps, TMX and TMJ alike.
  `Ctrl+V` pastes at the mouse. **Paste** in the Objects section pastes one tile down and right.
  Pasted objects get new ids.
- **The object list.** It shows the current layer's objects, top first. Click a row to select the
  object; Shift+click adds it.
- **The inspector** (one object selected):
  - **Name**.
  - **Type.** The prefab `MapSpawner` creates for the object, picked from the game's prefabs or
    typed. An object without a type is not spawned.
  - **Position and size** in pixels, with the same values in tiles below.
  - **Prefab fields.** These are the fields of the prefab's components, typed by the component
    schema and written as `Component.field` properties with Tiled's types:

    | Field | Tiled type | Edited with |
    | --- | --- | --- |
    | `int`, `long` | `int` | a text field |
    | `float`, `double` | `float` | a text field |
    | `boolean` | `bool` | a checkbox |
    | `String` | `string` | a text field |
    | an enum | `string` | a list of its values |
    | `Color` | `color` | `#RRGGBB` or `#AARRGGBB` |
    | `EntityRef`, `Vector2`, `Rectangle`, `float[]` | `object` | **Pick**, then click the object on the canvas |

    An empty field shows the prefab's value as a hint. **x** removes the override, so the prefab's
    value applies again. A value the field cannot take is refused with the reason. Fields that Tiled
    cannot set say so.
  - **Custom properties.** All the object's other properties, including the gating properties
    `requires`, `grants` and `consumes`. Add, edit or remove them here.
- **What stays in Tiled.** Ellipses, polygons, polylines, text, tile objects and template instances
  are shown and saved exactly as they are; they can be deleted, but not edited. Class properties are
  kept as they are; edit them in Tiled.
- **Ids.** Objects keep their ids. New objects take `nextobjectid`, so object references stay valid.

Every change is one undo step. A built-in demo map can be edited, but it is never saved.

### Rooms
A room is a small map that the room stitchers place into generated levels (`rooms_graph`,
`rooms_grid`, `rooms_chain`; see the procedural generation chapter). A map is treated as a room when
it has a `connectors` object layer or sits in a `rooms` folder. The Map tab then shows a **Room**
section above the layers.

- **New rooms.** `File › New Room…` asks for:
  - a name (lower case);
  - the size in tiles;
  - a template:
    - *Closed box*: walls all round, no openings.
    - *Four doors*: an opening in the middle of each side.
    - *Corridor*: open to the left and right.
  - the door width;
  - one of the game's TSX tilesets. Use the level's tile source tileset for every room, because
    rooms copy their tile ids.

  The walls use the tileset's first tile with `solid = true` or `kind = wall`. New Room writes
  `assets/rooms/<name>.tmx` with a `walls` layer and a `connectors` layer that holds the template's
  openings. It then runs `assetManifest` (the map gets its `map.<name>` ID) and opens the room.
- **Room properties.** Set **tags**, **weight**, **min**, **max** and **difficulty** in the Room
  section. They are written as the map properties the runtime reads. Tags are a comma-separated
  list, for example `start` or `exit, boss`. A value the runtime would not take (a weight of 0, a
  negative min) is refused with the reason. Tick **Cells without a tile are floor** for side-on
  rooms where an empty cell is air (`empty = floor`).
- **Room layers.** The buttons add the layers a room can have:
  - `connectors`: the openings. The layer is not spawned.
  - `chance`: tiles with a `chance` property that become wall or floor by chance.
  - `markers`: points for the generator. The layer is not spawned.
  - `terrain`: terrain painted with the Terrain brush.

  Each layer is one undo step.
- **Connectors.** Select the `connectors` layer and the Rectangle tool becomes **Connector**. Drag
  along an edge. The connector snaps to the nearest edge: one tile deep, whole tiles along it. It
  gets its `side` (`left`, `right`, `up` or `down`). Connectors show an arrow pointing out of the
  room.
- **Problems.** The Room section, and the Problems panel, list what the runtime's room reader
  reports for the map as it is now. Examples: no connectors, a `side` the reader does not know, or a
  connector that is not on its side's edge (the reader would move it there). Fix one and it goes
  away.

### Room sets
A room set (`rooms/<set>.rooms.json`) lists the rooms a stitcher picks from. Open one with
`File › Open Room Set`, or make one with `File › New Room Set…`. It opens in a **Room Set** tab:

- **Rooms.** One row per room. Each row shows the map's asset ID (a missing map is marked) and the
  overrides **tags**, **weight**, **min**, **max** and **difficulty**. An empty override uses the
  room map's own value, which is shown as a hint. The arrows move a room; **Remove** removes it.
  **Add room** lists the game's maps, those in `rooms/` first.
- **Preview.** Choose the stitcher (graph, grid or chain), the count or the slots, the size (0 picks
  one from the rooms) and the seed. **New seed** picks a random one. The tab first guesses the
  stitcher: the grid when no room is tagged `start`, otherwise the graph (the chain for a file named
  `chain`).

  The level is drawn with each room's outline (the main path in orange) and the start and exit
  marks. It is made by kit-procgen's own steps from the set as it is in the tab, saved or not. The
  checksum is the one the game gets from the same pipeline (fill with wall, then the stitcher), set
  and seed.
- **Check 20 seeds.** This lists the rooms no level picked and the reasons levels failed.
- **Saving.** `Ctrl+S`, `Ctrl+Z` and `Ctrl+Y` work in the focused Room Set tab. Closing it, or the
  editor, with unsaved changes asks first. A built-in demo's room set can be edited, but it is never
  saved.

### Level graphs
A level graph (`*.graph.json`, guide `06-procgen.md` section 8a) builds a level from steps joined as nodes. Open one with
`File › Open Level Graph` or by double-clicking it in the Assets panel. Make one with
`File › New Level Graph` from one of four templates: **Dungeon**, **Cave**, **Platformer rooms** (the
game's first room set) or **Overworld**. `File › Open Pipeline as Graph` turns a `*.gen.json` pipeline
into a graph file beside it (`cave.gen.json` gives `cave.graph.json`). It makes the same level for
every seed. Both write the file, update the manifest and open it in a **Level Graph** tab:

- **Palette (left).** The node types by category (Shape, Rooms, Paint, Place, Check, Flow) and a
  search box. A game's own steps join their category once **Build** in the preview has loaded them.
  Until then, and for steps without a `StepInfo`, they are listed under *Game steps*. Click a type to add
  a node in the middle of the canvas, or right-click the canvas to add one where you clicked.
- **Canvas (middle).**
  - Each node is a box: its title bar has its category's colour, its input pins are on the left (`a`
    and `b` on a merge) and its output pin is on the right.
  - Bypassed nodes are dimmed. Nodes with problems are outlined in red. A game's own steps without
    a description (not loaded yet, or without a `StepInfo`) are outlined in yellow.
  - Drag a node to move it, or drag on empty canvas to select several. `Ctrl`-click adds to the
    selection.
  - Drag from an output pin to an input pin to link them. Drag a link off an input pin to disconnect
    it, or onto another input to move it. A link that would make a loop is refused.
  - Pan with the middle mouse button or Space and drag. Zoom with the wheel (25 to 200 %).
  - Keys: **F** frames everything, **Delete** deletes, **B** bypasses, and `Ctrl+D`, `Ctrl+C` and
    `Ctrl+V` duplicate, copy and paste (also between graph tabs). Right-click a node for the same
    actions.
  - A minimap in the corner shows the whole graph; click in it to jump there.
- **Node (right).** The selected node's form:
  - Its ID (renaming it keeps its links), label and **Bypass**, then one field per step parameter.
    Fields are a slider for numbers with a range, a list for cell kinds, a checkbox for true/false,
    and JSON for lists and objects. Each field has a tooltip with its default and range.
  - An empty field uses the step's default, shown as grey text.
  - The **$** button links a field to a declared graph parameter, and **unlink** removes the link.
  - Fields the step does not describe are kept and shown as JSON, as are all the fields of a game's
    own step that has no `StepInfo`.
  - Values are written when you press Enter or leave the field; each change is one undo step.
- **Graph (right).**
  - The header: size in cells, tile size, attempts and the tile source map (**...** lists the game's
    maps).
  - The kinds: rename, reorder or remove them, or add one. The first kind is cell 0.
  - The declared parameters: name, type, default, min and max.
- **Problems (right).** What the game's parser reports for the graph as it is now, saved or not,
  for example "output needs an input" when the output is disconnected. Click a problem to select its
  node. A game's own steps are checked once **Build** in the preview has loaded them. Until then the
  game checks them when it loads the graph.
- **Preview (below the canvas).** The level the graph makes, generated by the game's own generator
  inside the editor. For the same seed and values it is the level the game makes, with the same
  checksum.
  - **Seed.** Type a seed (decimal or `0x` hex) and press Enter. **New seed** picks the next one;
    **Again** generates the same one again.
  - **Live.** The preview regenerates 300 ms after each edit, a little each frame, so the editor
    stays responsive. The next edit cancels a run that has not finished. Clear **Live** to generate
    only with **Generate**.
  - **The level.** Cell kinds are drawn as colours, with the painted tiles from the graph's tile map
    on top (**Tiles**). Objects are coloured dots, the start is a green ring and the exit a red ring.
  - **Run details.** A line gives the checksum, the attempts and the total time. The right column
    lists each node's time, slowest first.
  - **Click a node** on the canvas to draw that node's own result: its cells, tiles and objects
    before the next nodes. Click the empty canvas to see the whole level again.
  - **Failures.** If no attempt succeeds, or a step throws, the preview names the node and outlines
    it in red. If the graph has problems, the preview keeps the last good level, greyed out.
  - **Parameters.** Sliders for the graph's declared parameters (a checkbox for true/false, a field
    for text). They change only the preview; **Defaults** resets them.
  - **The game's own steps.** A graph that uses them says "Build the game to preview". **Build**
    compiles the game with Gradle and loads its `StepSetup` classes (guide `06-procgen.md`, section
    7). The editor reuses that build the next time it starts; **Rebuild game steps** loads changed
    code.
  - **Play this seed.** Starts the game's desktop dev run at this graph, seed and values. The game
    must open its levels with `LevelGenerator.generateAsync` or `DevLevel` (guide `06-procgen.md`,
    section 7). Save the graph first, because the game reads the file. An edited demo graph plays
    as saved. `demos/demo-graph-preview` shows the whole flow: it has its own `lanterns` step and
    `jump` check, and Play this seed logs the same checksum as the preview.
- **Saving.** `Ctrl+S`, `Ctrl+Z` and `Ctrl+Y` work in the focused tab. A graph with problems still
  saves, so you can keep unfinished work.
  - The file keeps its layout, key order and any fields the editor does not know. Node positions are
    saved under each node's `editor`, and the zoom and scroll under the graph's `editor`. Games
    ignore both.
  - A built-in demo's graph can be edited, but it is never saved.

### Baking
The preview's toolbar turns the level you see into files of the project (F-076). All three buttons are off for
built-in demos, which are never saved, and while the preview is generating or out of date.

- **Bake to Map...** writes `maps/<name>.tmx`, by default `<graph>_<seed in hex>`
  (`dungeon_graph_2A.tmx` for seed 42). The map is an ordinary Tiled map:
  - It refers to the project's own TSX tilesets, the ones of the graph's tile source map, so a tileset
    edited later changes it too.
  - Its map properties record the graph, seed, attempt seed, checksum and parameters (guide
    `06-procgen.md`, section 8b).
  - It must pass the Map tab's round-trip check before anything is written. The write is atomic.
  - The editor updates the manifest and opens the map in a Map tab, where you finish it by hand. It also
    opens in Tiled.
  - Baking the same name again replaces the file at once if it holds the same level. If it differs
    (edited since, or another level), the popup asks before **Overwrite**.
- **Bake to Room...** writes room maps for room sets, so rooms can be generated too. It needs a room
  graph, whose output node has a **connectors** node (Rooms) right before it; otherwise the button says
  so.
  - The `connectors` step finds the openings where floor meets the grid's edge (or uses marks named
    `door_<side>`). It writes them as the connector rectangles `Room.fromMap` reads.
  - The graph's `room` header (`tags`, `weight`, `min`, `max`, `difficulty`) becomes the room's map
    properties.
  - **Variants** bakes seeds n to n+N-1 as `rooms/<graph>_1.tmx`, `_2`, ... (one variant is
    `rooms/<graph>.tmx`). Every room is read with `Room.fromMap` first, so a variant without connectors
    stops the bake.
  - **Add to** puts the rooms at the end of a room set. An open Room Set tab gets them as an edit you
    save; a closed set file is changed, saved and opened.
- **Pin Level...** writes `levels/<name>.level.json` and opens it (next section).

### Pinned levels
A pinned level is a graph, a seed, the parameters and your changes on top (`*.level.json`, guide `06-procgen.md`,
section 8b). The graph can still change: the level regenerates and your changes stay where their targets still
exist. Open one with **Pin Level...** in the preview, or from the Assets panel ("Open as Pinned Level").

- **A Map tab.** The level opens in a Map tab titled `Pinned: <name>.level.json`. It is generated with the game's
  steps, your changes are applied, and the result is a working map in a temporary folder. Every Map tool works:
  paint and erase tiles, move, delete and add objects, edit properties, undo.
- **Saving.** `Ctrl+S` writes the file. The editor compares the working map with the level as generated and keeps
  the differences: tiles per layer and cell, and objects by their `genId` (moved, properties changed, removed,
  added). Some edits cannot be kept: a new tile layer, an object moved to another layer, a property removed, a
  resized object. The strip above the map lists them as "Not kept".
- **Orphaned changes.** After the graph changes, some changes may have no target: an object the graph no longer
  places, a layer it no longer paints. The strip lists them under **Orphaned changes**. They stay in the file, and
  return if the graph places those targets again, until you **Remove** them. Games skip them with a warning.
- **Bake to Map** in the strip writes the level with its saved changes to `maps/<name>.tmx`, as above. Save the map
  first.
- **In the game:** `PinnedLevel.load(generator, assets, "levels/<name>")` gives the same level as the editor, with
  the same checksum. `demos/demo-bake` loads a pinned dungeon next to the same seed without the pins, and a level
  stitched from baked rooms.
- Built-in demos: pinned levels open, but they are never saved.

### Worlds
A Tiled world file (`*.world`) places room maps side by side. The game reads it with `MapWorld` (guide
`06-procgen.md`, section 8c). Open one from the Assets panel ("Open in World tab") or with `File › Open World`.
The tab shows the whole world.

- **The canvas.**
  - Each room is drawn where it is, with its tile layers. Zoomed far out, rooms are outlines with their names.
  - The grid is the **cell**: one screen of the game. It defaults to the game's virtual screen rounded up to whole
    tiles: 320×180 with 16-pixel tiles gives 320×192. Change it in the toolbar.
  - Exits between touching rooms are lines; the openings through which the player can pass are green.
  - Doors are arrows to where they lead.
  - Locks (`requires`) are drawn over their area in the key's colour, with the name (`key:red` red, abilities blue).
  - Pickups (`grants`) are drawn as a dot with `+key:red`.
  - A room whose map is missing is a red outline with its path.
- **Arranging.**
  - Drag a room to move it. Drags snap to cells; hold Alt to snap to tiles instead.
  - Ctrl-click selects more rooms, and they move together.
  - The wheel zooms. The middle button, or Space with the left button, pans. **Frame All** shows everything.
  - Rooms that overlap turn red, and the world is not saved until they no longer overlap.
  - `Ctrl+S` writes the file as Tiled does, keeping fields the editor does not use. Undo and redo work as in other
    tabs.
- **New Room.** Right-drag over empty cells, then fill in the popup:
  - a name, a template (closed box, four doors or corridor), one of the game's tilesets, and the door width;
  - the editor writes `maps/<name>.tmx` (next to the world) the size of the cells, adds it to the world, updates
    the manifest so the map gets its `map.<name>` ID, and opens it in a Map tab.
- **Rooms.** Double-click a room to open it in a Map tab. Right-click it for **Open in Map tab** and **Start the
  checks here**.
- **The check.** The progression check (guide `06-procgen.md`, section 8e) runs after each edit, in the
  background.
  - The side panel says whether the world is finishable from the **Start** room and lists the problems; click one
    to go to its room.
  - Rooms the player cannot reach are tinted red. The problems are also listed in the Problems panel.
  - **Abilities** picks the jump profiles the check uses. The editor's own `walk` profile is always there. Your
    game adds its own by registering them in its `StepSetup` (guide `06-procgen.md`, section 7) with
    `steps.profiles("hero", JumpReachability.profiles(body, 1f, "wall"))`. **Build** the game once so the editor
    finds them.
  - The check starts at an object named `start`, `spawn`, `player` or `arrive` in the start room, else on floor
    near the room's middle.
- **Minimap preview.** The game's own minimap (`MinimapData` and `MinimapWidget`, guide `06-procgen.md`, section
  8d) for this world: all rooms visited, or, with the slider, the rooms as the check enters them, step by step.
- **Settings.** The cell size, the start room and the abilities are kept per world in `editor-settings.json` in the
  game's folder.
- **Open in Tiled** opens the world file in Tiled.
- `demos/demo-world-view` is a castle with a red key in the vault and a red gate on the way to the garden. The game
  checks it with the hero's profiles and shows the minimap, step by step. Open `maps/castle.world` in its World
  tab.
- Built-in demos: worlds can be changed to try things, but they are never saved, and New Room is off.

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
- **Not in the editor.** Object shapes other than points and rectangles, class properties, Wang sets
  and infinite maps stay in Tiled.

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

## 11a. Materials and shaders
A material (chapter 06) is a `*.material.json` file: a fragment shader, an optional vertex shader,
uniform values and extra textures. A **Material** tab, docked in the centre like Map and Animation
tabs, edits one material and draws it live. The sample game is `demos/demo-materials`: three game
materials (`material.glow`, `material.outline`, `material.stripe`, files under `materials/`), a scene whose sprites use them
and the built-ins, and a map whose `water` layer uses `material.water`. In the running game a `WaterReflection`
pass mirrors the stones above the water (the layer's `renderLayer` property puts it in its own render layer), and
the gem's `u_progress` loops from 0 to 1 and back.

**Open one:**
- **File › Open Material** lists the game's `*.material.json` files.
- **File › Open Built-in Material** opens `material.dissolve`, `material.wind`, `material.scroll` or
  `material.water` read-only. Use **Copy as New Material...** to get an editable copy in your game.
- **Assets:** select a `.material.json` and press **Open in Material tab** in the Asset Preview.
- **Inspector:** a `Sprite` with a `materialId` shows **Edit Material** (a game material) or **Open
  Material** (a built-in).

**New Material...** (File menu) asks for a template, a folder (default `materials`) and a name, then
writes `<name>.frag` and `<name>.material.json` and runs `assetManifest`. Templates: Blank, Tint
Flash, Outline, and copies of the built-in Dissolve, Scroll and Water shaders. It never overwrites a
file. Built-in demos cannot create materials.

**The tab, top to bottom:**
- **Save, Undo, Redo, Copy as New Material..., Open in External Editor.** `Ctrl+S`, `Ctrl+Z` and
  `Ctrl+Y` act on the focused Material tab. One drag of a slider is one undo step.
- **Shaders:** pick the fragment and vertex shader from the game's `shader.*` IDs (vertex: none for the
  engine's default).
- **Uniforms:** one row per value in the file. Colours (a `"#rrggbbaa"` string, or 3–4 numbers for a
  `vec3`/`vec4`) get a colour picker; other numbers get drag fields. The **...** button switches a row
  between colour and numbers (only the widget changes, not the file) or removes it. **In the shader
  but not in the file** lists uniforms the shader declares that the file does not set, with **Add**.
- **Textures:** extra sampler uniforms and their texture IDs.
- **Errors:** the driver's compile log, one line per error, with **Open at line N**. While a shader
  does not compile, the preview keeps drawing the last good version and says **Using the last good
  shader**.
- **Preview:** **Play/Pause**, a `u_time` slider, **Zoom** and **Background**. **Subject**: the test
  card (a checker, a gradient and a circle with a transparent margin), a sprite or atlas region by ID,
  or a tile layer of one of the game's maps. `material.water` is drawn without its reflection, which
  needs a `WaterReflection` in the game.
- **Source:** the fragment or vertex shader, read-only, with error lines marked.

**Live reload.** The tab checks the material and its shader files every half second. Edit the `.frag`
in your own editor and the preview recompiles; if the tab has unsaved edits of the material file, it
asks before reloading. Saving refreshes the Scene View, which draws sprite and tile-layer materials.

**External editor.** Set `ui.externalShaderEditor` in `~/.ember2d/editor/workspace.json` to a command
such as `code -g {file}:{line}`. Without it, the system's default program opens the file (no line).

**Android.** The preview compiles with the desktop GL driver. Android GLES can be stricter (precision
qualifiers, implicit casts), so run the game on a device before you ship a new shader.

**Built-in demos** (`demo-*` games): values can be changed to try them, but nothing is saved.

## 11b. Lighting
The Scene View can draw the scene through the game's own lighting (chapter 06, lighting): ambient
light, the sun, lights, shadows and normal maps. The sample game is `demos/demo-lighting`.

**Scene Settings › Lighting.** **Add lighting block** writes an empty `settings.lighting` to the scene
(chapter 06 shows the keys and the two lines of game code). Then:
- ambient colour and intensity, and a **Sun** node (on/off, colour, intensity, angle, shadows, shadow
  length, source spread, shadow layers, elevation);
- **Normal maps**, **Bands**, **Mode** (`MULTIPLY`, `MULTIPLY_2X`), **Lightmap scale** (1, 0.5, 0.25)
  and **Composite layer**;
- **Normal map pairs**: a texture ID and its normal map's ID, both from the manifest.

A grey value is the runtime default and is not written; the **x** beside a field removes it from the
file. Each change is one undo step. **Remove lighting block** deletes the whole block.

**The Scene View toolbar:**
- **Lighting** turns the lit picture on. The editor builds the scene's entities with the runtime's own
  spawner (prefab values first, the scene's over them) and draws them with the runtime's sprite, map,
  text and lighting code, so a light means what it means in the game. Only `Sprite`, `Text`, `Light`
  and `LightOccluder` are built; your game's systems do not run.
- **Shadows** (preview only) draws every light without shadows when off. **Normals** draws each
  texture's normal map instead of the picture, to check that they line up.
- **Light gizmos** shows each light's radius (a spotlight's cone, its inner angle dashed) and each
  occluder's outline, also with Lighting off.
- **+ Light** and **+ Occluder** (also **Scene › Add Light / Add Occluder**) add an entity named
  "Light" or "Occluder" at the view centre with the runtime defaults (a point light of radius 4, a
  1 x 1 box). They are off, with a tooltip, when the game does not register `LightingKit`.

**Handles.** Select a light or occluder and drag its orange handles: a point light's ring handle sets
`radius`; a spotlight's tip sets `radius` and `angle`, the two edge handles set `outerAngle` and
`innerAngle`; a box occluder's top-right corner sets its `box`; a circle occluder's handle sets its
`radius`. Hold `Ctrl` to snap to 0.25 units or 5 degrees. One drag is one undo step, and a field from
a prefab becomes a scene override. Polygon and polyline points are edited in the Inspector.

**The Lighting panel** (a tab beside Problems, **View › Lighting**):
- **Budgets:** lights, drawn, shadowed, culled, draw calls and the build time of the last lit frame,
  against `maxLights` and `maxShadowedLights`. They are for one frame at the view size; the game's
  resolution may differ.
- **Preview layers:** the render layers the lit preview uses, in order. By default they come from the
  map and the scene, with the composite layer added last, so everything is lit. Type your game's
  `Renderer.setLayers` order (for example `world, lighting, overlay`) so that layers after the
  composite stay unlit, as in the game. **Use the derived layers** goes back.
- **Checks:** a light outside the map; a shadow-casting light with no occluder on its layers; a
  spotlight whose inner angle is wider than its outer angle, a radius of 0 or less, an intensity
  outside 0..4; an occluder the runtime would skip; textures drawn in a lit layer without a normal
  map while normal maps are on; lights over the budgets; the composite layer missing from the preview
  layers. Click a line to select its entity. The checks are also in Problems.

The Lighting and Light gizmos toggles and the preview layers are remembered per game in
`~/.ember2d/editor/workspace.json`.

**What it does not show:** flicker, moving lights and `SkyLighting` (time of day). Lights and occluders
that your game creates in code are not in the scene file, so they do not show either.

**Built-in demos** (`demo-*` games): lights can be added and dragged to try them, but nothing is saved.

## 11c. Particles
The editor edits libGDX particle effects (`.p` files, chapter 06) in a **Particle tab**, one per file,
beside the Scene View. The sample game is `demos/demo-particles`.

**Opening an effect:** right-click a `particle` asset in the Assets panel › **Edit in Particle tab**,
press the same button above its preview in the Asset Preview, use **File › Open Particle Effect**, or press **Edit effect** beside a
`ParticleSource`'s `effect` field in the Inspector.

**New Particle Effect…** (File menu) asks for a preset (Sparks, Smoke, Dust or Rain) and a name
(lower case, digits, `-` and `_`). It writes `core/assets/fx/<name>.p` and the preset's image, runs
`assetManifest` so that `fx.<name>` exists, and opens the tab. A name that exists is refused; an image
that is already there with the same content is reused, and a different file with the same name is
refused. The presets are CC0. It is off for built-in demos.

**The tab, left side:**
- **Emitters:** the effect's emitters in file order. The checkbox hides one in the preview only (it is
  still saved); right-click › **Solo** shows only that one. **Add**, **Duplicate**, **Up**, **Down**,
  **Remove**, and **Name** to rename.
- **Values**, in groups (Emission, Spawn, Size, Motion, Colour): every value the file stores. A ranged
  value has min and max; a scaled value has high and low ranges, **Relative** and a **curve** over the
  particle's life (double-click to add a point, drag to move it, right-click to remove it; the first
  point stays at 0). **Tint** is a gradient: double-click to add a stop, drag it, right-click to remove
  it; the colour field below edits the selected stop. Values that libGDX can switch off have a checkbox.
- **Options:** Attached, Continuous, Aligned, Additive, Behind and Premultiplied Alpha (each has a
  tooltip), and **Sprite Mode** (single, random, animated) for emitters with several images.
- **Images:** the PNG files next to the `.p` file. **Add image** picks one from that folder; **Copy
  image here…** copies a PNG from your game's assets into it (off for built-in demos).

Each change is one undo step (`Ctrl+Z`, `Ctrl+Y`; a drag is one step), and `Ctrl+S` saves the tab.
The title shows `*` while there are unsaved changes. The tab reads the file again when it changes on
disk and has no edits, and reloads images that change.

**The preview** (right side) draws the effect in world units, scaled by `1 / pixelsPerUnit` as
`Particles` does, so it has the size it has in the game. One grid square is one world unit and the
orange frame is the game's view. Drag to move the emitter, use the wheel to zoom, and double-right-click
to fit. **Restart**, **Pause**, **Moving** (the emitter circles, to see trails), **Grid**, **Speed** and
the background colour act on the preview only. A line per emitter shows its live particles against
its Count max. One-shot effects start again when they finish. The preview caps Count max at 2000 and
says so; the file keeps its value.

**Checks** (also in Problems while the tab is open):
- an image that is missing from the folder, or an emitter without an image;
- transparency 0 everywhere, so the emitter draws nothing (the trap from chapter 06);
- more particles alive than Count max allows, so some are dropped;
- particles larger than half the game's view, or smaller than one pixel;
- an emitter that emits nothing, or an effect without emitters.

**The Scene View's Particles toggle** plays each `ParticleSource`'s effect at its entity (position plus
`offsetX`/`offsetY`), looping, at the game's scale. Effects are drawn above the scene: the render layer
your game passes to `Particles` is in code, not in the scene file. At most 64 effects are shown; the
rest are listed in Problems. The toggle is off by default and remembered per game.

**Seeing a change in the game:** press F5. While the game runs, saving the tab restarts the game's scene
(hot reload), and a scene that creates its `Particles` in `enter` (as the demos do) picks up the new
effect. A game that keeps one `Particles` across scenes keeps the old effect until it restarts.

**Built-in demos** (`demo-*` games): effects can be edited to try them, but nothing is saved.

## 11d. UI layouts
Menu screens and HUD frames can be data: `*.ui.json` files in `core/assets/ui/` (chapter 03, *Layouts
from data*). The editor edits each one in a **UI Layout tab** beside the Scene View. The sample game is
`demos/demo-ui-layout` (a title menu, an options screen with vertical tabs, and a HUD).

**Opening a layout:** right-click a `ui` asset in the Assets panel › **Open in UI Layout tab**, or use
**File › Open UI Layout**. **File › New UI Layout…** asks for a template (Blank, Menu or HUD) and a name
(lower case, digits, `-` and `_`), writes `ui/<name>.ui.json`, runs `assetManifest` so that `ui.<name>`
exists, and opens the tab. It is off for built-in demos.

**The tab has three columns:**
- **Widgets and hierarchy** (left): **Add** buttons for the thirteen widget types put the new widget into
  the selected container, or after the selected widget. The tree below shows the layout; drag a widget
  onto a container to move it in, or onto another widget to move it after that one. **Up**, **Down**,
  **Duplicate** (names are cleared, since they must be unique) and **Remove** act on the selection. A
  Menu takes only TextButtons, and a Container or ScrollPane holds one widget.
- **Properties** (middle): the selected widget's fields, a **Tab** section (its title) for a tab's page,
  and a **Cell** section when its parent is a Table (row, padding, size, alignment, grow). Text fields
  have a **Key** checkbox: on, the text is a string key, with a list of the game's keys. Style fields list
  the skin's styles for that widget. An image field is **None**, **Skin** (a skin drawable), **Region** (a
  texture or atlas region) or **Nine-patch**: for a nine-patch, drag the four split lines over the image
  (or type the numbers) and check the stretched preview beside it.

The tab's top line has **Save** and the layout's **Skin**: the game's UI skin, `pixel` with one of the
game's fonts, or a skin asset.
- **Preview** (right): the layout built by the game's own `UiLayouts` code into a picture of the chosen
  screen. **Profiles:** Desktop 1280x720, Desktop 1080p, Fullscreen (this monitor), Phone 2400x1080 with a
  notch on the left, Tablet 2048x1536 and Free size; **Portrait** turns any of them. The UI area follows
  the game's `uiMode`, `uiScale` and `uiReferenceHeight` as the game does; on a profile with a notch the red
  frame is the safe area. The **language** list shows the layout in each of the game's string tables. Click a widget to
  select it; Ctrl+wheel zooms and a right double-click fits. With **Interact** on, clicks, drags and
  hovers go to the layout instead: press buttons, drag sliders, switch tabs, and see the events in the
  **Events** list (**Clear** empties it).

Each change is one undo step (`Ctrl+Z`, `Ctrl+Y`), and `Ctrl+S` saves the tab. The title shows `*` while
there are unsaved changes. The file is written in one stable format (two-space indent, short objects on
one line), so a hand-written file may change its layout the first time it is saved. The tab reads the
file again when it changes on disk and has no edits. The profile, Portrait, the language and the free
size are remembered per game in the workspace file.

**Checks** (under the preview, and in Problems while the tab is open): every problem the game's
`UiLayouts` reports (unknown keys and types, a missing image or font, a style the skin lacks, nine-patch
splits that do not fit the image, duplicate names, a value outside a slider's range), plus warnings for a
string key that is missing from one of the game's languages and for an empty event or back name. Click
a line to select its widget. While a layout has problems, the preview keeps the last picture that built.

**Seeing a change in the game:** press F5. While the game runs, saving the tab reloads the asset and
restarts the game's scene (hot reload); a scene that loads its layouts in `enter` (as the demo does)
shows the new layout.

**Screenshot runs:** `--ui-layout <id>` takes a picture of the tab, with `--profile` (for example
`phone` or `desktop1080`) for the preview's profile:
```
gradlew :tools:editor:run --args="--screenshot shots --project . --game demo-ui-layout --ui-layout ui.options --profile phone"
```

**Built-in demos** (`demo-*` games): layouts can be edited to try them, but nothing is saved.

## 11e. Input bindings and touch controls
A game's controls are in `core/assets/input.json` (chapter 02, *Input*; touch controls in chapter 03). The editor edits that file in
an **Input tab**, one per game. The sample game is `demos/demo-input`: a dot that walks (`move`), dashes
(`dash`) and jumps (`jump`). Its top left lists each action's bindings as the game has them now.

**Opening it:**
- **File › Open Input Bindings**;
- in the Assets panel, double-click `input.json`, or right-click it › **Open in Input tab**.

**Left side: contexts, actions and axes.**
- **+ Context** adds a context (a set of controls a scene turns on, such as `ui` or `vehicle`).
  Right-click a context's header to rename or remove it. `gameplay` is always there.
- Each context lists its **Actions** (button presses) and **Axes** (directions). The **+** after a
  heading adds one. A 2D axis has left/right/up/down and **Normalize diagonals**. A 1D axis has
  negative/positive.
- Action and axis names are unique in the file. Use letters, digits and `_`.
- Right-click an action to **Rename…**, **Move to context** or **Remove** it. Right-click an axis to
  rename or remove it. A rename also changes the touch buttons and sticks that use the name.
- **Bindings** are the small buttons after each action or direction:
  - Click a binding to move it left or right, or remove it.
  - The **+** adds one: pick any key, mouse, pad or touch name from the list (type to search), or press
    **Listen…** and then press the key or mouse button. **Esc** cancels Listen, and the editor's own
    shortcuts are off while it waits.
  - Pad and touch inputs are always picked from the list.
  - A binding shown in yellow is also used by another action or direction in the same context. The
    same key in two different contexts is fine.

**Right side: touch.**
- **Preview** (top): the controls as the game places them on a **Phone (landscape)** (2400x1080, notch on
  the left), **Phone (portrait)**, **Small phone** (1280x720) or **Tablet** (2048x1536) screen.
  - The safe area's edges are shaded.
  - The floating joystick's area (left half) and the aim stick's area (right half) are tinted.
  - Drag a control to move it. Its x and y change in dp, and the drag is one undo step.
- **On-screen touch controls** turns the `touchControls` section on or off, with **opacity**.
  - **Stick:** None, Joystick (axis, floating or fixed, x, y, radius, dead zone) or D-pad (axis, x, y,
    radius, diagonals).
  - **Aim stick:** axis, x from the right, y, radius, dead zone, and an optional **fire** action with
    **fireAt**.
  - **Buttons:** up to eight. Each has an action, a label, x from the right, y (a negative y is
    measured down from the top) and a radius.
- **Touch gestures** sets the tap, double-tap, long-press and swipe thresholds. A grey value is the
  default; the **x** beside a set value removes it from the file.

**Checks** (under the bindings, and in Problems while the tab is open):
- every problem the game's own input loader reports;
- bindings used twice in one context;
- touch controls that do not fit a profile: partly off the safe area, a stick crossing the middle of
  the screen, or two controls overlapping;
- actions with no bindings yet, shown in grey only (not sent to Problems).

**Saving:**
- Save stays off while the game would not load the file.
- Each change is one undo step (`Ctrl+Z`, `Ctrl+Y`), and `Ctrl+S` saves. The title shows `*` while
  there are unsaved changes.
- The file is written back in its own layout (indent, line endings, one-line lists), so only the
  edited lines change. Lines wrapped by hand inside a one-line list are joined.
- The tab reads the file again when it changes on disk and has no edits.

**Seeing a change in the game:** while the game runs from F5, saving the tab reloads the bindings
(hot reload). In `demo-input` the bindings list updates within half a second.

**Screenshot runs:** `--input` takes a picture of the tab:
```
gradlew :tools:editor:run --args="--screenshot shots --project . --game demo-input --input"
```

**Built-in demos** (`demo-*` games): bindings can be edited to try them, but nothing is saved.

## 11f. Sounds and music
A game's sounds and music are manifest entries of type `sound` and `music` (chapter 02, *Audio*). The
**Audio** panel lists them, plays them and checks them. It writes no files. The sample game is
`demos/demo-audio`: its scene file starts `music.calm`, keys **1**–**3** play three sounds, **M**
crossfades to `music.storm`, **Up**/**Down** change the music volume and **Left**/**Right** the sfx volume.

**Opening it:**
- **View › Audio** (it docks beside Task Output and Problems);
- in the Assets panel, select a sound or music file, then **Open in Audio panel** in the Asset Preview.

**Top row:**
- **Master**, **Music** and **Sfx** volumes. They set how loud the editor plays: a sound plays at
  master × sfx and music at master × music, as in the game. They are not saved; a game sets its own
  volumes in code, for example from an options screen.
- A filter (ID or path), **Sound** and **Music** toggles, and **Stop all**.

**Left: the list.** Each sound or music asset with its length, format, size and an icon for its worst
check. Double-click plays it.
- Lengths come from the file headers: WAV and OGG show their length; MP3 shows "-".

**Right: the selected item.**
- Its path, size, type and category, and the format line, for example
  "WAV PCM 16-bit, mono, 22050 Hz, 2.75 s". A sound with `maxInstances` in the manifest shows it.
- **Play** and **Stop**. Music has **Loop** and a progress bar. Sounds can overlap (at most eight at once).
- **Checks:**
  - errors: the file is missing; the extension is not `wav`, `ogg` or `mp3`; a WAV that is not 8- or
    16-bit PCM; a header that cannot be read;
  - a warning for a sound effect bigger than about 1 MB once decoded: Android's SoundPool may not play
    it. Make it music or shorten it;
  - in grey only: nothing names the asset.
  Errors and warnings also go to Problems while the panel is open.
- **Used by:** scene files that play it as music (with their fade and loop), other asset files that
  reference it (click to open, as in section 13), and lines that name the ID in the game's code
  (`core/src/main`, not tests) or in its data files (for example an ink tag `sfx: sfx.pop` or a weather entry's sound).

**Crossfade test** (under the details): pick **From** and **To** music and the seconds. **Start** plays
From; **Crossfade** fades to To the way the game's `audio.playMusic(id, seconds)` does: To rises from 0
to full while From falls to 0, both in a straight line over the seconds, and then From stops. The two
bars show each track's level.

**Scene music:** in the Scene panel's **Scene Settings › Music**, **Preview** plays the scene's track with
its fade and loop, at the Audio panel's volumes. **Stop** stops it at once. Only one music plays in the
editor at a time.

**No audio device:** the list, details and checks still work; playback is off with
"Audio output is not available".

**Screenshot runs:** `--audio` takes a picture of the panel; `--select <id>` selects an asset first:
```
gradlew :tools:editor:run --args="--screenshot shots --project . --game demo-audio --audio --select music.calm"
```

## 11g. Building and releasing
The **Build** panel runs the same Gradle tasks as the command line (chapter 03, *Android release*, and
chapter 06, *Project and asset tools*), checks what usually goes wrong first, and keeps what a build
made. Open it with **View › Build** or **Tasks › Build › *target*** (it docks beside Task Output).

**Targets:**

| Target | Runs | Makes |
| --- | --- | --- |
| Tests | `:projects:<game>:core:test` | nothing kept |
| Windows x64, Linux x64, macOS x64, macOS Apple Silicon | `:projects:<game>:desktop:packageWinX64` (`LinuxX64`, `MacX64`, `MacM1`) | `desktop/build/construo/dist/<name>-<target>.zip` |
| Android debug APK | `:projects:<game>:android:assembleDebug` | the `.apk` |
| Android release APK | `:projects:<game>:android:assembleRelease` | the `.apk` and `mapping.txt` |
| Android bundle (AAB) | `:projects:<game>:android:bundleRelease` | the `.aab` and `mapping.txt` |

Every target uses the game's `core/assets/icon.png` as the app icon, or the Ember2D icon when there is none
(guide 03, §9 "The app icon").

The panel shows the build's output under **Build output** as it runs (Task Output has the same lines);
**Cancel build** there stops it. Each desktop package downloads a Java runtime (about 200 MB), so it takes a
while.

**Cleaning up after a build.** When a build ends (also a failed or cancelled one), the panel deletes what it
left in the game's `build/` folders besides its result, and says how much (*Cleaned up 1.0 GB of build
files.*). A desktop package otherwise leaves about 1 GB per game: the downloaded Java runtime, two unpacked
copies of it, the trimmed runtime image, Construo's working folders and the release jar, next to a zip of
about 50 MB. An Android build leaves its intermediates next to the APK or bundle.
- A game made with New Game keeps its files in `releases/`, so its `build/` copies are deleted too.
- A built-in demo keeps nothing elsewhere, so its zip, APK or bundle stays in `build/`.
- **Tasks › Clean Build Files** runs Gradle's `clean` for the open game: every `build/` folder of its
  modules, including those that Play and Android Play leave (40 to 120 MB each). The next Play then
  compiles from scratch.

**Checks, before you build.** They run again when you change target, after a task, and when Project
Health or unsaved documents change (**Check again** forces it). A red check turns **Build** off; a yellow
one only warns.
- **Module:** the game has the module the target needs (`desktop/` or `android/`).
- **Version:** the one version in the root `build.gradle`, with its Android version code
  (MAJOR×10000 + MINOR×100 + PATCH). A version the code rule cannot read is red; `-SNAPSHOT` on a
  release target is yellow.
- **Signing** (Android release targets): which of `ember.signing.storeFile`, `storePassword`,
  `keyAlias` and `keyPassword` are set, from the same places Gradle reads (`ORG_GRADLE_PROJECT_…`
  environment variables, `~/.gradle/gradle.properties`, the project's `gradle.properties`). None set is
  yellow: the build is signed with the debug key, fine for testing but not for Google Play. Some set is
  yellow and names the missing ones. A store file that does not exist is red. **The editor never shows or
  keeps the values**; it checks only that each key is set and that the store file exists.
- **Prerequisites** and **Android SDK:** as in Project Health (Java, the Gradle wrapper, the SDK for
  Android targets).
- **Project Health:** any problem there is red; fix it first.
- **Unsaved:** documents with unsaved changes are yellow; the build uses the files on disk.
- **Commit:** uncommitted changes to tracked files are yellow; the release records the commit either way.

**What is kept.** When the build succeeds, the panel finds the files it made (only files newer than the
build's start):
- **A game made with New Game** keeps a copy in `projects/<game>/releases/<version>/<target>/`, for example
  `releases/0.1.0/android-bundle/`, with a `release.json`: version, version code, target, time, commit
  (and whether there were uncommitted changes), each file's SHA-256 and the checklist. A second build of
  the same version and target goes to `android-bundle-2`, then `-3`; nothing is overwritten or deleted.
  The root `.gitignore` ignores `demos/*/releases/`.
- **A built-in demo** keeps nothing: the panel lists the files where the build left them (in the
  module's `build/` folder) with their size and SHA-256, and **Reveal** shows them.

**Releases** (right half, New Game games only): every kept release, newest first, with its commit (`*`
for uncommitted changes) and how much of its checklist is ticked. Select one to see its files, then:
- **Reveal** shows the folder in the file manager;
- **Verify checksums** hashes the files again and names any that changed or are missing;
- **Checklist**: the manual checks for that target (for example "Starts and shows the first scene", "Back
  button and pause/resume (home, then return) work", "Signed with the upload key (for Google Play)"). Ticks are saved in `release.json` at once.

A failed or cancelled build keeps nothing and says so in Problems; so does a successful task that left
no new file.

**Screenshot runs:** `--build <target>` opens the panel on a target (`test`, `win-x64`, `linux-x64`,
`mac-x64`, `mac-m1`, `android-debug-apk`, `android-release-apk` or `android-bundle`) and writes
`build.png`. It does not start a build:
```
gradlew :tools:editor:run --args="--screenshot shots --project . --game demo-audio --build android-bundle"
```

## 12. Prefabs
A prefab is a JSON file under `core/assets/prefabs/` that lists components and their values (chapter
02). Its ID is its path under `prefabs/` without `.json`, so `prefabs/enemies/slime.json` is
`enemies/slime`. Scenes use the ID in an entity's **Prefab** field; Tiled maps use it as an
object's class.

### The Prefabs panel
The **Prefabs** tab sits beside World. It lists the open game's prefabs by folder, with a filter.
A row can carry these marks:
- `*`: unsaved changes;
- `[error]` (red): the file breaks the prefab rules, or a field has a wrong value;
- `[old v1]`: the file's `version` is lower than the highest version among the game's prefabs.

The buttons above the list:

| Button | What it does |
| --- | --- |
| **New...** | Asks for an ID (for example `enemies/slime`) and creates an empty prefab at the game's highest prefab version |
| **Duplicate...** | Copies the selected prefab to a new ID |
| **Rename...** | Moves the file to a new ID, and lists every scene entity and map object that uses it |
| **Delete...** | Lists every use, then moves the file to the Recycle Bin |
| **Refresh** | Reads the folder again (after a change outside the editor) |

IDs use lower-case letters, digits, `_` and `-`, with `/` between folders. Rename and Delete are
off while the prefab has unsaved changes: save or revert it first.

**Rename** changes the ID in scene files too. The open scene changes as one undo step and is left
unsaved; other scene files are saved. Map objects are not changed: Problems lists each one (file
and object ID) to fix in Tiled.

**Delete** leaves the uses as they are, and Problems lists them.

### Editing a prefab
Click a prefab and the Inspector shows it:
- its file and `version`, with a warning when other prefabs use a higher version;
- **Save** and **Revert**;
- its components. Add and remove them as for an entity; fields have the same typed widgets (§4),
  with each field's default shown dimmed. **Raw JSON** switches a component to its text.

A wrong value shows on the field and in Problems, with the file, component and field (for example
*prefabs/slime.json: Health.maxx: unknown field*). Save stays off until it is fixed. Unknown fields
are never dropped: remove them with **Remove**.

**Preview** below the Inspector opens the **Prefab Preview** tab (also in the View menu). It draws
the prefab as the Scene View would draw an entity at the origin, with the same pan and zoom.

### Saving
`Ctrl+S` or **Save** writes the file. The editor checks it first. The file keeps its line endings,
and an unchanged prefab is not written. If the file changed on disk since the editor read it, you
choose **Overwrite**, **Reload (lose edits)** or **Cancel**.

After a save, and after New, Duplicate, Rename or Delete, one Gradle run updates what depends on
prefabs. It shows in Task Output:
1. `assetManifest`, only after New, Duplicate, Rename or Delete;
2. the game's `tiledTypes` task, so Tiled offers the prefab as an object class;
3. `componentSchema`, so scene entities show the prefab's values as their defaults.

While the game runs (Play), these wait until you stop it. If one fails, the prefab stays saved;
Task Output and Problems say why.

`Ctrl+S`, `Ctrl+Z` and `Ctrl+Y` act on the prefab while the Prefabs tab, the Prefab Preview or the
Inspector showing a prefab has focus. Each prefab has its own 100-step history. Unsaved prefabs
are included in the exit prompt, and opening another game waits until they are saved or reverted.

**Built-in demos:** you can edit their prefabs to try things, but the panel says *Built-in demo:
changes are never saved*, Save is off and the four file buttons are off.

### Versions
The game sets its prefab version in code (`PrefabLibrary.setVersion`), so the editor cannot read it.
It treats the highest `version` among the game's prefab files as current. A file below it is
flagged in the list and in Problems: the game loads it only with a migration from that version
(`PrefabLibrary.addMigration`). The editor does not write migrations.

## 13. Assets
The **Assets** tab (beside Prefabs) shows the open game's `core/assets/` folder next to its
`manifest.json`. It needs an open ECS World, like the Prefabs tab.

### Two views
- **Folders:** a tree of the folder, as on disk.
- **Manifest:** a table with **Id**, **Type**, **Group**, **Path** and **Status**. Click a heading to
  sort by it.

Above both: **Refresh**, **Import...**, a filter on path or ID, and a type list. When files are not
in the manifest, a line says how many, with an **Update Manifest** button.

Each file has a status:

| Status | Meaning |
| --- | --- |
| *ok* | The manifest lists it |
| *not in manifest* (yellow) | Update Manifest would add it; the ID shown is the one it would get |
| *missing file* (red) | The manifest lists it, but the file is gone; Problems lists it too |
| *loaded by other* | Another file loads it: an atlas page, a particle image, a bitmap font page, a map or tileset image. It needs no entry |
| *other* | Not an asset (notes, licences, Tiled and Aseprite sources); Update Manifest skips it |

These come from the same code as `gradlew assetManifest`, so the panel and the task agree.

Right-click a file for **Copy id**, **Copy path**, **Reveal in Explorer** and **Open with System
App**.

### Asset Preview
Click a file and the **Asset Preview** tab shows it, with its path, ID, type, groups and size:

| File | Preview |
| --- | --- |
| `.png`, `.jpg` | The image. **Fit** or 1:1, the mouse wheel zooms, and a pixel grid shows from 8x |
| `.atlas` | Its regions in a list; the selected region is outlined on its page |
| `.fnt`, `.ttf`, `.otf` | Sample text you can change. For `.ttf` and `.otf`, a size field |
| Sound and music | **Play**, **Pause** and **Stop** |
| `.p` (particles) | The effect, looping, with **Restart** and a background colour |
| JSON, shaders, text | The text, read-only; JSON is reformatted. Files over 1 MB are not shown |

A file that cannot be read shows the error instead, and the editor carries on. An image larger than
the graphics card allows shows its size only. Only one preview is open at a time, so only one
sound plays.

Maps, clip sets, state machines, autotile tables and prefabs have no preview. They have an
**Open** button instead, which opens their own tab (§9, §10, §11) or selects the prefab (§12).

### Importing files
Drop files or folders on the editor window, or choose File › Import Assets... (or **Import...** in
the panel). The dialog shows:
- the target folder, by default the folder selected in the tree; empty means the assets root;
- a field for full paths, separated by `;`, with **Add**;
- each file with its target path. A folder keeps its own name and sub-folders.

When a target already exists, choose **Replace**, **Keep both** (the copy becomes
`boss (2).png`) or **Skip**. Skip is the default, so nothing is overwritten unless you choose
Replace. A target folder outside `core/assets/` is refused.

After the copy, the dialog lists what was copied and asks whether to update the manifest now. If
a copy fails, the import stops there; the files copied before it stay and are listed.

### The Tasks menu
| Item | Runs |
| --- | --- |
| **Update Manifest** | `assetManifest` for the game |
| **Make Clips...** | `makeClips` (the same dialog as in §11) |
| **Tiled Types** | The game's `tiledTypes` task. Off when `core/build.gradle` has no such task |
| **Build › *target*** | Opens the Build panel on that target (section 11g) |

Each item is off while a task or the game runs; hover it to see why. Output goes to Task Output, and
the Assets tab reads the folder again when the task ends.

**Built-in demos:** browse and preview only. Import, Update Manifest, Make Clips and Tiled Types are
off; Tasks › Build works but keeps no release (section 11g).

**Atlases.** The editor does not pack atlases. Make them in Aseprite or TexturePacker, or with
`makeClips` (chapter 06).

### References: Used by and Uses
The editor reads which data files use which assets:
- scenes: the map, the music, each entity's prefab, and strings in components;
- prefabs: strings in components;
- clip sets (`sheet`, `atlas`), state machines (`clipSet`) and materials (shaders, textures);
- Tiled maps, tilesets and templates: tileset files, images, object classes that are prefab IDs, and
  string properties.

A component string counts as an asset when it is a manifest ID, or `<atlas id>/<region>` such as
`atlas.items/coin`. It is reported as missing only when it starts like the game's IDs (`tex.`,
`sfx.`, ...) and the manifest does not list it, so text such as `"Hello"` never matches. The game's
own JSON files (items, input), ink files and code are not read.

- **Used by**, in the Asset Preview, lists every user of the selected file. Click a row to open it:
  the entity is selected, the prefab shown, or the map or animation opened in its tab.
- **Uses**, at the bottom of the Inspector, lists what the selected entity or prefab refers to, with
  *not in the manifest* or *no such region* in red. Click a row to show that asset. It reflects the
  saved file: save to update it.

The lists update when a game opens, after each save in the editor, after each task, and on Refresh.

### Project Health
The **Project Health** tab (beside Task Output and Problems) checks the whole game, not only the
open documents:

| Group | Lists |
| --- | --- |
| Missing IDs | References to IDs the manifest does not list |
| Missing regions | `atlas/region` references to a region the atlas does not have |
| Missing files | Manifest entries whose file is gone; Tiled tilesets and images that point nowhere |
| Unreadable files | Data files that do not parse, with the error |
| Component schema | The component schema is missing, out of date or failed |
| Build prerequisites | The Gradle wrapper, Java, and the Android SDK (a missing SDK is a warning: desktop builds still work) |
| Not used by data files | Manifest IDs no data file uses (scenes left out). Code may still load them, so this is a hint, collapsed by default |

Click a row to open its source. The panel never changes or deletes anything. Its count is the number
of problems; unused assets and build notes are not counted.

### Rename / Move
Right-click a file in Assets and choose **Rename / Move...**. Type the new path; the ID follows the
manifest rules for that path (`gfx/items/coin.png` gives `tex.items_coin`) until you edit it. Keep
the old ID to move only the file.

The dialog lists:
- **Will be updated:** the manifest entry (its type, group and font settings stay) and every scene,
  prefab, clip set, state machine and material value that uses the old ID. Region references keep
  their region (`atlas.items/coin` becomes `atlas.loot/coin`).
- **Fix by hand:** Tiled files, which the editor never rewrites, and code that loads the old ID.

Only the listed values change; every other character of each file stays as it was. If a file cannot
be patched, nothing is changed. The rename cannot be undone in the editor: rename back to reverse it.

Rename / Move is off:
- for built-in demos, and while a task or the game runs;
- while any scene, prefab, map, table or animation has unsaved changes;
- while the file is open in a tab;
- for prefabs (use Prefabs › Rename) and scenes.

Maps, tilesets, atlases, `.fnt` and `.p` files name other files by relative path, so they can be
renamed only within their folder.

## 14. Play from the editor
| Action | Shortcut | What happens |
| --- | --- | --- |
| Scene › Play, or **Play** | `F5` | Saves the scene if it has unsaved changes (and, the first time, waits for the manifest update), then starts the game's dev launcher |
| Scene › Play This Scene, or **Play This Scene** | `Ctrl+F5` | As Play, but the game starts at the open scene file instead of its first scene |
| Scene › Play on Emulator / Play on Phone, or **Emulator** / **Phone** | | Builds, installs and starts the game on an Android device (below) |
| Scene › Stop, or **Stop** | `Shift+F5` | Ends the game (on a device: closes the app) |
| Save while playing | `Ctrl+S` | The running game reloads the file and restarts its current scene |

The line beside Play shows *Playing … – saving reloads the scene*, *Saved; updating the asset
manifest …* or *Stopped (exit code N)*.

**Live reload in a session:**
1. Press F5. The game opens with your scene (in the Game panel when docked).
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
- Built-in demos play without saving. A demo whose scene you edited plays your edits: the editor
  copies the demo's assets to a temporary folder, writes the edited scene there and runs the game
  from the copy. The demo's own files do not change. Task Output says *Playing the demo with your
  unsaved scene edits from a temporary copy of its assets*. Saving does nothing in a demo, so to see
  a later edit, stop the game and press F5 again. The copy is replaced on the next Play and deleted when the editor
  exits. Only the open scene's edits are played, not those in other demo tabs (maps, materials).
- **Play This Scene** needs one line in your game's config, which the blank template already has:
  ```java
  config.sceneForFile = MainScene::new;   // which Scene class shows a scene file, by its ID
  ```
  The editor passes the open scene's ID to the dev run (the system property `ember.playScene`), and
  the game starts with `config.sceneForFile.apply(id)`. Task Output says *Playing my-game from
  scene.town*, and the game's log says *Starting at scene.town (ember.playScene)*. For a game whose
  code never sets `sceneForFile` the command is greyed out (hover it for the reason). If the ID is
  not in the manifest or the function returns null, the game logs why and starts at its first
  scene. Release builds ignore the property. On a demo, Play This Scene also plays your unsaved
  edits from the temporary copy.
- Closing the game window or exiting the editor also ends the game.

### Docked or in its own window
The button after Stop in the toolbar says **Docked** or **Window**; click it to switch. The editor
remembers the choice.
- **Docked** (the default): Play opens the **Game** panel beside the Scene View, and the game runs
  inside it. The game is still its own program; its window is hidden, and each frame is copied into
  the panel. A crash in the game cannot take the editor down.
- **Window**: the game opens its own window.

**In the Game panel:**
- Click the picture to give the panel focus. Then keys, typed text, mouse buttons and the wheel go
  to the game, as if it had its own window. Only **Shift+F5** stays the editor's (Stop); the
  editor's other shortcuts wait until another panel has focus. The toolbar line says *Keys go to the
  game; Shift+F5 stops it*.
- The game is resized to the panel. Drag a dock splitter or resize the editor, and the game gets a
  normal resize, as for a window.
- **Fit** scales the picture to the panel (with bars when the shapes differ); **1:1** draws it at
  its own size.
- The toolbar line shows the game's size and the frames per second the panel receives.
- **Pop out** shows the game's own window and stops the copying; **Dock** brings it back. Neither
  restarts the game.
- The F1 dev tools are drawn into the same frames, so they work docked.
- Game pads still go straight to the game (they are not window input). Touch controls answer to the
  mouse, as in the game's own window.

**When there is no picture:** the panel says *Waiting for the game's first frame...* while Gradle
builds and the game starts. After 10 s without a frame it says so and offers **Pop out**. A game
that ended or lost the connection shows its last frame greyed with *Disconnected*.

Copying frames costs the game a little time (about 1-3 ms a frame at 1280x720, at most 60 a
second). A heavy game may run slower docked; Pop out runs it at full speed.

### Play on an emulator or a phone
After Docked/Window the toolbar has **Emulator** and **Phone**. Each is a button with an arrow; the
Scene menu has the same lists under **Play on Emulator** and **Play on Phone**.
- The arrow lists what adb sees: running emulators and the AVDs you can start (from
  `emulator -list-avds`); phones over USB or Wi-Fi by model. A phone that has not accepted USB
  debugging shows *unauthorized: accept the USB debugging prompt on the phone*, greyed.
- The button plays on the last emulator or phone you picked for this game; with none yet it opens
  the list.
- Both are greyed (hover for why) when the game has no `android/` launcher, no Android SDK is found
  (`local.properties sdk.dir`, `ANDROID_SDK_ROOT`, `ANDROID_HOME`, the usual Android Studio folder
  or the PATH), or a task or a game is running.

**What happens** (Task Output shows each step, the toolbar shows where it is):
1. For an AVD that is not running, the editor starts it (*Starting the emulator ember-api23...*)
   and waits for it to finish booting, at most 4 minutes. A cold boot can take a few minutes.
2. It runs `:projects:<game>:android:installDebug` for that one device (`ANDROID_SERIAL`).
3. It launches the app (*Launched dev.ember2d.demo.input on emulator-5554.*).
4. The app's log (`adb logcat` for its process) streams into Task Output until the app ends.

**Stop** (`Shift+F5`) cancels the step under way, or closes the app on the device. An emulator the
editor started keeps running, so the next Play on it is quick; close it yourself.

**Saving:** a game made with New Game saves its scene first, as desktop Play does. A built-in demo
installs as it is on disk: your unsaved demo edits are not sent to a device, and Task Output says so
(desktop Play shows them).

**Not on devices:** hot reload, the Live tab, pause and step, and the F1 tools. Android builds have
no dev tools.

**Screenshot runs:** `--play-docked` plays the game docked and takes the picture once the Game
panel has received frames:
```
gradlew :tools:editor:run --args="--screenshot shots --project . --game demo-audio --play-docked"
```

## 15. The running game: pause, step and live values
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

**System Pipeline.** View › System Pipeline (beside the Inspector) lists the running game's systems:
- one section per phase, in the order they run (INPUT, FIXED, UPDATE, LATE, RENDER), with the time
  the phase took in the last frame, for example *FIXED 0.41 ms*;
- in each phase, the systems in run order: index, name, family (*Transform, Sprite − Hidden* means
  "has Transform and Sprite, not Hidden"), and how many entities it processes;
- badges:
  - *disabled*: the system's `enabled` is false;
  - *paused*: the game is paused and the system stops (UPDATE and LATE systems without
    `runsWhenPaused()`);
  - *runs paused*: an UPDATE or LATE system that keeps running while paused.

The list refreshes every second while the panel is open, or with **Refresh**. Click a row to see the
full class name and copy it. The panel only reads: it cannot reorder, add or switch off systems.
Without a running game it says *Run the game (F5) to see its systems*.

**When the link is not connected,** the game still runs and Stop still works:
- **Link not connected:** the game has not connected (yet).
- **Link lost:** the game closed the connection.

Task Output shows why.

## 16. Undo and redo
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

## 17. Shortcuts
| Shortcut | Action |
| --- | --- |
| `Ctrl+S` | Save the scene, or the focused map, autotile table, animation, material, input bindings or prefab |
| `Ctrl+Z` | Undo (outside text fields) |
| `Ctrl+Y`, `Ctrl+Shift+Z` | Redo (outside text fields) |
| `Delete` | Remove the selected entity (World panel focused) |
| `F`, `Home` | Scene View: frame the selection; back to the camera start |
| `B` `E` `R` `G` `I` `M` `T` | Map tab: brush, eraser, rectangle, bucket, picker, select, terrain |
| `X`, `Y`, `Z` | Map tab: flip the brush horizontally, vertically; rotate it |
| `Ctrl+C` / `Ctrl+X` / `Ctrl+V`, `Delete` | Map tab: copy, cut, paste, delete the selection |
| `Alt`+click | Map tab: pick the tile under the cursor |
| `S` `P` `R` | Map tab on an object layer: select, point, rectangle |
| Arrows, `Ctrl+D`, `Delete`, `Esc` | Map tab on an object layer: move one tile (`Ctrl`: one pixel), duplicate, delete, clear the selection |
| `R` `P` `E` `V`, `Enter`, `Esc`, `Delete` | Map tab in Tile Shapes mode: rectangle, polygon, ellipse, select/move; close a polygon; drop it; delete the shape |
| `Ctrl` while dragging | Scene View: snap to the grid |
| `F5` | Play |
| `Ctrl+F5` | Play This Scene |
| `Shift+F5` | Stop (also while the Game panel has the keyboard) |
| `F6` | Pause or resume the linked game |
| `F7` | Step one frame (paused) |
| `Ctrl+=`, `Ctrl+-`, `Ctrl+0` | UI scale up, down, back to 100 % |
| `F1` (in the game) | In-game dev tools |

While the Game panel has focus, every key goes to the docked game; only `Shift+F5` stays the editor's.

Exiting the editor with unsaved changes always asks you to save, discard or cancel. This applies to
File › Exit, the window's close button and `Alt+F4`.

## 18. Common mistakes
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

## 19. When something breaks
- **Problems panel:** save failures, manifest task failures, Scene Settings problems (bounds "map"
  without a map), component schema failures, wrong or unknown component fields, Scene View asset
  problems, maps that could not be opened or saved, and Play failures.
- **Task Output:** the Gradle output and the running game's log (`[hotreload]`, `[assets]`,
  `[scene]` lines and exceptions).
- **In the game:** F1 opens the dev tools (entity inspector, logs), as in chapter 02.
- **The scene file itself:** it is plain JSON in `core/assets/scenes/main.scene.json`. If the editor
  cannot open it, it shows the error and does not overwrite the file.
- **The editor log:** every session writes `~/.ember2d/editor/logs/editor.log`. It records the
  session start (Java, OS, screen, GL), opened projects, games and files, saves, renames and
  imports, each Gradle task with its time and exit code (and the last 40 output lines when it
  fails), Play and the game link, each new Problems line once, and errors with stack traces. The
  previous session's log is kept as `editor-<date>-<time>.log` (the last 10 are kept). Help ›
  Open Log Folder shows it; Help › Copy Log Path copies its path for a bug report.
- **Verbose Logging** (Help menu, remembered) adds DEBUG lines, such as the full Gradle command.
  `-Dember.editor.debug=true` turns it on for one run.
- **When a panel fails:** if drawing a panel throws an error, the editor stays open. A dialog names
  the panel and offers Copy Details, Open Log Folder, Keep Working (draw the panel again) and Save
  All and Exit. Until you choose Keep Working, that panel is skipped and the rest of the editor
  works. The error and its stack trace are in the log. If the editor stops anyway, a
  `crash-<time>.log` is written in the same folder.
