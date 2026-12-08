# F-059 — Editor Materials and Shaders

- Status: Implemented (approved 2026-12-08, options 1A–7A; I-1362 done 2026-12-08)
- Phase: 7 (editor Phase F)
- Module / package: `tools/editor` — new `dev.ember2d.editor.material`; `app` (window, menus,
  Inspector button), `assets` (open target); one small public addition in `ember-core`
  `dev.ember2d.render.MaterialLibrary` (decision 5); a new feature demo `demos/demo-materials`
  (decision 4)
- Depends on: ADR-027, F-035 (sprite materials, `*.material.json`, `MaterialLibrary`), F-049
  (typed fields: `Sprite.materialId`, `Sprite.params`), F-050 (Scene View, `PreviewRenderer`), F-051
  (live link, optional), F-054 (Assets, open targets), F-055 (references: material shaders and
  textures), F-068 (theme, mono font), F-069 (log)
- Tasks: I-1362 (second Phase F slice)

## Change request
- **Motivation:** The Phase F plan asks to "edit registered material parameters, inspect inputs and
  apply presets; provide source editing or external-editor handoff, hot reload, compile diagnostics
  and a preview using the actual runtime renderer", with "templates and parameter controls, not
  node-graph shader authoring".
- **What the code has today (checked 2026-12-08):**
  - A game material is a `material` asset, `<name>.material.json` →
    `material.<name>`. It is JSON with `fragment` (a shader asset ID, required), `vertex` (optional;
    the built-in sprite vertex shader otherwise), `uniforms` (name → number, array of 1–4 numbers,
    or `"#rrggbb[aa]"`) and `textures` (uniform → texture ID). The runtime ignores other keys. Shaders
    are `shader.<path>` assets (`.frag`, `.vert`, `.glsl`).
  - Built-in materials are `material.wind` (CPU sway, no shader), `material.dissolve`,
    `material.scroll` and `material.water`. Their sources are in `render.internal.MaterialSources`,
    which is not public API.
  - `MaterialLibrary` compiles with libGDX `ShaderProgram`. A failed compile is logged with the
    driver log and keeps the last good shader. The log text is not readable from outside.
  - The Scene View (F-050) already draws sprites and tile layers with their materials through
    `PreviewRenderer` and a `MaterialLibrary` over `FolderAssets`, with `u_time` fixed at 0.
  - Post effects (F-034) are not materials. They are code (`ShaderEffect` subclasses) or the
    built-in JSON types (`Bloom`, `Vignette`, `Fog` …). There is no data format for a custom post
    shader.
  - No demo has a game material today.
