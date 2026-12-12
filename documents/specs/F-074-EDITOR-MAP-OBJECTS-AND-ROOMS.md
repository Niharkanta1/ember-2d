# F-074 — Editor: map objects and room authoring

- Status: Implemented 2026-12-12 (I-1420 2026-12-11, I-1421 2026-12-12; spec written 2026-12-09 under the
  developer's standing approval for Phase I: "go with best recommended options", decisions 1A–6A below); spec and
  guide 08 "Map objects", "Rooms" and "Room sets" await review
- Phase: 7 / editor Phase I (ADR-030 decision 1A, ADR-027)
- Module / package: `tools/editor` packages `map` (object tools in the Map tab) and new `levelgen` (Room view, Room
  Set tab); `kit-procgen` gains `Room.check` (problems without exceptions) if not already reachable
- Depends on: F-056 (map canvas, lossless `MapDocument`, round-trip gate, `MapHistory`), F-057 (autotile, terrain
  brush), F-049 (typed component fields), F-053 (prefabs), F-040 (room maps, room sets, stitchers), F-077 (`terrain`
  and `markers` room layers)
- Used by (planned): F-075 (previews use room sets), F-076 (Bake to Room writes rooms this view edits), F-082
- Tasks: I-1420, I-1421
- Decision record: ADR-030 (1A)

## Goal
Place and edit Tiled objects in the editor's Map tab (spawn points, prefab instances, triggers, room connectors,
markers) without switching to Tiled, and author rooms for the generator: connectors, room properties, checks, and a
preview of a room set stitched by the game's own code.

## Scope
1. **Object layers in the Map tab (I-1420):**
   - Object layers listed with tile layers (visibility, lock, order, `spawn = false` toggle), objects drawn as
     outlines and their prefab's sprite (the runtime sprite region, F-053).
   - Tools: Select (click, box, Shift add), Point (place), Rectangle (drag), Move (drag, arrow keys, snap to the tile
     grid or half tile with Ctrl for free), Resize (handles), Delete, Duplicate (Ctrl+D), copy and paste between maps.
   - Object inspector: name, `type` (a combo of the game's prefabs, F-053, or free text), position and size in pixels
     and tiles, properties typed by the prefab's component schema (F-049: `Component.field` rows with the right
     widget; unknown properties as raw typed rows), object references (pick on the canvas), custom properties.
   - Written through `MapDocument` with unknown attributes and properties kept; every edit undoable (`MapHistory`);
     the round-trip gate unchanged (objects the editor does not handle, polygons, polylines, ellipses, text, tile
     objects, templates, are shown read-only and written back untouched).
2. **Room view (I-1421):** for maps used as rooms (listed in a room set, or with a `connectors` layer):
   - Connector tool: rectangles on an edge, `side` set from the edge, width from the drag; openings drawn as arrows.
   - Room properties panel: `tags`, `weight`, `min`, `max`, `difficulty`, `empty = floor`; the `chance` layer and
     `markers` layer created on demand; the `terrain` layer (F-077) with the terrain brush.
   - Problems from the runtime's room reader (`Room.fromMap` problems: connector not on an edge, widths, sizes) in the
     Problems panel, live.
   - New Room: from a size (in tiles), a template (closed box, four doors, corridor), the project's tile source
     tilesets; written to `rooms/` with a manifest entry.
3. **Room Set tab (I-1421):** `*.rooms.json`: rooms list (add from maps, remove, order), per-room overrides (weight,
   min, max, tags), generated-room entries (F-077 `graph`); a stitched preview by the game's own stitchers
   (`rooms_graph`, `rooms_grid`, `rooms_chain` chosen in the tab) for a seed, New seed, problems (rooms never
   picked, missing connector sides). Atomic save, undo.
4. Built-in demos: editable, never saved (as other tabs).

## Non-goals
- Polygon, polyline, ellipse and text objects editing; object templates (`.tx`) editing (shown, kept).
- Tiled's object alignment and rotation editing (rotation shown, kept).
- A room format other than Tiled maps (ADR-030 1A).

## User-facing behaviour
- In the Map tab, the developer picks the Point tool, clicks: an object appears; picks `enemy/slime` as type; sets
  `Walker.speed` to 3 in the inspector; saves; the game spawns it; Tiled shows the same object.
- In a room map, the Connector tool drags a 3-tile opening on the left edge; Problems clears "room has no connector
  on side left" for the room set that needed it.

## API sketch
```java
// tools/editor, dev.ember2d.editor.map
final class ObjectLayerOps { static int add(MapDocument d, String layer, MapObjectData o); static void move(...);
    static void resize(...); static void delete(...); static void setProperty(...); }   // all through MapHistory
record MapObjectData(int id, String name, String type, float x, float y, float w, float h, boolean point,
    Map<String, TypedValue> properties) { }
final class ObjectTool { enum Mode { SELECT, POINT, RECTANGLE } }
final class ObjectInspector { void draw(MapEditorSession s, PrefabCatalog prefabs, ComponentSchemas schemas); }
// tools/editor, dev.ember2d.editor.levelgen
final class RoomView { void drawOverlay(...); List<String> problems(); }
final class RoomSetDocument { static RoomSetDocument load(Path p); void save(); }
final class RoomSetPanel { void draw(...); }   // with a preview through kit-procgen's stitchers
```

## Data model
Unchanged Tiled data: objects in `objectgroup`s with `id`, `name`, `type`, `x`, `y`, `width`, `height`, `<point/>`,
`<properties>`; `nextobjectid` maintained. Room sets as F-040.

