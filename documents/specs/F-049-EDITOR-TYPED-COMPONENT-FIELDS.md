# F-049 — Editor Typed Component Fields (Component Schema Export)

- Status: Implemented (approved 2026-12-07; I-1344 done 2026-12-07)
- Phase: 7
- Module / package: `ember-core` (`ember.data`, new dev tool `ComponentSchema`), root Gradle build
  (`componentSchema` task), `tools/editor`
- Depends on: ADR-027, F-010 (component registry), F-009 (Tiled custom types), F-042, F-045, F-048
- Tasks: I-1344 (fifth Phase C slice)

## Change request
- **Motivation:** The Inspector shows each component as JSON text (F-042). The developer has to
  know every field name, its type and its accepted JSON form, and a typo only shows up when the
  game loads the scene. The Phase D prefab editor (F-053) needs the same field metadata.
- **Requirement change:**
  1. A new dev tool writes a **component schema** for a game. The schema lists every registered
     component, with each field's name, kind, enum values and default value.
  2. The Inspector shows **typed widgets** per field (number, checkbox, text, combo, colour,
     vector, rectangle). It keeps a **Raw JSON** view as a fallback.
  3. Fields that are not set show the default value greyed out. A reset button removes the field
     from the payload again.
  4. **Unknown fields** in a payload are listed as errors. They are never dropped.
- **Affected specifications:** F-042 (Inspector), F-048 (merge keys per field), F-010 (new dev
  tool beside `TiledTypes` and `KeepRules`).
- **Impacted data and APIs:**
  - New public class `dev.ember2d.data.ComponentSchema`, a dev tool with `main` only, like
    `TiledTypes`.
  - New generated file `<game>/core/build/ember/component-schema.json`. It is a build output: not
    committed, not an asset, not shipped.
  - No change to the scene format or the runtime.
- **Risks:** the schema goes stale after code changes; the editor must say so.
- **Tests:** `ComponentSchemaTest` (ember-core), `ComponentSchemaDocumentTest` and
  `TypedFieldsTest` (editor), and a manual smoke test.
- **Rollout:** editor and dev tooling only. Games need no change: the task reuses each game's
  existing `tiledTypes` arguments.

## Goal
Edit component fields as typed values with the right widget, see defaults and catch wrong field
names in the editor instead of at game start.

## Scope
- **`ComponentSchema` (ember-core, `ember.data`):**
  - `main(setupClass, outputFile)`. It creates a `ComponentRegistry`, runs the game's
    `ComponentSetup` and writes JSON (see Data model).
  - It uses `ComponentRegistry.names()`, `fields(name)` and the package-private
    `FieldSetter.Kind`, so the kinds match exactly what the runtime accepts.
  - Unlike `TiledTypes`, it writes every kind, including VECTOR2, RECTANGLE, FLOATS, ENTITY_REF,
    MATERIAL_PARAMS and STRING_MAP.
  - It also lists the prefab ids found under `assets/prefabs`, with each prefab's component
    payloads. F-049 uses them for the greyed defaults of prefab entities; F-053 uses them too.
- **Root Gradle task `componentSchema -Pgame=<path>`:**
  - `<path>` is, for example, `demos/demo-platformer`.
  - The task resolves `:<path>:core`. It reads the `ComponentSetup` class from that project's
    existing `tiledTypes` task (its first argument) and runs `ComponentSchema` on that project's
    `runtimeClasspath`.
  - So it works for every game and built-in demo without editing any game's build file.
  - A game without a `tiledTypes` task gets a clear Gradle error.
- **Editor:**
  - **When the schema is made:** after a game opens, the editor runs `componentSchema` in the task
    slot when the schema file is missing or older than the game's newest `core/src` source file.
    The Inspector also gets a "Refresh schema" button.
  - **New `ComponentSchemaDocument`:** reads and validates the schema file, and answers per
    component: fields, kinds, enum values and defaults.
  - **New `TypedFieldEditor`, with the ImGui part kept small:**
    - Turns a component's JSON payload plus its schema into a list of field rows (value, set or
      default, error).
    - Turns one edited row back into a new JSON payload. Fields it did not touch are left
      unchanged.
  - **Inspector:** a "Typed / Raw JSON" toggle per component, typed by default when a schema
    entry exists.
    - Components without a schema entry, and kinds without a widget, show the raw JSON as today.
    - Unknown fields show as error rows with a "Remove field" button.
    - Field edits go through `applyEdit` with merge key `field:<entityId>:<type>:<field>`.
  - **Component add combo:** lists the schema's component names, plus a free-text entry for the
    case where the schema is missing.
