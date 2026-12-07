# F-051 — Editor–Game Link: Pause, Step, Time Scale and Live Inspection

- Status: Ready (approved 2026-12-07; I-1346)
- Phase: 7
- Module / package: `ember-devtools` (link server, dev builds only), `tools/editor` (link client)
- Depends on: ADR-027, F-002 (time), F-003 (ECS), F-018 (dev tools), F-047 (Play from editor)
- Tasks: I-1346 (seventh Phase C slice)

## Change request
- **Motivation:** The Phase C plan asks for "play/pause/step/stop" and to "make runtime edits
  visibly temporary unless the editor offers an explicit apply action". F-047 can only start and
  stop the game, and pausing needs the game window's F1 tools.
- **Requirement change:**
  1. When the editor starts a game (F-047), the game's dev tools open a **local link** to the
     editor.
  2. Over the link the editor offers **Pause/Resume, Step one frame and Time scale**, beside
     Play/Stop.
  3. A **Live** tab in the World panel lists the running game's entities. The Inspector shows the
     selected live entity's components, refreshed while the game runs.
  4. Live values are **read-only** in this task. Each live component has an "Apply to scene"
     action. It copies the values into the matching scene entity, when one exists, as a normal
     undoable edit. So live changes are never saved silently.
- **Affected specifications:**
  - F-018: the dev tools gain an optional link server.
  - F-047: the play toolbar gains pause, step and scale.
  - F-044: World panel tabs.
- **Impacted data and APIs:**
  - A new local protocol (see Data model).
  - No ember-core API change. The server uses the existing `Time` controls (`setPaused`, `step`,
    `setTimeScale`) and `World` queries.
  - No change to release or Android builds: `ember-devtools` is not in them.
- **Risks:** an open port on the developer's machine. It is mitigated by binding to loopback only
  and requiring a random token.
- **Tests:** `LinkProtocolTest` (both ends), `LinkServerTest` (devtools, against a headless world),
  `LiveSessionTest` (editor), and a manual smoke test.
- **Rollout:** dev builds only. No game or demo files change, because every dev launcher already
  wraps the game with `DevTools.wrap`.

## Goal
Control and observe the running game from the editor without switching windows, and turn a value
found while playing into a scene edit on purpose.

## Scope
- **Starting the link:**
  - Before Play, the editor opens a `ServerSocket` on `127.0.0.1` with port 0. It is the
    listener, so the game connects back to it.
  - It passes `EMBER_EDITOR_LINK=<port>:<token>` in the environment of the Gradle task. Gradle
    hands the environment to the `run` JavaExec, so no build file needs a change.
  - `DevTools.wrap` reads that variable. When it is present, it starts a daemon thread that
    connects and says hello with the token.
  - Without the variable, nothing starts, exactly as today.
- **Protocol:** one JSON object per line, UTF-8, read and written with libGDX `Json`. Every message
  has `type` and, for requests, `id`. See Data model.
- **Threading:**
  - In the game, the link thread only queues commands.
  - The game applies them on the render thread at the start of the next frame, through the dev
    tools' existing per-frame hook. It answers snapshots built on that thread.
  - In the editor, a reader thread queues messages, and `EditorApplication.render` drains them.
- **Commands:**
  - `pause`, `resume`, `step` (one fixed frame while paused) and `timeScale(value)`;
  - `entities` (id, name, tags, component type names);
  - `inspect(entity)`: component field values as JSON, through the same field access the F1
    Inspector uses (`FieldAccess`);
  - `subscribe(entity, hz)` for live refresh, at most 10 Hz.
- **Editor UI:**
  - Play toolbar: Pause/Resume (`F6`), Step (`F7`) and a Time scale slider (0.1–4×). They are
    enabled only while the link is connected.
  - World panel: tabs **Scene** (the document, as today) and **Live** (the running entities, with
    a filter).
  - The Inspector shows a live entity with a "LIVE — not saved" banner and read-only typed fields
    (F-049 widgets, disabled).
  - **Apply to scene:**
    - A live entity is matched to a scene entity by its name. F-045 sets world names from the
      scene file.
    - The component's live values are written through `applyEdit(…, "Apply Live <Type>", null)`
      as one undo step.
    - It is disabled when there is no match or the scene is read-only.
  - Status bar: "Linked · paused" or "Linked · running ×1.0".
- **Closing:** Stop, game exit or editor exit close the socket. A lost link shows "Link lost" and
  disables the controls; the game keeps running.

## Non-goals
- No live editing of component values from the editor in this task. The F1 Inspector still does
  that in the game window. A follow-up can add it once this protocol is proven.
- No remote or network debugging. Loopback only, and one editor per game.
- No system list here (F-052 adds it over the same link).
- No Android device link.

## User-facing behaviour
- **F5 on a generated game:** the status bar says "Linked · running ×1.0". **F6** freezes the
  game. **F7** advances one frame. The slider at 0.5× runs it in slow motion.
- **Live tab:** clicking Player shows Transform values ticking as the player moves. Pausing stops
  them.
