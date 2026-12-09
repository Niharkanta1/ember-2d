package dev.ember2d.editor.audio;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.audio.AudioCategory;
import dev.ember2d.editor.assets.AssetIndex;
import dev.ember2d.editor.assets.AssetReferenceIndex;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A game's sound and music: items, users in assets and code, and the checks (F-064). */
class AudioCatalogTest {

    @TempDir
    Path game;

    AudioCatalog build() throws IOException {
        Path assets = game.resolve("core/assets");
        AssetIndex index = AssetIndex.scan(assets);
        return AudioCatalog.build(game, index, AssetReferenceIndex.build(assets, index, null), null);
    }

    void setUp() throws IOException {
        Path a = game.resolve("core/assets");
        AudioFiles.wav(a.resolve("music/calm.wav"), 1, 22050, 4f);
        AudioFiles.ogg(a.resolve("music/storm.ogg"), 2, 44100, 44100L * 60, 1000);
        AudioFiles.wav(a.resolve("sfx/blip.wav"), 1, 22050, 0.2f);
        AudioFiles.wav(a.resolve("sfx/rain.wav"), 2, 44100, 30f);
        AudioFiles.wav(a.resolve("sfx/float.wav"), 3, 1, 44100, 32, 1000);
        AudioFiles.wav(a.resolve("sfx/old.wav"), 1, 22050, 0.2f);
        Files.writeString(a.resolve("sfx/odd.flac"), "fLaC");
        Files.writeString(a.resolve("manifest.json"), """
                { "version": 1, "assets": [
                  {"id": "music.calm", "path": "music/calm.wav", "type": "music", "group": "global"},
                  {"id": "music.storm", "path": "music/storm.ogg", "type": "music", "group": "global"},
                  {"id": "sfx.blip", "path": "sfx/blip.wav", "type": "sound", "group": "global", "maxInstances": 4},
                  {"id": "sfx.rain", "path": "sfx/rain.wav", "type": "sound", "group": "global"},
                  {"id": "sfx.float", "path": "sfx/float.wav", "type": "sound", "group": "global"},
                  {"id": "sfx.old", "path": "sfx/old.wav", "type": "sound", "group": "global"},
                  {"id": "sfx.odd", "path": "sfx/odd.flac", "type": "sound", "group": "global"},
                  {"id": "sfx.gone", "path": "sfx/gone.wav", "type": "sound", "group": "global"},
                  {"id": "scene.main", "path": "scenes/main.scene.json", "type": "scene", "group": "global"}
                ] }
                """);
        Files.createDirectories(a.resolve("scenes"));
        Files.writeString(a.resolve("scenes/main.scene.json"), """
                { "version": 1, "settings": { "music": { "id": "music.calm", "fade": 1.5, "loop": true } },
                  "entities": [] }
                """);
        Path src = game.resolve("core/src/main/java/g/Main.java");
        Files.createDirectories(src.getParent());
        Files.writeString(src, """
                package g;
                class Main {
                    void f(dev.ember2d.audio.Audio audio) {
                        audio.play("sfx.blip");
                        audio.play("sfx.rain"); audio.play("sfx.float"); audio.play("sfx.odd");
                        audio.playMusic("music.storm", 1.5f);
                    }
                }
                """);
    }

    @Test
    void listsEverySoundAndMusicWithCategoryHeaderLimitAndUsers() throws IOException {
        setUp();
        AudioCatalog c = build();
        assertThat(c.items()).extracting(AudioItem::id).containsExactlyInAnyOrder("music.calm", "music.storm",
                "sfx.blip", "sfx.rain", "sfx.float", "sfx.old", "sfx.odd", "sfx.gone");
        assertThat(c.musicIds()).containsExactlyInAnyOrder("music.calm", "music.storm");
        AudioItem calm = c.item("music.calm");
        assertThat(calm.category()).isEqualTo(AudioCategory.MUSIC);
        assertThat(calm.seconds()).isEqualTo(4f);
        assertThat(calm.sceneMusic()).containsExactly("scenes/main.scene.json - music, fade 1.5 s, loop");
        assertThat(calm.assetUsers()).hasSize(1);
        assertThat(c.item("music.storm").seconds()).isEqualTo(60f);
        AudioItem blip = c.item("sfx.blip");
        assertThat(blip.category()).isEqualTo(AudioCategory.SFX);
        assertThat(blip.maxInstances()).isEqualTo(4);
        assertThat(blip.codeUsers()).singleElement().satisfies(u -> {
            assertThat(u.line()).isEqualTo(4);
            assertThat(u.text()).isEqualTo("audio.play(\"sfx.blip\");");
        });
    }

