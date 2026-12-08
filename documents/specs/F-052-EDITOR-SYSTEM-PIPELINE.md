# F-052 — System Pipeline Panel (Read-only System Metadata)

- Status: Implemented (approved 2026-12-07; I-1335 done 2026-12-08)
- Phase: 7
- Module / package: `ember-core` (`ember.ecs`, read-only accessors), `ember-devtools` (link
  command), `tools/editor`
- Depends on: ADR-027, F-003 (ECS phases and order), F-051 (editor–game link)
- Tasks: I-1335 (deferred Phase C item; needs F-051)

## Change request
- **Motivation:**
  - The editor plan (Phase A item 5) asks how "the ECS pipeline panel obtains phase/order/family
    information without introducing runtime overhead or unsupported system-order mutation".
    I-1335 was deferred until such a metadata contract exists.
  - Today `World` keeps systems in private per-phase lists, and nothing outside it can list them.
- **Requirement change:**
  1. `World` offers a **read-only list of its systems** in run order. `Family` offers its
     **required and excluded component types**.
  2. Over the F-051 link, the running game answers a **`systems` request**: for each system its
     phase, its position within the phase, its class name, its family, `enabled`,
     `runsWhenPaused()` and the current family size. It also gives the per-phase time from the
     existing `World.phaseNanos`.
  3. The editor shows a **System Pipeline** panel: phases as sections, systems in order.
     - It is read-only, apart from an optional temporary enable/disable (see open questions).
- **Affected specifications:** F-003 (two read-only accessors), F-051 (one new message), F-044
  (new panel in the View menu).
- **Impacted data and APIs:** new public methods `World.systems(List<EntitySystem> out)`,
  `Family.required(List<Class<?>> out)` and `Family.excluded(List<Class<?>> out)`. Nothing
  changes the order or registration of systems.
- **Risks:** class names of game systems shown in a tool. They are shown only, never serialized
  or loaded by reflection.
- **Tests:** `WorldSystemsTest` and `FamilyTypesTest` (ember-core), a devtools link test for
  `systems`, `SystemPipelineModelTest` (editor), and a manual run.
- **Rollout:** the accessors exist in all builds (read-only, no allocation unless called). The
  panel works only while a game is linked.

## Goal
See which systems a running scene has, in which phase and order they run, what each one
processes, and how long each phase takes, without reading the code.

## Scope
- **ember-core:**
  - `World.systems(out)` adds every registered system to `out`, phase by phase in `Phase` order,
    and by registration order within a phase. This is the exact run order of `runPhase`.
  - `Family.required(out)` and `Family.excluded(out)` add the component classes. Both are
    documented as read-only views for tools.
- **ember-devtools link (F-051):**
  - New message `systems`. The reply has, per phase, the time in milliseconds and the system list.
  - Each system has: `class` (simple name), `phase`, `index`, `enabled`, `runsWhenPaused`,
    `required` and `excluded` (simple component names, using registry names where the registry
    knows the type) and `entities` (family size).
- **Editor:**
  - **System Pipeline panel:** View › System Pipeline, docked beside the Inspector by default.
  - **When it updates:** refreshed on demand (a Refresh button) and once a second while the panel
    is open and the game runs.
  - **Display:** sections per phase in `Phase` order, each with the phase's time. Each row shows
    the index, class name, the family as "Transform, Sprite − Hidden", the entity count and
    paused/disabled badges.
  - **When not linked:** "Run the game (F5) to see its systems". The panel does not guess
    systems from code.
  - Selecting a row shows the full class name with a "Copy" button.

## Non-goals
- No reordering, adding or removing of systems. The plan forbids "unsupported system-order
  mutation".
- No per-system timing. Only the existing per-phase timing (see open questions).
- No static analysis of game code when the game is not running.
- No change to how scenes register systems.

## User-facing behaviour
- **Platformer demo running from the editor:** the panel shows INPUT (PlayerInputSystem…), FIXED
  (physics and movement systems, in order), UPDATE (animation, camera…), and so on. Each phase
  shows its time, for example "FIXED 0.41 ms".
- **Pausing the game:** systems that do not run when paused show a "paused" badge. Those with
  `runsWhenPaused()` do not.
- **A scene change** in the game: the list changes on the next refresh.

