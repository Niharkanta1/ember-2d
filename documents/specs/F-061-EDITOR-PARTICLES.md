# F-061 — Editor Particle Effects (`.p`)

- Status: Draft (awaiting approval; I-1364)
- Phase: 7 (editor Phase F)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-014 (particles: `ParticleSource`, `particle` assets `fx.*`), F-054 (asset
  browser preview), F-049 (typed fields for `ParticleSource`)
- Tasks: I-1364 (fourth Phase F slice)

## Change request
- **Motivation:** The Phase F plan asks to "author/preview libGDX `.p` effects. Prefer embedding or
  invoking the existing particle editor if integration is supported; otherwise deliver an Ember2D
  preview, presets and parameter editing without changing the file format. Validate referenced
  images and runtime scale."
  - libGDX's own particle editor is a Swing application in `gdx-tools`. That artifact is not in the
    dependency register, and Swing inside the GLFW editor window cannot be embedded.
- **Requirement change:**
  1. A **Particle editor** for `.p` files:
     - a list of emitters (add, duplicate, remove, reorder, enable);
     - per emitter, every value libGDX stores (count, delay, duration, emission, life, life offset,
       spawn shape and size, X/Y offset, scale, velocity, angle, rotation, wind, gravity, tint
       gradient, transparency curve, images, additive, attached, continuous, aligned, behind,
       premultiplied alpha);
     - ranged values as min/max pairs with "relative" and timeline curve editors.
  2. **Live preview:**
     - a looping effect at the game's units (`pixelsPerUnit`);
     - a moveable emitter position, with Restart and a background colour;
     - the particle count and the "would hit max" warning.
  3. **Load and save with libGDX's own code** (`ParticleEffect.load` / `ParticleEmitter.save`), so
     the format is exactly what the runtime reads. A round-trip test proves that.
  4. **Presets:** a few starter effects (sparks, smoke, dust, rain), shipped as editor resources;
     "New Effect from preset" copies one into the game.
  5. **Validation:** missing image files next to the `.p`, an effect larger than the configured
     max particle count, and a huge scale relative to `pixelsPerUnit`.
  6. **Optional external tool:** "Open in libGDX Particle Editor" when the user configures a path
     to the runnable jar. Nothing is downloaded or bundled.
- **Affected specifications:** F-014 (no format change), F-054 (preview opens the editor).
- **Impacted data and APIs:** writes `.p` files and copies preset images. No runtime change.
- **Risks:** libGDX `save` writes floats in its own text format. The round-trip test compares
  parsed values, not bytes.
- **Tests:** `ParticleRoundTripTest` (every demo `.p`: load → save → load gives equal values),
  `ParticleValidationTest`, `CurveEditTest`, and a manual check.
- **Rollout:** editor only.

## Goal
Make and tune particle effects in the editor, in the format and at the scale the game uses.

## Scope
- **Document:** a libGDX `ParticleEffect` loaded from the file. Edits go through the emitter API.
  - Undo uses snapshots: the saved text of the effect, which is small, per step, like F-048.
- **Panels:**
  - emitter list;
  - emitter properties, grouped as libGDX's editor groups them;
  - a curve editor for scaled values (points on a 0–1 timeline);
  - a gradient editor for tint;
  - an image list, with images picked from the game's assets beside the `.p`.
- **Preview:** a FrameBuffer view, as in F-050, with the effect drawn by a `SpriteBatch` at
  `pixelsPerUnit` scale. Controls: speed, pause, Restart, background, and a mouse-drag emitter
  position.
- **Inspector link:** a `ParticleSource` component's effect id gets "Edit effect".

## Non-goals
- No new particle system or format. No GPU particles.
- No bundling of `gdx-tools`.

## User-facing behaviour
- **Opening `fx.sparks`** (a demo, read-only): the preview loops. Changing values updates the
  preview but cannot be saved.
- **New Effect "dust" from preset in a generated game:** `particles/dust.p` and its image are
  copied, and Update Manifest offers `fx.dust`. Tune life and velocity and save. A
  `ParticleSource` on an entity plays it in the game.

## API sketch
```java
final class ParticleDocument { static ParticleDocument load(Path p); List<String> emitters(); ParticleEmitter emitter(int i); String saveText(); ParticleDocument restore(String text); List<String> validate(Path assetsDir, float pixelsPerUnit, int maxParticles); }
final class CurveEdit { static float[] addPoint(float[] timeline, float[] values, float t, float v); /* move, remove; keep 0 and 1 */ }
final class ParticlePreview implements Disposable { void show(ParticleDocument d, Path imagesDir); void draw(float w, float h, float dt); }
```

## Data model
- libGDX `.p` text format as read by the runtime, unchanged.
- Presets are stored under `tools/editor/src/main/resources/particles/` (editor-only, CC0 or
  self-made images).

## Dependencies
None new. `ParticleEffect` and `ParticleEmitter` are in libGDX core.

## Lifecycle/resource ownership
The preview owns the effect's textures and disposes them on switch and close.

## Error handling
A `.p` that libGDX cannot parse opens nothing and reports the line. Missing images use a
placeholder and show a problem.

## Performance considerations
The preview is one effect. Counts above the max are clamped in the preview with a warning.

## Worked example
As in User-facing behaviour, then put the effect on a scene entity with `ParticleSource` and press
F5.

## Acceptance criteria
- Every `.p` in the demos round-trips with equal values.
- Edited effects load and look the same in the game (manual side-by-side).
- Validation messages show.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `ParticleRoundTripTest`, `ParticleValidationTest`, `CurveEditTest`.
- Manual: the worked example and each preset.

## Risks/open questions
- **Preset art:** the presets need small images. Make them in-repo (CC0, a few pixels each) or skip
  presets? Recommendation: four tiny self-made images.
- **"Open in libGDX Particle Editor":** keep it, as a path the user configures, or drop it?
