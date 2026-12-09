# F-065 — Editor Localisation Tables

- Status: Deferred 2026-12-09 by the developer (expanded and approved 1A–6A the same day, then skipped before any code was written; I-1374 not started)
- Phase: 7 (editor Phase G)
- Module / package:
  - `tools/editor`: new package `dev.ember2d.editor.strings` (tables, checks, CSV, the Strings tab),
    plus `app` (tab, menus, exit guard) and `assets` (open target);
  - no runtime change with the recommended decisions;
  - with decision 6A, a new feature demo `demos/demo-strings`.
- Depends on: ADR-027, F-025 (`Strings`, string tables `strings.<language>`, `LanguageChanged`,
  `EngineConfig.defaultLanguage`), F-028 (Update Manifest), F-054 (`AssetIndex`), F-062 (UI layouts
  and their language preview), F-064 (string-literal search in code and data files).
- Tasks: I-1374 (fourth and last Phase G slice)

## Change request
- **Motivation:** the Phase G plan asks to "edit and compare string tables, show missing/unused
  keys, and preview translated UI/dialogue text". Today the tables are edited by hand. The developer
  skipped this task on 2026-12-09 to do F-066 first; it is now the last open editor task.
- **Findings in the code (2026-12-09), which correct the first draft:**
  - **A table is not a flat object.** `Strings` reads
    `{"version": 1, "language": "de", "strings": {"key": "text", ...}}` and rejects a table whose
    `version` is not 1, whose `language` differs from the asset ID's code, or with a non-string
    value. The editor must write this shape and keep `version` and `language`.
  - **IDs and folders:** Update Manifest (F-028) gives files in `i18n/`, `strings/` or `lang/` the ID
    `strings.<file name>` (for example `strings/de.json` → `strings.de`). A table is any manifest
    entry whose ID starts with `strings.`.
  - **The default language is code:** `EngineConfig.defaultLanguage`, `"en"` unless the game's
    launcher sets it. `get` falls back from the current language to the default one, then shows
    `[key]`. The player's choice is saved as the setting `ui.language`.
  - **Placeholders:** `format` replaces `{0}`, `{1}`, ... and writes `{{` as `{`. Anything else in
    braces is left as text.
  - **Where keys are used:**
    - UI layouts (F-062) name them as `{"key": "options.back"}`;
    - game code calls `strings.get("...")` or `strings.format("...", ...)`;
    - keys can also be built in code (`"level." + n`), which no search can see.
    Scenes and prefabs have no key convention. Ink stories are translated as whole stories
    (`strings.localised(baseId)` picks `story.<lang>`), not by key, so they are out of scope.
  - **Only one demo has tables:** `demo-ui-layout` (`en`, `de`, 18 keys each, `font.pixel`).
  - **The UI Layout tab already previews a layout in any language** (F-062), so a translated screen
    can be checked there for overflow.
  - **Fonts:** a FreeType font entry may list its `characters`; without them libGDX's default set
    (ASCII and Latin-1) is built. A bitmap `.fnt` font has only the characters in its file. A
    translation with a letter outside the font's set draws nothing for that letter.
- **Affected specifications:** F-025 (no format change).
- **Impacted data and APIs:** writes `strings.<language>` JSON files and, with decision 5A, `*.ui.json`
  files that name a renamed key. No runtime API change.

## Goal
Keep every language complete and consistent, and hand the strings to translators and back without
hand-editing JSON.

## Decisions (approved 2026-12-09: 1A, 2A, 3A, 4A, 5A, 6A; task deferred)
1. **Where it lives:**
   - **A (recommended):** a **Strings** tab per game in the document area, like the Input tab (F-063):
     opened from View › Strings, from Assets (right-click a `strings.*` entry › Open in Strings) and from
     the UI Layout tab's key field (Open in Strings). The grid has a row per key and a column per
     language, the default language first.
   - **B:** a dockable Strings panel beside Assets (narrower; a wide grid needs the document area).