## API sketch
```java
// ember-core, dev.ember2d.ecs
public final class World {
    /** Adds this world's systems to {@code out} in run order (phase, then registration). Read-only view for tools. */
    public void systems(List<EntitySystem> out);
}
public final class Family {
    /** Adds the component types an entity must have. */
    public void required(List<Class<?>> out);
    /** Adds the component types an entity must not have. */
    public void excluded(List<Class<?>> out);
}

// tools/editor (package-private)
record SystemRow(String phase, int index, String className, String simpleName, List<String> required,
                 List<String> excluded, int entities, boolean enabled, boolean runsWhenPaused) { }
record PhaseRow(String phase, double millis, List<SystemRow> systems) { }
final class SystemPipelineModel {
    static List<PhaseRow> fromLink(JsonValue systemsReply);     // validates and sorts
}
final class SystemPipelinePanel { void draw(SystemPipelineModel model, boolean linked); }
```

## Data model
Link reply (F-051 line format):
```json
{"type":"systems","id":9,"phases":[
  {"phase":"FIXED","millis":0.41,"systems":[
    {"class":"com.example.mygame.MoveSystem","index":0,"enabled":true,"runsWhenPaused":false,
     "required":["Transform","Actor"],"excluded":[],"entities":3}
  ]}
]}
```
No files are written.

## Dependencies
None new.

## Lifecycle/resource ownership
- The model is rebuilt from each reply.
- The game allocates the reply only when asked.

## Error handling
- No link: the panel shows the hint above.
- A malformed reply: the panel keeps the last good model and shows the error.
- A dead world (scene switching): the game answers with an empty list for that frame.

## Performance considerations
- `World.systems` and `Family.required`/`excluded` copy into a caller-supplied list. They are
  called only by tools, at most once a second, and never per frame in a game.
- There is no extra timing code: per-phase time already exists.

## Worked example
1. Open `demo-platformer` (read-only) and press F5.
2. View › System Pipeline. The phases and systems appear in run order.
3. Press F6 (pause). The "paused" badges appear on systems that stop.
4. Press Shift+F5. The panel returns to "Run the game (F5) to see its systems".

## Acceptance criteria
- `World.systems` returns exactly the order `runPhase` uses, and `Family` returns its types.
  Unit-tested.
- The panel lists every system of the running scene with phase, order, family, count, enabled and
  paused information, and the per-phase times.
- Nothing in the panel changes the game, unless the optional toggle below is approved.
- The ember-core, devtools and editor tests, the architecture tests, `verifyModuleDependencies` and
  `:ember-android:assembleRelease` pass.

## Tests
- `WorldSystemsTest`: systems in several phases are listed in phase then registration order, the
  same order `runPhase` calls them.
- `FamilyTypesTest`: required and excluded types.
- Devtools link test: a `systems` request on a test world gives the expected JSON.
- `SystemPipelineModelTest`: parsing, sorting, and rejecting a malformed reply.
- Manual: the worked example on two demos.

## Risks/open questions
- **Temporary enable/disable toggle:** `EntitySystem.enabled` is a public field already. A toggle
  over the link, marked "temporary, not saved", would help debugging. It is not part of the
  default scope. Approve or reject it.
- **Per-system timing** would need timing code around every system call, even if it only runs in
  dev mode. That is left out unless you want it, in which case it needs a measured overhead check.
- **Offline view** of systems (without running the game) would need loading game classes or
  reading source code. Both are rejected here.

## Implementation notes (2026-12-08)
- **Open questions:** decided on 2026-12-08 as the default scope. There is no enable/disable toggle and no
  per-system timing. The panel is read-only.
- **`class`** in the reply is the full class name, as in the data model example. The editor shows the simple
  name (outer classes dropped) and the full name, with **Copy**, for the selected row. Scope item "class
  (simple name)" is read as "the panel shows the simple name".
- **Extra fields:** the reply also carries `paused` and `timeScale`, like the other F-051 replies, so the
  panel knows when to show *paused* badges.
- **Badges:**
  - *paused* appears only while the game is paused, and only on UPDATE and LATE systems without
    `runsWhenPaused()`. Only those two phases pause.
  - *runs paused* marks UPDATE and LATE systems that keep running.
  - *disabled* marks `enabled == false`; the name is greyed.
- **Between scenes** (no world): the reply has every phase, with no systems and 0 ms.
- **The panel** lives in `dev.ember2d.editor.play`:
  - types `SystemPipelineModel` and `SystemPipelinePanel`;
  - the list is kept by `LiveSession`, and a malformed reply keeps the last good list;
  - `GameLink.requestSystems()` asks for it;
  - View › System Pipeline is off by default and docks with the Inspector on layout reset.
- `LinkProtocol.TYPES` on both ends gains `systems`.
- **Tests:**
  - `WorldSystemsTest` (the listed order equals the order `runPhase` ran them), `FamilyTypesTest`;
  - `LinkServerTest.systemsAreListedPerPhaseInRunOrder` and `betweenScenesEveryPhaseIsEmpty`;
  - `SystemPipelineModelTest` (3 tests).
