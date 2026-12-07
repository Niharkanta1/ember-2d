# F-055 — Editor Asset References and Project Health

- Status: Draft (awaiting approval; I-1353)
- Phase: 7 (editor Phase D)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-008, F-045, F-046, F-049, F-053, F-054
- Tasks: I-1353 (third Phase D slice)

## Change request
- **Motivation:** The Phase D plan asks to "make asset references navigable in both directions
  (asset to users and entity/material to dependencies), report missing/unused assets". The Phase B
  plan asks for "a project-health view for missing assets, invalid schemas, unsupported features
  and build prerequisites". Today a wrong asset id shows up only when the game runs.
- **Requirement change:**
  1. A **reference index** for the open game records which files use which asset ids. It covers
     scenes, prefabs, maps, materials, clips and ASMs, skins and particle images.
  2. **Asset → users:** the Asset Preview (F-054) gets a "Used by" list. Each entry opens the
     user: a scene entity, prefab, map object or material.
  3. **User → dependencies:** the Inspector and Prefab Inspector show "Uses" links for each asset
     id in a payload.
  4. A **Project Health** panel lists:
     - missing ids (used but not in the manifest);
     - missing files (in the manifest but not on disk);
     - unused assets (in the manifest but used by nothing the index can see);
     - invalid files (they fail to parse);
     - build prerequisites (JDK, Android SDK, from the existing F-041 checks).
  5. **Safe rename:** the user can rename an asset file. The editor shows every user first and
     updates the ids in scene, prefab and material files after confirmation. Tiled maps and code
     are reported, not rewritten.
- **Affected specifications:** F-054 (Used by), F-049/F-053 (Uses links), F-041 (health view
  includes toolchain checks).
- **Impacted data and APIs:** editor-only. Writes happen only on a confirmed rename.
- **Risks:**
  - "Unused" is a guess: code can load any id by string. The panel says so and never deletes
    anything.
- **Tests:** `AssetReferenceIndexTest` (per file type), `AssetRenameTest`, `ProjectHealthTest`.
- **Rollout:** editor only. Read-only on built-in demos, except the views.

## Goal
Know which assets are broken or unused, and change an asset without breaking the files that use
it.

## Scope
- **`AssetReferenceIndex`:** built from the game's assets folder, on open, after saves and after
  tasks. It reads:
  - **scene files:** `prefab`, `settings.map`, `settings.music`, and string values in component
    payloads that equal a manifest id (see Risks);
  - **prefabs:** string values that equal a manifest id;
  - **TMX/TMJ maps:** tileset image paths, image layers, and object `class` equal to a prefab id;
  - **`*.material.json`:** shader ids and texture ids;
  - **`*.clips.json` and `*.asm.json`:** atlas and texture ids and clip names;
  - **skin JSON:** its atlas; **`.p` files:** image file names;
  - **`manifest.json`:** every id and its file.
- **Each reference** records: the user file, the location (entity id, component and field; or a
  map object id; or a JSON path), and the target id or path.
- **Project Health panel:** groups with counts, each row linking to the file or entity. It has a
  Refresh button.
  - It does not open the Problems panel by itself. Problems keeps showing problems of the open
    documents.
- **Rename asset:**
  1. Ask for the new path.
  2. Compute the new id with the manifest rules.
  3. Show the users, grouped by "will be updated" (scenes, prefabs, materials, clips) and "must be
     fixed by hand" (maps, code, anything else).
  4. On confirmation: move the file, run Update Manifest, and rewrite the listed JSON values. Each
     file is written atomically.
  5. The open scene and prefabs are updated through their histories, so the rename can be undone
     there. Undo does not move the file back; the dialog says so.

## Non-goals
- No scanning of Java code for ids. It is too unreliable; the panel says that code users are
  unknown.
- No automatic deletion of unused assets.
- No rewriting of TMX/TMJ files (see F-056).

## User-facing behaviour
- **Health on a generated game:** "Missing ids (1): scene main, entity a3, Sprite.regionId =
  'tex.hero2'". Clicking the row selects the entity.
- **Selecting `tex.coin` in Assets:** Used by shows "prefab coin · Sprite.regionId" and "scene
  main · entity a7 · Sprite.regionId".
- **Renaming `textures/coin.png` to `textures/items/coin.png`:** the dialog shows 2 updates and 0
  manual fixes. After confirming, both files use the new id and the game still runs.

## API sketch
```java
// tools/editor (package-private)
record AssetRef(Path userFile, String location, String target, RefKind kind) { }
enum RefKind { ID, FILE_PATH, PREFAB }
final class AssetReferenceIndex {
    static AssetReferenceIndex build(Path assetsDir, Set<String> manifestIds, Set<String> prefabIds) throws IOException;
    List<AssetRef> usersOf(String idOrPath);
    List<AssetRef> usesOf(Path userFile);
    List<String> problems();                                  // unreadable user files
}
record HealthItem(String group, String message, Path file, String location) { }
final class ProjectHealth {
    static List<HealthItem> check(AssetIndex assets, AssetReferenceIndex refs, ProjectInspector.Toolchain toolchain);
}
final class AssetRename {
    record Plan(Path from, Path to, String oldId, String newId, List<AssetRef> updates, List<AssetRef> manual) { }
    static Plan plan(Path assetsDir, AssetReferenceIndex refs, Path from, Path to);
    static void execute(Plan plan) throws IOException;         // file moves and JSON rewrites, each atomic
}
```

## Data model
No new files. The rename rewrites only the string values listed in its plan. Every other byte of
a JSON file keeps its value; formatting may change, as in F-048.

## Dependencies
None new. It reuses `AssetIndex` (F-054) and the F-041 toolchain checks.

## Lifecycle/resource ownership
The index is rebuilt in the background on a worker thread, and swapped in on the render thread.
It is dropped when the game closes.

## Error handling
- An unreadable user file becomes a health item "Invalid file" with the parse error. The index
  still covers the other files.
- A rename that fails part-way stops and reports which files were changed. Each written file is
  complete, because writes are atomic, and the dialog lists what to undo by hand.

## Performance considerations
- Indexing reads every JSON and map file once: a few hundred small files for a typical game, on a
  worker thread.
- Results are cached until a file's timestamp changes.

## Worked example
1. Open a generated game and add a Sprite with `regionId` `tex.nothere`. Save.
2. Health shows the missing id. Fix it to `tex.coin`, save, and the row disappears.
3. Rename `coin.png` as above. Both users update, and Play shows the coin.

## Acceptance criteria
- Used by and Uses lists are correct for every file type in Scope (tested per type).
- Health lists missing ids, missing files, unused assets, invalid files and toolchain problems,
  each linking to its source.
- Rename updates every listed JSON user, reports maps and code as manual, and never deletes data.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `AssetReferenceIndexTest`: one fixture per file type (scene, prefab, TMX, TMJ, material, clips,
  asm, skin, `.p`); usersOf and usesOf.
- `ProjectHealthTest`: each group.
- `AssetRenameTest`: the plan splits updates and manual fixes; execution rewrites only the listed
  values; a failure part-way is reported.
- Manual: the worked example.

## Risks/open questions
- **String values that equal an id** are treated as references. A text component with the content
  "coin" would match an asset id "coin". Restricting it to fields whose name ends in `Id`, `id`,
  `region`, `texture`, `atlas`, `sound` or `music` lowers false matches. Recommendation: use the
  F-049 schema to look only at STRING fields, and mark matches outside those names as "possible".
- **Unused assets** loaded only by code show as unused. The panel labels the group "not referenced
  by data files".
