# F-041 — Editor Workbench Foundation

- Status: Ready (developer authorized phased editor development on 2026-12-06; this spec covers
  only the foundation slice)
- Phase: 7
- Module / package: `tools/editor` / `dev.ember2d.editor`
- Depends on: ADR-027, F-018, F-027, F-028
- Tasks: S-07, I-1300, I-1310, I-1320

## Goal
Provide a standalone desktop workbench that opens an Ember2D checkout, organizes project
workflows, and launches existing framework tools and development builds. It is the top-level
authoring application, while in-game `ember-devtools`, Tiled, art tools and CLI/Gradle workflows
remain supported and independently usable.

## Scope
- A desktop-only application under `tools/editor`; no dependency from runtime modules, kits,
  Android launchers or packaged game releases.
- Launch in a standalone desktop window with an editor menu, workspace/project browser, task
  output and visible validation/errors.
- Open an existing Ember2D repository by its Gradle root and list supported games/projects.
- Create a repository-linked game through the existing `newGame` workflow. External, standalone
  consumer projects are deferred until Ember2D distribution is decided.
- Remember recent project roots in a versioned per-user workspace file, separate from project
  source and credentials.
- Validate the selected project/root before offering actions.
- Launch existing Gradle workflows (run, tests, asset manifest, clip generation, Tiled type
  generation, desktop packaging and Android builds) and show their actual output and exit status.
- Launch a development game without changing its launcher. Existing in-game devtools remain
  available in that game (F1); stopping or closing the editor must not corrupt project files or
  leave child processes running.
- Follow the editor-first roadmap and ECS UI conventions in `IMPLEMENTATION_PLAN_EDITOR.md`.
  The first foundation task does not add a new ECS model or replace the existing devtools panels.

## Non-goals
- Removing, merging, replacing or making `ember-devtools` dependent on the standalone editor.
- Replacing Tiled, Aseprite, Inky, the libGDX particle editor or existing Gradle/CLI tools.
- Editing scene, prefab, tilemap, animation, material, lighting, particle or UI content in this
  foundation slice; those receive separate tasks/specs.
- Android, iOS or web editor builds.
- Running arbitrary shell commands or interpolating project-controlled strings into a shell
  command.
- Store publishing, signing-key creation/storage, automatic public releases or project dependency
  publication.

## User-facing behaviour
- On launch, show recent workspaces/projects and actions to open a checkout or create a game.
- A selected project shows detected Gradle tasks and platform/build prerequisites. Unsupported
  or missing prerequisites are reported before the task starts.
- Each task has a visible running/success/failure/cancelled state, captured output and exit code.
  Failures are not converted into successful-looking empty results.
- “Run development build” opens the existing game launcher with its normal in-game devtools
  behavior. The editor does not take over F1 or disable any in-game panel.
- Closing the editor requests child-task shutdown and waits for termination; it does not kill
  unrelated processes.

## API sketch
These types are tool-internal; they are not Ember2D runtime `@PublicApi`.

```java
package dev.ember2d.editor;

public final class EditorMain {
    public static void main(String[] args);
}

// Internal tool services; signatures are a starting contract for I-1310.
interface WorkspaceStore {
    WorkspaceState load() throws IOException;
    void save(WorkspaceState state) throws IOException;
}

record WorkspaceState(int schemaVersion, List<RecentProject> recentProjects) {}
record RecentProject(Path root, String displayName) {}

interface ProjectInspector {
    ProjectInspection inspect(Path projectRoot);
}
record ProjectInspection(boolean supported, List<String> problems) {}

interface GradleTaskRunner {
    TaskHandle run(Path projectRoot, List<String> arguments, TaskOutputListener listener);
}

interface TaskOutputListener {
    void onLine(String stream, String line);
}

interface TaskHandle {
    boolean isRunning();
    void cancel();
    int await() throws InterruptedException;
}
```

These signatures are starting contracts for I-1310 and I-1320. The host spike (S-07) must confirm
the libGDX/LWJGL3/ImGui startup and disposal path before the implementation selects concrete
internal UI classes. It must not change the in-game `DevTools` wrapper or its input-routing behavior.

