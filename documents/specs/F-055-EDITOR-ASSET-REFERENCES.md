# F-055 — Editor Asset References and Project Health

- Status: Implemented (approved 2026-12-08, options 1A, 2A, 3A, 4A; I-1353 done 2026-12-08)
- Phase: 7 (editor Phase D)
- Module / package: `tools/editor` — `dev.ember2d.editor.assets` (reference index, rename) and a new
  `dev.ember2d.editor.health` (Project Health panel, build checks); `tools/asset-tools` (one public
  read-only method, `ManifestTool.idFor`)
- Depends on: ADR-027, F-008 (manifest), F-028 (manifest ID rules), F-041 (workbench), F-045/F-046
  (scene file and settings), F-049 (component schema), F-053 (prefabs, `PrefabReferences`), F-054
  (`AssetIndex`, Assets panel, `ManifestTool.suggest`), F-056/F-058 (Map and Animation tabs)
- Tasks: I-1353 (third Phase D slice)

## Change request
- **Motivation:** The Phase D plan asks to "make asset references navigable in both directions
  (asset to users and entity/material to dependencies), report missing/unused assets". The Phase B
  plan asks for "a project-health view for missing assets, invalid schemas, unsupported features
  and build prerequisites". Today a wrong asset ID shows up only when the game runs (or, for the
  open scene's sprites and fonts, as a magenta box in the Scene View).
- **Requirement change:**
  1. A **reference index** for the open game records which data files use which asset IDs and
     files: scenes, prefabs, clip sets, state machines, materials, and Tiled maps and tilesets.
  2. **Asset → users:** the Asset Preview (F-054) gets a **Used by** list. Each row opens the user.
  3. **User → uses:** the Inspector (entity and prefab) gets a **Uses** list, each row showing
     whether the asset exists and selecting it in the Assets panel.
  4. A **Project Health** panel lists, in groups with counts: missing IDs, missing atlas regions,
     missing files, files that cannot be read, unused assets, component schema problems and build
     prerequisites.
  5. **Rename asset:** move or rename a manifest-listed file and give it a new ID. The editor lists
     every user first, then updates the manifest entry and the JSON users. Tiled files and code are
     reported, never rewritten.
- **Affected specifications:** F-054 (Used by, Rename in the Assets context menu), F-049/F-053
  (Uses in the Inspector), F-041 (build checks shown in Project Health).
- **Impacted data and APIs:** editor-only, plus one public read-only method in `ManifestTool`
  (`idFor`, see API sketch). No runtime change. Files are written only by a confirmed rename.
- **Risks:** "unused" is a guess, because code can load any ID by string; the panel says so and
  never deletes. Finding IDs in free-form component strings is heuristic (decision 1).
- **Tests:** see "Tests".
- **Rollout:** editor only. Built-in `demo-*` games get every view; Rename is off (they are never
  saved, as for F-053 and F-054).

## Goal
See which assets are broken or unused, follow a reference either way, and move or rename an asset
without breaking the data files that use it.

## Scope
### Reference index (`AssetReferenceIndex`)
Built from the game's `core/assets` folder and the F-054 `AssetIndex`. One reference records the
user file, a location label, the target and how it was found:

| User file | What is a reference | Target |
| --- | --- | --- |
| `scenes/*.scene.json` | `settings.map`, `settings.music.id`, an entity's `prefab` | map, music, prefab ID |
| scene and prefab component payloads | a string value (also inside arrays and objects) that is an asset ID, or `<atlas id>/<region>` (decision 1) | asset ID (+ region) |
| `*.clips.json` | each clip's `sheet` and `atlas` | texture / atlas ID |
| `*.asm.json` | `clipSet` | clip set ID |
| material JSON (manifest type `material`) | `fragment`, `vertex`, each value of `textures` | shader / texture ID |
| `.tmx`, `.tmj`, `.tsx`, `.tx` | tileset `source`, `image source` (relative file paths); object `class`/`type` equal to a prefab ID; string custom properties equal to an asset ID | file path / prefab / asset ID |

- Locations read like *scene main · entity "Coin" (a7) · Sprite.regionId*, *prefabs/coin.json ·
  Sprite.regionId*, *anim/hero.clips.json · clip run · sheet*, *maps/level1.tmx · object 12 ·
  class*.
