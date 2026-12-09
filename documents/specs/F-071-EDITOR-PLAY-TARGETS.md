# F-071 — Editor Play Targets: Docked Game View, Emulator and Phone

- Status: Implemented 2026-12-09 (approved 2026-12-09, decisions 1A–6A; I-1348 done)
- Phase: 7 (editor Phase E, Play)
- Module / package:
  - `tools/editor`: `play` (game view panel, frame and input channel, Android devices and the Android play
    flow), `app` (toolbar buttons, menus, panel), `project` (`GradleTaskRunner` arguments);
  - `ember-devtools` (dev builds only): sends frames to the editor and applies forwarded input; hides the
    game window when the editor asks;
  - no change to `ember-core`, release builds, game templates or existing demos.
- Depends on: F-047 (Play from the editor, demo play copies), F-051 (editor link: loopback socket and
  token), F-020/F-022 (Android launcher, `installDebug`), I-017 (the `run-demo-android-*.bat` scripts this
  ports), F-055 (`BuildChecks`: Android SDK location)
- Tasks: I-1348 (new, requested by the developer 2026-12-09)

## Change request
- **Developer request (2026-12-09):** "when click play button can we dock the game window in ember2d;
  there should be 2 more play buttons: 1. Open in emulator 2. Open in phone using ADB".
- **Findings in the code (2026-12-09):**
  - **Play runs the game as its own process** (`GradleTaskRunner.runDesktop`: the game's desktop `run`
    task, the dev launcher with hot reload). The game opens its own LWJGL window (1280×720, set in each
    game's `DesktopLauncher`).
  - **The editor and the game are already linked** (F-051): a loopback `ServerSocket` with a random token
    (`EMBER_EDITOR_LINK`), a line protocol, the game side in `ember-devtools` (`EditorLink`), which only dev
    builds contain. Every dev launcher wraps the game with `DevTools.wrap`.
  - **Android play exists as batch files only** (I-017): `run-demo-android-emulator.bat` finds `adb`
    (`ANDROID_SDK_ROOT`, `ANDROID_HOME`, `%LOCALAPPDATA%\Android\Sdk`), starts the first AVD if no emulator
    runs, waits for `sys.boot_completed`, runs `:demos:<game>:android:installDebug` with `ANDROID_SERIAL`,
    reads `applicationId` from `android/build.gradle` and launches with `adb shell monkey -p <id> 1`.
    `run-demo-android-phone.bat` does the same for the first non-emulator device.
  - **Android builds have no dev tools,** so no hot reload, no live link and no F1 tools on a device.
    Assets are packed into the APK from `core/assets`, so the device runs the files on disk.
  - **Demo play copies** (F-047 amendment): Play runs a demo's unsaved scene edits from a temporary copy
    through an init script. This works for desktop only.
- **Affected specifications:** F-047 (two more Play targets; desktop Play can be docked), F-051 (a
  second channel for frames and input), F-022 (no change; the editor runs the existing tasks).

## Goal
Play the game inside the editor's dock beside the scene, or on an Android emulator or phone, with one
click each, using the same Gradle tasks as the command line.

## Decisions (approved 2026-12-09: 1A, 2A, 3A, 4A, 5A, 6A)
1. **How the game is docked:**
   - **A (recommended): frame streaming.** The game keeps running as its own process. Its dev tools hide
     its window, read each frame back and send it over a second loopback socket (the F-051 token) to the
     editor, which shows it in a dockable **Game** panel. Mouse, keyboard, scroll and window size go back
     the same way, so the game renders at the panel's size. Works on Windows, Linux and macOS. A game
     crash cannot take the editor down. Costs a frame read-back (about 1–3 ms at 1280×720) and one frame
     of delay. Dev builds only; release builds are untouched.
   - **B: native window embedding.** The editor makes the game's window a child of its own (Win32
     `SetParent`). Full speed and no copy, but Windows only (macOS cannot do this across processes), with
     focus, DPI and resize problems.
   - **C: the game inside the editor's process,** drawn into a frame buffer. Fastest, but game and editor
     share libGDX's global state, class versions and crashes. Not recommended.
