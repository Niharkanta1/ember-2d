# ADR-027: Standalone editor workbench alongside in-game dev tools

- Status: Accepted
- Date: 2026-12-06
- Context: Ember2D's existing workflow has Tiled, in-game ImGui dev tools, project/asset Gradle
  tools and framework subsystems, but no unified authoring application. The developer approved
  building a first-class editor that sits above these capabilities. ADR-009's no-editor decision
  must be superseded without losing the live-debugging workflow already delivered by F-018.
- Decision: Build a standalone, desktop-only editor workbench in the tools layer. It coordinates
  existing Ember2D runtime systems and tools and adds authoring workflows incrementally. Keep
  `ember-devtools` as the in-game debugger, including its F1 panels, inspector, event/metrics
  views, hot reload and runtime controls. Keep Tiled and existing CLI/Gradle and art tools
  supported; integrate or launch them where practical, rather than requiring users to replace
  them. Editor code and dependencies must not enter `ember-core`, Android builds or packaged
  game releases.
- Alternatives:
  1. Keep only the existing external tools and in-game devtools: rejected because the developer
     wants a unified project/content workbench.
  2. Replace `ember-devtools` with a standalone editor: rejected because live inspection and
     control of the running game remain useful and already exist.
  3. Put editor APIs/UI in `ember-core`: rejected because editor UI, desktop backends and project
     filesystem operations must not become runtime dependencies.
  4. Use a JavaFX shell around a libGDX viewport: rejected for the embedding/platform risks
     recorded in ADR-009; the host spike will validate the libGDX/ImGui route.
- Consequences:
  - ADR-009 is superseded only for its decision to defer/avoid a standalone editor. Its rejection
    of JavaFX and separation of desktop tools from runtime remain in force.
  - `F-018` continues to define the in-game dev tools; standalone workflows receive separate
    feature specs beginning with F-041.
  - The editor is a desktop tools application. Projects remain buildable without it, and
    `ember-devtools` remains independently usable in dev builds.
  - Existing runtime data formats remain the default. Any new format requires an approved spec,
    a runtime path, validation, migration policy and round-trip tests.
- Risks:
  - The existing ImGui host may be too game-attached for project authoring. Resolve with a
    time-boxed host spike before expanding the editor.
  - The broad scope may crowd out engine/game work. Deliver a small vertical slice first and
    add feature areas only in approved, tested increments.
  - Project generation outside the repository depends on an unresolved Ember2D distribution
    strategy; do not silently copy engine source.
- Impacted specifications: F-018, F-027, F-028, F-041; `VISION.md`, `ARCHITECTURE.md`,
  `ROADMAP.md`, `PROJECT_STRUCTURE.md`, `IMPLEMENTATION_PLAN.md`.