- Files another asset loads by itself (atlas pages, `.p` images, `.fnt` pages) already show
  *loaded by* in F-054. They count as used by that file.
- Other JSON files (game data such as `items.json`, `input.json`) are not read: their format is the
  game's own. Their IDs may show as unused (see the panel's wording).
- The index is rebuilt when a game opens, on Refresh (Assets or Health panel), after any save in
  the editor and after every finished task. A per-file cache keyed by size and modified time keeps
  this cheap. It runs on the render thread (see Performance).

### Used by and Uses
- **Used by** (Asset Preview, under the file info; also for files that open elsewhere): one row
  per reference. Clicking a row:
  - the open scene's entity → selects it (World, Inspector, Scene View);
  - a prefab → selects it in Prefabs and shows it in the Inspector;
  - a map or tileset → opens it in a Map tab;
  - a clip set or state machine → opens it in the Animation tab;
  - a material or anything else → selects the file in the Assets panel.
  A file with no users says *No data file uses it. Code may still load it by ID.*
- **Uses** (Inspector, below the components, for the selected entity or prefab): one row per
  reference with *ok*, *missing ID* or *missing region*. Clicking selects the asset in the Assets
  panel and shows it in the Asset Preview.

### Project Health panel (`ProjectHealth`, View › Project Health)
Docked with Task Output and Problems. Groups, each collapsible with a count; each row names the
file and location and opens it as above:

| Group | Contents |
| --- | --- |
| Missing IDs | References whose ID the manifest does not list |
| Missing regions | `atlas/region` references whose atlas exists but has no such region (read from the `.atlas` text) |
| Missing files | Manifest entries whose file is gone (F-054); file-path references (map tilesets and images) that point nowhere |
| Unreadable files | Files in the table above that do not parse, with the error |
| Unused assets | Manifest IDs no data file uses, by type. Titled *Not used by data files (code may still load them)* and collapsed by default; scenes are left out (the game loads them by name) |
| Component schema | The F-049 schema is missing, stale or failed (the existing component schema problem) |
| Build prerequisites | Decision 2 |

- A **Refresh** button and a last-checked time. The panel never deletes or changes anything.
- Problems keeps showing the open documents' problems; Health is the whole-game view. A summary
  line in the status bar is not added.

### Rename asset (`AssetRename`)
- Started from the Assets panel's context menu (**Rename / Move...**) on a file that has a manifest
  entry. Off for built-in demos, while a task or the game runs, and while any scene, prefab, map,
  autotile table or animation has unsaved changes (decision 4); the menu item's tooltip says which.
- Not offered for prefabs (use Prefabs › Rename, F-053) or scenes. Files that refer to other files by
  relative path (`.tmx`, `.tmj`, `.tsx`, `.atlas`, `.fnt`, `.p`) can be renamed only within their
  folder, so those paths stay valid.
- The dialog asks for the new path (relative to `core/assets`) and the new ID, pre-filled from the
  manifest rules for the new path and editable (decision 3). It then shows:
  - **Will be updated:** the manifest entry (path and ID; type, group and font settings kept), and
    every JSON reference above (scenes, prefabs, clip sets, state machines, materials);
  - **Fix by hand:** Tiled files (file paths, object classes, custom properties) and a reminder that
    code which loads the old ID is not searched.
  - Problems that block it: the target exists, the ID is taken, the path is outside `core/assets`.
- **Rename** then: moves the file, rewrites the manifest entry, and rewrites each listed JSON value,
  each file written atomically with its line endings kept. Open documents that changed are reloaded
  from disk. It runs no Gradle task (the manifest is edited directly).
- It cannot be undone in the editor; the dialog says so. Renaming back reverses it.

## Non-goals
- Scanning Java code, ink files or the game's own data JSON for IDs.
- Deleting unused assets, or any automatic fix.
- Rewriting Tiled files (F-056 keeps Tiled files Tiled's own; the rename lists them).
- Renaming prefabs or scenes here (F-053 and F-045 own those).
- Checking `.p` emitter settings, shader compilation or sound decoding (F-054 previews show those).
- Indexing other games, kits or the runtime's built-in materials (`material.wind` etc. are known
  IDs, never missing).