- **Widgets per kind:**
  - INT and LONG: integer input.
  - FLOAT and DOUBLE: float input.
  - BOOLEAN: checkbox.
  - STRING: text input.
  - ENUM: combo of the enum constants.
  - COLOR: colour editor. It writes a hex string such as `"#ff8800ff"`. `FieldSetter` also
    accepts an object; a value the user did not edit keeps its original form.
  - VECTOR2: two floats, written as `[x, y]`. RECTANGLE: four floats, written as an object with
    `x`, `y`, `width` and `height`, the form prefabs use today.
  - FLOATS: a list of floats with add and remove.
  - ENTITY_REF: read-only row saying "set from a Tiled object reference or code". `FieldSetter`
    accepts only an `EntityRef` value here, which scene JSON cannot express.
  - MATERIAL_PARAMS and STRING_MAP: raw JSON sub-editor for that one field.

## Non-goals
- No loading of game classes into the editor process. The schema is produced in a separate JVM by
  Gradle.
- No editing of the Java component classes, and no new component kinds.
- No change to `TiledTypes` output or to the scene/prefab file formats.
- The prefab editor itself is F-053.

## User-facing behaviour
- **Opening a generated game:** Task Output shows `componentSchema` running once. The Inspector
  then shows `Text` with fields such as `text` (text box), `align` (combo) and `color` (colour
  swatch).
- **Fields not in the payload** show the default greyed out, with a reset (`×`) button hidden.
  Editing a field writes it into the payload and shows the reset button. Reset removes the field.
- **A payload `{"txet": "hi"}`** shows an error row: "Unknown field 'txet' in Text". The row has a
  Remove button. The Problems panel lists it too.
- **After a component class changes:** the Inspector shows "Schema out of date — Refresh". The
  typed view keeps working with the old schema until then.
- **Raw JSON** works as in F-042, and switching between the views keeps the payload unchanged.

## API sketch
```java
// ember-core, dev.ember2d.data — dev tool, not used at runtime
public final class ComponentSchema {
    /** Usage: ComponentSchema <ComponentSetup class> <assets dir> <output file> */
    public static void main(String[] args) throws IOException;
    static String toJson(ComponentRegistry registry, Map<String, JsonValue> prefabs);   // tested directly
}

// tools/editor (package-private)
record FieldSchema(String name, String kind, List<String> values, String defaultJson) { }
record ComponentTypeSchema(String name, List<FieldSchema> fields) { }

final class ComponentSchemaDocument {
    static ComponentSchemaDocument read(Path file) throws IOException;   // validates version and shape
    Optional<ComponentTypeSchema> component(String name);
    List<String> componentNames();
    Map<String, String> prefabComponents(String prefabId);              // type -> payload JSON
    boolean olderThan(Path gameCoreSources) throws IOException;
}

final class TypedFieldEditor {
    record Row(FieldSchema field, String valueJson, boolean set, String error) { }
    static List<Row> rows(ComponentTypeSchema schema, String payloadJson, String prefabPayloadJson);
    static String set(String payloadJson, String field, String valueJson);      // returns new payload
    static String reset(String payloadJson, String field);
}
```

## Data model
`component-schema.json`, written by `ComponentSchema`:
```json
{
  "version": 1,
  "setup": "com.example.mygame.MyGameComponents",
  "components": [
    { "name": "Text", "fields": [
      { "name": "text",  "kind": "STRING", "default": "" },
      { "name": "align", "kind": "ENUM", "values": ["LEFT", "CENTER", "RIGHT"], "default": "LEFT" },
      { "name": "color", "kind": "COLOR", "default": "#ffffffff" }
    ] }
  ],
  "prefabs": { "player": { "Sprite": { "region": "hero" } } }
}
```
- The editor rejects a file whose `version` is not 1. It then shows the raw JSON view only and
  reports a problem.
