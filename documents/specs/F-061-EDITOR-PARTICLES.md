# F-061 — Editor Particle Effects (`.p`)

- Status: Implemented (approved 2026-12-08, decisions 1A, 2A, 3A, 4A, 5B, 6A, 7A; I-1364 done 2026-12-08)
- Phase: 7 (editor Phase F)
- Module / package: `tools/editor`:
  - a new package `dev.ember2d.editor.particles` (document, values, curves, validation, presets,
    preview, panel);
  - `sceneview` (particles in the Scene View, decision 3);
  - `app` (Particle tabs, menus, Inspector link);
  - `assets` (the Asset Preview's Edit button).
  - With decision 6, a new feature demo `demos/demo-particles`. No `ember-core` change.
- Depends on:
  - ADR-014 and F-014: `Particles`, `ParticleSource` and the `particle` asset type, with ids `fx.<name>`;
  - ADR-027;
  - F-048 (undo), F-049 (typed fields), F-050 (Scene View), F-054 (asset browser);
  - F-059 (Material tabs, as the pattern for an asset tab);
  - F-068 (theme), F-069 (log).
- Tasks: I-1364 (the fourth Phase F slice)

## Change request
- **Motivation:** The Phase F plan asks to "author/preview libGDX `.p` effects. Prefer embedding or
  invoking the existing particle editor if integration is supported; otherwise deliver an Ember2D
  preview, presets and parameter editing without changing the file format. Validate referenced
  images and runtime scale."
  - libGDX's particle editor is a Swing application in `gdx-tools`. That artifact is not in the
    dependency register, and Swing cannot be embedded in the GLFW editor window.
  - Today a `.p` file only plays in the Asset Preview (F-054). The demos' effects were written by a
    generator (`assets-src/demo-shooter/fx/MakeEffects.java`), because no editor was available.
- **Requirement change:**
  1. A **Particle tab** per `.p` file:
     - an emitter list: add, duplicate, rename, remove, reorder, and hide or solo in the preview;
     - per emitter, every value libGDX stores, grouped as the `.p` file groups them:
       - Delay, Duration, Count, Emission, Life, Life Offset;
       - X/Y Offset, Spawn Shape, Spawn Width/Height;
       - X/Y Scale, Velocity, Angle, Rotation, Wind, Gravity;
       - Tint, Transparency;
       - Options: attached, continuous, aligned, additive, behind, premultiplied alpha, sprite mode;
       - Images;
     - ranged values as low/high min–max pairs, with the *relative* and *independent* flags;
     - a curve editor for scaled values, and a gradient editor for Tint.
  2. **Live preview** at the game's scale:
     - the effect drawn at `1 / pixelsPerUnit`, as `Particles` does;
     - a one-unit grid and the game's view size;
     - Restart, Pause, speed (0.25x–4x), background colour;
     - a draggable emitter position;
     - a *Moving* mode that sweeps the emitter, to show trails;
     - the live particle count per emitter, with a warning when an emitter reaches its maximum.
  3. **Load and save with libGDX's own code:**
     - loading uses `ParticleEffect.loadEmitters`, and images load as the runtime loads them, from the
       `.p` file's folder;
     - saving uses `ParticleEffect.save`, so the file is exactly what the runtime reads;
     - a round-trip test covers every demo `.p` file.
  4. **Presets:** File › New Particle Effect… offers Sparks, Smoke, Dust and Rain. It copies the
     `.p` and its image into the game's `fx/` folder and updates the manifest, giving id `fx.<name>`.
  5. **Validation:** in the tab and in Problems (rules below).
  6. **Inspector link:** a `ParticleSource` component's `effect` field gets an *Edit effect* button.
  7. **Particles in the Scene View** (decision 3).
- **Affected specifications:**
  - F-014: no format or API change.
  - F-054: the Asset Preview of a `.p` file gains *Edit*.
  - F-050: the Scene View can draw `ParticleSource` effects.
- **Impacted data and APIs:**
  - the editor writes `.p` files and copies preset images;
  - no runtime change and no scene format change.
- **Risks:**
  - libGDX's `save` writes floats in its own text form, so the round-trip test compares saved text
    after one save (load → save → load → save), not the original bytes;
  - saving while the game plays relies on hot reload restarting the scene (see Risks).
- **Tests:** see Tests.
- **Rollout:** editor only, plus the feature demo.

## Goal
Make and tune particle effects in the editor, in the format and at the scale the game uses, and see
them where they sit in the scene.

## Decisions (for approval)
1. **Where effects are edited.**
   - **A (recommended):** in a Particle tab per file, like Material tabs (F-059). It opens from:
     - the Asset Preview's *Edit*;
     - the Inspector's *Edit effect*;
     - File › New Particle Effect….
   - **B:** in the Asset Preview itself. That is a cramped space, and it holds no undo or save.
2. **Preview scale.**
   - **A (recommended):** draw the effect in world units, scaled by `1 / pixelsPerUnit`, with a
     one-unit grid and the game's view outline. `pixelsPerUnit` and the view size come from
     `PreviewResolution`, as the Scene View uses them. The effect then looks exactly as large as in
     the game.
   - **B:** draw in pixels, as the libGDX editor does.
3. **Particles in the Scene View.**
   - **A (recommended):** a *Particles* toggle in the Scene View. It plays every `ParticleSource`
     effect, looping, at the entity's position plus its offset, scaled as `Particles` scales it.
     - It uses the same libGDX calls as `ParticleSystem`, through a small editor class, because
       `Particles` needs a game `Assets`.
     - Saving a tab updates these effects.
     - The setting is kept per game in the workspace file, as the Lighting toggles are.
   - **B:** later. Effects are then seen only in the tab and in the game.
4. **Preset art.**
   - **A (recommended):** four tiny self-made images (a dot, a soft puff, a speck, a streak), each
     made by a script in `assets-src/editor-particles/` and kept CC0 in the repository.
   - **B:** presets that reuse the demos' `dot.png`.
   - **C:** no presets.
5. **"Open in libGDX Particle Editor".**
   - **A:** a command the user configures (a path to the runnable jar), like F-059's external shader
     editor. Nothing is downloaded or bundled.
   - **B (recommended):** drop it. The tab edits every stored value. The command can be added later
     without a format change.
6. **Feature demo** (the demo policy: each feature gets its own small demo).
   - **A (recommended):** `demos/demo-particles`, a scene that holds:
     - the four presets as `ParticleSource` entities;
     - a moving entity with an attached trail;
     - a one-shot burst on click or tap (`particles.spawn`);
     - an on-screen line with the active effect count.
     - It is opened in the editor to try the tab, and has a smoke test like `demo-lighting`.
   - **B:** no demo; use `demo-shooter`'s effects. That would break the rule against editing existing
     demos.
7. **Emitter images.**
   - **A (recommended):** the image picker lists the PNG files in the `.p` file's own folder, which
     is where the runtime looks.
     - *Copy image here…* copies a PNG from elsewhere in the game's assets into that folder. It is
       off for demos.
     - Several images make `spriteMode` (single, random, animated) meaningful.
   - **B:** only images already in the folder.

## Scope
- **Document (`ParticleDocument`):**
  - It holds the effect's emitters, read headlessly with `ParticleEffect.loadEmitters` (no
    textures).
  - Edits go through the emitter API: `RangedNumericValue`, `ScaledNumericValue`,
    `IndependentScaledNumericValue`, `GradientColorValue`, `SpawnShapeValue`, the options and the
    image paths.
  - `saveText()` is the text `ParticleEffect.save` writes.
