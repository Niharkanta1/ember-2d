# F-066 — Editor Build and Release Manager

- Status: Implemented 2026-12-09 (approved 2026-12-09, decisions 1A–6A; I-1381 done; amended 2026-12-09, see the end)
- Phase: 7 (editor Phase H)
- Module / package:
  - `tools/editor`: new package `dev.ember2d.editor.release` (targets, pre-flight checks, signing
    presence, release records, the Build panel), plus `app` (panel, menus) and `project` (task
    arguments in `GradleTaskRunner`);
  - the repository's root `.gitignore` (decision 2A);
  - no runtime, build-script or template change.
- Depends on: ADR-027, F-020 (Construo `package<Target>`, Android `assembleRelease`/`bundleRelease`,
  signing properties, R8 mapping), F-022 (Android launcher build file), F-010 (generated keep rules),
  F-041 (task runner), F-055 (Project Health, `BuildChecks`)
- Tasks: I-1381 (Phase H)

## Change request
- **Motivation:** the Phase H plan asks the editor to run the supported Gradle actions (tests,
  desktop packages, Android debug and release APK/AAB), check before packaging, and keep the
  release artifacts with version, target, time, checksums and the R8 mapping, without ever handling
  signing secrets.
- **Findings in the code (2026-12-09), which correct the first draft:**
  - **One version for all games.** The root `build.gradle` sets `version = '0.1.0-SNAPSHOT'` for
    every project; game build files do not set their own. The Android version code is computed from
    it in each game's `android/build.gradle` (`emberVersionCode`: MAJOR.MINOR.PATCH[-SUFFIX], minor and
    patch below 100; 0.1.0 → 100). A malformed version fails the Android build.
  - **Keep rules are regenerated on every Android build** (`emberKeepRules` runs before `preBuild`),
    so "keep rules up to date" cannot be stale and is not a check.
  - **The release classpath check already runs:** every `package*` task depends on
    `verifyReleaseClasspath` (fails when `ember-devtools` is on it). The editor does not repeat it.
  - **Signing:** the four Gradle properties `ember.signing.storeFile`, `storePassword`, `keyAlias`,
    `keyPassword`, from `~/.gradle/gradle.properties` (or `GRADLE_USER_HOME`), the project's
    `gradle.properties`, or `ORG_GRADLE_PROJECT_ember.signing.*` environment variables. If any is
    missing, Gradle signs the release with the **debug key** and logs a warning; it does not fail.
  - **SDK levels** are shared, in `gradle/libs.versions.toml` (compile 36, target 36, min 23).
  - **Outputs (F-020 paths):**
    - desktop: `<game>/desktop/build/construo/dist/<construo-name>-<target>.zip`, for example
      `platformer-demo-winX64.zip` (the Construo name is not always the folder name);
    - `android/build/outputs/apk/debug|release/*.apk`, `android/build/outputs/bundle/release/*.aab`;
    - `android/build/outputs/mapping/release/mapping.txt`.
  - **Desktop packaging downloads a JDK** per target the first time (Temurin 21, checked by SHA-256 in
    the build file), so the first package needs network access and takes minutes.
  - **Prerequisites** (`health.BuildChecks`, F-055): Gradle wrapper, Java, Android SDK (a warning
    when missing).
  - **Git:** the root `.gitignore` ignores `build/`, `*.apk`, `*.aab` and keystores, but not zips or a
    `releases/` folder. Generated games live inside the repository (`demos/<game>`).
- **Affected specifications:** F-020, F-041 (more tasks through the runner). No format change.

## Goal
Build, check and keep releases of a game from the editor with the same Gradle tasks as the command
line, and never read, show or log a signing secret.

## Decisions (approved 2026-12-09: 1A, 2A, 3A, 4A, 5A, 6A)
1. **Where it lives:**
   - **A (recommended):** a dockable **Build** panel (View › Build, beside Task Output) for the selected
     game: target buttons, the pre-flight list for the chosen target, and the Releases list. The
     Tasks menu gets **Build › …** entries that open the panel on that target.
   - **B:** Tasks menu items only, with pre-flight as a dialog and Releases as a separate window.