- A field the registry cannot describe is written with `"kind": "UNSUPPORTED"` and the field's
  simple type name. The editor shows the raw JSON for it.

## Dependencies
None new. The task reuses Gradle `JavaExec`, and the tool uses the libGDX `Json` already in
`ember-core`.

## Lifecycle/resource ownership
- The schema file belongs to the game's build directory, so `clean` deletes it.
- The editor loads it on game open and refresh, and drops it on game close.

## Error handling
- **Schema task fails** (compile error in the game): Task Output shows the Gradle error, Problems
  shows "Component schema unavailable", and the Inspector uses raw JSON.
- **Malformed schema file:** the same fallback, with the parse error.
- **A typed edit that produces an invalid value** (for example a non-number) is not applied. The
  field shows the error.

## Performance considerations
- The schema is read once per open or refresh.
- Rows are rebuilt only for the selected entity's components, and only when its payload changes.

## Worked example
1. Open a generated game. `componentSchema` runs.
2. Add an entity and add `Text`. Fields show their defaults.
3. Type "Hello" in `text` and pick `CENTER` in `align`. The payload becomes
   `{"text":"Hello","align":"CENTER"}`. Undo takes back `align`, then `text`.
4. Switch to Raw JSON and add `"size": 3` (an unknown field). Back in Typed view the error row
   shows, and Remove deletes it.
5. Save and Play: the game shows the text centred.

## Acceptance criteria
- `componentSchema -Pgame=demos/<any demo>` writes a valid schema for every demo without editing
  their build files.
- The Inspector shows typed widgets for every kind listed in Scope. Unset fields show defaults.
  Reset removes a field. Unknown fields are reported and never dropped.
- Typed edits undo and redo per field (F-048 merge keys).
- A stale or missing schema falls back to raw JSON, with a visible message.
- The editor and ember-core test suites, `verifyModuleDependencies` and
  `:ember-android:assembleRelease` pass. The Android build does not include the editor; the
  schema tool is a dev tool like `TiledTypes`.

## Tests
- `ComponentSchemaTest` (ember-core):
  - every `FieldSetter.Kind` is written with the right kind name;
  - enum values are listed in declaration order;
  - defaults are written as JSON;
  - prefab payloads are included;
  - an unsupported field type is marked UNSUPPORTED.
- `ComponentSchemaDocumentTest` (editor): read and validate, wrong version, malformed file, stale
  check.
- `TypedFieldsTest` (editor):
  - rows for set, default and unknown fields;
  - `set` and `reset` keep other fields byte-for-byte equal in value;
  - prefab defaults override registry defaults.
- Manual: the worked example on desktop, plus a built-in demo opened read-only (typed view shown,
  widgets disabled).

## Risks/open questions
- **Canonical JSON forms** (checked in `FieldSetter`): COLOR accepts a hex string or an object,
  VECTOR2 an array of two or an object, RECTANGLE an object. The editor writes the forms listed in
  Scope, and keeps a value it did not edit in its original form.
- **Schema freshness** uses source file timestamps. A change in a kit's components is caught only
  by "Refresh schema". Accept, or also check the kits' sources?
- **ENTITY_REF in scene files** is not possible today: `FieldSetter` needs a real `EntityRef`.
  Making scene files reference other entities by name or `id` would be a runtime format change
  (F-045). It is left out of this spec. Say if you want it as a separate task.

The open questions were settled by the recommendations above (approval 2026-12-07): kit sources are
not checked for staleness (Refresh covers them), and ENTITY_REF stays read-only.

