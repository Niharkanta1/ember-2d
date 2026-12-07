# F-066 — Editor Build and Release Manager

- Status: Draft (awaiting approval; I-1381)
- Phase: 7 (editor Phase H)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-020 (packaging: Construo `package<Target>`, Android `assembleRelease` /
  `bundleRelease`, signing properties, R8 mapping), F-041 (task runner, toolchain checks), F-010
  (generated keep rules), F-055 (project health)
- Tasks: I-1381 (Phase H)

## Change request
- **Motivation:** The Phase H plan asks to present the supported Gradle actions. These are tests
  and validation, desktop package targets, and Android debug and release APK/AAB tasks.
  - **Before packaging,** the editor validates version name and code, signing configuration
    presence, target SDK and toolchain, generated keep rules and the release classpath.
  - **After packaging,** it keeps the release artifacts with version, target, timestamp, checksums
    and the R8 mapping file.
  - **Credentials** never go into project files or logs.
- **Requirement change:**
  1. A **Build** panel for the open game:
     - Test (`test` for the game's modules);
     - Desktop packages (`package<Target>` for winX64, linuxX64, macX64, macM1);
     - Android Debug APK (`assembleDebug`);
     - Android Release APK (`assembleRelease`);
     - Android Bundle (`bundleRelease`).
     - Each button runs in the existing task slot, with Task Output and Cancel.
  2. **Pre-flight checks** before release tasks. Each shows pass, warn or fail, with a fix hint:
     - version name and code (read from the game's Gradle files or the `version` property);
     - signing: all four `ember.signing.*` properties present. Presence is checked only; values are
       never read into the editor or shown;
     - Android SDK and JDK found (F-041);
     - target and compile SDK as in the build file;
     - generated keep rules up to date (`KeepRules` output newer than the game's components);
     - release classpath check (the existing Gradle check that dev tools and the editor are absent);
     - project health has no errors (F-055).
  3. **Artifacts:** after a successful package task, the editor copies the outputs into
     `<game>/releases/<version>/<target>/`: the zip, APK or AAB, plus `mapping.txt` for Android.
     - It writes `release.json` there (version, version code, target, timestamp, git commit, and
       SHA-256 per file).
     - The Releases list shows past releases, with "Reveal" and "Verify checksums".
  4. **Release checklist:** a static checklist per target (from F-020 and the TEST_PLAN manual smoke
     test), ticked by the user and stored in that release's `release.json`.
- **Affected specifications:** F-020 (no change to the tasks), F-041 (more tasks in the runner).
- **Impacted data and APIs:**
  - New folder `<game>/releases/`, which should be git-ignored by default (see Risks).
  - No change to build scripts.
- **Risks:**
  - **Leaking secrets:** the editor never reads property values. Gradle output is scanned for the
    four property values only by Gradle itself (no change). The editor does not echo command lines
    with `-P` secrets, because it passes none.
  - **Large files** are copied into the project folder.
- **Tests:** `ReleaseChecksTest` (each check against fixture projects), `ReleaseRecordTest`
  (`release.json` writing, checksum verify), and a manual build of a desktop zip and an Android
  release with and without signing properties.
- **Rollout:** editor only.

## Goal
Build, check and keep releases of a game from the editor, with the same Gradle tasks the command
line uses, and never handling secrets.

## Scope
- **Task arguments:**
  - `:demos:<game>:package<Target>`, `:demos:<game>:android:assembleDebug|assembleRelease|bundleRelease`
    and `:demos:<game>:core:test` (plus other test tasks of the game's modules).
  - Built through `GradleTaskRunner`, with argument-construction tests like the existing ones.
- **Output discovery:** the known F-020 paths:
  - `desktop/build/construo/dist/*.zip`;
  - `android/build/outputs/apk/release/*.apk`;
  - `android/build/outputs/bundle/release/*.aab`;
  - `android/build/outputs/mapping/release/mapping.txt`.
  - Missing outputs after a "successful" task are an error.
- **Signing presence:** checks whether the four keys are defined in `~/.gradle/gradle.properties`
  or as `ORG_GRADLE_PROJECT_` environment variables, by key name only. The file is parsed for keys;
  values are discarded immediately and never logged.
- **Git commit:** `git rev-parse HEAD` when the project is a git repository; otherwise "unknown".
  A dirty tree is noted.
- **Releases list:** reads `releases/*/*/release.json`.

## Non-goals
- No uploading to stores, itch.io or GitHub.
- No code signing or notarisation for desktop, and no installers.
- No creation of keystores. The editor never generates or uploads a signing key.
- No version bumping in build files in this task (see open questions).

## User-facing behaviour
- **Android Bundle without signing properties:** pre-flight shows "Signing: not configured — the
  bundle will be unsigned or debug-signed (see guide)" as a warning, and the user may continue.
  The bundle is built, copied with `mapping.txt`, and recorded.
- **Desktop Windows package:** the zip is built and copied to `releases/0.1.0/winX64/` with its
  SHA-256. "Verify checksums" later reports OK.

## API sketch
```java
record ReleaseCheck(String name, Status status, String message, String fixHint) { enum Status { PASS, WARN, FAIL } }
final class ReleaseChecks { static List<ReleaseCheck> run(GameProject game, ReleaseTarget target, Toolchain toolchain, ProjectHealth health); }
enum ReleaseTarget { WIN_X64, LINUX_X64, MAC_X64, MAC_M1, ANDROID_DEBUG_APK, ANDROID_RELEASE_APK, ANDROID_BUNDLE; List<String> gradleTasks(String gamePath); List<String> outputGlobs(); }
record ReleaseRecord(String version, Integer versionCode, String target, String timestamp, String commit, boolean dirty, Map<String, String> sha256, Map<String, Boolean> checklist) { }
final class ReleaseStore { ReleaseRecord collect(Path game, ReleaseTarget t, String version); List<ReleaseRecord> list(Path game); List<String> verify(ReleaseRecord r); }
final class SigningPresence { static Set<String> definedKeys(Path gradleProperties, Map<String, String> env); }   // names only
```

## Data model
`releases/<version>/<target>/release.json`:
```json
{ "version": "0.1.0", "versionCode": 100, "target": "android-bundle", "timestamp": "2026-12-07T15:04:05Z",
  "commit": "ff740d4", "dirty": false,
  "files": { "android-release.aab": "sha256:…", "mapping.txt": "sha256:…" },
  "checklist": { "Launch on device": true } }
```

## Dependencies
None new. SHA-256 uses `java.security.MessageDigest`.

## Lifecycle/resource ownership
Release folders belong to the game project. The editor only adds to them and never deletes.

## Error handling
- A failed task shows the Gradle error and records nothing.
- A copy failure leaves the build outputs in place and reports which files are missing from the
  release folder.

## Performance considerations
Checksums are computed on a worker thread after copying.

## Worked example
1. Open `demo-platformer` (built-in, packaging allowed: it writes only build outputs and the
   releases folder; see open questions). Run pre-flight for Windows, then package.
2. Then run Android Bundle. The releases list shows both, and Verify reports OK.

## Acceptance criteria
- Each target runs the right Gradle tasks, and outputs are found and recorded with checksums.
- `mapping.txt` is kept for Android release targets.
- Pre-flight checks report correctly on fixtures (signing present or absent, stale keep rules,
  missing SDK).
- No secret value appears in the editor UI, the logs or `release.json` (test with dummy values
  that must never appear).
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `ReleaseChecksTest`, `ReleaseRecordTest`, `SigningPresenceTest` (values never retained), and
  task-argument tests.
- Manual: a desktop zip and an Android bundle as in the worked example.

## Risks/open questions
- **Built-in demos:** may the editor package them (the outputs and `releases/` folder are new files
  in the demo directory), or should packaging be limited to generated games? Recommendation: allow
  packaging, and write `releases/` only for generated games. For demos, show the outputs in place.
- **`releases/` in git:** add it to the generated game's `.gitignore` (a template change in
  `tools/new-game`), or leave the choice to the developer?
- **Version bump** (editing `version` and `versionCode` from the editor) would edit build files. It
  is left out unless you want it.