2. **The default language:**
   - **A (recommended):** read it from the game's code: the string literal in
     `defaultLanguage = "xx"` in the game's Java sources (core, desktop, android), else `"en"` (the
     `EngineConfig` default). The tab shows where it came from ("from DesktopLauncher.java:21" or
     "EngineConfig default"). If the code sets it in a way the search cannot read, a combo overrides it,
     kept per game in the workspace file.
   - **B:** ask once per game and keep the answer in the workspace file.
   - **C:** add the default language to the manifest (a runtime format change to F-025/F-028).
3. **Unused keys:**
   - **A (recommended):** a key is used when a UI layout names it, or when it appears as a whole
     string literal in the game's `core/src/main` Java files, or as a whole word in its data files
     (the F-064 search). An unused key is an **info** line, "not found in layouts or code; it may be
     built in code", never a warning, and Remove Key still asks.
   - **B:** UI layouts only (most keys used from code would show as unused).
4. **Preview:**
   - **A (recommended):** no new text renderer. For the selected key, the tab shows each language's
     text, the font check below, and the UI layouts that use the key, each with **Preview in UI
     Layout** (opens the layout with the preview language set). Overflow is judged there, with the
     game's real widgets, fonts and scale.
   - **B:** also draw the selected text in a chosen game font at the game's scale with a max-width
     guide (the first draft's item 4). More code (font loading in the tab) for less than the layout
     preview shows.
5. **Rename Key:**
   - **A (recommended):** renames the key in every table and in the `*.ui.json` layouts that name it,
     after one confirmation that lists the files. Code that names the key is listed in Problems and
     never edited (as F-070 does for scene IDs). One undo step for the tables; the layouts are saved
     with the tables.
   - **B:** tables only; the layouts and code are listed in Problems for the user to fix.
6. **Demo:**
   - **A (recommended):** a small feature demo `demos/demo-strings` (made with `newGame`):
     - tables `en` (default), `de` and `fr`; `fr` misses one key on purpose, so the editor's check
       and the runtime fallback to English can both be seen;
     - a screen of texts drawn with `strings.get` and `strings.format` (a coin counter `{0}`);
     - `L` cycles the language (saved as `ui.language`), `Space` adds a coin;
     - `font.ui`, a FreeType font whose `characters` cover the three languages.
     Existing demos are not changed; `demo-ui-layout` stays as it is.
   - **B:** no demo; use `demo-ui-layout` (en, de; edits never saved).

## Scope
- **`StringTables`** (pure, no GL):
  - loads every manifest entry whose ID starts with `strings.` from `AssetIndex`, in manifest order;
  - keeps, per table, its file, `version`, `language`, the key order and the text of each key, and the
    file's line endings;
  - keys are the union over all tables: the default language's order first, then keys that only other
    languages have, in their order;
  - edits return a new `StringTables` (the undo history keeps old ones): set text, add key (to every
    table, empty text), rename key, remove key, add language;
  - a table that does not parse, or that `Strings` would reject, opens read-only with the reason;
    the others stay editable.
- **Writing:** the same shape as now (`version`, `language`, `strings`), two-space indent, keys in
  their order with new keys at the end, UTF-8 without `\u` escapes for non-ASCII, the file's own line
  endings, written atomically per changed file. A file that did not change is not written.
- **Checks** (`StringCheck`, shown in the tab and in Problems):
  - **missing** (warning): a key without text, or absent, in a language;
  - **only in other languages** (warning): a key the default language lacks;
  - **placeholders** (warning): the set of `{n}` in a translation differs from the default text's
    (`{{` is not a placeholder);
  - **font** (warning): a character in a text that no font of the game can draw. Font sets: a FreeType
    entry's `characters`, or libGDX's default set when absent; a `.fnt` file's `char id=` lines. A game
    with several fonts warns only for characters none of them has. Unknown font types are skipped;
  - **unused** (info): per decision 3;
  - **unknown key** (warning): a UI layout names a key that no table has.
- **Add Language:** a code (`[a-z]{2,3}` with an optional `-` and region, as in `pt-BR`), and whether
  to start empty or copy the default language's texts. Creates `strings/<code>.json` (in the folder of
  the existing tables), then runs Update Manifest (F-028).