## Dependencies
`tools/editor` → `kit-procgen` (already), `ember-core`. No new libraries.

## Lifecycle/resource ownership
As the Map tab; previews dispose their generated maps on change.

## Error handling
- Writing an object the document cannot represent: the edit is refused with a message (never a lossy write).
- Room problems: Problems panel entries with the map and object.

## Performance considerations
Drawing up to 2,000 objects per map at 60 fps on desktop (measured); previews generate in the background job budget.

## Worked example
See User-facing behaviour.

## Acceptance criteria
1. Add, move, resize, delete, duplicate, property edits: each undoable, saved, reopened, equal; Tiled-written maps with
   all object kinds pass the round-trip gate before and after edits elsewhere in the file.
2. Typed properties: the inspector writes Tiled types (`int`, `float`, `bool`, `color`, `object`, class members) that
   `MapSpawner` reads into the components (a spawn test on the saved map).
3. Connector tool output read by `Room.fromMap` without problems; problems appear and clear live.
4. Room Set tab preview equals the game's stitcher for the same seed (checksum).
5. Demos editable, never saved.

## Tests
- Editor unit tests: `ObjectLayerOpsTest` (each op, undo, ids), `ObjectRoundTripTest` (fixture maps with every object
  kind), `ObjectInspectorTest` (typed values), `RoomViewTest`, `RoomSetDocumentTest`, `RoomSetPreviewTest` (checksum).
- Spawn test: an edited map spawns the expected entities headless.
- Manual (developer; not run): object tool feel, inspector layout.

## Risks/open questions
- Object references (`object` type) need ids stable across edits: the document keeps ids and `nextobjectid`.

## Decisions (standing approval 2026-12-09: the recommended option of each)
1. **Object kinds:** **1A** points and rectangles editable, others shown and kept / 1B every Tiled object kind.
2. **Inspector:** **2A** typed by the prefab's component schema (F-049) / 2B raw properties only.
3. **Room view:** **3A** an overlay mode of the Map tab for room maps / 3B a separate tab.
4. **Room sets:** **4A** a Room Set tab with a stitched preview by the runtime / 4B JSON text only.
5. **Room checks:** **5A** the runtime's `Room.fromMap` problems, live / 5B an editor-only checker.
6. **New Room:** **6A** from size and template into `rooms/` with a manifest entry / 6B copy an existing map.

## Tasks
- **I-1420** Object layers in the Map tab: tools, inspector, lossless writing, undo; tests; guide `08-editor.md`
  section "Map objects".
- **I-1421** Room view, connector tool, room properties, problems, New Room, Room Set tab with preview; tests; guide
  section "Rooms".

## Implementation notes (I-1420 2026-12-11, I-1421 2026-12-12)
- I-1420 (`map`): `MapObjectData`, `ObjectLayerOps` (lossless edits on the TMX/TMJ tree, Tiled attribute order,
  `nextobjectid`), `ObjectInspector` (rows typed by the component schema, prefab sprites), `ObjectLayerView` (tools,
  overlays, keys, side panel); `MapEditorSession` object tools and clipboard; "+ Objects" and "Spawn objects" in the
  Layers panel.
- I-1421: `map.RoomView` (room maps, connector from a drag, room properties, problems), `map.NewRoom` and
  `NewRoomDialog` (File › New Room…), the Map tab's Room section and the Connector tool; package `levelgen`:
  `RoomSetDocument` (lossless JSON tree, overrides in the runtime's key order, checks, undo), `RoomSetPreview`
  (a fill-then-stitch pipeline run by `LevelGenerator` with kit-procgen's steps over the tab's text; seed check),
  `RoomSetPanel` (the Room Set tab); File › Open Room Set, New Room Set…, Save and Close Room Set; dirty, exit,
  save-all, Problems and dock hooks in `EditorApplication`.
- Tests: `ObjectLayerOpsTest` (15), `ObjectRoundTripTest` (75 repository maps), `ObjectInspectorTest` (6),
  `ObjectSpawnTest` (2), `ObjectLayerViewDrawTest` (1), `RoomViewTest` (4: connectors from drags, problems appear and
  clear through `Room.fromMap`, room properties and layers read by the runtime, New Room templates read by the
  runtime), `RoomDrawTest` (2: the Connector tool in ImGui, the New Room dialog), `RoomSetDocumentTest` (2),
  `RoomSetPreviewTest` (4: the preview's checksum and cells equal `GdxAssets` + `LevelGenerator` for the three demo
  sets and three seeds each; unsaved edits previewed and unpicked rooms named; room maps reloaded on change; the tab
  draws).
- Deviations:
  - The Room view and New Room live in `map`, not `levelgen`: they are part of the Map tab and use its session; only
    the Room Set tab is in `levelgen`. `kit-procgen` is unchanged (`Room.fromMap` already returns problems), so no
    `Room.check` was added; the editor adds one check of its own, a connector away from its side's edge, which the
    reader silently moves.
  - Generated-room entries (F-077 `graph`) in the Room Set tab are deferred to F-077, which defines them; the tab
    lists such an entry as one without a map and writes it back unchanged.
  - "Rooms never picked" is a check over 20 seeds on request (a button), not a live problem, since it runs 20
    generations; the preview's own failure is live. The tab picks its first stitcher from the set (grid when no room
    is tagged `start`).
  - The `terrain` layer is added as a tile layer; painting it with the terrain brush works as for any tile layer.
- Not verified: the feel of the Connector tool and the Room Set tab's layout (manual; developer).