- **Requirement change:**
  1. **Material tab** for `*.material.json`, opened from Assets, the Inspector or File › New ›
     Material:
     - fragment and vertex shader pickers (shader assets of the game);
     - one row per uniform with a typed widget: float (drag), vec2, vec3, vec4, colour (picker);
     - textures: uniform → texture ID picker;
     - "Uniforms in the shader but not in the file" listed with an Add button (read from the
       shader source's `uniform` lines);
     - undo and redo, `Ctrl+S`, the unsaved mark, and save as other documents (F-048 behaviour).
  2. **Built-in materials** (`wind`, `dissolve`, `scroll`, `water`) open read-only, with their
     uniforms and defaults. The values can be moved to see the effect but are never saved.
     "Copy as New Material" starts a game material from one (decision 2).
  3. **Preview** in the tab, through the runtime's `MaterialLibrary` and `PreviewRenderer`:
     - subject: a sprite (any texture or atlas region of the game, or the built-in test card), or
       a tile layer of one of the game's maps;
     - background colour, zoom, and time: play, pause and a scrub slider for `u_time`;
     - it uses the values being edited, before they are saved.
  4. **Shader source** (decision 1): Open in External Editor (the system default, or a configured
     command), plus a read-only source view in the mono font with line numbers. The editor watches
     the material and its shader files. On a change it recompiles the preview. If the compile fails,
     the preview keeps the last good shader and the errors show in the tab and in Problems as
     `glow.frag:14: syntax error`.
  5. **New Material** from a template: Blank sprite shader, Tint and flash, Outline, or a copy of a
     built-in. The user names it. The editor writes `<folder>/<name>.material.json` and
     `<folder>/<name>.frag` under `assets/`, then runs Update Manifest. Off for built-in demos.
  6. **Sprite link:** in the Inspector, a `Sprite`'s `materialId` gets an Edit Material button
     (Open Material for built-ins), next to the existing field. The F-050 Scene View already draws
     the material. When a material file is saved, the Scene View reloads its assets (as for other
     asset changes).
- **Affected specifications:** F-035 (no format change; one public method, decision 5), F-050
  (reload on material save), F-054 (open target for materials and shaders).
- **Impacted data and APIs:** writes `*.material.json` and new shader files in the open game.
  Adds `MaterialLibrary.compileLog(String id)` to `ember-core` (decision 5).
- **Risks:**
  - Shader compile behaviour differs between desktop GL drivers and Android GLES. The editor
    compiles with the desktop GL context, so it cannot prove a shader works on Android. The
    diagnostics say so.
  - The editor writes JSON in the runtime's format, so a hand-written key the runtime ignores is
    kept but not shown.
- **Tests:** `MaterialDocumentTest`, `UniformKindTest`, `ShaderUniformsTest`, `ShaderDiagnosticsTest`,
  `MaterialTemplatesTest`, a headless `MaterialPanelDrawTest`, a GL test in the screenshot run, and a
  `MaterialLibraryTest` addition in `ember-core`.
- **Rollout:** editor, one `ember-core` method, and a new demo.

## Goal
Tune a material's look and fix shader errors fast, using the renderer the game uses, without
leaving the editor.

## Scope
### Material document
- `MaterialDocument` reads the material JSON into fragment, vertex, an ordered uniform map and a
  texture map. Unknown keys are kept and written back unchanged. Edits return a new document (as
  `PrefabDocument`). It writes 2-space JSON in the key order `fragment`, `vertex`, `uniforms`,
  `textures`, then the unknown keys. Writes are atomic.
- **Uniform kinds** come from the value in the file and the shader's `uniform` declaration:
  - a number, or an array of one, is FLOAT;
  - arrays of 2 and 3 are VEC2 and VEC3;
  - a `"#…"` string is COLOR;
  - an array of 4 is COLOR when the shader declares a `vec4` named `*color*`, `*tint*` or
    `*Color*`, and VEC4 otherwise (decision 3);
  - a COLOR is written back the way it was read, as `"#rrggbbaa"` or as an array.
- `ShaderUniforms.parse(source)` lists `uniform <type> <name>;` lines, skipping comments, and
  leaves out the engine's own uniforms (`u_texture`, `u_projTrans`, `u_time`, `u_screen`, `u_flash`,
  `u_phase`).

### Preview
- `MaterialPreview` owns a `FrameBuffer`, a `SpriteBatch`, an `OrthographicCamera`, a
  `PreviewRenderer` and a `MaterialLibrary` over `FolderAssets`, as the Scene View does. Its
  `Frame.time()` is the preview clock.
- Values being edited are passed as `MaterialParams` to `MaterialLibrary.applySprite`, so the file
  does not have to be saved first.
- A changed material or shader file rebuilds the preview's `FolderAssets` and `MaterialLibrary`.
  The old ones stay in use until the new material compiles. On failure the preview shows "Using
  last good shader" and the errors.
- **Tile-layer subject:** the chosen map's chosen layer, drawn through the same map path as the
  Scene View, with the layer's `material` property replaced by the edited material.
- **Test card:** a 128 × 128 checker with a gradient and a circle, built in memory, for materials
  that need no particular sprite.

### Diagnostics
- `ShaderDiagnostics.parse(log, vertexFile, fragmentFile)` splits libGDX's log into its "Vertex
  shader" and "Fragment shader" parts. It reads these forms: `0(12) : error C0000: …` (NVIDIA),
  `ERROR: 0:12: …` (AMD, Intel, Mesa, ANGLE), and `0:12(5): error: …` (Mesa). Each becomes
  `ShaderError(file, line, message)`. A line it cannot parse is kept as a message without a line.
