package dev.ember2d.tools.assets;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** {@link ManifestTool#suggest}: what Update Manifest would add, without writing (F-054). */
class ManifestToolTest {

    private static final Path REPO = Path.of(System.getProperty("ember.repo", "../.."));

    @TempDir
    Path dir;

    @ParameterizedTest
    @ValueSource(strings = {"demo-ai", "demo-platformer", "demo-rpg"})
    void suggestionsAreExactlyWhatUpdateAdds(String demo) throws IOException {
        Path assets = copy(REPO.resolve("demos/" + demo + "/core/assets"));
        Files.delete(assets.resolve("manifest.json"));

        Map<String, ManifestTool.Suggestion> suggested = ManifestTool.suggest(assets);
        assertThat(Files.exists(assets.resolve("manifest.json"))).as("suggest writes nothing").isFalse();
        ManifestTool.update(assets, false);

        Map<String, JsonValue> added = new LinkedHashMap<>();
        for (JsonValue e = new JsonReader().parse(Files.readString(assets.resolve("manifest.json")))
                .get("assets").child; e != null; e = e.next) {
            added.put(e.getString("path"), e);
        }
        for (ManifestTool.Suggestion s : suggested.values()) {
            JsonValue entry = added.get(s.path());
            if (s.id() == null) {
                assertThat(entry).as(s.path() + " is not added").isNull();
            } else {
                assertThat(entry).as(s.path()).isNotNull();
                assertThat(entry.getString("id")).as(s.path()).isEqualTo(s.id());
                assertThat(entry.getString("type")).as(s.path()).isEqualTo(s.type());
            }
        }
        assertThat(suggested.keySet()).containsAll(added.keySet());
        assertThat(ManifestTool.suggest(assets).values()).as("nothing left to add")
                .allMatch(s -> s.id() == null);
    }

    @Test
    void filesLoadedByAnotherAssetNameTheirLoader() throws IOException {
        Path assets = copy(REPO.resolve("demos/demo-ai/core/assets"));
        Map<String, ManifestTool.Suggestion> suggested = ManifestTool.suggest(assets);
        // demo-ai lists every asset; its atlas pages and particle images are left to their loaders
        for (ManifestTool.Suggestion s : suggested.values()) {
            assertThat(s.id()).as(s.path()).isNull();
        }
        assertThat(suggested.get("gfx/fx.png").loadedBy()).isEqualTo("gfx/fx.atlas");
        assertThat(suggested.get("fx/dot.png").loadedBy()).isEqualTo("fx/hit.p");
        assertThat(suggested.get("ART-CREDITS.txt").loadedBy()).isNull();
    }

    @Test
    void idsAreMadeUniqueAgainstTheManifest() throws IOException {
        Path assets = dir.resolve("assets");
        Files.createDirectories(assets.resolve("gfx"));
        Files.writeString(assets.resolve("manifest.json"),
                "{ \"version\": 1, \"assets\": [ {\"id\": \"tex.boss\", \"path\": \"old/boss.png\", \"type\": \"texture\"} ] }",
                StandardCharsets.UTF_8);
        Files.write(assets.resolve("gfx/boss.png"), new byte[] {1});

        assertThat(ManifestTool.suggest(assets).get("gfx/boss.png").id()).isEqualTo("tex.boss_2");
    }

    @Test
    void idForMatchesTheIdsUpdateGives() throws IOException {
        Path assets = dir.resolve("assets");
        Files.createDirectories(assets.resolve("gfx/items"));
        Files.writeString(assets.resolve("manifest.json"), "{ \"version\": 1, \"assets\": [] }", StandardCharsets.UTF_8);
        for (String f : List.of("gfx/items/coin.png", "sfx/jump.wav", "music/theme.ogg", "anim/hero.clips.json",
                "fonts/ui.ttf", "maps/level1.tmx", "prefabs/enemies/bat.json")) {
            Files.createDirectories(assets.resolve(f).getParent());
            Files.write(assets.resolve(f), new byte[] {1});
        }
        Map<String, ManifestTool.Suggestion> suggested = ManifestTool.suggest(assets);
        for (ManifestTool.Suggestion s : suggested.values()) {
            if (s.id() != null) {
                assertThat(ManifestTool.idFor(assets, s.path(), Set.of())).as(s.path()).isEqualTo(s.id());
            }
        }
        assertThat(ManifestTool.idFor(assets, "gfx/items/coin.png", Set.of("tex.items_coin")))
                .isEqualTo("tex.items_coin_2");
        assertThat(ManifestTool.idFor(assets, "NOTES.txt", Set.of())).isNull();
    }

    @Test
    void uiLayoutsGetTheUiType() throws IOException {
        Path assets = dir.resolve("assets");
        Files.createDirectories(assets.resolve("ui/menus"));
        Files.writeString(assets.resolve("manifest.json"), "{ \"version\": 1, \"assets\": [] }", StandardCharsets.UTF_8);
        Files.writeString(assets.resolve("ui/menus/Title.ui.json"), "{}", StandardCharsets.UTF_8);
        Files.writeString(assets.resolve("ui/hud.ui.json"), "{}", StandardCharsets.UTF_8);

        Map<String, ManifestTool.Suggestion> suggested = ManifestTool.suggest(assets);
        assertThat(suggested.get("ui/menus/Title.ui.json").id()).isEqualTo("ui.title");
        assertThat(suggested.get("ui/menus/Title.ui.json").type()).isEqualTo("ui");
        assertThat(suggested.get("ui/hud.ui.json").id()).isEqualTo("ui.hud");
        assertThat(ManifestTool.idFor(assets, "ui/hud.ui.json", Set.of())).isEqualTo("ui.hud");
    }

    private Path copy(Path from) throws IOException {
        Path to = dir.resolve("assets");
        try (Stream<Path> walk = Files.walk(from)) {
            for (Path p : walk.toList()) {
                Path t = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(t);
                } else {
                    Files.copy(p, t);
                }
            }
        }
        return to;
    }
}