2. **Where releases are kept:**
   - **A (recommended):** `<game>/releases/<version>/<target>/` with copies of the outputs and
     `release.json`, for games made with New Game only. The root `.gitignore` gains `demos/*/releases/`
     so large files are never committed. For built-in `demo-*` games, nothing is copied (the demo rule:
     the editor writes nothing into demos except build outputs); the panel lists the outputs in place
     with their size and SHA-256, and records nothing.
   - **B:** `<game>/build/releases/…` for every game (already git-ignored, but `gradlew clean` deletes
     it).
3. **Signing check:**
   - **A (recommended):** key names only, from the same three places Gradle reads. Values are
     discarded while parsing (only "defined and not empty" is kept), with one exception: the
     `storeFile` value, which is a path, is used once to check the file exists and is then dropped. The
     UI says "store file found" or "store file not found", never the path. Passwords and the alias are
     never kept.
   - **B:** key names only; no store-file check (a wrong path then fails inside Gradle).
4. **Version:**
   - **A (recommended):** read-only. The panel shows the version from the root `build.gradle` and the
     version code computed by the same rule. Pre-flight fails a version Gradle would reject and warns
     about a `-SNAPSHOT` suffix on release targets. The guide says where to change it (one value for all
     games).
   - **B:** also a **Set version** field that edits the root `build.gradle`.
5. **Release checklist:**
   - **A (recommended):** a short fixed checklist per target (from F-020 and TEST_PLAN's manual smoke
     test: starts, input works, sound, saves survive a restart, quit; for Android also back button,
     rotation/pause and "signed with the upload key for Play"), ticked in the panel and saved in that
     release's `release.json`.
   - **B:** no checklist in the editor; the guide lists the manual checks.
6. **Demo:**
   - **A (recommended):** no new demo. This is tooling over any game: the worked example uses
     `demo-audio` (built in place, decision 2A) and a game made with New Game (recorded).
   - **B:** a `demo-release` game. It would only duplicate an existing game.

## Scope
- **`ReleaseTarget`:** `TEST`, `WIN_X64`, `LINUX_X64`, `MAC_X64`, `MAC_M1`, `ANDROID_DEBUG_APK`,
  `ANDROID_RELEASE_APK`, `ANDROID_BUNDLE`. Each knows:
  - its Gradle arguments:
    - `TEST`: `:demos:<game>:core:test`;
    - desktop: `:demos:<game>:desktop:package<Target>`;
    - Android: `:demos:<game>:android:assembleDebug|assembleRelease|bundleRelease`;
  - where its outputs are (the paths above; for desktop, the zip whose name ends with `-<target>.zip`);
  - whether it is a release target (all except `TEST` and `ANDROID_DEBUG_APK`).
- **`GradleTaskRunner.runRelease(project, game, target)`:** builds the arguments, runs in the task slot
  (Task Output, Cancel, one task at a time).
- **Pre-flight** (`ReleaseChecks.run`), each PASS, WARN or FAIL with a fix hint; FAIL disables the
  target's **Build** button, WARN does not:
  - **Module:** the game has the target's module (`desktop/` or `android/`). FAIL if not.
  - **Version** (decision 4): FAIL if Gradle would reject it; WARN for `-SNAPSHOT` on release targets.
  - **Signing** (Android release targets, decision 3): all four → PASS; none or some → WARN "signed with
    the debug key: fine for testing, not for Google Play" with the missing key names; store file not
    found → FAIL.
  - **Android SDK and Java** (`BuildChecks`): FAIL for Android targets without an SDK; FAIL without Java.
  - **Project Health** (F-055): errors → FAIL (a missing asset would crash the game); warnings → WARN.
  - **Unsaved editor documents:** WARN ("the build uses the files on disk").
  - **Git:** uncommitted changes → WARN (recorded as `dirty`); not a repository → PASS with
    "commit: unknown".
  - **First desktop package:** INFO-level PASS line "downloads a Java runtime the first time".
  - Not checks (the build does them): keep rules, release classpath.
