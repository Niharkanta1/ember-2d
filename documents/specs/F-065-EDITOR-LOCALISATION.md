# F-065 — Editor Localisation Tables

- Status: Draft (awaiting approval; I-1374)
- Phase: 7 (editor Phase G)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-025 (string tables `strings.<language>`, `Strings`, translated Ink
  stories), F-055 (references), F-062 (UI layout preview, optional)
- Tasks: I-1374 (fourth Phase G slice)

## Change request
- **Motivation:** The Phase G plan asks to "edit and compare string tables, show missing/unused
  keys, and preview translated UI/dialogue text". String tables are flat JSON files per language
  (F-025), in `i18n/`, `strings/` or `lang/`, edited by hand today.
- **Requirement change:**
  1. A **Strings table editor:**
     - rows are keys, and columns are languages (the default language first);
     - inline editing, with a filter by key or text;
     - add and rename a key across all languages, and remove a key with confirmation.
  2. **Checks:**
     - missing translations (empty or absent in a language);
     - keys present only in a non-default language;
     - placeholder mismatch (`{0}` in the default text but not in a translation, or extra
       placeholders);
     - unused keys: not referenced by scenes, prefabs, UI layouts (F-062), or Ink stories by tag
       convention. Code references are unknown and labelled, as in F-055.
  3. **Add Language:** creates `strings.<code>.json` with all keys. Values are empty or copied
     from the default language, as the user chooses. Update Manifest then runs.
  4. **Preview:** a selected key's text rendered in the game's font at the game's scale (to spot
     overflow). With F-062, a layout can be previewed in any language.
  5. **Export and import CSV** for translators: key, then one column per language, UTF-8.
     - Import shows a diff and applies only the changes the user confirms.
- **Affected specifications:** F-025 (no format change).
- **Impacted data and APIs:** writes string table JSON files. Keys are kept in their existing
  order, and new keys are appended.
- **Risks:** CSV round trips with spreadsheet tools that change encodings or line endings. Import
  validates UTF-8 and quotes.
- **Tests:** `StringTablesTest` (load and save of every demo table, checks), `CsvExchangeTest`
  (export, import, diff, quoting, multiline values), and a manual check.
- **Rollout:** editor only. Built-in demos are read-only.

## Goal
Keep all languages complete and consistent, and hand strings to translators and back without hand
editing JSON.

## Scope
- **`StringTables`:**
  - Loads every `strings.<lang>` table of the game through the manifest ids.
  - The default language comes from the game's `Strings` construction. It is not readable without
    game code, so the editor asks once and keeps it in the workspace state, preferring `en` if
    present.
  - Edits go through a history. Writes are atomic, per file.
- **Checks:** as listed. The placeholder check uses the same `{n}` pattern as `Strings.format`.
- **CSV:** RFC 4180 quoting. The first row is `key,<lang>,…`.
  - Import matches keys. Unknown keys become "add". Empty cells are ignored unless "clear empty"
    is ticked.
- **Preview:** a text sample with the game's default font asset (F-054 font preview code), at
  virtual-resolution scale. A max-width guide is set by the user.

## Non-goals
- No machine translation, and no external service calls.
- No plural or gender rules (F-025 has none).
- No editing of Ink story text (only checks of tags that reference keys, if any).

## User-facing behaviour
- **Opening a game with `en` and `de`:** 3 keys are missing in `de` and highlighted. The filter
  "missing" lists them. Typing translations clears them.
- **Export CSV, edit it in a spreadsheet, import:** the diff shows 12 changed values; apply.

## API sketch
```java
final class StringTables { static StringTables load(AssetIndex assets, Path assetsDir); List<String> languages(); List<String> keys(); String get(String lang, String key); StringTables set(String lang, String key, String value); StringTables renameKey(String from, String to); StringTables addLanguage(String code, boolean copyDefault); Map<Path, String> toFiles(); List<StringCheck> checks(String defaultLanguage, Set<String> usedKeys); }
record StringCheck(String kind, String key, String language, String message) { }
final class CsvExchange { static String export(StringTables t); static List<CsvChange> diff(StringTables t, String csv); static StringTables apply(StringTables t, List<CsvChange> chosen); }
record CsvChange(String key, String language, String oldValue, String newValue) { }
```

## Data model
F-025's tables: a flat JSON object of key → string per language, unchanged.

## Dependencies
None new. The CSV reader and writer are small and written in the editor.

## Lifecycle/resource ownership
Tables live while the game is open. Unsaved changes go through the exit guard.

## Error handling
Invalid JSON tables open read-only with the error. A CSV with bad encoding or quoting is rejected
with the line number.

## Performance considerations
Tables of a few thousand keys stay interactive. The table view only builds visible rows (ImGui list
clipper).

## Worked example
Above, then switch the game's language at runtime (F-025) to see the new strings.

## Acceptance criteria
- Every demo table round-trips.
- Checks are correct, and CSV export → import with no changes produces an empty diff.
- Add Language creates a valid table and manifest entry.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `StringTablesTest`, `CsvExchangeTest`.
- Manual: the worked example.

## Risks/open questions
- **Default language:** ask once and store it in the workspace (recommended), or add it to the
  manifest/settings format (runtime change)?
- **Used-key detection** across Ink stories depends on how games reference keys there. If there is
  no convention, Ink is excluded from the unused check.