- The vertex file is the material's `vertex` shader, or "(built-in vertex shader)".
- Errors go to Problems while the tab is open, and to the log (F-069).
- A note under the errors: "Compiled with the desktop GL driver; Android GLES can be stricter
  (use `precision mediump float;` under `#ifdef GL_ES`)."

### Live link (optional)
- While the game runs (F-051), saving a material or shader already hot-reloads it in the game
  (F-008). The tab shows "Reloaded in the game" when the link's log carries the game's reload line
  for that asset.

### Templates
- In `tools/editor/src/main/resources/dev/ember2d/editor/material/templates/`: Blank sprite shader
  (passes the texture through, with `u_tint`); Tint and flash (`u_tint`, honours `u_flash`); Outline
  (`u_outlineColor`, `u_thickness`). All are GLSL ES 1.00 with the `GL_ES` precision guard, using
  the built-in vertex shader's varyings.
- Copy as New Material for a built-in writes its uniforms and defaults with a fragment shader file
  the editor ships, a copy of the built-in's source (decision 2).

## Non-goals
- No node graph, and no shader language other than GLSL ES 1.00 / GLSL 1.20 as used today.
- No new uniform types beyond what `MaterialParams` supports (floats and vectors up to 4); texture
  uniforms only through `textures`.
- No custom post-processing shaders (decision 6) and no Android-device compilation.
- No built-in code editor with highlighting (decision 1).

## User-facing behaviour
- **Opening `material.water`** (File › Open Built-in Material, or the Inspector on a sprite that uses it): a
  read-only tab with the water ripples animating over the test card. Dragging `u_waveAmp` changes
  them live. Nothing is saved, and the tab says it is built in.
- **New Material "glow"** from Tint and flash in `demo-materials`'s copy, or in your own game:
  `materials/glow.material.json` and `materials/glow.frag` are created and the manifest is updated.
  Open in External Editor opens the `.frag`. Add a line with a typo and save: within a second the
  tab shows `glow.frag:14: syntax error`, Problems has the same line, and the preview keeps the
  last good look. Fix it and save: the error goes away.
- **The Inspector:** a sprite with `materialId` `material.glow` shows Edit Material, which opens
  the tab.

## API sketch
```java
// dev.ember2d.editor.material
public final class MaterialDocument {
    public static MaterialDocument parse(String json, String source) throws IOException;
    public String fragment();  public String vertex();          // shader asset IDs (vertex may be null)
    public Map<String, Uniform> uniforms();  public Map<String, String> textures();
    public MaterialDocument withFragment(String id);  public MaterialDocument withVertex(String id);
    public MaterialDocument withUniform(String name, Uniform u);  public MaterialDocument withoutUniform(String name);
    public MaterialDocument withTexture(String uniform, String textureId);
    public MaterialParams toParams();                            // for the preview
    public String toJson();
}
public record Uniform(UniformKind kind, float[] values, boolean hexColor) { }
public enum UniformKind { FLOAT, VEC2, VEC3, VEC4, COLOR }
public final class ShaderUniforms { static Map<String, String> parse(String source); }   // name -> GLSL type
public final class ShaderDiagnostics {
    public static List<ShaderError> parse(String log, String vertexFile, String fragmentFile);
}
public record ShaderError(String file, int line, String message) { }   // line 0 = unknown
public final class MaterialPreview implements Disposable {
    public MaterialPreview(Path assetsDir);
    public void show(String materialId, MaterialParams values, PreviewSubject subject);
    public void reload();                                         // files changed
    public Texture draw(int width, int height, float deltaSeconds);
    public List<ShaderError> errors();  public boolean usingLastGood();
}
public sealed interface PreviewSubject {
    record TestCard() implements PreviewSubject { }
    record Region(String id) implements PreviewSubject { }      // texture or atlas region ID
    record TileLayer(String mapId, String layer) implements PreviewSubject { }
}
public final class MaterialTemplates { static List<Template> all(); static Created create(Path assetsDir, Template t, String folder, String name) throws IOException; }
public final class MaterialPanel implements Disposable { /* the tab: fields, preview, source view, problems */ }

// dev.ember2d.render.MaterialLibrary (ember-core, decision 5)
/** The driver log of the material's last failed compile, or null when it compiled (or was never built). */
public String compileLog(String id);
```

