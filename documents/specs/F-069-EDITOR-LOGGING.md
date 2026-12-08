# F-069 — Editor Logging

- Status: Implemented (approved 2026-12-08, options 1A, 2A, 3A, 4A; I-1312 done 2026-12-08)
- Phase: 7 (editor Phase B shell)
- Module / package: `tools/editor` — new `dev.ember2d.editor.log`; `EditorMain`, `app`, `project`
  (task runner), `play`
- Depends on: ADR-027, F-041, F-047 (Play), F-051 (editor–game link); `ember-core` `Log`/`LogConfig`
  and `ember-desktop` `FileLogSink`/`CrashLog` (existing, unchanged)
- Tasks: I-1312 (developer request 2026-12-08)

## Change request
- **Motivation:** The editor writes no log file. When it closed after an error (the Sprite
  `params` crash, 2026-12-08) nothing was left to show what happened. Problems and Task Output show
  only the current state and are lost on exit.
- **Requirement change:**
  1. Every editor session writes a log file under `~/.ember2d/editor/logs/`, kept for the last
     sessions (decision 1).
  2. The log records what the editor did and what went wrong: session start (versions, OS, Java,
     GPU), projects and games opened, saves and file changes, Gradle tasks, Play, the game link,
     problems as they appear, and every caught or uncaught error with its stack trace.
  3. An error while drawing a frame no longer closes the editor: it is logged, a dialog says what
     happened, and the editor keeps running when it can (decision 2).
  4. Help › Open Log Folder and Help › Copy Log Path; Help › Verbose Logging for debug detail.
- **Affected specifications:** F-041/F-044 (Help menu), F-047 (task and game output).
- **Impacted data and APIs:** editor only. New files under `~/.ember2d/editor/logs/`. Uses the
  existing public `Log`, `LogConfig`, `FileLogSink` and `CrashLog`; no runtime change.
- **Risks:** logs hold local paths and project names; they stay on the developer's machine and are
  never sent anywhere.
- **Rollout:** editor only; on by default.

## Goal
After anything unexpected, the developer (or anyone helping) can open one file and see what the
editor was doing and the full error.

## Scope
### Files (decision 1)
- `~/.ember2d/editor/logs/editor.log` for the running session.
- At start, the previous `editor.log` is renamed `editor-<yyyyMMdd-HHmmss>.log`; the 10 newest old
  logs are kept, older ones deleted.
- A session file stops taking `DEBUG` and `INFO` lines past 20 MB (one line says so); `WARN` and
  `ERROR` are always written.
- Written through `ember-desktop`'s `FileLogSink` (timestamped, flushed every line, safe after a
  crash) attached with `LogConfig.addSink`. The console keeps getting lines as today.

### What is logged
Categories `editor`, `editor.project`, `editor.scene`, `editor.prefab`, `editor.map`,
`editor.animation`, `editor.assets`, `editor.task`, `editor.play`, `editor.link`, `editor.ui`.

| When | Level | Line |
| --- | --- | --- |
| Start | INFO | Editor version, Java, OS, screen size and scale, GL vendor/renderer/version, log path |
| Exit | INFO | Clean exit, or exit with unsaved changes discarded (which documents) |
| Repository opened, game opened/closed | INFO | Paths and game name |
| A document saved, created, renamed, deleted, imported (scene, prefab, map, tileset, table, clips/asm, asset rename) | INFO | File and action |
| Gradle task start / end | INFO | Command line; exit code and duration |
| Gradle task failed | WARN | Exit code and the last 40 lines of its output (decision 3) |
| Play start / stop, link connected / lost | INFO | Game, port; the game's own dev log path |
| A new line in Problems | WARN | The line, once, when it appears (repeats are not logged until it has gone away) |
| A caught error at the main funnels (file reads and writes, task start, link, previews, panels) | ERROR or WARN | Message and stack trace |
| An uncaught error | ERROR | Stack trace, the panel being drawn, and the open documents' dirty state |
| Verbose only | DEBUG | Panel focus changes, index rebuild times, link messages |

- Existing `catch` blocks that turn an exception into a Problems string keep doing so; the main
  funnels also log the exception with its stack (decision 4). The rest are covered by the Problems
  line logged when it appears.
- Gradle output is not copied in full: Task Output and the game's own `logs/<game>-dev.log` keep
  that (decision 3).