- **Undo:**
  - each step is a snapshot of `saveText()` (a few KB), as F-048 records scene snapshots;
  - dragging a field or a curve point is one step (one merge key per field);
  - the tab title shows `*` when the text differs from the saved file.
- **Save:**
  - an atomic write of `saveText()` to the file, as the scene store writes;
  - built-in demos are editable but never saved: the tab says *(demo, not saved)*, as for other demo
    files.
- **Values table (`ParticleValues`):** one row per stored value, giving the label, the group, and a
  getter and setter on an emitter. The panel draws its widgets from this table, and the tests use it
  to check that every stored value is editable.
- **Curve editor (`CurveEdit`):**
  - points on a 0–1 timeline;
  - add, move and remove points;
  - the first point stays at 0;
  - values clamp to 0–1, which is libGDX's scaling range.
- **Gradient editor (`GradientEdit`):** colour stops on the same timeline (add, move, recolour,
  remove; at least one stop).
- **Preview (`ParticlePreview`):**
  - a FrameBuffer view, as in F-050 and F-059;
  - its own copy of the effect with textures loaded from the folder (a placeholder for missing
    images);
  - it is rebuilt from `saveText()` after each edit, keeping the emitter position and elapsed time;
  - a camera in world units;
  - Restart, Pause, speed, background, and a drag to move the emitter;
  - *Moving* sweeps the emitter on a circle;
  - effects that are not `continuous` restart when complete;
  - per-emitter counts, and a warning when an emitter's active count reaches `Count` max.