## Data model
- `*.material.json` and shader files exactly as F-035; no format change. Example written by the
  editor:
  ```json
  {
    "fragment": "shader.materials/glow.frag",
    "uniforms": {
      "u_tint": "#ffd27aff",
      "u_strength": 0.6
    },
    "textures": {}
  }
  ```
- `workspace.json` (F-068 `ui` block, optional): `"externalShaderEditor": "code -g {file}:{line}"`.
  The default is the system's default program for the file.

## Dependencies
- None new.
- `MaterialLibrary.compileLog` is a public addition to `ember-core` (decision 5). It is Android-safe:
  no new types, a string map.

## Lifecycle/resource ownership
- Each Material tab owns its `MaterialPreview` (FrameBuffer, batch, test card texture,
  `FolderAssets`, `MaterialLibrary`) and disposes it when the tab closes or the game changes.
- A rebuild keeps the previous library until the new one compiles, then disposes it.
- File watching polls the material and shader files' modified times every 0.5 s while the tab is
  open, with no watcher threads. It stops when the tab closes.

## Error handling
| Case | Result |
| --- | --- |
| Material JSON unreadable or not an object | The tab opens read-only with the error; nothing is written |
| `fragment` missing or not a shader asset | Field error on the picker; preview shows the test card without the material |
| Shader does not compile or link | Errors with file and line in the tab and Problems; preview keeps the last good shader (or none, with a note) |
| Texture ID missing | Field error; the preview uses a placeholder texture |
| Shader file changed outside while the material has unsaved edits | Recompile only; the material's edits stay |
| Built-in demo | Fields can be moved, nothing is saved, New Material is off (as other demo documents) |
| Built-in material | Read-only; Copy as New Material is offered |

## Performance considerations
- The preview redraws every frame only while time is playing and the tab is visible. Otherwise it
  redraws when a value changes.
- Recompiles happen only when a file changes. Polling stats at most 3 files every 0.5 s.

## Worked example
1. Open `demo-materials`. Assets shows `materials/glow.material.json`. Open it: the glowing coin
   animates in the preview.
2. Drag `u_strength` from 0.6 to 1.2: the preview brightens. The tab shows `*`; demos are never
   saved, so Save is off.
3. In your own game: File › New › Material…, choose Outline, name `outline` → two files and a
   manifest entry. Select the player entity, set Sprite `materialId` to `material.outline`. The
   Scene View draws the outline. Press F5 and the game draws the same.
4. Open in External Editor, break line 9, save: `outline.frag:9: 'vec5' : undeclared identifier` in
   Problems. The preview keeps the outline.

## Acceptance criteria
- Material files saved by the editor load in the runtime (`MaterialLibrary` builds them in a test).
- A material whose files did not change is written back byte-for-byte when only a value is
  changed and changed back.
- The preview matches the game for the four built-in materials and the demo's materials. This is
  checked with screenshots from the editor's screenshot run and from the demo, recorded in the
  implementation notes.
- Compile errors map to file and line for the NVIDIA, AMD/Intel and Mesa formats.
- `demo-materials` runs on desktop and builds for Android. Existing demos are unchanged.
- The editor and `ember-core` tests, `verifyModuleDependencies` and `:ember-android:assembleRelease`
  pass.

## Tests
- `MaterialDocumentTest`: round trip; edits; unknown keys kept; colour written as it was read;
  atomic save.
- `UniformKindTest`: kinds from values plus declarations.
- `ShaderUniformsTest`: comments, arrays, precision qualifiers, engine uniforms left out.
- `ShaderDiagnosticsTest`: NVIDIA, AMD/Intel, Mesa and ANGLE samples; vertex and fragment split;
  unknown lines kept.
- `MaterialTemplatesTest`: each template creates files that `MaterialDocument` reads, with IDs
  from `ManifestTool.idFor`.
- `MaterialPanelDrawTest` (headless ImGui): the tab draws for a game material, a built-in, a broken
  file and a demo.