### Errors while drawing (decision 2)
- `render()` runs the frame inside a guard. On an exception:
  1. the error and stack trace are logged with the panel name (each panel's draw call records which
     panel is current);
  2. ImGui 1.92's error recovery (`ConfigErrorRecovery` on, asserts off) closes the half-drawn
     windows and the frame is finished;
  3. a modal **"Something went wrong in <panel>"** shows the message with **Copy Details**,
     **Open Log Folder**, **Keep Working** and **Save All and Exit**;
  4. the same error in the same panel repeats at most once per second in the log, and the panel is
     then skipped (shown as "This panel hit an error; see the log") until **Keep Working** is
     pressed again or the game is reopened.
- An error outside drawing (startup, GL, the window) still ends the editor, after the stack trace is
  logged and `CrashLog` writes a crash file into the same folder.

### Help menu
- **Open Log Folder** (opens it in the file manager), **Copy Log Path**.
- **Verbose Logging** (checkbox): DEBUG for `editor.*`, saved in `workspace.json`; also on with
  `-Dember.editor.debug=true`.

## Non-goals
- A log viewer panel inside the editor (Task Output and Problems stay; the file opens in any editor).
- Sending logs or crash reports anywhere.
- Changing the game runtime's logging or the in-game devtools.
- Logging every field edit or undo step.

## User-facing behaviour
- After a session, `~/.ember2d/editor/logs/editor.log` starts with a header and lists the session's
  actions; the previous session is in `editor-20261208-153012.log`.
- With the Sprite crash of 2026-12-08: the Inspector shows "This panel hit an error", a dialog
  names the Inspector and the `NullPointerException`; the log has the stack trace; unsaved work is
  still there and can be saved.
- A failing `assetManifest` run: the log has the command, exit code 1 and its last 40 output lines.

## API sketch
```java
// dev.ember2d.editor.log
public final class EditorLog {
    /** Rotates old logs, opens editor.log, attaches it to LogConfig, writes the session header. */
    public static EditorLog start(Path logDir, SessionInfo info, boolean verbose);
    public Path file();
    public void setVerbose(boolean verbose);
    public void close();
    static List<Path> rotate(Path logDir, Clock clock, int keep) throws IOException;   // tested
}
public record SessionInfo(String editorVersion, String java, String os, String screen, String gl) { }

/** Logs each Problems line once when it appears. */
final class ProblemLog { void update(List<String> current); }

/** The per-frame guard and the error dialog. */
public final class FrameGuard {
    public void panel(String name, Runnable draw);           // records the current panel; skips a failed one
    public boolean run(Runnable frame);                      // false when the frame threw
    public void drawDialog(Actions actions);
}
/** Caps a session file: drops DEBUG/INFO past the limit. */
final class CappedSink implements LogSink { }
```
Call sites use `Log.get("editor.task").info(...)` as the runtime does.

## Data model
- Log lines are `FileLogSink`'s format: `yyyy-MM-dd HH:mm:ss.SSS LEVEL category: message`, then the
  stack trace.
- `workspace.json` `ui` block (F-068) gains `"verboseLog": false`, optional.

## Dependencies
None new: `ember-core` `Log`, `LogConfig`, `LogSink`; `ember-desktop` `FileLogSink`, `CrashLog`.

## Lifecycle/resource ownership
- `EditorMain` starts `EditorLog` before the application is created (so startup errors are logged)
  and closes it after the application exits.
- The file sink is removed from `LogConfig` on close.

## Error handling
| Case | Result |
| --- | --- |
| The log folder cannot be created or written | The editor runs without a file log; a Problems line and a console message say why |
| Rotation fails for one old file | It is left; logging continues |
| The error dialog itself throws | The frame guard logs it and stops showing the dialog; the editor keeps running |
| An error repeats every frame | Logged at most once a second; the panel is skipped |

## Performance considerations
- One buffered write and flush per logged line; nothing is logged per frame except in Verbose.
- Problems diff: a set comparison per frame over a few dozen strings.

## Worked example
1. Start the editor, open a generated game, edit and save a prefab, run Tasks › Update Manifest,
   Play, Stop, exit.
2. Open `~/.ember2d/editor/logs/editor.log`: the header, the repository and game, the prefab save,
   the task's command, exit code and duration, Play start and stop with the game's dev log path,
   and a clean exit.
3. In a test build, make the Inspector throw: the dialog appears, the log has the stack trace and
   "panel: Inspector", the editor keeps running.

## Acceptance criteria
- Each row of the "What is logged" table appears in the log in an automated run.
- An exception thrown while drawing a panel is logged with its stack trace and the editor keeps
  running (tested headless).