## User-facing behaviour
- **Health on a generated game** with a typo: *Missing IDs (1) — scene main · entity "Hero" (a3) ·
  Sprite.regionId = "tex.hero2"*. Clicking it selects the entity.
- **Selecting `tex.coin` in Assets:** Used by shows *prefabs/coin.json · Sprite.regionId* and
  *scene main · entity "Coin" (a7) · Sprite.regionId*.
- **Rename `gfx/coin.png` to `gfx/items/coin.png`:** the ID field shows `tex.items_coin`. The dialog
  lists the manifest entry and 2 JSON updates, and 0 to fix by hand. After Rename, both users show
  the new ID and Health is clean.
- **Rename `gfx/tiles.png`** (a map's tileset image): the dialog lists `maps/level1.tmx · tileset
  image` under Fix by hand.

## API sketch
```java
// dev.ember2d.editor.assets
public record AssetRef(String user, String location, String target, String region, RefKind kind,
                       Opener opener) { }
public enum RefKind { ID, FILE_PATH, PREFAB }
/** How Used by opens the user: the entity id, prefab id, or the file to open. */
public record Opener(OpenKind kind, String file, String key) { }
public enum OpenKind { SCENE_ENTITY, PREFAB, MAP, ANIMATION, ASSET }

public final class AssetReferenceIndex {
    /** Reads every user file under the assets folder; cache may be the previous index (or null). */
    public static AssetReferenceIndex build(Path assetsDir, AssetIndex assets, AssetReferenceIndex cache)
            throws IOException;
    public List<AssetRef> usersOf(String id);              // by manifest ID
    public List<AssetRef> usersOfFile(String path);        // by file path (Tiled paths, loaded-by)
    public List<AssetRef> usesOf(String userFile);         // a whole file
    public List<AssetRef> usesOfEntity(String sceneFile, String entityId);
    public List<String> unreadable();                       // "file: error"
    public Set<String> regionsOf(String atlasId);           // read from the .atlas text, cached
}

public final class AssetRename {
    public record Plan(String from, String to, String oldId, String newId,
                       List<AssetRef> updates, List<AssetRef> manual, List<String> blockers) { }
    public static String suggestedId(Path assetsDir, String newPath);   // ManifestTool rules
    public static Plan plan(Path assetsDir, AssetIndex assets, AssetReferenceIndex refs,
                            String from, String to, String newId);
    /** Moves the file, rewrites the manifest entry and the JSON users; stops at the first failure. */
    public static Result execute(Path assetsDir, Plan plan);
    public record Result(List<String> written, String failure) { }
}

// dev.ember2d.editor.health
public record HealthItem(Group group, String message, String file, Opener opener) { }
public enum Group { MISSING_ID, MISSING_REGION, MISSING_FILE, UNREADABLE, UNUSED, SCHEMA, BUILD }
public final class ProjectHealth {
    public static List<HealthItem> check(AssetIndex assets, AssetReferenceIndex refs,
                                         String componentSchemaProblem, BuildChecks.Result build);
}
public final class BuildChecks {                          // decision 2
    public record Result(List<String> problems, List<String> notes) { }
    public static Result check(Path projectRoot, Map<String, String> env);
}
public final class ProjectHealthPanel { void draw(Host host); interface Host { void open(Opener o); } }
```
`suggestedId` needs the manifest ID rules for a path that does not exist yet, which `suggest` cannot
give. `ManifestTool` gets one more public read-only static, `idFor(String path, Set<String> taken)`,
wrapping the rules `update` uses. This uses the existing editor → asset-tools edge (F-054 decision
1A); no new module edge.

## Data model
No new files. A rename changes, in place:
- `manifest.json`: the entry's `path` and `id`; other keys and their order are kept;
- each listed JSON value, through `JsonTree` (keys, order and number text kept, F-056/F-058), with the
  file's line endings kept. Layout of untouched values may change as in F-058.

## Dependencies
None new. Uses `AssetIndex`/`ManifestTool` (F-054), `JsonTree` and `XmlTree` (F-056), the F-049
schema, and `PrefabReferences`'s map rules (reused, not copied).

## Lifecycle/resource ownership
- `EditorApplication` owns the current `AssetReferenceIndex` and the Health panel. Both are dropped
  when the game closes. No GL resources.
- A rename runs on the render thread (a handful of small files) and then rebuilds both indexes.

## Error handling
| Case | Result |
| --- | --- |
| A user file does not parse | *Unreadable files* row with the error; the rest of the index is built |
| An `.atlas` cannot be read | Its regions are unknown: region references to it are not reported as missing |
| Rename: target exists, ID taken, path outside `core/assets`, a relative-path file moved to another folder | Listed as blockers; Rename is off |
| Rename: a write fails part-way | Stops; the dialog lists the files already written and the one that failed. Each written file is complete (atomic writes) |
| Rename attempted with unsaved documents, a running task or game, or on a demo | The menu item is off with the reason |
| Build checks cannot read a file | That check says *unknown* rather than failing |

## Performance considerations
- A typical game has tens to a few hundred data files. Each is parsed only when its size or modified
  time changed since the last index. The budget is 100 ms for a full uncached build of
  `demo-rpg`, measured in a test. If it is exceeded, indexing moves to a worker thread (the API above
  does not change).
- Unused-asset and region checks are set lookups over the built index.

## Worked example
1. Open a generated game. Give an entity a Sprite with `regionId` `tex.nothere`. Save.
2. Project Health shows it under Missing IDs. Click the row: the entity is selected. Fix the value to
   `tex.coin` and save: the row goes away.
3. In Assets, select `gfx/coin.png`: Used by lists the entity and the coin prefab.
4. Right-click › Rename / Move…, type `gfx/items/coin.png`. The ID becomes `tex.items_coin`, with 1
   manifest entry and 2 JSON updates listed. Rename. Play: the coin draws.

## Acceptance criteria
- Used by and Uses are correct for every user type in the Scope table (a test per type).
- Health lists each group, each row opening its source; a clean demo shows no missing IDs, regions or
  files.
- Rename updates the manifest entry and every listed JSON user, lists Tiled users as manual, keeps
  unlisted bytes' values, and never deletes data.
- `tools/editor` tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `AssetReferenceIndexTest`: one fixture per user type (scene settings and prefab field, component
  strings incl. `atlas/region` and nested arrays, prefab, clips, asm, material, TMX, TMJ, TSX, TX);
  usersOf, usersOfFile, usesOf, usesOfEntity; cache reuse (an unchanged file is not parsed again);
  unreadable files.
- `ProjectHealthTest`: each group from a fixture; built-in demo assets (`demo-rpg`, `demo-platformer`,
  `demo-editor-features`) have no missing IDs, regions or files (guards against false alarms); the
  100 ms budget on `demo-rpg`.
- `AssetRenameTest`: suggested IDs; blockers; the plan splits updates and manual fixes; execution
  rewrites the manifest entry and only the listed values, keeping line endings; a failure part-way is
  reported with the files written.
- `BuildChecksTest`: each check with fake environment maps and temporary folders.
- `ManifestToolTest`: `idFor` matches the IDs `update` gives.
- **Manual (listed in the report, not run):** the worked example; Used by rows opening each kind;
  Health on a game without an Android SDK.

## Risks/open questions
1. **Which strings in component payloads are asset IDs.** Payloads are free-form; the runtime has no
   "this field is an asset" marker.
   - Option A (**recommended**): a string is a reference when it equals a manifest ID, or its part
     before `/` equals an atlas ID. It is reported as a **missing ID** only when it starts with a
     prefix the game's manifest IDs use (`tex.`, `sfx.`, `font.`…) and is not listed. IDs are
     namespaced, so `Text.text = "Hello"` never matches. Field names are not used.
   - Option B: only STRING fields named like assets (`*Id`, `font`, `sound`, `music`, `atlas`,
     `texture`, `region*`); others ignored. Misses game-specific fields.
   - Option C: add an `@AssetRef` annotation in `ember-core` and read it into the F-049 schema.
     Exact, but a runtime API change and a new F-049 schema field; better as its own spec later.
2. **Build prerequisites.** The editor has no toolchain check today (F-041 shows Gradle tasks only).
   - Option A (**recommended**): read-only file checks, no processes started: `gradlew`/`gradlew.bat`
     present; Java found (`JAVA_HOME` or `java` on `PATH`), with a note that the build asks Gradle for a
     Java 21 toolchain; Android SDK found (`local.properties` `sdk.dir`, else `ANDROID_HOME` /
     `ANDROID_SDK_ROOT`, with a `platforms` folder). Missing Android SDK is a warning (desktop still
     builds).
   - Option B: leave build prerequisites out of I-1353 and add them with the Phase B project-settings
     work.
3. **The ID on rename.** Moving a file changes the ID `assetManifest` would give it, and
   `assetManifest` keeps the old entry as *missing* and adds a new one.
   - Option A (**recommended**): the dialog's ID field is pre-filled from the rules for the new path
     and editable; leaving the old ID keeps the ID and moves only the path (then only Tiled file-path
     users need fixing). The manifest entry is edited in place, so group and font settings stay.
   - Option B: always keep the old ID; only the path changes.
4. **Unsaved documents during a rename.**
   - Option A (**recommended**): Rename is off while any scene, prefab, map, table or animation has
     unsaved changes; everything is rewritten on disk and changed documents reload. Simple, no
     half-saved state, but no editor undo.
   - Option B: update open documents through their histories (undoable there) and leave them unsaved,
     as F-053's prefab rename does for the open scene. The game breaks until they are saved.
5. **Performance:** if `demo-rpg` indexing exceeds 100 ms, indexing moves to a worker thread (noted
   in the implementation notes).

## Implementation notes (2026-12-08)
- **Decision 1A:** a component string (and a Tiled string property) is a reference when it equals a manifest
  ID or `<listed id>/<region>`; it is a missing ID only when its part before the first `.` is a prefix the
  manifest's IDs use, it has no spaces, and it is not a file name (`hero.png`). Structural fields (scene
  settings, `prefab`, clip `sheet`/`atlas`, `clipSet`, material shaders and textures) are references whatever
  their value. Built-in materials (`material.wind` …) are always known.
- **Decision 2A:** `health.BuildChecks` checks the Gradle wrapper, Java (`JAVA_HOME`, else `java` on `PATH`) and
  the Android SDK (`local.properties` `sdk.dir`, `ANDROID_HOME`, `ANDROID_SDK_ROOT`, with a `platforms` folder),
  from files and environment values only.
- **Decision 3A:** `ManifestTool.idFor(assetsDir, path, taken)` gives the ID for the new path. The ID rule
  joins sub-folders with `_` (`gfx/items/coin.png` → `tex.items_coin`), so the examples above were corrected.
  The ID field follows the path until it is edited.
- **Decision 4A:** Rename / Move is off while any document is unsaved, a task or the game runs, or the file is
  open in a Map, Autotile or Animation tab. Afterwards the scene (if written) and prefabs are read again and
  the Scene View and Prefab Preview reload; the scene's undo history starts afresh.
- **Byte-keeping rewrite:** `assets.JsonStrings` replaces string values by JSON path in the file text and keeps
  every other byte (tabs, CRLF, number text), instead of reformatting through `JsonTree`. Lenient JSON
  (comments, unquoted keys) is refused before anything is written. All new texts are prepared first; the file
  then moves and each file is written through a temporary file and an atomic move.
- **Not a worker thread:** the index is built on the render thread with a per-file cache (size and modified
  time). An uncached build of `demo-rpg` (scan plus references) stays under the 100 ms budget, checked by
  `ProjectHealthTest`.
- **Refresh points:** game open, Refresh (Assets or Health), after any save (the number of unsaved documents
  drops), after every task, after a rename. A save or task keeps the open preview unless the previewed file
  changed size.
- **Uses** in the Inspector reflects the saved scene file (it is built from disk), so unsaved edits show after
  saving.
- **Also checked:** the built-in demos `demo-rpg`, `demo-platformer`, `demo-editor-features` and
  `demo-scene-settings` have no missing IDs, regions or files (a test guards against false alarms).
- **Package:** references and rename in `assets` (`AssetReferenceIndex`, `AssetRef`, `RefKind`, `Opener`,
  `AssetRename`, `JsonStrings`); the panel and checks in the new `health` package (`ProjectHealth`,
  `HealthItem`, `BuildChecks`, `ProjectHealthPanel`), which uses `assets` only. `ARCHITECTURE.md` lists it.
