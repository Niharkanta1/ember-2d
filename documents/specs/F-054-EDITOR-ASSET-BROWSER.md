# F-054 — Editor Asset Browser and Previews

- Status: Implemented (approved 2026-12-08, options 1A and 2A; I-1352 done 2026-12-08)
- Phase: 7 (editor Phase D)
- Module / package: `tools/editor` (new package `dev.ember2d.editor.assets`); `tools/asset-tools` (one public
  read-only method, decision 1); root `build.gradle` and `ARCHITECTURE.md` rule 13 (decision 1)
- Depends on: ADR-027, F-008 (assets, manifest), F-028/F-041 (asset tasks), F-045 (the demo rule as amended
  2026-12-08), F-053 (Tiled types task), F-056/F-057/F-058 (the Map, Autotile and Animation tabs)
- Tasks: I-1352 (second Phase D slice). Atlas packing is evaluated only (see Risks).

## Change request
- **Motivation:** The Phase B and D plans ask for "an asset browser with filtering, file-type
  previews where practical, import/copy behavior, and access to existing manifest/clip/Tiled-type
  generation tasks", and for "safe previews for textures, atlases, fonts, audio, maps, JSON and
  particle effects". Developers use Explorer and run Gradle by hand today.
- **Requirement change:**
  1. An **Assets** panel shows the open game's `core/assets` folder as a tree and the manifest as a
     table (id, type, group, path), with a text filter and a type filter.
  2. An **Asset Preview** panel shows the selected file:
     - textures (fit, zoom, pixel grid, size);
     - atlases (pages and region list, the selected region outlined);
     - bitmap and FreeType fonts (sample text);
     - sound and music (Play and Stop);
     - particle effects (looping playback);
     - JSON, shaders and other text (read-only text).
     Maps, clip sets, state machines, autotile tables and prefabs get an **Open** button that opens
     them in their own tab or panel, which already draw them as the game does.
  3. **Import:** files dropped on the editor window, or a path pasted into File › Import Assets…, are
     copied into a chosen folder under `core/assets`. Nothing is overwritten without asking.
  4. A **Tasks** menu for the open game: Update Manifest (`assetManifest`), Make Clips… (the
     existing dialog) and Tiled Types (`tiledTypes`).
  5. **Manifest status:** files the manifest does not list, and entries whose file is missing, are
     marked. Missing files are also listed in Problems.
- **Affected specifications:** F-028/F-041 (one public read-only method in `ManifestTool`), F-044
  (new panels and a Tasks menu), ARCHITECTURE.md rule 13 (decision 1).
- **Impacted data and APIs:** editor-only, apart from the `ManifestTool` method. The editor writes
  asset files only through Import (copies) and the existing tasks.
- **Risks:** decoding large or broken files in the editor process. Previews load on demand, one at a
  time, and are disposed.
- **Tests:** see "Tests".
- **Rollout:** editor only. Built-in `demo-*` games can be browsed and previewed; Import, Update
  Manifest and Tiled Types are off for them (they write files), as Make Clips already is.

## Goal
Find, look at and listen to a game's assets, and add new ones, without leaving the editor.

## Scope
- **`AssetIndex`** combines the files under `core/assets` with `manifest.json`:
  - each item has the path, the manifest id, type and groups (or null), the size, and a status:
    `OK`, `NOT_IN_MANIFEST`, `MISSING_FILE` or `LOADED_BY_OTHER`;
  - `LOADED_BY_OTHER` marks files another asset loads itself (atlas pages, particle images, bitmap
    font pages, map and tileset images). They are fine without an entry;
  - for a file not in the manifest, the index shows the id and type Update Manifest would give it,
    from `ManifestTool` itself (decision 1). Files Update Manifest ignores (`.txt`, `.tsx`,
    licences…) have no suggestion and no mark.
- **Assets panel** (View › Assets, docked with Workspace, World and Prefabs):
  - Folders view (a tree with per-folder counts) and Manifest view (a sortable table);
  - a text filter (path or id) and a type filter;
  - status marks: *not in manifest* (with the suggested id), *missing file* (red), *loaded by
    &lt;file&gt;* (dimmed);
  - a **Refresh** button and a line such as "3 files not in manifest — Update Manifest";
  - right-click: Copy id, Copy path, Reveal in Explorer, Open with the system app
    (`java.awt.Desktop`), Open (for maps, clips, state machines, autotile tables and prefabs).
