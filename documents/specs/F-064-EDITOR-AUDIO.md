# F-064 — Editor Audio Panel

- Status: Implemented 2026-12-09 (decisions 1A, 2A, 3B, 4A, 5A; I-1373)
- Phase: 7 (editor Phase G)
- Module / package:
  - `tools/editor`: new package `dev.ember2d.editor.audio` (catalog, header reader, checks, player,
    panel), plus `app` (panel, menus, Scene Settings preview button) and `assets` (open target);
  - no runtime change with decision 3B (recommended);
  - with decision 5A, a new feature demo `demos/demo-audio`.
- Depends on: ADR-027, F-011 (`Audio`, `AudioCategory`, manifest types `sound` and `music`,
  `maxInstances`), F-046 (scene music `id`/`fade`/`loop`), F-054 (`AssetIndex`, Asset Preview),
  F-055 (`AssetReferenceIndex`), F-070 (code references for an ID).
- Tasks: I-1373 (third Phase G slice)

## Change request
- **Motivation:** the Phase G plan asks to "preview sound/music assets, inspect references, and
  configure supported scene/music and volume settings without replacing the runtime audio API".
  F-054 already gives the Asset Preview a bare Play/Stop for sound and music files. Scene music is
  set in Scene Settings (F-046), and there it cannot be heard.
- **Findings in the code (2026-12-09), which correct the first draft:**
  - **`AudioCategory` has exactly three values:** `MASTER`, `MUSIC` and `SFX`. There are no
    game-defined categories. Sounds use master × sfx and music uses master × music, each times the
    call's own volume (F-011).
  - **Volumes are not in any asset file.** Games set them at run time, for example from an options
    screen (`audio.setVolume(AudioCategory.MUSIC, v)`, as in the platformer demos). The panel's
    volumes are therefore a preview setting only.
  - **The crossfade is linear:**
    - `playMusic(id, fade, loop)` fades the new track from 0 to 1 over `fade` seconds;
    - at the same time, the old track fades from its current level to 0 and then stops;
    - a fade of 0 switches at once;
    - each track's volume is master × music × its fade level.
    The runtime has no default crossfade time: the time is the call's argument (scene files carry
    their own `fade`).
  - **The runtime audio class is internal** (`audio.internal.GdxAudio`), so the editor cannot use it
    (ARCHITECTURE rule 11). The editor plays files with libGDX `Sound` and `Music`, as F-054 does.
  - **Every audio file in `demos/` is WAV** (75 files, all 16-bit PCM, mono, 22050 Hz); the repo has
    no OGG or MP3. Nine demos have sound or music.
  - **Most sounds are played from code** (`audio.play("sfx.jump")`), so the F-055 index (asset files
    only) would call almost every sound unused. An "unused" check must also look for the ID as a string
    literal in the game's Java sources, as F-070 does for scene IDs.
  - **Android:** libGDX plays `Sound` through `SoundPool`, which holds the whole decoded sound in
    memory and fails on large ones (about 1 MB of decoded PCM per sound). That is the real reason a
    long sound effect should be music.
- **Affected specifications:** F-011, F-046, F-054 (no format or behaviour change).
- **Impacted data and APIs:** nothing new is written. Scene music is still written only through the
  existing Scene Settings fields.

## Goal
Find, hear and check a game's sounds and music, hear the scene's music with its fade, and try a
crossfade, without starting the game.

## Decisions (approved 2026-12-09: 1A, 2A, 3B, 4A, 5A)
1. **Where the panel lives:**
   - **A (recommended):** a dockable **Audio** panel beside Assets (View › Audio), showing the
     selected game's sound and music assets. Left side: the list. Right side: the selected item's
     details, player, Used by and checks, then the crossfade test. Sound and music entries in the
     Assets panel get **Open in Audio panel**. The Asset Preview keeps its plain Play/Stop.
   - **B:** no new panel. Extend the Asset Preview's sound and music preview with the details,
     volumes and checks, and put the crossfade test in the Asset Preview of a music file.
2. **Durations:**
   - **A (recommended):** read them from file headers:
     - WAV: the `fmt `/`data` chunks;
     - OGG Vorbis: the identification header gives the sample rate, and the last page's granule
       position gives the sample count (reads the first and last 64 KB only);
     - MP3: shown as "-" (no cheap exact length).
     The OGG reader is tested with a small OGG file built byte by byte in the test, since the repo has
     none.
   - **B:** WAV only; OGG and MP3 show "—".