- **GL check:** the `--screenshot` run gains `--material <id>`, which captures the Material tab. It
  is used for the built-ins and the demo materials, and its pictures are compared with the demo's
  F12 screenshots.
- `ember-core` `MaterialLibraryTest` addition: `compileLog` is null after a good build and holds
  the driver log after a failed one.
- **Manual:** each subject type, each template, and the external-editor round trip (listed in the
  report as not run).

## Risks/open questions
1. **Shader source editing.**
   - Option A (**recommended**): Open in External Editor plus a read-only source view with line
     numbers and the error lines marked. The editor watches the files and recompiles on save.
   - Option B: also a plain ImGui multiline editor that saves the shader (no highlighting, basic
     undo only).
2. **Templates from built-ins.**
   - Option A (**recommended**): the editor ships copies of the three built-in fragment shaders as
     template resources (`dissolve`, `scroll`, `water`), so Copy as New Material works without
     reaching into `render.internal`. A test checks the copies still match the runtime's output on
     the same input, using the GL check.
   - Option B: make `MaterialSources` public API in `ember-core`.
   - Option C: no copies; built-ins can be viewed but not copied.
3. **Colour or vec4.**
   - Option A (**recommended**): infer from the value and the shader declaration, as in Scope, with
     a per-row toggle "Show as colour / Show as numbers" that changes only the widget, not the file.
   - Option B: always numbers for arrays; a colour picker only for `"#…"` strings.
4. **Demo.**
   - Option A (**recommended**): a new small feature demo `demos/demo-materials`. It has three game
     materials (glow, outline, a scrolling stripe), a scene whose sprites use them and the
     built-ins, and a map with a `material` layer property. The editor and the guide use it.
     Existing demos stay unchanged.
   - Option B: no demo; the guide uses a game made with New Game.
5. **Compile errors from the runtime path.**
   - Option A (**recommended**): add `MaterialLibrary.compileLog(String id)` to `ember-core` (public,
     documented, tested), so the preview compiles exactly as the game does and reads the driver
     log.
   - Option B: the editor compiles the shaders itself with libGDX `ShaderProgram`. This needs the
     built-in vertex shader source (internal today) and can drift from the runtime.
6. **Post-processing preview.**
   - Option A (**recommended**): drop it from I-1362. Post effects are not materials, and a custom
     post shader has no data format today. A follow-up spec can add "custom post shader effects
     from JSON" (runtime first, then the editor).
   - Option B: add that runtime format now (a `ShaderEffect` built from a `post` JSON asset, a
     change to F-034's public API) and preview it here. Bigger, and touches the runtime.
7. **Where Material tabs open.**
   - Option A (**recommended**): in the centre dock, like Map, Autotile and Animation tabs. Ctrl+S,
     undo and the toolbar act on the focused one.
   - Option B: a single Material Inspector panel on the right, one material at a time.

## Implementation notes (I-1362, 2026-12-08)
Where the code differs from the API sketch above:
- **Shader IDs** are the manifest's `shader.<name>.frag` / `shader.<name>.vert` (from
  `ManifestTool.idFor`), not `shader.<name>`. New Material checks them against the manifest and never
  overwrites a file.
- **The Scene View now draws sprite materials** (`Sprite.materialId` and `params`) as well as tile-layer
  materials, so a saved edit shows there; saving calls `SceneViewPanel.refresh()`.
- **The tile-layer subject draws the layer itself** with `OrthogonalTiledMapRenderer` in world units
  (the game's pixels per unit), not the full map.
- **The preview redraws every frame** while the tab is visible; Pause stops time, not drawing.
- **`material.water` is previewed with `u_reflectivity` 0**; the reflection needs `WaterReflection`.
- **Built-ins** show the shipped template copies (`resources/.../material/templates/`), which a test
  keeps equal to `MaterialSources`.
- **No "reloaded in the game" note:** the running game's hot reload already reloads materials; the tab
  does not talk to the live link.
- **The external editor command** is `ui.externalShaderEditor` in `workspace.json` (no settings UI yet).
- **`EditorMain --material <id>`** opens one Material tab for `--screenshot` runs.