- **After a successful task** (exit code 0):
  - the outputs are found; none found → error "the task succeeded but no output was found at …";
  - generated games (2A): copy them to `releases/<version>/<target>/` (with `mapping.txt` for
    Android release targets), then write `release.json` with SHA-256 per file, on a worker thread;
  - built-in demos: list the outputs in place with SHA-256.
  - An existing `releases/<version>/<target>/` is not overwritten: the new one is
    `<target>-2`, `-3`, … (the editor never deletes).
- **Releases list:** reads `releases/*/*/release.json`, newest first: version, target, time, commit
  (+dirty), files and sizes, checklist. **Reveal** opens the folder; **Verify** recomputes every
  SHA-256 and reports changed or missing files.
- **Task arguments, checks and records are unit-tested** without running Gradle.

## Non-goals
- No uploading to stores, itch.io or GitHub; no publishing of any kind.
- No desktop code signing, notarisation or installers.
- No keystore creation; the editor never generates, reads or uploads a key.
- No build-script edits (no version bump with 4A), no new Gradle tasks.
- No release of the editor itself.

## User-facing behaviour
- **Android Bundle without signing properties** (a game made with New Game): pre-flight shows
  "Signing: not configured (missing storeFile, storePassword, keyAlias, keyPassword); the bundle is
  signed with the debug key: fine for testing, not for Google Play" as a warning. **Build** runs
  `bundleRelease`; the `.aab` and `mapping.txt` are copied to `releases/0.1.0-SNAPSHOT/android-bundle/`
  and recorded.
- **Windows package of `demo-audio`:** `packageWinX64` runs; the panel lists
  `desktop/build/construo/dist/demo-audio-winX64.zip` with its size and SHA-256. Nothing is copied.
- **Verify** after a file in a release folder was changed: "android-release.aab: checksum differs".

## API sketch
```java
package dev.ember2d.editor.release;

public enum ReleaseTarget {
    TEST, WIN_X64, LINUX_X64, MAC_X64, MAC_M1, ANDROID_DEBUG_APK, ANDROID_RELEASE_APK, ANDROID_BUNDLE;
    public List<String> gradleArguments(String gameName);
    public String folderName();                       // "win-x64", "android-bundle", ...
    public boolean release();
    public List<Path> findOutputs(Path gameRoot);     // the F-020 paths; mapping.txt for Android release
}

public record ReleaseCheck(String name, Status status, String message, String fixHint) {
    public enum Status { PASS, WARN, FAIL }
}

public final class ReleaseChecks {
    public record Inputs(Path repoRoot, Path gameRoot, boolean builtInDemo, ReleaseTarget target,
            BuildChecks.Result prerequisites, int healthErrors, int healthWarnings, boolean unsavedDocuments,
            GitState git, SigningPresence signing) { }
    public static List<ReleaseCheck> run(Inputs in);
    static String version(Path repoRoot);              // from the root build.gradle
    static Integer versionCode(String version);        // emberVersionCode's rule, null when rejected
}

/** Which signing keys are defined; never holds a value. */
public record SigningPresence(Set<String> definedKeys, Boolean storeFileExists) {
    public static SigningPresence read(Path gradleUserHome, Path projectProperties, Map<String, String> env);
}

public record GitState(String commit, boolean dirty) { }   // commit null when not a repository

public record ReleaseRecord(String version, Integer versionCode, String target, Instant time, String commit,
        boolean dirty, Map<String, String> sha256, Map<String, Boolean> checklist, Path folder) { }

public final class ReleaseStore {
    public static ReleaseRecord record(Path gameRoot, ReleaseTarget t, List<Path> outputs, String version,
            GitState git) throws IOException;           // copy, hash, write release.json
    public static List<ReleaseRecord> list(Path gameRoot);
    public static List<String> verify(ReleaseRecord r) throws IOException;   // problems, empty when OK
    public static ReleaseRecord saveChecklist(ReleaseRecord r, Map<String, Boolean> checklist) throws IOException;
    public static String sha256(Path file) throws IOException;
}

public final class BuildPanel {
    public interface Host { /* game, inspection, health counts, unsaved, task runner, reveal */ }
    public void draw(Host host);
}
```