3. **Crossfade test and scene music fades:**
   - **A:** move the fade math out of `GdxAudio` into a small public `dev.ember2d.audio.MusicFade`
     (fade levels over time), used by both. This touches runtime audio code, which runs on Android.
   - **B (recommended):** the editor applies the same linear fade (F-011, quoted above) to two libGDX
     `Music` objects. A test pins the formula: incoming level min(1, t / fade); outgoing level
     max(0, start − t / fade). No runtime change. If F-011's fade ever changes, both places must
     change; the test and the spec name both.
4. **Scene music preview:**
   - **A (recommended):** Scene Settings › Music gets a **Preview** button (and Stop). It plays the
     scene's track in the editor with its `fade` (fading in) and `loop` settings, at the panel's
     preview volumes. The Audio panel's Used by line for a music asset reads, for example,
     "scenes/main.scene.json - music, fade 1.0 s, loop".
   - **B:** preview only from the Audio panel (select the track; no button in Scene Settings).
5. **Demo:**
   - **A (recommended):** a small feature demo `demos/demo-audio`:
     - two music loops and three sound effects, generated for the project (simple synthesized tones,
       CC0, listed in `ART-CREDITS.txt`), in WAV and checked in;
     - a scene file `scene.main` with music (`fade` 1.0, `loop` true);
     - keys `1`–`3` play the sounds;
     - `M` crossfades to the other track (fade 1.5 s);
     - `[` and `]` change the music volume, `-` and `=` the sfx volume;
     - the screen shows the current track and both volumes.
     Existing demos are not changed.
   - **B:** no demo; use the nine existing demos with audio, read-only.

## Scope
- **`AudioCatalog`** (pure, no GL):
  - built from `AssetIndex` (F-054), `AssetReferenceIndex` (F-055) and the game's `core/src/main` Java
    files;
  - one `AudioItem` per manifest entry of type `sound` or `music`, with its ID, type, path, bytes,
    header info (`AudioInfo`: format, sample rate, channels, bits, seconds or null), category (`SFX`
    or `MUSIC`), `maxInstances` for sounds, and its users:
    - asset users from F-055 (scene files as music, components, data);
    - code users: file and line of each string literal naming the ID.
- **`AudioHeaders`:** WAV and OGG readers (decision 2), never reading more than 64 KB at each end.
- **Checks** (`AudioCheck`: severity, ID, text):
  - **Error:**
    - the file is missing;
    - the extension is not `wav`, `ogg` or `mp3`;
    - a WAV that is not PCM, or not 8- or 16-bit (libGDX reads only those);
    - a header the reader cannot parse ("cannot be read: …").
  - **Warning:**
    - a sound effect whose decoded size (seconds × rate × channels × 2) is over 1 MB: "Large sound
      effect (2.4 MB decoded; Android's SoundPool limit is about 1 MB): make it music or shorten it";
    - when the size is unknown (MP3), the file size is used against 1 MB instead.
  - **Info (not sent to Problems):** not used by any asset file, by any string literal in the
    game's code, or by the ID as a whole word in its text data files (JSON other than the manifest, ink,
    Tiled, text): "sfx.old is not used by an asset or by code".
- **`AudioPlayer`** (owns the libGDX objects):
  - one music at a time (two during a crossfade);
  - sounds may overlap, at most 8 at once (oldest stopped);
  - preview volumes: master, music and sfx sliders, applied as master × category;
  - loop toggle and a progress bar for music (position / duration when the duration is known);
  - loaded objects are kept for at most the selected item and the two crossfade tracks, and the rest
    are disposed.
- **Crossfade test:**
  - pick **From** and **To** music and the seconds (default 1.0);
  - **Start** plays From, and **Crossfade** fades to To with the decision-3 fade;
  - the meters show both tracks' current levels.
- **Panel (decision 1A):**
  - the list has a filter, Sound/Music toggles, and columns ID, length, format, size and checks icon;
  - details show the path, the format line ("WAV PCM 16-bit, mono, 22050 Hz, 2.75 s, 121 KB"),
    category, `maxInstances`, Play/Stop/Loop, Used by (click opens the user as in F-055) and the
    checks;
  - **Problems:** errors and warnings while the panel is open;
  - the panel reads the catalog again when the asset index refreshes (after saves, imports and
    renames).
