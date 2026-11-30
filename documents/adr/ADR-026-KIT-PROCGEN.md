# ADR-026: Procedural level generation in a shared kit `kit-procgen`

- Status: Accepted (2026-11-30; implementation not started)
- Date: 2026-11-30
- Context: F-040 adds run-time level generation (shape generators, room stitching, wave function collapse, Wang and
  bitmask autotiling, placement and playability checks) for every kind of game. Its output is an ordinary `TileMap`
  (`TileMap.of(TiledMap, ...)` exists), so the engine's rendering, collision, `MapSpawner`, light occluders and
  vision need no change. Most games do not generate levels, and libGDX's TMX loader does not read Tiled's Wang sets.
- Decision:
  1. A new **shared kit `kit-procgen`** (`dev.ember2d.kit.procgen`) depends on `ember-core` only. Rule 6 lists it.
  2. Genre kits may add pieces on top: `kit-platformer` provides a jump-aware `Reachability`.
  3. Tiled Wang sets are read from the TSX with libGDX's `XmlReader` inside `kit-procgen`; no new library.
  4. Random numbers come from an own implementation of a published generator (xoroshiro128**), so a seed gives the
     same level on every JVM and on Android.
  5. Wave function collapse ships after the other generators (F-040 decision 2).
- Alternatives:
  - **A package in `ember-core`:** available everywhere, but adds code most games never use to every build.
  - **Offline generation only** (a tool writing TMX files): simpler, but no seeds per run, which roguelikes and
    replayable stages need. Export to TMX is still part of F-040 for debugging and baking.
  - **A third-party generation library:** none in the register fits libGDX's tile maps and Android; generators are
    small enough to own and test.
- Consequences: one more optional module; the dependency register is unchanged; generated maps behave exactly like
  hand-made ones for every existing system.
- Risks: determinism across platforms (integer arithmetic for decisions, checksum tests); wave function collapse
  timing on phones.
- Impacted specifications: F-040 (new), F-009 (generated maps), F-015 (jump reachability), ARCHITECTURE.md (modules,
  rule 6).
