# F-054 — Editor Asset Browser and Previews

- Status: Draft (awaiting approval; I-1352)
- Phase: 7 (editor Phase D)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-008 (assets, manifest), F-041 (asset tasks), F-045, F-050 (preview
  rendering)
- Tasks: I-1352 (second Phase D slice). Atlas packing is evaluated only (see Risks).

## Change request
- **Motivation:** The Phase B and D plans ask for "an asset browser with filtering, file-type
  previews where practical, import/copy behavior, and access to existing manifest/clip/Tiled-type
  generation tasks", and for "safe previews for textures, atlases, fonts, audio, maps, JSON and
  particle effects". The editor has no asset view yet. Developers use Explorer and run Gradle by
  hand.
- **Requirement change:**
  1. An **Assets** panel shows the open game's `core/assets` folder as a tree and as a manifest
     list (id, type, group). It has filters by text and type.
  2. **Previews** in an Asset Preview panel:
     - textures (zoomable, pixel grid);
     - atlases (region list, then region view);
     - bitmap and FreeType fonts (sample text);
     - sound and music (play and stop);
     - maps (the F-050 map renderer);
     - JSON (read-only formatted text);
     - particle effects (looping playback);
     - shaders (source text).
  3. **Import:** files dragged onto the panel, or chosen with File › Import Assets, are copied into
     a chosen folder. Existing files are never overwritten silently.
  4. **Tasks menu** for the open game: Update Manifest (`assetManifest`), Make Clips (`makeClips`)
     and Tiled Types (`tiledTypes`). Each runs in the existing task slot.
  5. **Manifest status:** files missing from the manifest, and manifest entries without a file,
     are badged. A button runs Update Manifest.
- **Affected specifications:** F-041 (task list), F-044 (new panels and menu).
- **Impacted data and APIs:** editor-only. It writes asset files only through Import (a copy) and
  through the existing tasks.
- **Risks:** decoding large or broken files in the editor process. Previews load lazily and are
  disposed.
- **Tests:** `AssetIndexTest`, `ImportPlanTest`, and manual preview checks per type.
- **Rollout:** editor only. Built-in demos can be browsed and previewed, but Import and the tasks
  that write are disabled.

## Goal
Find, look at and listen to a game's assets, and add new ones, without leaving the editor.

## Scope
- **`AssetIndex`** combines the files on disk under `core/assets` with `manifest.json`.
  - Each item has: path, id, type, group, size, and a status of `ok`, `notInManifest` or
    `missingFile`.
  - Types come from the manifest. For files not in the manifest, the type is guessed with the
    same rules as `ManifestTool.entryFor`, copied into the editor because the editor cannot call
    asset-tools internals. See Risks.
- **Assets panel:**
  - Two views: Folders (a tree) and Manifest (a sortable table).
  - Filters: text matched against path or id, and a type filter.
  - Actions: double-click opens the preview; "Reveal in Explorer"; "Open in external tool" (the
    system default app, through `java.awt.Desktop`); "Copy id".
- **Asset Preview panel**, one preview at a time, each loaded on demand and disposed when another
  is shown:
  - texture: fit, zoom, pixel grid, size;
  - atlas: page images and a region list, a selected region outlined;
  - fonts: sample text in the font, and the size for FreeType;
  - sound and music: Play/Stop through libGDX audio in the editor, and the duration when known;
  - map: the F-050 renderer with pan and zoom, plus the layer list;
  - JSON: formatted text, read-only;
  - particle (`.p`): looping playback with its images, Restart, and a background colour;
  - shader: source text.
- **Import:**
  - The editor lists the files and their target paths first. A clash asks "Replace / Keep both
    (rename) / Skip" for each file.
  - It then copies the files and offers Update Manifest.
- **Tasks menu:** Update Manifest, Make Clips and Tiled Types, using the
  `GradleTaskRunner` argument rules already used for `assetManifest`.

## Non-goals
- No asset editing in this task. Editors come in Phases E–G.
- No atlas packing implementation (see Risks).
- No deleting or renaming of assets here. Reference-safe rename is part of F-055.
- No audio editing or waveform display.

## User-facing behaviour
- **Opening `demo-platformer`:** the Assets panel shows `textures/`, `maps/`, `prefabs/`… and
  everything is `ok`.