- **Scene Settings:** the Preview button (decision 4A).
- **Assets panel:** **Open in Audio panel** for `sound`/`music` items.
- **Screenshot run:** `EditorMain --screenshot … --audio [--select <id>]` writes `audio.png`.
- **Built-in demos:** nothing in this feature writes files, so demos behave like any game.

## Non-goals
- No audio editing, trimming, normalising or format conversion.
- No new volume settings format. A game's volumes stay in its own player settings (F-013).
- No runtime change (with decision 3B), no OGG/MP3 decoding for duration beyond headers.
- No live control of a running game's audio (the F-047 link is unchanged).

## User-facing behaviour
- **Selecting `music.level` in `demo-platformer`:**
  - Details read "WAV PCM 16-bit, mono, 22050 Hz, 16.0 s, 705 KB — music".
  - Play plays it with a progress bar.
  - Used by lists the code line naming it (the demo starts its music from code). A game whose scene
    file sets the music also lists that scene file.
- **A 2.5 s sound at 44100 Hz stereo:** "Large sound effect (0.4 MB decoded)" is not shown; a 30 s
  stereo 44100 Hz sound is (5.3 MB decoded).
- **Scene Settings › Music › Preview:** the track fades in over the scene's fade time and loops if
  Loop is on. Stop fades nothing; it stops at once.
- **Crossfade test** from `music.calm` to `music.storm` over 1.5 s: the From meter falls to 0 as the
  To meter rises to 1, and then From stops.
- **No audio device** (`Gdx.audio` null or a device error): the list, details and checks work;
  Play, Preview and Crossfade are disabled with "Audio output is not available".

## API sketch
```java
package dev.ember2d.editor.audio;

/** What a file's header says; seconds null when unknown. */
public record AudioInfo(String format, int sampleRate, int channels, int bits, Float seconds) {
    public Long decodedBytes();               // seconds × rate × channels × 2, or null
}

public final class AudioHeaders {
    public static AudioInfo read(Path file) throws IOException;   // WAV, OGG, MP3 (format only)
}

public record AudioItem(String id, String type, String path, long bytes, AudioInfo info,
        AudioCategory category, int maxInstances, List<AssetRef> assetUsers, List<CodeUse> codeUsers) {
    public record CodeUse(Path file, int line, String text) { }
}

public record AudioCheck(Severity severity, String id, String text) {
    public enum Severity { ERROR, WARNING, INFO }
}

public final class AudioCatalog {
    public static AudioCatalog build(Path gameRoot, AssetIndex assets, AssetReferenceIndex refs);
    public List<AudioItem> items();
    public AudioItem item(String id);
    public List<AudioCheck> checks();
}

/** The linear fade F-011 uses (decision 3B). */
final class MusicFadeMath {
    static float fadeIn(float t, float seconds);                  // min(1, t / seconds); 1 when seconds <= 0
    static float fadeOut(float start, float t, float seconds);   // max(0, start − t / seconds)
}

public final class AudioPlayer implements Disposable {
    public boolean available();
    public void setVolume(AudioCategory category, float volume);
    public void playSound(AudioItem item);
    public void playMusic(AudioItem item, float fadeSeconds, boolean loop);
    public void crossfade(AudioItem to, float seconds);
    public void stop();
    public void update(float delta);                               // fades and the sound limit
    public float musicPosition();
    public float[] levels();                                       // current and outgoing fade levels
}

public final class AudioPanel {
    public interface Host { /* game root, asset and reference index, open a user (F-055) */ }
    public void draw(Host host);
    public List<String> problems();
}
```
Runtime: none (decision 3B). Decision 3A would add `dev.ember2d.audio.MusicFade` (public, used by
`GdxAudio`).

## Data model
No files written. Scene music is still `"music": {"id": …, "fade": …, "loop": …}` (F-046), set by
Scene Settings. Panel volumes and the Sound/Music toggles are kept per editor session only.

## Dependencies
None new (libGDX audio is already in the editor through `ember-desktop`).

## Lifecycle/resource ownership
`AudioPlayer` owns every `Sound` and `Music` it creates. It disposes them:
- when the selection changes (keeping the crossfade tracks);
- when the game changes;
- when the panel is closed;
- when the editor exits.
The Scene Settings preview uses the same player, so only one music plays at a time across the editor.