- **Asset Preview panel**, one preview at a time, loaded when a file is selected and disposed when
  another is selected, the game closes or the editor exits:
  - texture (`.png`, `.jpg`): fit, zoom with the wheel, pixel grid from 8× zoom, width × height;
  - atlas (`.atlas`): page picker, region list with sizes, the selected region outlined;
  - font: `.fnt` with its pages, and `.ttf`/`.otf` through FreeType at a size you choose (default
    the manifest's `font.size`, else 16), with sample text you can edit;
  - sound and music (`.wav`, `.ogg`, `.mp3`): Play and Stop; music also shows its position;
  - particle (`.p`): looping playback with its images from the same folder, Restart, and a
    background colour;
  - text: JSON (formatted), `.vert`/`.frag`/`.glsl`, `.material.json`, `.tsx` and other text up to
    1 MB, read-only with line numbers;
  - other files: size and "no preview".
- **Import:**
  - Dropped files open an Import dialog. File › Import Assets… opens it with a path field (the
    editor has no native file dialog; folders and several paths separated by `;` are accepted).
  - The target folder is the folder selected in the Assets panel, changeable in the dialog. Only
    folders under `core/assets` are allowed.
  - The dialog lists each file and its target. A clash is marked; for each one you choose
    **Replace**, **Keep both** (`boss (2).png`) or **Skip**. Folders are copied with their files.
  - **Import** copies the files, refreshes the index and offers **Update Manifest**.
- **Tasks menu:** Update Manifest, Make Clips… and Tiled Types (only when the game's build has a
  `tiledTypes` task). They run in the existing task slot; the index refreshes when one finishes.
  The menu says why an item is off (a task is running, a built-in demo, no `tiledTypes` task).

## Non-goals
- No editing of assets here; editors come in Phases E–G.
- No atlas packing (see Risks).
- No deleting, moving or renaming of assets; reference-safe rename is F-055.
- No audio waveform or audio editing.
- No map preview inside the Asset Preview: the Map tab is the map view.
- No watching of the folder for changes; Refresh, imports and tasks refresh the index.

## User-facing behaviour
- **Open `demo-platformer`, View › Assets:** the tree shows `fonts/`, `gfx/`, `maps/`, `prefabs/`…
  Every file is *ok* or *loaded by* (for example the map's tileset image). Import and the writing
  tasks are off: *Built-in demo: files are never changed*.
- **Click `gfx/hero.atlas`:** the preview shows the page and the region list; selecting `run_0`
  outlines it.
- **Click `maps/level1.tmx`:** the preview shows its size and layers with **Open in Map tab**.
- **Drop `boss.png` on the editor with `gfx/` selected (generated game):** the Import dialog lists
  `gfx/boss.png`. Import copies it and asks *Update the manifest now?*; Yes runs `assetManifest`, and
  `boss.png` changes from *not in manifest (texture `boss`)* to *ok*.

## API sketch
```java
// tools/editor, package dev.ember2d.editor.assets (package-private unless the app needs it)
public enum AssetStatus { OK, NOT_IN_MANIFEST, MISSING_FILE, LOADED_BY_OTHER }
public record AssetItem(String path, String id, String type, List<String> groups, long bytes, AssetStatus status,
                        String loadedBy) { }        // id/type: the manifest's, or ManifestTool's suggestion; may be null
public final class AssetIndex {
    public static AssetIndex scan(Path assetsDir) throws IOException;  // walk + manifest.json + ManifestTool.suggest
    public List<AssetItem> items();                                     // sorted by path
    public List<AssetItem> filter(String text, String type);
    public List<String> types();
    public List<String> problems();                                     // missing files, an unreadable manifest
}
public record ImportStep(Path source, String target, boolean clash) { }   // target relative to assets, '/'
public final class ImportPlan {
    public enum Choice { REPLACE, KEEP_BOTH, SKIP }
    public static List<ImportStep> plan(Path assetsDir, List<Path> sources, String targetFolder) throws IOException;
    public static String keepBothName(Path assetsDir, String target);  // "gfx/boss (2).png"
    public static Result execute(Path assetsDir, List<ImportStep> steps, Map<String, Choice> choices);
    public record Result(List<String> copied, List<String> skipped, String failure) { }  // stops at the first failure
}
interface AssetPreview extends Disposable {           // GL and audio objects live here only
    void draw(float width, float height);
}
final class AssetPreviews {                            // picks the preview by file extension
    static AssetPreview open(AssetItem item, Path assetsDir);   // never throws: a failed decode is an error preview
}
public final class AssetsPanel {                       // the Assets and Asset Preview panels, Import dialog
    public AssetsPanel(Path assetsDir, String writeBlockedReason);
    public void drawBrowser(Host host);
    public void drawPreview(Host host);
    public void drawDialogs(Host host);
    public void filesDropped(List<Path> files);
    public void refresh();
    public void dispose();
}

// tools/asset-tools (decision 1): read-only, writes nothing
public final class ManifestTool {
    public record Suggestion(String path, String id, String type, String loadedBy) { }   // id/type null when ignored
    public static Map<String, Suggestion> suggest(Path assetsDir) throws IOException;  // every file under assetsDir
}
```

## Data model
No new files. The editor reads `manifest.json` and the asset files. Import writes only copies of the
user's files; the manifest is changed only by the `assetManifest` task.

## Dependencies
- libGDX (textures, atlases, bitmap fonts, audio, particles) through `ember-desktop`, already on the
  editor's classpath; `java.awt.Desktop` for Reveal and Open with.
- `gdx-freetype` (registered, libGDX 1.14.x) added to the editor's compile classpath for the FreeType
  preview. Its natives already come with `ember-desktop` (decision 2).
- `:tools:asset-tools` for `ManifestTool.suggest` (decision 1).

## Lifecycle/resource ownership
- `AssetsPanel` owns one `AssetPreview` at a time and disposes it when the selection changes, on Refresh
  (the file may have changed), when the game closes and on exit.
- Audio is stopped before its preview is disposed. Only one sound or music plays at a time.
- The index is rebuilt on game open, Refresh, after Import and when a task finishes.
- Dropped files are handled on the render thread: the window callback only queues the paths.

## Error handling
| Case | Result |
| --- | --- |
| A file fails to decode | The preview shows the error text; the editor keeps running |
| A texture larger than the GL maximum | Its size and "too large to preview" instead of loading |
| A text file over 1 MB | Its size and "too large to preview" |
| `manifest.json` missing or invalid | The tree still shows the files; every file is *not in manifest*; Problems shows the manifest error |
| An entry whose file is missing | Marked red in both views and listed in Problems |
| A drop or a path outside the target rules (target outside `core/assets`) | The dialog says why; nothing is copied |
| A copy fails | Import stops and reports the file; files already copied stay and are listed |
| Built-in demo | Browse and preview only; Import, Update Manifest and Tiled Types are off |

## Performance considerations
- One directory walk and one manifest read per refresh; `ManifestTool.suggest` reads only the files
  that name other files (atlases, `.p`, `.fnt`, `.tmx`, `.tsx`).
- Previews decode only the selected file; nothing is cached between selections.
- Big trees: the tree draws only open folders; the table uses ImGui's list clipper.

## Worked example
1. Open a generated game and show View › Assets.
2. Filter `atlas`, click `gfx/items.atlas` and pick a region.
3. Drop two PNG files on the editor with `gfx/` selected. One clashes; choose Keep both. Import.
4. Answer Yes to Update Manifest. Both files show as *ok* with their ids.
5. Click `fonts/PressStart2P-Regular.ttf`, set the size to 24 and type a sample.

## Acceptance criteria
- Every manifest type in the game shows in the panel with the right status, and files loaded by
  another asset are not reported as missing from the manifest.
- Each preview type in Scope works on a demo that has that file type; a broken file shows an error.
- Import never overwrites without a choice.
- The three tasks run with the right arguments, and the index refreshes afterwards.
- Switching previews disposes the previous one (tested with counting previews).
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `ManifestToolTest` (asset-tools): `suggest` gives the same id and type as `update` adds, and marks
  atlas pages, particle images, font pages and map images as loaded by their file.
- `AssetIndexTest`: files only on disk, entries only in the manifest, both, loaded-by-other files,
  ignored files, an invalid manifest; filters by text and type.
- `ImportPlanTest`: targets, clash detection, keep-both names (`(2)`, `(3)`), skip, replace, folders,
  targets outside `core/assets` refused, a failure part-way (the report lists what was copied).
- `AssetPreviewsTest`: the preview kind chosen per extension; too-large text and textures refused
  before loading; a fake loader shows that selecting another file disposes the previous preview.
- `GradleTaskRunnerTest`: the Tiled Types arguments.
- **Manual (listed in the report, not run):** each preview type on a demo (texture, atlas, `.fnt`,
  `.ttf`, sound, music, `.p`, JSON, shader), a drop import with a clash, each Tasks menu item.

## Risks/open questions
1. **Where the manifest rules come from.** The panel needs `ManifestTool`'s ids, types and
   "loaded by" rules; a copy in the editor would drift.
   - Option A (**recommended**): the editor depends on `:tools:asset-tools` (tools to tools, both
     build-time desktop) and calls a new public read-only `ManifestTool.suggest`. This adds
     `:tools:asset-tools` to rule 13 in `ARCHITECTURE.md` and to the root build's allowed module
     list. asset-tools depends only on `gdx` core.
   - Option B: copy the rules into the editor, with a test table shared by both copies.
2. **FreeType preview.** Option A (**recommended**): add the registered `gdx-freetype` to the
   editor's dependencies (natives already come with `ember-desktop`). Option B: show `.ttf`/`.otf`
   files as size and "no preview".
3. **Atlas packing (evaluation only).** libGDX's `TexturePacker` is in `gdx-tools`, which is not in
   the dependency register. Recommendation: keep atlases from external tools (Aseprite,
   TexturePacker) and `makeClips`; write the evaluation in the implementation notes; propose an
   ADR only when a game needs packing in the editor.
4. **Audio in the editor process.** The editor window already starts libGDX audio (the default
   configuration). If a machine has no audio device, libGDX disables audio and the preview says
   "audio unavailable".

## Implementation notes (2026-12-08)
- **Decision 1A:** the editor depends on `:tools:asset-tools`. `ManifestTool.suggest(assetsDir)` returns, for
  every file the manifest does not list, the id and type that Update Manifest would add, or the file that loads it
  (atlas pages, particle images, `.fnt` pages, map and tileset images). It writes nothing. `update` now shares the
  same helpers; its output is unchanged (the 17 existing asset-tools tests pass). `ARCHITECTURE.md` rule 13 and
  the root build's allowed list name `:tools:asset-tools`.
- **Decision 2A:** `gdx-freetype` is on the editor's classpath; `.ttf`/`.otf` files preview at a chosen size.
- **Package `dev.ember2d.editor.assets`:** `AssetIndex` (folder joined with the manifest), `AssetItem`,
  `AssetStatus`, `ImportPlan` (plan, keep-both names, copy), `AssetPreviews` (one preview class per kind),
  `PreviewSlot` (one open preview) and `AssetsPanel` (the two windows and the import dialog).
- **Extra status `other`:** files that are not assets and that Update Manifest ignores (notes, licences, `.tsx`,
  Aseprite sources) show as *other* rather than *not in manifest*, so the "N file(s) not in the manifest" count
  matches what Update Manifest adds.
- **Text preview:** a read-only multi-line field with the line count; there are no line numbers. JSON is shown
  reformatted.
- **Opening:** maps, clip sets and state machines, autotile tables and prefabs have an **Open** button (and a
  right-click item) that opens their own tab or selects the prefab in the Prefabs panel; they have no preview.
- **Import:** a clash defaults to **Skip**, so nothing is overwritten unless Replace is chosen. A target folder
  with `.` or `..` parts, an absolute path or a drive letter is refused. Two sources with the same target clash
  with each other. After an import the dialog offers Update Manifest.
- **Drops:** the window listener forwards dropped paths to the editor. With no ECS World open, or for a built-in
  demo, Problems says why nothing was imported.
- **Tasks menu:** Update Manifest, Make Clips… and Tiled Types (only when the game's `core/build.gradle`
  registers `tiledTypes`). Each is off for built-in demos and while a task or the game runs; a tooltip says why.
  `GradleTaskRunner.updateTiledTypes` runs `:demos:<game>:core:tiledTypes`.
- **Refresh:** the index is read again when a game opens, on Refresh, after an import and after every finished
  task (which also closes the open preview, since the file may have changed).
- **Atlas packing (evaluation):** not added. libGDX's `TexturePacker` lives in `gdx-tools`, which is not in the
  dependency register. Atlases keep coming from external tools (Aseprite, TexturePacker) or `makeClips`; an ADR is
  proposed only when a game needs packing inside the editor.