- **Applying a value:** pause where the player stands, select the Live Player, then on Transform
  click "Apply to scene". The scene's Player position changes, the scene becomes Unsaved, and
  `Ctrl+Z` takes it back.
- **A built-in demo:** pause, step and live view work. Apply is disabled.

## API sketch
```java
// ember-devtools, dev.ember2d.devtools.internal (not public API)
final class EditorLink implements Disposable {
    static EditorLink startFromEnvironment(DevState state);   // null when EMBER_EDITOR_LINK is absent
    void applyPending();                                       // render thread, once per frame
    void dispose();
}

// tools/editor (package-private)
final class GameLink implements Closeable {
    static GameLink listen() throws IOException;        // loopback ServerSocket, random token
    String environmentValue();                          // "<port>:<token>"
    boolean connected();
    void pause(); void resume(); void step(); void timeScale(float scale);
    void requestEntities(); void inspect(int entity); void subscribe(int entity, int hz);
    List<LinkMessage> drain();                          // called on the render thread
    void close();
}
record LinkMessage(String type, int id, JsonValue body) { }
final class LinkProtocol {                              // shared encoding rules, tested on both ends
    static String encode(String type, int id, Map<String, Object> fields);
    static LinkMessage decode(String line);             // rejects unknown types and over-long lines
}
```
`LinkProtocol` is written twice, once in `ember-devtools` and once in `tools/editor`, because the
editor must not depend on `ember-devtools` internals and vice versa. Both copies are tested against
the same sample lines. A shared tools-only module is the alternative (see Risks).

## Data model
Lines, for example:
```json
{"type":"hello","token":"3f9c…","protocol":1,"game":"My Game"}
{"type":"pause","id":4}
{"type":"ok","id":4,"paused":true,"timeScale":1.0}
{"type":"entities","id":5}
{"type":"entities","id":5,"list":[{"entity":12,"name":"Player","tags":["player"],"components":["Transform","Sprite"]}]}
{"type":"inspect","id":6,"entity":12}
{"type":"components","id":6,"entity":12,"values":{"Transform":{"x":3.5,"y":2,"rotation":0}}}
```
- `protocol` is 1. A hello with a wrong token or protocol closes the socket.
- Lines longer than 1 MiB are rejected.

## Dependencies
None new: `java.net` sockets and libGDX `Json`. Plain sockets are allowed on desktop dev builds,
and `ember-devtools` is not part of Android builds.

## Lifecycle/resource ownership
- The editor's `GameLink` lives from Play to Stop. The game's `EditorLink` lives from game start to
  dispose.
- Both use daemon threads, and close the socket and stop the thread on dispose, so neither can
  keep its process alive.

## Error handling
- A malformed line is logged in Task Output and dropped; the link stays open.
- A refused or failed connection: the game logs one warning and runs normally. The editor shows
  "Link not connected" and keeps Stop working through the Gradle task.
- `inspect` of a dead entity answers `{"type":"error","reason":"entity 12 is gone"}`.

## Performance considerations
- The game does work only for commands it receives, plus at most one snapshot per subscription
  every 100 ms.
- Snapshots are built from the same field reads the F1 Inspector uses. They are not built in
  release builds, which have no dev tools.

## Worked example
1. Open a generated game with a player prefab placed in the scene. Press F5.
2. When "Linked" shows, press F6, then F7 three times. The game moves three frames.
3. In World › Live select Player. Its Transform shows the current position.
4. Click "Apply to scene" on Transform. The scene Player's position takes the live value, and
   Undo is available.
5. Press Shift+F5. The link closes and the Live tab empties.

## Acceptance criteria
- The link starts only when the editor runs the game, connects on loopback, and is refused
  without the right token.
- Pause, resume, step and time scale act on the running game within one frame.
- The Live tab and Inspector show running values, and refresh while unpaused.
- Apply to scene is one undo step and works only on matched, writable scenes.
- Stopping or closing either side leaves no thread or process behind.
- Games run unchanged when not started from the editor.
- The ember-devtools and editor test suites, `verifyModuleDependencies`, the game release
  classpath check and `:ember-android:assembleRelease` pass.

## Tests
- `LinkProtocolTest` (both modules, same sample lines): encode/decode, unknown type rejected,
  over-long line rejected.
- `LinkServerTest` (devtools, headless):
  - commands queue until `applyPending`;
  - pause, step and scale reach `Time`;
  - entities and inspect answer from a test `World`;
  - a wrong token closes the connection.
- `LiveSessionTest` (editor): message handling, matching a live entity to a scene entity by name,
  and the Apply edit.
- Manual: the worked example, plus closing the game window while linked, and File › Exit while
  linked.

## Risks/open questions
- **Two copies of the protocol code**, or a new tools-only module `tools/editor-link-protocol` used
  by both `ember-devtools` (dev configuration) and `tools/editor`? Recommendation: two small copies
  now, because `ember-devtools` should not gain a project dependency only for this.
- **Matching by name** fails for unnamed or duplicate-named entities. Apply is then disabled, with
  a reason shown.
- **Live editing** from the editor is a natural follow-up. It would need a "temporary" marker per
  field and a revert. It is not part of this spec.