- **Validation (`ParticleValidation`)**, one line per finding, shown in the tab and in Problems for
  open tabs:
  1. An image named by an emitter is missing from the `.p` file's folder.
  2. An emitter's Transparency is 0 at every point, so it is invisible (the F-014 trap with
     emitters built in code).
  3. An emitter would reach its `Count` max: `Emission` high max × `Life` high max / 1000 is more
     than `Count` max, so particles are dropped.
  4. Scale versus the game: the largest particle (`X Scale` high max, in pixels) is over half the
     game's view height, or under one pixel.
  5. An emitter emits nothing: `Count` max is 0, or both `Emission` high values are 0 while
     `Duration` is over 0.
  6. The effect has no emitters.
- **Presets (`ParticlePresets`):**
  - four `.p` files and their images, under `tools/editor/src/main/resources/particles/`;
  - New Particle Effect… asks for a name, refuses one that exists, then copies the files to
    `core/assets/fx/` and runs `assetManifest`, as New Material does;
  - an image that already exists with the same content is not copied again; a different file with
    the same name is refused;
  - off for built-in demos.
- **Inspector link:** `ParticleSource.effect` shows the effect id. *Edit effect* opens the
  manifest entry's file in a Particle tab. An id that is not in the manifest shows a problem.
- **Scene View (decision 3):**
  - `SceneParticles` keeps one effect per `ParticleSource` entity, loaded from the manifest path and
    scaled by `1 / pixelsPerUnit`;
  - effects are placed at the Transform plus the offset and updated with the view's clock;
  - they are drawn in the render layer named by the game's `Particles` layer. The scene file does
    not hold that layer, so effects are drawn above the scene's sprites (a note in the panel says
    so).
  - The Particles toggle is off by default, kept per game.

## Non-goals
- No new particle system or format, and no GPU particles.
- No bundling or download of `gdx-tools`.
- No change to `Particles`, `ParticleSource` or `ParticleSystem`.
- No `ParticleEffect` atlas loading: the runtime loads images from the folder only.
- No editing of effects inside a running game through the link.

## User-facing behaviour
- **Opening `fx.hit` in `demo-particles`** (a demo): the tab opens and the preview loops.
  - Changing Velocity updates the preview at once; Ctrl+Z undoes it.
  - Save is off, and the title says *(demo, not saved)*.
- **New Particle Effect… "embers" from the Sparks preset, in a generated game:**
  1. `core/assets/fx/embers.p` and `fx/spark.png` are written, `assetManifest` runs, and `fx.embers`
     exists.
  2. Tune Life and Tint, then press Ctrl+S.
  3. Add a `ParticleSource` to an entity and pick `fx.embers`. With the Particles toggle on, the
     Scene View plays it at the entity.
  4. Press F5: the game shows the same effect, at the same size.
  5. While the game runs, saving the tab again restarts the game's scene with the new effect (hot
     reload, F-008).
- **A problem:** a Tint stop is deleted until the effect is invisible. The tab and Problems say
  *Effect fx.embers, emitter "sparks": transparency is 0 everywhere; the emitter draws nothing.*