### As implemented (differences from the sketch)
- `ReleaseTarget.findOutputs(gameRoot, since)` takes the build's start time (files older than it, less 2 s,
  are not this build's); `gameTask()` gives the task path inside the game (`:android:bundleRelease`).
- `ReleaseChecks.Inputs(repoRoot, gameRoot, target, prerequisites, healthErrors, unsavedDocuments, git,
  signing)`: built-in demos change only what is kept, not the checks, and Project Health warnings are not
  counted (its problems are).
- `SigningPresence.read(gradleUserHome, repoRoot, androidDir, env)`: the project `gradle.properties` is
  found from the repository root, and a relative `storeFile` from the game's `android/` folder.
- `GitState.UNKNOWN` (commit null) when there is no repository or git is missing.
- `ReleaseRecord` has a `problem` field for a `release.json` that cannot be read (listed, not hidden).
- `ReleaseStore.record(..., Instant time)` takes the time (tests).
- `GradleTaskRunner.runRelease(project, game, gameTask)` takes the task path, so `project` does not depend
  on `release`; the path must be `:name(:name)*`.

## Data model
`<game>/releases/<version>/<target>/release.json` (generated games only, decision 2A):
```json
{ "version": "0.1.0-SNAPSHOT", "versionCode": 100, "target": "android-bundle",
  "time": "2026-12-09T15:04:05Z", "commit": "7f3b80e", "dirty": false,
  "files": { "android-release.aab": "sha256:…", "mapping.txt": "sha256:…" },
  "checklist": { "Starts on a device": true, "Back button quits": false } }
```
Written with the editor's JSON writer, UTF-8, LF. Unknown fields are kept when the checklist is saved.

## Dependencies
None new: `java.security.MessageDigest` for SHA-256, `git rev-parse HEAD` and `git status --porcelain`
through `ProcessBuilder` (skipped when `git` is not on the PATH).

## Lifecycle/resource ownership
- Release folders belong to the game. The editor only adds to them and never deletes or overwrites.
- Copying and hashing run on one worker thread; the panel shows "Recording…" until done. Closing the
  editor while it runs waits for it (as the save guard does).

## Error handling
- A failed or cancelled task records nothing; Task Output shows Gradle's error.
- No output found after a successful task: an error in the panel and Problems.
- A copy or hash failure: the build outputs stay in place; the panel lists the files missing from the
  release folder; no `release.json` is written for an incomplete release.
- An unreadable `release.json` is listed as "unreadable" with the error, not hidden.
- Secrets: no value of a signing property is held in memory past parsing, shown, logged or written
  (test with dummy values that must not appear in any output, log or record).

## Performance considerations
- SHA-256 of a ~40 MB zip or AAB takes well under a second; it runs off the UI thread.
- Pre-flight reads a few small files; it runs when the target or the game changes and after each task.

## Worked example
1. Open `demo-audio`, View › Build, target **Windows**. Pre-flight: Version 0.1.0-SNAPSHOT (warn:
   snapshot), Java PASS, Health PASS, first-package note. **Build** runs `packageWinX64`; the panel lists
   `demo-audio-winX64.zip` and its SHA-256.
2. Create a game with New Game (`my-game`), target **Android Bundle**. Signing warns (debug key).
   **Build** runs `bundleRelease`; `releases/0.1.0-SNAPSHOT/android-bundle/` holds the `.aab`,
   `mapping.txt` and `release.json`.
