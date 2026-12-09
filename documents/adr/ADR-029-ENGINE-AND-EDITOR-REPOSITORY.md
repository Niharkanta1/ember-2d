# ADR-029: Ember2D is a 2D game engine; the editor has its own repository

- Status: Accepted (approved by the developer 2026-12-09, decisions 1A, 2A, 3B, 4A, 5A)
- Date: 2026-12-09
- Context:
  - Ember2D started as a framework: runtime systems and genre kits on libGDX, with external authoring tools.
    It now also has a standalone editor (ADR-027) with scenes, prefabs, maps, autotiles, animation,
    materials, lighting, particles, UI layouts, input, audio, Play and a Build panel, plus an asset
    pipeline, dev tools and packaging. Code-only games still work without the editor.
  - The editor was built on the `feature/editor` branch of `ember-2d`. The developer wants `ember-2d` to
    stay the version without the editor, and the editor to live in its own repository.
  - Games made with New Game were created in `demos/`, next to the built-in demos.
- Decision:
  1. **Positioning:** Ember2D is described as "a 2D game engine on libGDX". The editor is optional;
     every feature also works from code and data files ("no-editor workflow").
  2. **Repositories** (decision 3B):
     - `ember-2d` (`https://github.com/Niharkanta1/ember-2d`): the engine without the editor. Its `main`
       is the no-editor version. The `feature/editor` branch stays there and is not deleted.
     - `ember2d-editor` (`https://github.com/Niharkanta1/ember2d-editor`, mirrored at
       `https://gitlab.com/niharkanta1/ember2d-editor`): seeded from `feature/editor` as its `main`. It
       holds the editor **and its own copy of the engine** (the editor builds against the engine modules in
       the same Gradle build). The developer accepted that the two engine copies can drift.
     - Engine fixes made in one repository are carried to the other by cherry-pick when needed.
  3. **New Game games go to `projects/<game>`** (Gradle path `:projects:<game>`); the built-in demos stay
     in `demos/`. The build rules, the asset tools and the editor accept both folders. Older New Game
     games in `demos/` keep working.
  4. **Versioning:** semantic versioning (`MAJOR.MINOR.PATCH`), separately per repository, staying at
     `0.x` while public APIs still change. The version is `allprojects.version` in the root
     `build.gradle` (today `0.1.0-SNAPSHOT`); the `-SNAPSHOT` suffix is removed only for a release.
  5. **Releases:**
     - `main` is always releasable; work is done on feature branches and merged by pull request.
     - A release is a tag `vX.Y.Z` on `main` with a GitHub Release holding the notes (from the commit
       prefixes `feat`, `fix`, `docs`) and, for the editor, editor packages per desktop platform with a
       bundled Java runtime and their SHA-256 checksums. After tagging, `main` moves to the next
       `-SNAPSHOT`.
     - Continuous integration on every pull request: the tests, `verifyModuleDependencies` and the
       Android release build. (To be set up; not part of this decision's code.)
     - GitLab is a pull mirror of GitHub (GitLab repository mirroring), so changes are pushed once.
  6. **Wording:** `README.md`, `VISION.md`, `documents/README.md` and `CLAUDE.md` say "engine";
     historical specs and ADRs are not rewritten.
- Consequences:
  - Two engine copies can drift; fixes may need to be applied twice.
  - Publishing the engine as libraries (so the editor and games depend on a released engine version, and
    games can live outside the engine repository) is left for a later spec.
  - The wiki covers both workflows (editor and no-editor) for each feature.
- Alternatives considered:
  - **3A:** merge `feature/editor` into `ember-2d` `main`, keep one repository and split the editor out
    later once the engine is published as libraries. Rejected by the developer: `ember-2d` stays the
    version without the editor.
  - **Keep "framework":** rejected (decision 2B).
