# ADR-025: AI behaviours in a shared kit `kit-ai`, with our own behaviour trees

- Status: Accepted (2026-11-30; implementation not started)
- Date: 2026-11-30
- Context: F-038 adds reusable AI for every genre: blackboards, senses, utility AI, behaviour trees, schedules,
  squads and a debug view. Platformer, top-down and other games all need it, so it cannot live in one genre kit
  (rule 7: genre kits never depend on each other), and the engine core must stay free of genre logic (rule 5). The
  dependency register lists gdx-ai for `kit-topdown` only (pathfinding, steering, behaviour trees). gdx-ai's behaviour
  trees create tasks by reflection from class names and clone trees per agent, while architecture rule 10 limits
  reflection to `ember.data` and `ember-devtools`, and release builds use R8.
- Decision:
  1. A new **shared kit `kit-ai`** (`dev.ember2d.kit.ai`) depends on `ember-core` and may use `kit-common` (for health
     and damage inputs), like `kit-bullets`. Rule 6 lists it.
  2. **Behaviour trees are implemented in `kit-ai.tree`**: composites, decorators and named leaves registered from
     Java (no reflection), trees as JSON assets with hot reload, per-agent node state in flat arrays (no allocation
     per tick).
  3. **gdx-ai stays** in `kit-topdown` for steering and A* only, behind its existing adapter; `kit-ai` does not depend
     on gdx-ai.
  4. Top-down tactics (cover points, tactical queries, combat actions) live in `kit-topdown.tactics`, which may use
     `kit-ai` (a genre kit using a shared kit, rule 7).
- Alternatives:
  - **Packages in `kit-common`:** no new module, but `kit-common` would grow far beyond its purpose (health, triggers,
    pools, dialogue), and every game using `kit-common` would carry the AI.
  - **gdx-ai behaviour trees:** a known library, but reflection (rule 10, R8 keep rules), per-agent cloning, its own
    text format outside the engine's JSON conventions and validation, and no allocation guarantees.
  - **AI inside each genre kit:** duplicated code, and platformer and top-down games could not share it.
- Consequences: one more optional module (11 library modules); the dependency register is unchanged (no new
  library); `kit-topdown` gains a dependency on `kit-ai` when tactics are added; the Gold in Shadows creature logic
  is extracted onto `kit-ai` (ADR-018).
- Risks: our own behaviour trees must be tested as thoroughly as a library's (each composite and decorator, abort
  paths); utility AI needs tuning tools (the on-screen scores and decision log are part of the spec).
- Impacted specifications: F-038 (new), F-016 (throwables, tactics), F-021 (inputs), F-029 (extraction),
  ARCHITECTURE.md (modules, rule 6).