## Data model
- Per-user workspace state is versioned JSON containing only a list of recent project roots and
  optional presentation names. It contains no secrets, build output or project content.
- A project root is a directory recognized by its Gradle settings/build files and supported
  Ember2D layout. The inspector reports why an unknown or incomplete folder cannot be opened.
- Process tasks are represented in memory by task ID, project root, argument list, timestamps,
  status, exit code and bounded output history. Logs must not include signing secrets.
- No new runtime scene, prefab, UI or ECS data format is introduced by this spec.

## Dependencies
- Reuse repository-registered Java 17, libGDX/LWJGL3 and imgui-java versions for a desktop-only
  tool.
- Reuse the existing `tools/new-game` and `tools/asset-tools` workflows where practical.
- No new third-party dependencies without an ADR and dependency-register approval.
- Do not add a dependency from `ember-core`, kits, `ember-android` or release game classpaths to
  the editor.

## Lifecycle/resource ownership
- The editor owns and disposes its desktop application, ImGui context, native backend resources,
  workspace store and launched child processes.
- Each task handle owns exactly one process and its output readers; completed handles release
  resources.
- The editor must not dispose or mutate resources owned by a launched game process.
- Workspace saves use a safe replacement strategy; a failed write preserves the previous valid
  workspace state and reports the error.

## Error handling
- Invalid arguments, unreadable workspace state, unsupported project layouts, missing Gradle
  wrappers/toolchains, process-start failures and non-zero task exits are surfaced with the
  relevant path/task and actionable detail.
- A corrupt workspace file is preserved for diagnosis; recovery starts an empty in-memory
  workspace only after reporting the failure and offering the corrupt file's location.
- No broad catch-and-continue behavior; unexpected failures are logged and surfaced.

## Performance considerations
- The workbench is desktop-only and may use desktop Java APIs; do not move such code into
  Android-safe runtime modules.
- UI refresh and output display are bounded; task output uses a capped in-memory buffer while
  preserving a complete optional log file in the user's project/log location only when approved.
- No polling or filesystem scan runs on the render thread without a bounded, measured cost.

## Worked example
1. Start the editor from the Ember2D checkout.
2. Select `demo-platformer` from the project browser, or create `forest-run` using the existing
   `newGame` task.
3. Choose **Run development build**. The desktop game launches normally and F1 still opens the
   existing in-game devtools.
4. Close the game and inspect the task output/status in the editor; the editor remains available
   for another project or task.

## Acceptance criteria
- The editor starts as a desktop-only process and closes cleanly.
- Existing repository projects are discovered and invalid roots produce actionable errors.
- A game can be created through the existing generator and the resulting project is recognized.
- A development game can be launched and stopped; its in-game devtools remain unchanged.
- Gradle task arguments are passed without shell interpolation; output, exit code and cancellation
  behavior are correct.
- Workspace recent-project state survives restart, is versioned, contains no credentials, and
  reports corrupt/unwritable state without silent loss.
- `ember-core`, kits, Android builds and release game classpaths do not gain editor dependencies.
- No existing Tiled, devtools or command-line workflow is removed or regressed.

## Tests
- Headless tests for workspace serialization, version handling, path validation, recent-project
  updates and corrupt/unwritable state reporting.
- Process-runner tests with a controlled helper process for argument fidelity, output capture,
  non-zero exit, cancellation and cleanup.
- Editor project-inspection tests for valid repository roots, generated game roots and invalid
  folders.
- Build/classpath checks proving the editor and imgui dependencies are absent from Android and
  packaged game releases.
- Manual desktop smoke test: open project, create project, launch game, use F1 in-game, close
  cleanly and inspect captured output.

## Risks/open questions
- S-07 must establish whether the editor can use an independent ImGui desktop host while the game
  remains a separate process, and what preview integration is practical.
- The repository-root `run-editor.bat` launch is verified. Shutdown while a child task is active
  still needs smoke testing.
- The current generator only creates projects inside the repository. Independent consumer
  projects require a separate Ember2D publication decision.
- Exact panel docking/layout and external-process preview details may be refined by the spike,
  without changing the retention of in-game devtools.