## API sketch
```java
// tools/editor, dev.ember2d.editor.particles (all package-private unless used by app/sceneview)
public final class ParticleDocument {
    public static ParticleDocument load(Path file) throws IOException;     // emitters only, no textures
    public static ParticleDocument parse(String text, String name) throws IOException;
    public List<String> emitterNames();
    public ParticleEmitter emitter(int index);                              // edited in place by the panel
    public ParticleDocument addEmitter(String name), duplicate(int i), remove(int i), move(int from, int to);
    public String saveText();                                               // ParticleEffect.save's text
}
final class ParticleValues {                                                // one row per stored value
    record Row(String group, String label, Kind kind, Function<ParticleEmitter, Object> value) { }
    enum Kind { RANGED, SCALED, INDEPENDENT_SCALED, GRADIENT, SPAWN_SHAPE, OPTION, IMAGES }
    static List<Row> rows();
}
final class CurveEdit {                                                     // timeline 0..1, first point at 0
    static Curve add(Curve c, float t, float v); static Curve move(Curve c, int i, float t, float v);
    static Curve remove(Curve c, int i);
    record Curve(float[] timeline, float[] values) { }
}
final class GradientEdit { /* the same for colour stops: float[] timeline, float[] rgb */ }
public final class ParticleValidation {
    public record Finding(String emitter, String message) { }
    public static List<Finding> check(ParticleDocument d, Path folder, PreviewResolution game);
}
public final class ParticlePresets {
    public static List<String> names();                                     // Sparks, Smoke, Dust, Rain
    public static Path create(String preset, String name, Path assetsDir) throws IOException; // returns the .p
}
public final class ParticlePreview implements Disposable {                  // GL; one effect
    void show(String saveText, Path folder, float pixelsPerUnit); void draw(float w, float h, float dt);
    int[] activeCounts();
}
public final class ParticlePanel implements Disposable { /* the tab: list, values, curve/gradient, preview, problems */ }
// tools/editor, dev.ember2d.editor.sceneview
final class SceneParticles implements Disposable {                          // decision 3
    void sync(EcsSceneDocument scene, GameManifest manifest, float pixelsPerUnit);
    void update(float dt); void draw(Batch batch);
}
```

## Data model
- The libGDX `.p` text format, as the runtime reads it, unchanged.
- Presets: `tools/editor/src/main/resources/particles/{sparks,smoke,dust,rain}.p` and their PNG
  files. They are made by `assets-src/editor-particles/MakePresets.java` with libGDX's own `save`,
  as `MakeEffects` does, and are CC0.
- Workspace file: `sceneViewParticles` (boolean) per game root, beside `sceneViewLighting`.

## Dependencies
None new. `ParticleEffect`, `ParticleEmitter` and their value classes are in libGDX core. There is
no new module dependency: `tools/editor` already depends on `ember-core`.

## Lifecycle/resource ownership
- Each tab's preview owns its effect and textures. They are disposed when the tab closes, when the
  game changes and when the editor exits.
- `SceneParticles` owns its effects and textures. It reloads an effect when its file is saved, and
  disposes everything when the Scene View closes or the game changes.
- The headless document owns no GL resources.

## Error handling
- **A `.p` file libGDX cannot parse:** the tab shows the parser's message and the file stays
  unchanged. The Asset Preview already reports such files.
- **A missing image:** the preview draws a placeholder (a magenta square) and validation rule 1
  reports it.
- **A save failure:** the tab keeps its edits and shows the message; the editor log records it.
- **A preset whose name exists, or whose image would overwrite a different file:** refused with a
  message; nothing is written.
- **An effect id not in the manifest (Inspector):** *Edit effect* is off, and the field shows the
  problem.

## Performance considerations
- One effect per tab preview. If an emitter's `Count` max is over 2000, the preview caps it and
  shows a warning; the saved file keeps its value.