2. **Docked or window:**
   - **A (recommended):** **Play** docks by default; a toggle beside it (**Docked / Window**, remembered
     per workspace) runs it in its own window as today. A docked game can be **popped out** (Window) and
     back without restarting.
   - **B:** Docked only.
3. **The two Android buttons:**
   - **A (recommended):** **Play on Emulator** and **Play on Phone** next to Play, each with a small device
     arrow:
     - Emulator: a running emulator, or one of the AVDs (`emulator -list-avds`) to start. Starting one shows
       "Starting <avd>… / Booting…" and waits up to 4 minutes.
     - Phone: the connected USB or Wi-Fi devices (`adb devices -l`, shown by model). None: "No phone
       connected: turn on USB debugging and accept the prompt on the phone".
     - The last choice per game is remembered. Both run `installDebug` with `ANDROID_SERIAL`, then
       launch the app (`adb shell monkey -p <applicationId> 1`), as the batch scripts do.
   - **B:** one **Play on Android** button with a single device list (emulators and phones together).
4. **Device output:**
   - **A (recommended):** after launch, the app's log (`adb logcat --pid <pid>`) streams into Task Output
     until Stop or a new Play. **Stop** force-stops the app (`adb shell am force-stop <id>`).
   - **B:** install and launch only; no log, Stop does nothing on a device.
5. **Unsaved changes for Android:**
   - **A (recommended):** the device runs the files on disk. For a game made with New Game, Play on a
     device saves first, as desktop Play does. For a built-in demo (never saved), the device gets the demo
     as it is on disk, and the editor says "Unsaved demo edits are not sent to a device; desktop Play
     shows them".
   - **B:** also build an APK from a demo play copy (a temporary asset folder through an init script).
     More build plumbing for a demo-only case.
6. **Demo:**
   - **A (recommended):** no new demo: every game with a desktop and an Android launcher works. The
     worked example uses `demo-input` (touch controls on a device) and `demo-audio`.
   - **B:** a feature demo that shows the forwarded input and the panel size.

## Scope
- **Game view (decisions 1A, 2A):**
  - `GameViewChannel` (editor): a second loopback server socket opened with the F-051 link; the game is
    told its port and the same token in `EMBER_EDITOR_VIEW`.
  - Game side (`ember-devtools`, dev builds only): after each rendered frame, read the back buffer
    (`glReadPixels`, RGBA) at most every 1/60 s, send `width, height, pixels` frames; drop frames when the
    editor is behind (never queue more than one). Hide the game window (GLFW) while docked; show it on
    pop-out.
  - Editor: a **Game** panel (docked with the Scene View by default) draws the newest frame as a texture,
    letterboxed; sends the panel's content size when it changes (the game resizes its back buffer as for a
    window resize), mouse position and buttons in game pixels, scroll, keys and typed characters while the
    panel is focused. **Esc** goes to the game; **Shift+F5** still stops.
  - Panel toolbar: **Pop out**, the size (for example 1280×720), the frame rate received, and a **1:1 /
    Fit** toggle.
  - The F1 dev tools draw into the same frames, so they work docked.