- Rotation keeps the 10 newest old logs; the cap drops INFO/DEBUG past the limit but keeps errors.
- No log file is written outside `~/.ember2d/editor/logs/` (tests use a temporary folder).
- `tools/editor` tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `EditorLogTest`: rotation (names, keep 10, a locked file left), header content, verbose switch,
  close detaches the sink.
- `CappedSinkTest`: DEBUG/INFO dropped past the limit with one note; WARN/ERROR kept.
- `ProblemLogTest`: a line is logged once while present and again after it went away and came back.
- `FrameGuardTest` (headless ImGui context): a panel that throws after `begin` without `end` — the
  frame recovers, the error is logged with the panel name, the next frame draws, the failed panel
  is skipped until reset; a repeated error is rate-limited.
- `GradleTaskRunnerTest`: start and end lines; on failure the last 40 lines.
- **Manual (not run, listed in the report):** Help › Open Log Folder on the developer's desktop.

## Risks/open questions
1. **Where and how many.**
   - Option A (**recommended**): `~/.ember2d/editor/logs/`, beside `workspace.json`; one file per
     session; keep 10 old sessions; 20 MB cap per session.
   - Option B: one growing file with size rotation (`editor.log`, `editor.1.log` … 5 × 10 MB).
2. **Keep running after a drawing error.**
   - Option A (**recommended**): the frame guard with ImGui error recovery, the dialog and panel
     skipping, so unsaved work can be saved.
   - Option B: log the error and the crash file, then close as today.
3. **Gradle output in the log.**
   - Option A (**recommended**): command, exit code and duration always; the last 40 output lines
     when a task fails.
   - Option B: copy all task output into the log (large; the game's dev log already has it).
4. **Exceptions in existing catch blocks.**
   - Option A (**recommended**): add stack-trace logging at the main funnels (file I/O in the
     stores, task start, link, previews, panel draw) and log every new Problems line; leave the
     other ~200 catch sites as they are.
   - Option B: add a log call to every catch site (a large mechanical change across the editor).

## Implementation notes (2026-12-08)
- **Log files (1A):** `log.EditorLog.start` rotates `editor.log` to `editor-<yyyyMMdd-HHmmss>.log` using
  the file's modified time, adding `-2`, `-3` … within the same second. It keeps the 10 newest, opens
  `FileLogSink`, and wraps it in `CappedSink`, which drops INFO and DEBUG after 20 MB with one WARN
  note. If a rename or delete fails, the editor appends to the old file and logs a note. `EditorMain`
  starts the log before the window and closes it after. If it cannot open, the editor runs without
  it and shows a Problems line.
- **Frame guard (2A):** `log.FrameGuard.run(frame)` wraps the frame and `panel(name, draw)` each part:
  updates, menu bar, toolbar, dock space, each panel, status bar, dialogs. An error logs once a second
  per panel and error, with its stack trace. It ends that frame's drawing early, which is safer than
  carrying on inside a broken window. ImGui's error recovery (`ConfigErrorRecovery`, asserts off)
  closes what was left open when the frame ends. The panel is then skipped until Keep Working.
  `FrameGuardTest` checks this in a real ImGui context with a panel that throws inside `begin`
  plus `beginChild`.
- **What is logged:**
  - project and game open;
  - scene, map, autotile, animation and prefab saves and their failures;
  - map, table and animation opens;
  - asset rename, import and their failures;
  - game creation;
  - each Gradle task: start, plus a DEBUG line with the full command;
  - each task's end, with time and exit code, and the last 40 lines on failure
    (`GradleTaskRunner.endMessage`);
  - Play and Stop;
  - link notes, game linked and link closed;
  - theme and scale changes;
  - each new Problems line once (`log.ProblemLog`);
  - every caught error that sets a Problems message from an exception, with its stack trace.

  Edit validation messages go to the log only through `ProblemLog`, without a stack trace.
- **Help menu (3A):** Open Log Folder (shows `editor.log` in the file manager), Copy Log Path, and
  Verbose Logging (DEBUG for `editor.*`, saved as `ui.verboseLog`; `-Dember.editor.debug=true` turns
  it on for one run).
- **Outside drawing (4A):** an error that leaves `Lwjgl3Application` is logged. `CrashLog.write`
  then writes `crash-<time>.log` into the logs folder, and the error is rethrown.
- **Session header:** editor version (the jar's, else `dev`), Java, OS and the log path at start;
  screen (size, refresh, density) and GL (version, renderer, vendor) once the window exists.