- **Clicking `atlas.hero`:** the atlas page shows with region names. Selecting `run_0` outlines
  it.
- **Dropping `boss.png` into `textures/` of a generated game:** the file is copied and shows "not
  in manifest". Update Manifest adds `texture` id `boss`, and the badge clears.

## API sketch
```java
// tools/editor (package-private)
record AssetItem(String path, String id, String type, String group, long bytes, AssetStatus status) { }
enum AssetStatus { OK, NOT_IN_MANIFEST, MISSING_FILE }
final class AssetIndex {
    static AssetIndex scan(Path assetsDir) throws IOException;   // files + manifest.json
    List<AssetItem> items();
    List<AssetItem> filter(String text, String type);
}
record ImportStep(Path source, Path target, boolean clash) { }
final class ImportPlan {
    static List<ImportStep> plan(List<Path> sources, Path targetFolder);
    static Path keepBothName(Path target);                        // boss (2).png
    static void execute(List<ImportStep> steps, Map<ImportStep, Choice> choices) throws IOException;
    enum Choice { REPLACE, KEEP_BOTH, SKIP }
}
interface AssetPreview extends Disposable { void draw(float width, float height); }
final class AssetPreviews { static AssetPreview open(AssetItem item, Path assetsDir); }  // one per type
```

## Data model
No new files. It reads `manifest.json` and the asset files. Import writes only copies of the user's
files.

## Dependencies
None new: libGDX (textures, atlases, fonts, audio, particles) and `java.awt.Desktop` for
"open externally" are already available on desktop. FreeType preview uses the FreeType extension
when the editor classpath has it; otherwise it shows "FreeType preview unavailable" (see Risks).

## Lifecycle/resource ownership
- The preview panel owns one `AssetPreview` at a time and disposes it on change, game close and
  exit.
- Audio stops before the preview is disposed.

## Error handling
- A file that fails to decode shows the error in the preview panel and a problem. It never crashes
  the editor.
- An import copy failure stops the import, reports the file, and leaves the files already copied
  in place, listed in the report.

## Performance considerations
- The scan is one directory walk per game open, plus a refresh after imports and tasks.
- Previews decode only the selected asset.
- Textures larger than the GL limit show their size and an error instead of loading.

## Worked example
1. Open a generated game and show View › Assets.
2. Filter "map", open `map.main`, and pan the preview.
3. Drop two PNG files into `textures/`. One clashes; choose Keep both.
4. Tasks › Update Manifest. Both files appear with ids.

## Acceptance criteria
- Every manifest type in the game shows in the panel with the right status.
- Each preview type listed in Scope works on a demo that has that asset type. A broken file shows
  an error.
- Import never overwrites silently.
- The three tasks run with the right `-Pgame` argument, and the index refreshes afterwards.
- No preview leaks GL or audio resources (checked by switching previews 20 times and watching the
  GL debug log and native memory).
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `AssetIndexTest`:
  - files only on disk, entries only in the manifest, and both;
  - the type guess matches `ManifestTool`'s rules on the same sample paths (a shared table of
    cases).
- `ImportPlanTest`: clash detection, keep-both names, skip, replace, and partial failure.
- Manual: each preview type on demos, an import, and each task.

## Risks/open questions
- **Atlas packing (evaluation only):** libGDX's `TexturePacker` is in `gdx-tools`, which is not in
  the dependency register. Recommendation:
  - keep atlases made by external tools (Aseprite / TexturePacker app) and `makeClips`;
  - write a short evaluation note in the spec's implementation notes;
  - propose an ADR only if a real game needs packing inside the editor.
- **Type-guess rules copied into the editor** could drift from `ManifestTool`. Alternative: the
  editor depends on `:tools:asset-tools` and calls `ManifestTool.entryFor` directly. That is a
  tools-to-tools dependency and is allowed by the architecture rules; this needs confirmation
  during implementation. Recommendation: depend on asset-tools, if `verifyModuleDependencies`
  allows it.
- **FreeType on the editor classpath:** check whether `ember-desktop` already brings the FreeType
  natives. If not, adding them is a registered libGDX extension. No ADR is needed, but it is
  listed for approval here.