- **CSV export and import** for translators:
  - export: `key,<lang>,<lang>,...`, default language first, RFC 4180 quoting, UTF-8 with a byte
    order mark (so spreadsheet tools read it as UTF-8), CRLF rows;
  - import: accepts with or without the byte order mark, quoted fields with commas, quotes and line
    breaks. A bad file is refused with the line number. Columns are matched by language code (unknown
    columns are listed and ignored); rows by key (unknown keys become "add key");
  - a diff window lists each change (key, language, old, new) with a tick box, all ticked; **Apply**
    makes one undo step. Empty cells are ignored unless "Empty cells clear the text" is ticked.
- **Filter:** text (key or any language's text), and **Problems only**.
- **Built-in demos:** edits are allowed and never saved (the F-045 amendment); Add Language is off.
  Export works.
- **Saving:** `Ctrl+S` while the tab has focus; unsaved tables are in the exit guard. A running game
  reloads changed tables (F-025 re-reads them when the asset generation changes).

## Non-goals
- No machine translation and no external service calls.
- No plural or gender rules (F-025 has none).
- No Ink story editing and no Ink checks.
- No reading of TTF files for glyph coverage (only the declared or default character sets).
- No edits to game code.

## User-facing behaviour
- **Missing translations:** opening `demo-strings` shows the tab with `en`, `de`, `fr`. The `fr` cell
  of `menu.coins` is red, and Problems says *fr: no text for menu.coins*. Typing a text clears it.
- **Placeholders:** changing the `de` text of `menu.coins` to "Münzen" (without `{0}`) shows *de:
  menu.coins has no {0} (en has {0})*.
- **A font gap:** with `font.ui` built from `characters` that lack "ç", the `fr` text "Reçu" shows
  *fr: "ç" is not in any font of the game (font.ui)*.
- **Translators:** Export CSV, edit in a spreadsheet, Import CSV. The diff lists 12 changes; untick
  one, Apply, Save.
- **Rename:** renaming `title.play` in `demo-ui-layout` lists `ui/title.ui.json` and renames it there
  too (not saved, as it is a demo).

## API sketch
```java
package dev.ember2d.editor.strings;

/** A game's string tables (F-025), immutable; edits return a new instance. */
public final class StringTables {
    public static StringTables load(AssetIndex assets, Path assetsDir);
    public List<String> languages();                     // manifest order
    public List<String> keys();                          // default language's order first
    public String text(String language, String key);    // null when absent
    public String problem(String language);              // why a table is read-only, or null
    public StringTables set(String language, String key, String text);
    public StringTables addKey(String key);
    public StringTables renameKey(String from, String to);
    public StringTables removeKey(String key);
    public StringTables addLanguage(String code, String copyFrom /* or null */);
    public Map<Path, String> changedFiles(StringTables saved);   // file -> new content
}

public record StringCheck(Kind kind, Severity severity, String key, String language, String message) {
    public enum Kind { MISSING, ONLY_IN_OTHERS, PLACEHOLDERS, FONT, UNUSED, UNKNOWN_KEY }
}

public final class StringChecks {
    public static List<StringCheck> check(StringTables tables, String defaultLanguage, KeyUses uses,
            FontCoverage fonts);
    static Set<Integer> placeholders(String text);       // {0} {1}; {{ is not one
}

/** Where keys are used: UI layouts, code and data literals (F-064 search). */
public record KeyUses(Map<String, List<Use>> byKey, Set<String> layoutKeys) { ... }

/** The characters the game's fonts can draw. */
public final class FontCoverage {
    public static FontCoverage of(AssetIndex assets, Path assetsDir);
    public String missing(String text);                  // characters no font has, or ""
}

public final class DefaultLanguage {                     // decision 2A
    public static Found find(Path gameRoot);             // record Found(String code, String source)
}

public final class CsvExchange {
    public static String export(StringTables tables, String defaultLanguage);
    public static Diff read(StringTables tables, String csv, boolean emptyClears);   // throws CsvException(line)
    public static StringTables apply(StringTables tables, List<Change> chosen);
    public record Change(String key, String language, String oldText, String newText) { }
    public record Diff(List<Change> changes, List<String> unknownColumns) { }
}

public final class StringsTab { ... }                     // ImGui, one per game
```

## Data model
F-025's tables, unchanged. The workspace file gains, per game, an optional `defaultLanguage`
override (decision 2A only when the code search fails; 2B always).

## Dependencies
None new. The CSV reader and writer are small and written in the editor. No module rule changes:
`dev.ember2d.editor.strings` uses `assets`, `uilayout` (key uses), `audio`'s literal search (moved to
a shared helper if needed) and `io`.