## Implementation notes (I-1344)
- **`ComponentSchema` (ember-core, `ember.data`, `@PublicApi`, dev tool like `TiledTypes`):**
  - `main(setupClass, assetsDir, outFile)` runs the setup in a fresh `ComponentRegistry`, reads the
    prefabs through `TiledTypes.readPrefabs` when `assets/manifest.json` exists, and writes
    `{version: 1, setup, components: [{name, fields: [{name, kind, values?, default}]}], prefabs}`.
  - Defaults are written in their data form: whole numbers as integers, COLOR as `"#rrggbbaa"`,
    VECTOR2 as `[x, y]`, RECTANGLE as an object, FLOATS as an array, STRING_MAP as an object,
    ENTITY_REF and MATERIAL_PARAMS as `null`. Fields the registry cannot set are written as
    `{"kind": "UNSUPPORTED", "type": "int (final)"}`. Prefabs are sorted by id. A prefab error
    becomes a warning on the console and the schema is still written.
- **Gradle:** the root build injects a `componentSchema` task into every `:demos:<game>:core`
  project (see Deviations). It writes `core/build/ember/component-schema.json` and always reruns.
  Run once for all 12 demos: every one wrote a schema.
- **Editor:**
  - `ComponentSchemaDocument` reads and validates the file (version, shape) and answers per
    component and per prefab. `stale` compares the file's time with every file under `core/src` and
    `core/assets/prefabs`.
  - `TypedFieldEditor` (no UI): `rows`, `set`, `reset`, `check` (mirrors what `FieldSetter`
    accepts) and `problems`, plus the value conversions for each widget.
  - `TypedFieldsPanel` maps rows to ImGui widgets and returns at most one edit per frame. Unset
    rows are drawn at 55 % alpha; the enum popup is drawn at full alpha.
  - `EditorApplication`: the schema is read when a game opens and the task runs in the task slot
    when it is missing or stale. The Inspector shows the status and "Refresh schema", a "Choose
    component" combo, and per component a Typed / Raw JSON toggle. Field edits use
    `applyEdit(..., "Edit Type.field", "field:<entityId>:<type>:<field>")`; reset and Remove
    use "Reset Type.field" with no merge key. Problems lists schema errors as
    "Component schema: …" and field errors as "Component fields: Entity X: Type.field: reason".
- **Tests:** `ComponentSchemaTest` (7), `ComponentSchemaDocumentTest` (4), `TypedFieldsTest` (6),
  `GradleTaskRunnerTest.componentSchemaRunsTheGamesSchemaTask`.
- **Manual run** on a generated game `typed-smoke` (then moved to the Recycle Bin and
  `settings.gradle` restored):
  - the schema task ran once on open; Text showed typed widgets with greyed defaults;
  - editing `text`, `font`, `align` and Position, with per-field undo/redo;
  - an unknown field showed an error row and a Problems entry, and Remove deleted it;
  - Raw JSON and back kept the payload; save and Play showed "Hello" centred in the game, and
    saving again while it ran reloaded the scene;
  - an unset enum's popup was readable after the alpha fix.
  - On `demo-scene-data` (read-only): the Player entity showed its prefab's values (`font.pixel`,
    `CENTER`) as greyed defaults; typing and reset changed nothing and the scene stayed unmodified.

### Deviations
- **Task path.** The task is `:demos:<game>:core:componentSchema`, injected from the root
  `build.gradle`, not a root task `componentSchema -Pgame=<path>`. A task in one project cannot
  resolve another project's `runtimeClasspath` in Gradle 8 ("without an exclusive lock"). No
  game's build file is edited.
- **Setup class lookup.** demo-shooter, demo-rpg and demo-novel have no `tiledTypes` task. When it
  is missing, the build scans the game's `src/main/java` for the one public class implementing
  `ComponentSetup`, and fails with a clear message if it finds none or several.
- **`main` takes the assets folder** (`setupClass, assetsDir, outFile`) for the prefab payloads.
- **The task always reruns** (`upToDateWhen { false }`); the editor decides when to run it.
- **Staleness also checks `core/assets/prefabs`,** because prefab values are the greyed defaults.
- **The Typed / Raw JSON toggle is per component type,** not per component instance.
- **LONG uses a double input** with no decimals (`%.0f`): ImGui has no 64-bit integer input in
  imgui-java. Values above 2^53 lose precision; use Raw JSON for them.
- **The component combo fills the type field** rather than adding at once, so a type missing from
  the schema can still be typed and added.
- **The schema task uses the task slot** for a few seconds after a game opens. Play waits until it
  ends, like any other task.
