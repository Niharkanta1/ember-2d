# F-064 — Editor Audio Panel

- Status: Draft (awaiting approval; I-1373)
- Phase: 7 (editor Phase G)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-011 (audio, `Audio`, `AudioCategory`, sound and music assets), F-046 (scene
  music settings), F-054 (asset browser), F-055 (references)
- Tasks: I-1373 (third Phase G slice)

## Change request
- **Motivation:** The Phase G plan asks to "preview sound/music assets, inspect references, and
  configure supported scene/music and volume settings without replacing the runtime audio API".
  F-054 adds basic play/stop. Scene music is set in Scene Settings (F-046).
- **Requirement change:**
  1. An **Audio panel** lists sound (`sfx.*`) and music (`music.*`) assets with duration, format,
     size and category.
     - **Playback:** play, stop and loop.
     - **Volume:** a preview volume per category (master, music, sfx, plus other `AudioCategory`
       values), as the game's settings would apply them.
  2. **Used by** (from F-055): scenes using it as music, components or data referencing the id.
  3. **Scene music preview:**
     - The scene's music with its `fade` and `loop` settings (F-046).
     - A "Crossfade test" between two music assets, with the runtime's crossfade time.
  4. **Checks:**
     - files the platform may not play: `.ogg` is fine on both; `.mp3` music on Android is fine;
       anything else is listed per the F-011 rules;
     - very large sound effects (should be music);
     - unused audio (F-055).
- **Affected specifications:** F-011 (no change), F-054 (shared playback).
- **Impacted data and APIs:** none written, except Scene Settings music through the existing F-046
  fields.
- **Risks:** the editor's libGDX audio device on machines without audio output. Playback is then
  disabled, with a message.
- **Tests:** `AudioCatalogTest` (lists, durations from headers where cheap, checks), and a manual
  check.
- **Rollout:** editor only.

## Goal
Find, hear and check game audio, and set scene music, without starting the game.

## Scope
- **`AudioCatalog`:** built from `AssetIndex` (F-054) and `AssetReferenceIndex` (F-055).
  - Durations come from the headers of WAV and OGG files. When a duration is not cheap to read, it
    shows as "—".
- **Playback:** libGDX `Sound` and `Music` in the editor process. One music at a time; sounds may
  overlap.
  - Category volumes are applied the same way `Audio` applies them: product of master and category.
- **Crossfade test:** reproduces `Audio`'s crossfade using the public API with a preview context,
  if possible. Otherwise it is a simple timed fade, marked "approximation".

## Non-goals
- No audio editing, trimming, normalising or format conversion.
- No new audio settings format; game volume settings stay in player settings (F-013).

## User-facing behaviour
- **Selecting `music.forest`:** it plays with a progress bar. Used by shows "scene main (music,
  fade 1.0, loop)".
- **A 6 MB `sfx.explosion.wav`:** shows "Large sound effect: consider music or compression".

## API sketch
```java
record AudioItem(String id, String type, Path file, long bytes, Float seconds, String category) { }
final class AudioCatalog { static AudioCatalog build(AssetIndex assets, AssetReferenceIndex refs); List<AudioItem> items(); List<String> checks(); }
final class AudioPreview implements Disposable { void play(AudioItem item, boolean loop, float volume); void stop(); void crossfade(AudioItem from, AudioItem to, float seconds); }
```

## Data model
No files written, except the F-046 scene music fields.

## Dependencies
None new.

## Lifecycle/resource ownership
`AudioPreview` owns loaded sounds and music. It stops and disposes them on selection change, game
close and exit.

## Error handling
Undecodable files show an error. A missing audio device disables playback with a message.

## Performance considerations
Header reads only. Audio decodes when played.

## Worked example
Open a demo with music, play tracks, try the crossfade test, then in a generated game set the scene
music in Scene Settings and press F5.

## Acceptance criteria
- Every sound and music asset is listed with the right type and category, and plays.
- Checks and Used by are correct (tests).
- Nothing leaks after 20 selections.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `AudioCatalogTest` (WAV and OGG header durations, checks).
- Manual.

## Risks/open questions
- **Overlap with F-054:** this panel could be folded into F-054's audio preview, keeping only the
  checks and crossfade test here. Recommendation: keep F-064 small, or merge it into F-054 if you
  prefer fewer tasks.
- **Category list** comes from `AudioCategory`. Game-defined categories, if supported, are read from
  the manifest/settings; implementation checks this.