- The Scene View draws at most 64 effects (the runtime's pool size) and lists the rest as not
  shown.
- Rebuilding the preview after an edit re-parses a few KB of text and reuses the loaded textures.

## Worked example
As in User-facing behaviour: New Particle Effect "embers" → tune → save → `ParticleSource` on an
entity → Scene View → F5.

## Acceptance criteria
- Every `.p` file in the demos and the presets loads, saves and loads again with equal saved text,
  and every value in `ParticleValues` can be read and set.
- A preset copied into a game builds a manifest entry `fx.<name>`, and the game loads it.
- Validation rules 1–6 report the cases above.
- The preview and the Scene View draw an effect at the game's scale. A GL check compares the
  editor's preview with the game's frame (screenshot runs, as in F-060).
- `demo-particles` runs, and its smoke test passes.
- Passing builds: the editor tests, `verifyModuleDependencies`, `:ember-android:assembleRelease` and
  `:demos:demo-particles:android:assembleDebug`.

## Tests
- **Headless:**
  - `ParticleDocumentTest`: round trip of every demo and preset `.p` file; add, duplicate, remove and
    move an emitter; `parse` errors.
  - `ParticleValuesTest`: every row reads and writes, and the saved text changes.
  - `CurveEditTest` and `GradientEditTest`.
  - `ParticleValidationTest`: each rule, plus the demos' effects with no findings.
  - `ParticlePresetsTest`: files and images copied, existing names refused, the same image not
    duplicated.
  - `WorkspaceStoreTest`: `sceneViewParticles`.
- **Gradle:** `demo-particles` `ParticlesSmokeTest`, which loads the scene and runs the systems;
  the effects spawn and draw.
- **GL checks (this session, scripted):**
  - `EditorMain --screenshot` with a Particle tab and with the Scene View's Particles on;
  - the game's screenshot run;
  - compared by eye.
- **Manual (for the developer):** the worked example; each preset; saving while the game runs.

## Risks/open questions
- **Hot reload while playing:** `Particles` keeps pools of copies of each effect. A saved `.p` is
  picked up because hot reload restarts the scene by default, and scenes create `Particles` on
  enter (the shooter does). A game that keeps one `Particles` across scenes would keep the old
  effect until restart. The guide will say so; no runtime change.
- **Layer in the Scene View:** the particle layer is a constructor argument in game code, not
  scene data, so the Scene View draws effects above sprites. This is noted in the panel.
- **`ParticleEmitter` details:** libGDX 1.14.2 has no per-emitter "enabled" flag in the file. The
  hide and solo switches are preview-only and are not saved.
- **Decisions 1–7** were approved as recommended: 1A, 2A, 3A, 4A, 5B, 6A and 7A.

## Implementation notes (I-1364, 2026-12-08)
Where the code differs from the scope and the API sketch above:
- **Preset path:** the presets are at `tools/editor/src/main/resources/dev/ember2d/editor/particles/presets/`
  (the editor's resource convention), not `resources/particles/`. `MakePresets` writes there; the folder has a
  `CREDITS.txt` (CC0).
- **Parsing:** `ParticleDocument.parse` reads emitters with `new ParticleEmitter(reader)` and one separator line
  per emitter, as `ParticleEffect.loadEmitters` does, through a `LineNumberReader` so a parse error names its
  line. Like the runtime, it does not accept extra blank lines at the end.
- **Types:** `ParticleValues.Kind` has no `OPTION` or `IMAGES`: options are a separate list of `Option` rows
  (label, tooltip, getter, setter), and images are drawn by the panel. `ParticleValidation.check(doc, folder,
  viewHeightPixels)` takes the view height in pixels, not a `PreviewResolution`. `SceneParticles.sync` takes the
  scene's `ParticleSource` items (`PreviewSceneBuilder.particles`), the `FolderAssets`, pixels per unit and the
  asset version. `ParticlePreview.show(text, folder, hidden)` takes the hidden emitters; `setGame(ppu, viewW,
  viewH)` sets the scale.
- **Rule 3 (Count max):** the estimate is `Count` min + peak emission × life / 1000, where life is capped by
  `Duration` for effects that are not `continuous` and the peak follows libGDX's scaling (relative or not). The
  spec's simpler product flagged one-shot effects that never reach their maximum.
- **Preview after an edit** restarts the effect at the kept emitter position; elapsed time is not kept.
- **Screenshot runs:** `EditorMain --screenshot ... --particle <id>` writes `particle-<id>.png` with the tab in
  front; `--scene-view-particles` writes `scene-view-particles.png` (with `--scene-view-lighting` too, the lit
  picture). Both advance the effects 2 s before the picture (`warmUp`), so the picture shows running effects.
- **Preview restart fixed:** the image check started from an unknown value, so the preview reloaded its images
  and restarted the effect half a second after a tab opened. The check now starts from the images as loaded.
- **Rain preset:** an aligned particle turns its image by the emission angle, so the streak image lies along x
  (8 × 2) and `X Scale` is its length. The first version drew streaks almost flat in the editor and the game
  alike.
- **Demo:** `demo-particles` has `fx.sparks`, `fx.smoke`, `fx.dust` and `fx.rain` (copies of the presets), not
  `fx.hit`. The Spark fountain and Dust puff are one-shot effects that the scene starts again every 1.5 s;
  the Comet circles and trails smoke; a click or tap bursts `fx.sparks`. `ParticlesSmokeTest` is headless: it
  spawns the scene and parses every effect the scene and the burst name, and checks their images, the one-shot
  and continuous flags, the comet's circle and the count line. Drawing is checked by the game's and the editor's
  screenshot runs, not by the smoke test (textures need GL).
