# F-042 — Offline ECS Scene Workflow

- Status: Implemented (I-1330 code and 8 focused tests complete; manual desktop smoke pending)
- Phase: 7
- Module / package: `tools/editor` / `dev.ember2d.editor`
- Depends on: ADR-027, F-003, F-010, F-041
- Tasks: I-1330

## Goal
Provide a first usable ECS authoring workflow in the standalone editor using versioned, offline
scene documents. Keep the existing in-game devtools as the live runtime inspector.

## Scope
- Store one editor-authored scene document per game at
  `demos/<game>/editor/scenes/main.scene.json`.
- Show a flat entity list, selection, entity name/tags, component list and component JSON payload
  editor in the existing Scene and Inspector panels.
- Create/remove entities and components, edit entity metadata and component JSON, and explicitly
  save/reopen the document.
- Preserve arbitrary component payload fields as JSON without loading game classes or using
  reflection.
- Keep scene data in memory until the user saves. Use atomic replacement for writes and preserve
  the last saved file on validation or write failure.
- Defer the System Pipeline panel and runtime system metadata contract to a separate task.

## Non-goals
- Loading the document into a running game or changing runtime `Scene`, `World` or `ComponentRegistry`
  APIs; runtime consumption is a later integration task.
- Typed component fields, validation against game Java classes, prefab references or system metadata.
- Parent/child entity relationships; F-003 does not define hierarchical transforms.
- Scene preview, parallax, undo/redo or multiple-scene browsing.
- Changes to `ember-devtools`, Tiled or the game's runtime/release dependencies.

## User-facing behaviour
- Each discovered game has an **ECS World** action. Opening it loads the saved document or starts
  with an empty in-memory document when no file exists; it does not create a file.
- The Scene panel lists entities and supports adding/removing them. The Inspector edits the
  selected entity's name, tags and component JSON objects.
- Component type identifiers are explicit strings. The editor does not resolve them as class names
  or claim that they are registered by the game.
- **Save Scene** writes the document. Unsaved changes are visibly indicated. If loading fails,
  errors are shown and the original file is not overwritten.
- Entities are flat; no implicit hierarchy or system execution order is displayed.

## API sketch
These types are tool-internal, not Ember2D runtime `@PublicApi`.

```java
record EcsSceneDocument(List<EntityDocument> entities) {}
record EntityDocument(String id, String name, List<String> tags,
                      Map<String, String> components) {}

final class EcsSceneDocumentStore {
    static Path fileFor(ProjectInspector.GameProject game);
    EcsSceneDocument load(Path file) throws IOException;
    void save(Path file, EcsSceneDocument document) throws IOException;
}
```

`components` maps a component identifier to a JSON object encoded as text in the editor model.
The store parses and writes those payloads as JSON objects.

## Data model

```json
{
  "schemaVersion": 1,
  "entities": [
    {
      "id": "stable-entity-id",
      "name": "Player",
      "tags": ["player"],
      "components": {
        "Transform": {"position": {"x": 2, "y": 3}},
        "Health": {"maximum": 3}
      }
    }
  ]
}
```

- Entity IDs are stable strings generated when an entity is created and unique within the document.
- Entity names and tags are authored metadata; components are keyed by explicit identifiers.
- Component payloads must be JSON objects. Unknown component identifiers and nested payload fields
  are preserved without class loading.
- The current schema rejects unsupported versions and unknown document/entity fields rather than
  silently discarding data. Runtime loading and migration are not introduced by I-1330.

## Dependencies
- Reuse libGDX `JsonReader`/`JsonValue` and Java NIO already available in the desktop-only editor.
- No new third-party dependencies and no dependency from runtime modules to `tools/editor`.

## Lifecycle/resource ownership
- The selected `GameProject` determines the sidecar path; switching games with unsaved changes is
  blocked until the user saves.
- Documents are immutable in-memory values; edits replace the current value and mark it dirty.
- The store writes to a sibling temporary file and atomically replaces the target. Failed writes
  leave the last saved document intact and surface the error.

## Error handling
- Malformed JSON, unsupported schema versions, duplicate/blank entity IDs, blank component IDs,
  non-object component payloads and I/O failures are reported in the editor.
- Invalid edits are not applied to the document. The existing saved file is not modified until a
  successful explicit save.

## Performance considerations
- Documents are loaded only when the user opens a game's ECS World; no per-frame filesystem scans.
- The initial editor model is intended for ordinary authoring-sized scenes; virtualization is
  deferred until profiling shows it is needed.

## Worked example
1. Open a repository and choose **ECS World** beside `demo-platformer`.
2. Add an entity named `Player`, add a `Transform` component and edit its JSON payload.
3. Save the scene document, close/reopen the editor and select the same game's ECS World.
4. The entity, component identifier and payload are restored. The game runtime does not consume
   this document until the later scene-integration task.

## Acceptance criteria
- The editor can open an empty or existing ECS scene document and display its entities/components.
- Entity and component changes are visible immediately and persist after explicit save/reopen.
- Invalid edits and unsupported documents are reported without overwriting the last valid file.
- Component payloads round-trip as JSON; no arbitrary game class is loaded or reflected upon.
- The scene/entity model is flat and does not imply parent/child semantics.
- The existing in-game devtools and runtime/release dependencies remain unchanged.

## Tests
- Headless store tests for empty documents, round-trip entities/tags/components, validation,
  unsupported versions and preservation of component payload fields.
- Model tests for entity/component add, update and remove behavior.
- Manual desktop smoke test: open a game's ECS World, edit/save, restart, reopen and inspect it.
- Run `:tools:editor:test verifyModuleDependencies`; Android and game release classpaths must remain
  free of editor dependencies.

## Risks/open questions
- The manual desktop save/reopen smoke test has not yet been performed.
- This editor-owned document is not runtime-loaded by I-1330; a later task must integrate it with
  F-010 scene loading before it can affect gameplay.
- Typed component-field editing requires explicit component metadata and is deferred.
- The System Pipeline visualization requires its own explicit metadata contract and is deferred to
  a separate task.