    @Test
    void checksFollowTheRules() throws IOException {
        setUp();
        AudioCatalog c = build();
        assertThat(c.checks()).extracting(AudioCheck::message).containsExactlyInAnyOrder(
                "sfx.rain: Large sound effect (5.0 MB decoded; Android's SoundPool limit is about 1 MB): make it "
                        + "music or shorten it",
                "sfx.float: WAV float is not played by libGDX; save it as 16-bit PCM WAV or as OGG",
                "sfx.old: not used by an asset or by code",
                "sfx.odd: .flac files are not played by libGDX; use WAV, OGG or MP3",
                "sfx.gone: the file sfx/gone.wav is missing");
        assertThat(c.checks("sfx.old")).singleElement().extracting(AudioCheck::severity)
                .isEqualTo(AudioCheck.Severity.INFO);
        assertThat(c.checks("music.calm")).as("used only by a scene file: not unused").isEmpty();
    }

    @Test
    void aDataFileNamingTheIdCountsAsAUse() throws IOException {
        setUp();
        Files.createDirectories(game.resolve("core/assets/climate"));
        Files.writeString(game.resolve("core/assets/climate/weather.json"), "{ \"rain\": { \"sound\": \"sfx.old\" } }\n");
        AudioCatalog c = build();
        assertThat(c.checks("sfx.old")).isEmpty();
        assertThat(c.item("sfx.old").codeUsers()).singleElement().satisfies(u -> {
            assertThat(u.file().getFileName().toString()).isEqualTo("weather.json");
            assertThat(u.line()).isEqualTo(1);
        });
        assertThat(c.item("music.calm").codeUsers()).as("the scene file is already an asset user").isEmpty();
        assertThat(AudioCatalog.wordAt("^sfx: sfx.pop", "sfx.pop")).isEqualTo(6);
        assertThat(AudioCatalog.wordAt("sfx.pop2 sfx.popcorn", "sfx.pop")).isEqualTo(-1);
        assertThat(AudioCatalog.wordAt("my.sfx.pop", "sfx.pop")).isEqualTo(-1);
    }

    @Test
    void demoSoundsNamedInCodeInkOrDataAreUsedAndNoDemoHasErrors() throws IOException {
        java.util.List<String> unused = new java.util.ArrayList<>();
        try (var games = Files.list(AudioHeadersTest.DEMOS)) {
            for (Path g : games.sorted().toList()) {
                Path assets = g.resolve("core/assets");
                if (!Files.isRegularFile(assets.resolve("manifest.json"))) {
                    continue;
                }
                AssetIndex index = AssetIndex.scan(assets);
                AudioCatalog c = AudioCatalog.build(g, index, AssetReferenceIndex.build(assets, index, null), null);
                c.checks().forEach(k -> unused.add(g.getFileName() + " " + k.message()));
            }
        }
        assertThat(unused).as("the only sounds no asset or code names").containsExactlyInAnyOrder(
                "demo-gold-in-shadows sfx.empty: not used by an asset or by code",
                "demo-gold-in-shadows sfx.impact: not used by an asset or by code",
                "demo-gold-in-shadows sfx.level_clear: not used by an asset or by code",
                "demo-novel sfx.blip: not used by an asset or by code",
                "demo-rpg sfx.step: not used by an asset or by code");
    }

    @Test
    void headersAreCachedBetweenBuildsUntilAFileChanges() throws IOException {
        setUp();
        AudioCatalog first = build();
        Path assets = game.resolve("core/assets");
        AssetIndex index = AssetIndex.scan(assets);
        AudioFiles.wav(assets.resolve("music/calm.wav"), 1, 22050, 8f);
        Files.setLastModifiedTime(assets.resolve("music/calm.wav"),
                java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 5000));
        AudioCatalog second = AudioCatalog.build(game, AssetIndex.scan(assets), null, first);
        assertThat(second.item("music.calm").seconds()).isEqualTo(8f);
        assertThat(second.item("music.storm").info()).isSameAs(first.item("music.storm").info());
        assertThat(index.items()).isNotEmpty();
    }

    @Test
    void everyDemoSoundAndMusicIsListedWithItsLength() throws IOException {
        Path platformer = AudioHeadersTest.DEMOS.resolve("demo-platformer");
        Path assets = platformer.resolve("core/assets");
        AssetIndex index = AssetIndex.scan(assets);
        AudioCatalog c = AudioCatalog.build(platformer, index, AssetReferenceIndex.build(assets, index, null), null);
        assertThat(c.item("music.level").seconds()).isEqualTo(16f, org.assertj.core.api.Assertions.within(0.01f));
        assertThat(c.item("music.level").codeUsers()).isNotEmpty();
        assertThat(c.checks()).filteredOn(k -> k.severity() != AudioCheck.Severity.INFO).isEmpty();
    }
}