- **Android (decisions 3A–5A):**
  - `AndroidSdk`: finds `adb` and `emulator` (`local.properties sdk.dir`, `ANDROID_SDK_ROOT`,
    `ANDROID_HOME`, `%LOCALAPPDATA%\Android\Sdk`, then the PATH), as `BuildChecks` and the scripts do.
  - `AndroidDevices`: parses `adb devices -l` (serial, state, model, emulator or not) and
    `emulator -list-avds`; `unauthorized` and `offline` devices are listed but disabled with the reason.
  - `AndroidPlay` flow: start the AVD if needed → wait for adb and `sys.boot_completed` → run
    `:demos:<game>:android:installDebug` in the task slot with `ANDROID_SERIAL` → read `applicationId`
    from the game's `android/build.gradle` → launch → stream logcat (4A).
  - Cancel works at every step; a started emulator keeps running (it is the user's).
  - A game without an `android/` module: the buttons are disabled with "This game has no Android launcher".
- **Toolbar:** Play (with the Docked/Window toggle), Play on Emulator ▾, Play on Phone ▾, Pause, Step, Stop.
  The Scene menu gets the same entries. Shortcuts stay F5, Ctrl+F5 (Play This Scene, desktop only) and
  Shift+F5.

## Non-goals
- No hot reload, live link (F-051) or F1 tools on Android devices (Android builds have no dev tools).
- No mirroring of the device screen into the editor (scrcpy-style) in this task.
- No Wi-Fi pairing UI (`adb pair`); devices already paired show up.
- No AVD creation or SDK installation; the editor points to Android Studio's Device Manager.
- No change to release builds; the game view code is dev-only.

## User-facing behaviour
- **F5 in `demo-audio`:** the Game panel opens beside the Scene View showing the game; keys 1–3 play
  sounds while the panel has focus; resizing the panel resizes the game. **Pop out** shows the game's own
  window; **Dock** brings it back.
- **Play on Emulator ▾ › ember-api23** with no emulator running: Task Output shows "Starting
  ember-api23…", "Booting…", the `installDebug` build, "Launched dev.ember2d.demo.input on
  emulator-5554", then the app's log. Stop closes the app.
- **Play on Phone** with a phone whose USB debugging prompt was not accepted: the list shows
  "R58N… (unauthorized: accept the prompt on the phone)", disabled.
- **No Android SDK:** both Android buttons are disabled with the `BuildChecks` message.

## API sketch
```java
package dev.ember2d.editor.play;

/** The editor's end of the frame and input channel (decision 1A). */
public final class GameViewChannel implements Closeable {
    public static GameViewChannel listen(String token) throws IOException;
    public String environmentValue();                 // "port:token" for EMBER_EDITOR_VIEW
    public Frame latestFrame();                       // newest frame, or null; older frames dropped
    public void sendSize(int width, int height);
    public void sendInput(InputEvent e);              // mouse, scroll, key, char
    public void setDocked(boolean docked);            // the game hides or shows its window
    public record Frame(int width, int height, ByteBuffer rgba, long sequence) { }
}

public final class GameViewPanel { public void draw(Host host); }

public record AndroidDevice(String serial, String state, String model, boolean emulator) {
    public boolean usable();                          // state "device"
}

public final class AndroidSdk {
    public static AndroidSdk find(Path repoRoot, Map<String, String> env);   // null parts when missing
    public Path adb();
    public Path emulator();
}

public final class AndroidDevices {
    static List<AndroidDevice> parseDevices(String adbDevicesOutput);
    static List<String> parseAvds(String listAvdsOutput);
}

public final class AndroidPlay {                      // one flow at a time, on a worker thread
    public enum Step { STARTING_EMULATOR, BOOTING, BUILDING, LAUNCHING, RUNNING, FAILED, STOPPED }
    public void start(GameProject game, Target target);   // target: an AVD name or a device serial
    public void stop();
    public Step step();
    static String applicationId(Path androidBuildGradle);
}
```
Game side (`ember-devtools`, internal): `EditorView` (frame read-back, socket, input injection into the
game's `InputProcessor` chain, window hide and show).

### As implemented (differences from the sketch)
- `GameViewChannel.listen(boolean docked)` makes its own random token (not the F-051 link's); the
  variable is `<port>:<token>:docked` or `:window`, so the game hides its window before its first
  frame. `takeFrame()` / `release(frame)` replace `latestFrame()` (pixels are reused); a `Frame` holds
  a `byte[]`.
- The game side is `EditorView` with a `Window` interface (`GlfwGameWindow` in a game, a fake in tests).
  Forwarded input calls the window's installed GLFW callbacks, so the game's input processors and the
  F1 tools get it as if typed into its own window. If the editor cannot be reached or the channel ends,
  the game shows its window again.
- `AndroidDevice` also has the emulator's AVD name (`adb emu avd name`); `AndroidTools` wraps `adb` and
  `emulator` (fakes in tests); `AndroidPlay.start(sdk, game, androidBuildGradle, target)`.
- `PlayTargets` draws the Docked/Window toggle and the **Emulator** / **Phone** buttons (after Stop in
  the toolbar) and the Scene menu's submenus. The choices live in `play.json` beside the workspace file
  (`PlaySettings`), not in the workspace state.
- The log works back to Android 6 (API 23, the project's minimum): `logcat --pid` and `pidof` need
  Android 7 (on the API 23 image `pidof` lists every process), so the app's process is found with
  `ps -A`, then `ps`, and `logcat -v threadtime` is started before the launch and filtered by that PID.
- `GradleTaskRunner.installAndroid(project, game, serial)` (`:android:installDebug` with
  `ANDROID_SERIAL`).
- Screenshot run `--play-docked` waits until the panel received 60 frames (at most 4 minutes).

## Data model
No project files. The workspace state remembers: Docked/Window, the last emulator or device per game.
The frame channel's messages are binary: a header (type, length) then the payload; documented in the
code and tested.

## Dependencies
None new. `adb` and `emulator` are the Android SDK's own tools, run with `ProcessBuilder`; GLFW is
already in LWJGL.

## Lifecycle/resource ownership
- The frame channel lives with the F-051 link of one Play run; it closes on Stop, game exit or a new Play.
- The game-view texture is owned by the panel and disposed on Stop and editor exit.
- Processes the editor starts (`adb logcat`, Gradle) are stopped with the run; the emulator is not.

## Error handling
- No frames within 10 s of the game starting docked: the panel says so and offers **Pop out** (the
  game's window is shown).
- The channel drops: the panel shows the last frame greyed with "Disconnected".
- Android: every failed step stops the flow with its reason in Task Output and the toolbar (no device,
  boot timeout, build failed, `applicationId` not found, launch failed).

## Performance considerations
- Read-back and sending run once per frame on the game's render thread at most 60 times a second; at
  1280×720 that is 3.7 MB per frame over loopback. If the game falls below its own frame rate because of
  it, the panel shows the cost and the user can pop out. A later step may send at half size or skip frames.
- The editor uploads one texture per received frame.

## Worked example
1. Open `demo-audio`, press F5: the game plays in the Game panel. Press 1, M: sound, crossfade.
2. Pop out: the game's window appears; Dock: it returns to the panel.
3. Open `demo-input`, **Play on Emulator ▾ › ember-api23**: the emulator starts, the game installs and
   launches; the touch buttons work there; its log is in Task Output. Stop closes it.
4. With a phone plugged in (USB debugging on): **Play on Phone**.

## Acceptance criteria
- Frame channel: frames arrive in order, a slow reader gets the newest frame, a wrong token is refused
  (end-to-end test with a headless game, like `GameLinkEndToEndTest`).
- Forwarded input reaches the game's input processors with coordinates in game pixels (test).
- Resizing the panel resizes the game's back buffer (test through the channel).
- `adb devices -l` and `emulator -list-avds` outputs (fixtures: emulator, USB phone, unauthorized,
  offline, none) parse correctly; `applicationId` is read from every demo's `android/build.gradle`.
- The Android flow runs its steps in order with fake processes, and Cancel stops at each step.
- Release builds contain none of this (the existing `verifyReleaseClasspath`); Android builds unchanged.
- Passing: editor and devtools tests, `verifyModuleDependencies`, `:ember-android:assembleRelease`;
  real runs reported: docked Play on desktop, Play on Emulator with the AVD `ember-api23`.

## Tests
- **Editor:** `GameViewChannelTest`, `AndroidDevicesTest`, `AndroidSdkTest`, `AndroidPlayTest` (fake
  processes), task-argument tests.
- **Devtools:** `EditorViewTest` (frame encoding, input injection, size changes) and an end-to-end test
  with the editor's channel.
- **GL check (scripted):** a screenshot run with the game docked (`--play-docked`).
- **Manual (for the developer):** playing docked (input feel, frame rate), a real phone over USB.

## Risks/open questions
- **Frame cost (1A):** read-back stalls the GPU pipeline a little; heavy demos may lose frames docked.
  Pop out remains one click away.
- **Input fidelity:** game pads still go to the game process directly (they are not window input);
  touch is emulated with the mouse, as in the game's own window.
- **The editor and the game both play audio;** the docked game's audio is its own (unchanged).
- **Emulator start time** on a cold boot can be minutes; the flow shows progress and can be cancelled.
- **macOS:** hiding the game window may still show a Dock icon for the game process.