3. Tick the checklist after installing it on the emulator; **Verify** reports OK.

## Acceptance criteria
- Each target builds the right Gradle arguments (unit test per target).
- Outputs are found for every target on fixture folders; `mapping.txt` is kept for Android release
  targets; none found after success is an error.
- Pre-flight reports correctly on fixtures: missing module, bad and snapshot versions, signing all /
  none / some / store file missing, no SDK, health errors, unsaved documents, dirty tree.
- The version code rule matches `emberVersionCode` (same examples as the build file's comment).
- `release.json` round-trips; Verify finds a changed and a missing file; existing release folders are
  never overwritten.
- Dummy signing values never appear in UI text, logs, `release.json` or `SigningPresence`.
- Built-in demos: nothing is written outside `build/` (test of the record step).
- Passing: editor tests, `verifyModuleDependencies`, `:ember-android:assembleRelease`; and real runs of
  `packageWinX64` for `demo-audio` and `bundleRelease` for a game made with New Game (run once, reported).

## Tests
- **Editor:** `ReleaseTargetTest` (arguments, output discovery on temp folders),
  `ReleaseChecksTest`, `SigningPresenceTest` (values never retained; environment and both property
  files), `ReleaseStoreTest` (copy, hash, record, verify, no overwrite, demo writes nothing),
  `GitStateTest` (temp repository; no git).
- **GL check (scripted):** `EditorMain --screenshot … --build <target>` writes `build.png`.
- **Manual (for the developer):** install the Android bundle or APK on a device or emulator; unzip and
  start the desktop package on another machine; a release with real signing properties.

## Risks/open questions
- **Shared version:** all games share one version. Recording it per release is correct, but two games
  released at the same version are told apart only by their folder. A per-game version is a build
  change for a later task.
- **Network and time:** the first desktop package downloads a JDK (~200 MB per target). The panel says
  so; Cancel works as for any task.
- **Large files in the project folder** (2A): ignored by git through the new `.gitignore` line; they still
  use disk space and are never deleted by the editor.
- **Signing files elsewhere:** properties passed with `-P` on another command line are not seen; the
  check describes what the editor's own Gradle run will see.

## Amendment 2026-12-09 (developer request: fixes and a clean workspace)
Reported by the developer: a Windows x64 build of `demo-lighting` showed "the build failed or was
cancelled" with no output to see, and the project folder had grown to 5 GB.
- **False failure:** `GradleTaskRunner.isRunning()` turned false when the Gradle process ended, a moment
  before the output thread recorded the exit code, and the panel read `null`. A task now counts as
  running until its exit code is recorded (with a 2 s limit when a child process, such as an adb server,
  keeps the output open). Test: `GradleTaskRunnerExitTest` (a real child process; fails on the old code).
- **No output:** Task Output is a tab behind the Build panel in the default layout. The panel now shows
  the build's own output under **Build output**, with **Cancel build**.
- **Up-to-date builds:** when Gradle finds the package up to date it does not write it again, so no file
  was newer than the build's start and nothing was kept. After a successful build with no newer file,
  the files on disk are used.
- **Cleanup after every build** (`BuildCleanup`, also after a failed or cancelled build): a desktop
  package leaves about 1 GB per game (the downloaded JDK zip, two unpacked copies, the jlink runtime
  image, Construo's working folders, the release jar) next to a zip of about 50 MB; an Android build
  leaves its intermediates. These are deleted. The result stays in `build/` for a built-in demo; a New
  Game game's result is copied into `releases/`, so its `build/` copy is deleted too. Only paths inside
  `<game>/desktop/build` and `<game>/android/build` are deleted. Cost: each desktop package downloads
  the JDK again (about 200 MB). The panel says how much it removed.
- **Tasks › Clean Build Files:** Gradle `clean` for the open game's modules (also what Play leaves).

