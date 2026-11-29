# ADR-023: 2D lighting as an engine package with a render-pass hook

- Status: Accepted (approved by the developer 2026-11-29, after spike S-05)
- Date: 2026-11-29
- Context:
  - The developer wants lighting as an engine feature. Ember2D is not only for pixel-art games: HD games need good-looking, fast lighting that holds up in production. That means ambient light, point lights, spotlights, a directional (sun) light, occluders with soft shadows, masks and, later, normal maps.
  - Today there is no lighting. The wiki page Lighting and Atmosphere shows game-code recipes built on kit-topdown's `VisionField` and an extra frame buffer. They work, but have three limits:
    - **Shadow cost:** each light casts a few hundred CPU rays through `Collision` every frame, so the cost grows with lights × rays, and the edges are only as good as the ray count. That is fine at 160×144 but visibly faceted at 1080p.
    - **Brightness:** a light can only darken the art, never brighten it.
    - **No hook:** a game has no supported place to draw before the world pass. The recipes rely on the `LATE` phase, which sees the camera one frame late, and libGDX 1.14 frame buffers do not nest.
  - The roadmap already lists lighting under Phase 6, optional extras.
- Decision:
  1. **Where:** lighting is a package, `ember.light`, in `ember-core`, not a Gradle module. ADR-003 makes modules only for optional native or licensed dependencies; lighting has neither. It costs nothing until a scene creates a `Lighting`: no pass is registered, no frame buffer exists, no system runs.
  2. **Render-pass hook:** `ember.render` gains a small public `RenderPass` hook. Passes run every frame after this frame's camera is final (shake and snapping applied) and before the world target is bound. Each gets a `RenderPassContext`. The renderer restores the GL state after each pass. Lighting is the first user; post-processing and minimaps can use the same hook later.
  3. **Technique:** a lightmap frame buffer, multiplied over a range of render layers.
     - The lightmap is cleared to the ambient light. Lights are added in one batched draw call, using a light shader with per-vertex light parameters on a custom `Mesh`.
     - **Shadows:** CPU silhouette extrusion of occluder geometry, written into the lightmap's alpha channel before each shadowed light is added. Soft penumbra fins come from the light's source size. This needs no stencil, no depth texture, no float texture and no blend-min, so it works on plain OpenGL ES 2.0, and it is exact at any resolution.
     - **Composite:** `MULTIPLY`, which keeps pixel-art palettes exact, or `MULTIPLY_2X`, where lights can brighten up to twice the art's colour, for HD.
  4. **Occluders are their own component** (`LightOccluder`), not colliders. Adapters build them from colliders on chosen layers and from tile grids, with merged outlines. Box2D is not needed (requirement REQ-LGT-022).
  5. **Normal maps** are a later milestone behind a spike. A normal buffer is drawn in a render pass, and the light shader reads it.
- Alternatives:
  1. **box2dlights:** rejected. It needs a Box2D world (against ADR-005, where Box2D is optional, and against REQ-LGT-022), it isn't maintained for libGDX 1.14, and it is outside the dependency register.
  2. **CPU ray fans** (the `VisionField` recipe): kept for pixel-art fog of war, but rejected for lighting because of the cost and faceting at HD.
  3. **GPU 1D polar shadow maps** (Godot's approach): elegant, but on OpenGL ES 2.0 they need a depth renderbuffer trick or `EXT_blend_minmax`, plus two or three passes per light. Harder to unit-test. Revisit if occluder counts make CPU extrusion the bottleneck; the spike measures this.
  4. **Stencil-buffer shadows:** hard edges only, and they need a stencil attachment on the frame buffer. Alpha-mask shadows give the same result and soft edges.
  5. **A separate `ember-lighting` module:** rejected by ADR-003's rule; it would add build cost for no dependency isolation.
- Consequences:
  - **New package:** `ember.light`, depending on `ember.render`, `ember.camera`, `ember.ecs`, `ember.collision` and `ember.tilemap`, with nothing depending on it. Add a row to `ARCHITECTURE.md` and rule 3a to the ArchUnit tests.
  - **Renderer change:** `GdxRenderer.beginFrame` is split into: camera update, then passes, then target bind and batch begin. Existing games see no difference, because with no passes the order of work is the same.
  - **Shared renderer state:** lighting reuses the engine's `Batch` and its own `Mesh` and `ShaderProgram`. Frame buffers are owned by `Lighting` and disposed with it.
  - **The wiki recipes** (Lighting and Atmosphere) are replaced by the engine API when this ships. The recipe page then covers only mist and halos.
  - **Gold in Shadows keeps its look:** the vision fog stays the original game's fog of war, and lighting is not forced on it.
- Risks:
  - **CPU cost of extrusion with many occluders:** mitigated by a static/dynamic occluder split, a spatial grid, culling per light, a budget of shadowed lights and outline merging for tiles. S-05 measures it.
  - **Alpha-channel precision (8 bits) for stacked soft shadows:** soft fins are drawn once per silhouette vertex, never stacked.
  - **Fill rate on low-end phones at HD:** the lightmap scale (1, ½, ¼) and a cap on light count.
  - **One more frame buffer to rebuild after an Android context loss:** libGDX manages frame buffers, and the lightmap is redrawn every frame anyway.
- Impacted specifications: F-004 (render passes), new F-031 (lighting), F-014 (debug overlay lines), F-018 (dev tools Lighting panel), F-030 (no change; fog of war stays separate).
