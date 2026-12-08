# ADR-028: UI layouts as data, built by a small `ember.ui` adapter

- Status: Accepted (approved by the developer 2026-12-08 with spec F-062, decisions 1A–11A)
- Date: 2026-12-08
- Context:
  - Game UI is built in Java with Scene2D and the `ember.ui` widgets (`Ui`, `MenuList`, `HudBar`…). The
    editor (ADR-027) cannot read or write it, so Phase G's UI layout editor needs a representation.
  - Two choices were on the table (F-062, decision 1): versioned data loaded by the runtime, or Java source
    written by the editor.
  - Every game builds its skin in code (`UiSkins.pixel(font)`); no game ships a skin file.
- Decision:
  1. **Format:** `*.ui.json` files, manifest type `ui`, id `ui.<name>`, with a `version` and migrations as
     prefabs have. A layout is a tree of a fixed widget set (F-062 data model). Types and keys are mapped by
     name in `switch` statements, with no reflection, so R8 needs no keep rules.
  2. **Runtime:** `dev.ember2d.ui.UiLayouts` checks a layout fully, then builds Scene2D actors; problems are
     reported together in `UiLayoutException`. Buttons, check boxes, sliders, menus and tabs publish
     `UiLayoutEvent` on the event bus. Game code finds widgets by name to bind data. Hot reload restarts the
     scene, as for maps and scene files.
  3. **Skins:** a layout names the built-in pixel skin with a font (`{"pixel": "font.pixel"}`), a manifest
     `skin` asset, or nothing (the `Ui`'s skin).
  4. **Package rule change:** `ember.ui` may use `ember.i18n` (string keys and the language switch). It still
     does not use `ember.app`; the desktop fullscreen setting is reached through a `UiToggle` hook that
     `dev.ember2d.app.DisplaySettings` provides.
  5. **New shared pieces:** `TabPane` (horizontal and vertical tabs), vertical slider and bar styles and a
     check box style in `UiSkins.pixel`, nine-patch drawables from textures and atlas regions, and
     `EngineConfig.uiReferenceHeight` (SCREEN mode scales the UI by screen height / reference height).
- Alternatives:
  1. **Java source generation:** no runtime change, but one-way: the editor cannot read code back, and the
     game cannot hot-reload a layout. Rejected.
  2. **libGDX's own Scene2D JSON (skin-style reflection):** relies on reflection and class names, which R8
     renames, and has no validation. Rejected.
  3. **A new widget system:** out of scope; Scene2D stays the UI toolkit (F-012).
- Consequences:
  - A second way to build UI beside code. Code UI stays first-class; the guide says when to use each.
  - `ARCHITECTURE.md` rule 3 gains "`ember.ui` may use `ember.i18n`"; the ArchUnit rule follows.
  - The editor gains a UI Layout tab that previews with the real `UiLayouts` and skin.
- Risks:
  - Scope creep into a full UI system; held by the fixed widget list and no custom widgets in v1.
  - Format changes need migrations; the `version` key and `addMigration` are there from v1.
- Impacted specifications: F-062 (new), F-012 (data path beside code UI), F-008 (manifest type `ui`),
  F-025 (string keys in layouts).
