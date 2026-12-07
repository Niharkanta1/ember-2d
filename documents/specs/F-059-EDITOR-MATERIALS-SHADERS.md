# F-059 — Editor Materials and Shaders

- Status: Draft (awaiting approval; I-1362)
- Phase: 7 (editor Phase F)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-035 (sprite materials, `*.material.json`, `MaterialLibrary`), F-034 (post
  processing), F-050 (preview renderer), F-051 (optional live link), F-054
- Tasks: I-1362 (second Phase F slice)

## Change request
- **Motivation:** The Phase F plan asks to "edit registered material parameters, inspect inputs and
  apply presets; provide source editing or external-editor handoff, hot reload, compile
  diagnostics and a preview using the actual runtime renderer", for sprites, tile layers and post
  processing, "with templates and parameter controls, not node-graph shader authoring".
- **Requirement change:**
  1. **Material editor** for `*.material.json`:
     - the vertex and fragment shader ids;
     - uniforms with typed widgets (float, vec2/3/4, colour, int, texture id);
     - extra textures.
     - The built-in materials (`material.wind`, `dissolve`, `scroll`, `water`) are shown read-only
       as templates.
  2. **Preview** with the runtime's `MaterialLibrary` and `SpriteBatch` path. The preview subject
     can be a chosen sprite or region, a tile layer of a chosen map, or a full-screen post pass.
     `u_time` runs, and play and pause are available.
  3. **Shader source:**
     - **Open in external editor** (system default or configured).
     - The editor watches the file and recompiles on save.
     - Compile errors show with file and line in Problems, and the preview keeps the last good
       shader.
     - A plain built-in text view is also offered (see Risks).
  4. **New Material from template:** it copies a template shader pair and a material JSON into the
     game. The user names it, and Update Manifest runs.
  5. **Sprite and Inspector link:** a `Sprite`'s `materialId` field (F-049) gets a "Edit material"
     button, and the F-050 Scene View draws sprites with their materials.
- **Affected specifications:** F-035 (no format change), F-050 (materials in the scene preview),
  F-054.
- **Impacted data and APIs:** writes `*.material.json` and new shader files. It uses
  `MaterialLibrary` as public today; any extra hook (for example compiling a single material
  outside a `Renderer`) is listed for approval.
- **Risks:** GL shader compile behaviour differs between desktop drivers and Android GLES. The
  editor compiles with the desktop GL context, so it cannot prove a shader works on Android. The
  diagnostics say so.
- **Tests:** `MaterialDocumentTest`, `UniformWidgetsTest`, `ShaderDiagnosticsTest` (parsing driver
  error logs into file/line), and manual previews of each built-in material.
- **Rollout:** editor only.

## Goal
Tune a material's look interactively and fix shader errors fast, using the renderer the game
uses.

## Scope
- **`MaterialDocument`:** the JSON tree with typed accessors. Unknown keys are rejected as by the
  runtime, and writes are atomic.
- **Preview panel:**
  - Subject combo: Sprite, Tile layer or Post.
  - Background colour, zoom, and a time control.
  - It renders through `MaterialLibrary` into an offscreen buffer (the F-050 FrameBuffer approach).
- **Compile diagnostics:**
  - The driver log is parsed for `0(12)` / `ERROR: 0:12:` forms and mapped to a file and line.
  - A failed compile leaves the previous program in use and shows "Using last good shader".
- **Live link (optional):** while the game runs (F-051), saving a material or shader already
  hot-reloads it in the game (F-008). The workbench shows "Reloaded in game" from the link's log
  message.
- **Templates:** the four built-in materials, plus "Blank sprite shader" and "Blank post shader".

## Non-goals
- No node graph and no shader language other than GLSL ES 1.0/GLSL 1.20 as used today.
- No new uniform types beyond what `MaterialParams` supports.
- No Android-device compilation in this task.

## User-facing behaviour
- **Opening `material.water` (read-only template):** the preview animates water over a test
  sprite. Moving `u_waveAmp` changes it live; it is not saved, because the file is read-only.
- **New Material "glow" from "Blank sprite shader":** the files are created and the manifest
  updated. Edit the `.frag` in VS Code and save. The preview updates. A syntax error shows
  "glow.frag:14: syntax error" in Problems.

## API sketch
```java
final class MaterialDocument { static MaterialDocument load(Path f); String vertexShader(); String fragmentShader(); Map<String, Uniform> uniforms(); MaterialDocument setUniform(String name, Uniform value); String toJson(); }
record Uniform(String type, float[] values, String textureId) { }
final class ShaderDiagnostics { static List<ShaderError> parse(String driverLog, String vertFile, String fragFile); }
record ShaderError(String file, int line, String message) { }
final class MaterialPreview implements Disposable { void show(MaterialDocument m, PreviewSubject s, Path assetsDir); void draw(float w, float h, float dt); }
enum PreviewSubject { SPRITE, TILE_LAYER, POST }
```

## Data model
`*.material.json` and shader files as in F-035, unchanged.

## Dependencies
None new.

## Lifecycle/resource ownership
- The preview owns its shader programs, textures and FrameBuffer, and disposes them on switch and
  close.
- File watchers stop when the document closes.

## Error handling
Compile and link errors are shown, never thrown into the editor loop. Missing textures use a
placeholder.

## Performance considerations
- The preview redraws continuously only while time is playing and the panel is visible.
- Recompiles happen only on file change.

## Worked example
As in User-facing behaviour, then put the new material on a sprite in the scene (F-049 Sprite
`materialId`), see it in the Scene View, and press F5.

## Acceptance criteria
- Material files saved by the editor load in the runtime.
- The preview matches the game for the four built-in materials (side-by-side screenshot check
  recorded in the implementation notes).
- Compile errors map to file and line.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `MaterialDocumentTest`: round trip and uniform edits.
- `ShaderDiagnosticsTest`: NVIDIA, AMD, Intel and Mesa log formats.
- Manual: each subject type and each template.

## Risks/open questions
- **Built-in text editing** of shaders: a simple ImGui multiline editor without syntax highlighting
  is cheap. A good code editor is not. Recommendation: external editor first, with the built-in
  view read-only. Say if you want built-in editing.
- **Post-processing preview** needs the post pipeline (F-034) to run on an offscreen buffer
  outside a scene. If that needs a new public hook, it is proposed for approval. Otherwise POST is
  dropped from this task.
- **Decisions after F-050:** the preview path is shared with F-050. If F-050 changes approach,
  this spec follows it.