## Error handling
- An unreadable header: an error check on that item. Playback can still be tried.
- A file that libGDX cannot decode: "Could not play: …" in the details, logged once. Nothing crashes.
- No audio device: playback is disabled with a message; everything else works.

## Performance considerations
- Headers are read once per catalog build, at most 128 KB per file, and cached by size and modified
  time.
- Code use search walks `core/src/main` Java files once per build. The limit and the caching follow F-070.
- Decoding happens only when a file is played.

## Worked example
1. Open `demo-audio`, then View › Audio. The list has `music.calm`, `music.storm`, `sfx.blip`,
   `sfx.chime` and `sfx.thud`.
2. Select `music.calm`: the format line, Used by "scenes/main.scene.json - music, fade 1.0 s, loop" and code use
   in `MainScene.java`. Play it, and lower Music to 50 %.
3. Crossfade test: From `music.calm`, To `music.storm`, 1.5 s: Start, then Crossfade.
4. Scene panel › Scene Settings › Music › Preview: `music.calm` fades in over 1 s.
5. Press F5 and press `M` in the game: the same crossfade.

## Acceptance criteria
- Every `sound` and `music` entry of every demo manifest is listed with the right type, category and
  a WAV duration within 0.01 s of `data` bytes ÷ byte rate (test).
- An OGG file built in the test reads its sample rate and length.
- The checks are right for the test cases:
  - non-PCM WAV;
  - 24-bit WAV;
  - a large sound effect;
  - an unknown extension;
  - a missing file;
  - unused, and the same ID used only from code (not unused).
- Used by lists a scene's music and code lines (test).
- The fade formula test matches F-011's numbers. The player disposes every object it created after
  20 selections (test with a fake audio backend).
- With no audio device the panel draws without playback (test of `available()` with the fake).
- Passing: editor, ember-core and demo tests, `verifyModuleDependencies`,
  `:ember-android:assembleRelease` and, with 5A, `:demos:demo-audio:android:assembleRelease`.

## Tests
- **Editor:**
  - `AudioHeadersTest`: demo WAVs, generated WAVs (8/16/24-bit, stereo, non-PCM), a hand-built OGG,
    MP3 format only;
  - `AudioCatalogTest`: items, categories, `maxInstances`, users from assets and code, checks;
  - `MusicFadeMathTest`;
  - `AudioPlayerTest`: a fake backend; sound limit 8, disposal, crossfade levels over time, no device.
- **Demo (5A):** a headless test that the manifest has the two tracks and three sounds, the scene file
  names `music.calm` with fade 1.0 and loop, and the WAV headers are PCM 16-bit.
- **GL check (scripted):** `EditorMain --screenshot … --audio --select music.calm` for `demo-audio`
  and `demo-platformer`.
- **Manual (for the developer):** listening (Play, Loop, volumes, crossfade and Scene Settings
  Preview), and the demo on the Android emulator.

## Risks/open questions
- **Two fade implementations (3B):** the editor copies a five-line formula. The test pins it, and
  F-011 is the reference. Decision 3A removes the copy but changes runtime audio code.
- **SoundPool limit:** the 1 MB figure is approximate and differs between Android versions. The
  check is a warning, not an error.
- **Desktop audio device:** an editor started on a machine without output must not fail; this is
  tested with the fake backend only. Real device loss is a manual check.
- **Generated demo audio (5A):** simple tones, so the demo is about the editor, not the sound.

## Implementation notes (2026-12-09)
- **Data files count as users.** F-055's reference index does not read every field that can name a
  sound: weather entries (`climate/weather.json`) and ink tags (`"^sfx: sfx.pop"`) were reported as
  unused. The catalog also finds the ID as a whole word in the game's text data files, shown under
  Used by with the file and line. Files F-055 already lists are not repeated. With this, the demos' only
  unused sounds are `sfx.empty`, `sfx.impact` and `sfx.level_clear` (demo-gold-in-shadows), `sfx.blip`
  (demo-novel) and `sfx.step` (demo-rpg); a test pins that list.
- **Players and fakes.** `AudioPlayer` plays through a small package-private `AudioBackend` (libGDX
  `Sound`/`Music` in the editor, a fake in tests); the spec's `available()`/disposal tests use the fake.
- **Screenshot flag:** `--audio [--select <id>]` as specified; `--select` needs `--audio`.