## Lifecycle/resource ownership
Tables live while the tab is open; the tab is closed with its game. No GL resources. Unsaved tables
go through the exit guard and the close-tab prompt.

## Error handling
- A table that does not parse or that `Strings` would reject: read-only, with the reason; the others
  stay editable; Problems lists it.
- CSV import: wrong encoding, an unclosed quote or a row with more fields than the header is refused
  with its line number; nothing changes.
- Add Language for a code that exists, or a file that exists: refused with the reason.
- A save that fails leaves the old file in place (atomic write) and reports the error.

## Performance considerations
Tables of a few thousand keys stay interactive: the grid draws only visible rows (ImGui list
clipper), checks run after an edit on the changed key only and in full on load and save, and the
code search runs on open and on save (as F-064).

## Worked example
1. Open `demo-strings` and the Strings tab. Problems shows the `fr` gap.
2. Type the `fr` text; the warning goes.
3. Export CSV, change two cells in a spreadsheet, Import; Apply.
4. Press Play, press `L` to switch to French: the new texts show (demo edits are played from the
   temporary copy, F-047).

## Acceptance criteria
- Every `strings.*` table in the repository loads and, unchanged, writes back byte for byte.
- Each check is correct on the cases listed (including `{{`, a key only in `fr`, a font gap).
- CSV export then import with no change gives an empty diff; quoting, commas, quotes, line breaks,
  the byte order mark and non-ASCII text round-trip.
- Add Language creates a table that `Strings` accepts, and Update Manifest gives it `strings.<code>`.
- Rename Key (5A) changes the tables and the layouts, and is undone in one step.
- Demos: edits are never saved; Add Language is off.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass. With 6A, the
  new demo builds on desktop and Android.

## Tests
- `StringTablesTest`: load and byte-exact write-back of every table in the repo; edits; key order;
  line endings; a bad table read-only.
- `StringChecksTest`: each kind; placeholders with `{{`; default language from code (2A).
- `CsvExchangeTest`: export, import, diff, quoting, multiline values, byte order mark, bad files with
  line numbers, unknown columns and keys, "empty cells clear".
- `FontCoverageTest`: FreeType `characters`, the default set, a `.fnt` file.
- A screenshot run (`EditorMain --strings --game demo-strings`) that opens the tab, for a picture.
- Manual (not run by Claude): the worked example, and a CSV round trip through a real spreadsheet
  tool.

## Risks/open questions
- **Default language from code (2A):** a launcher that computes the code (from a constant in another
  class) is not found; the tab then says "EngineConfig default (en)" and the override is needed.
- **Unused keys:** keys built in code are reported as unused (info only).
- **Font check:** it trusts the declared character set; a TTF that lacks a glyph in that set is not
  detected.
- **Spreadsheet tools** may drop the byte order mark or change line endings; import accepts both.
