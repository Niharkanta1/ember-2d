package dev.ember2d.editor.health;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.assets.AssetIndex;
import dev.ember2d.editor.assets.AssetReferenceIndex;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Project Health rows (F-055). */
class ProjectHealthTest {

    @TempDir
    Path assets;

    void write(String path, String text) throws IOException {
        Path file = assets.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    static Path repoRoot() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.exists(p.resolve("settings.gradle"))) {
            p = p.getParent();
        }
        return p;
    }

    @Test
    void eachGroupFromAFixture() throws IOException {
        write("manifest.json", "{ \"version\": 1, \"assets\": ["
                + "{\"id\": \"tex.coin\", \"path\": \"gfx/coin.png\", \"type\": \"texture\"},"
                + "{\"id\": \"tex.unused\", \"path\": \"gfx/unused.png\", \"type\": \"texture\"},"
                + "{\"id\": \"tex.gone\", \"path\": \"gfx/gone.png\", \"type\": \"texture\"},"
                + "{\"id\": \"atlas.items\", \"path\": \"gfx/items.atlas\", \"type\": \"atlas\"},"
                + "{\"id\": \"scene.main\", \"path\": \"scenes/main.scene.json\", \"type\": \"scene\"}] }");
        write("gfx/coin.png", "x");
        write("gfx/unused.png", "x");
        write("gfx/items.atlas", "\nitems.png\nsize: 1,1\ngem\n");
        write("gfx/items.png", "x");
        write("scenes/main.scene.json", "{ \"entities\": [ { \"id\": \"e1\", \"components\": { \"Sprite\": "
                + "{ \"regionId\": \"tex.coin\" }, \"A\": { \"r\": \"atlas.items/ruby\" }, \"B\": { \"t\": \"tex.typo\" } } } ] }");
        write("prefabs/bad.json", "{ ");
        write("maps/m.tmx", "<map><imagelayer id=\"1\"><image source=\"nope.png\"/></imagelayer></map>");

        AssetIndex index = AssetIndex.scan(assets);
        BuildChecks.Result build = new BuildChecks.Result(List.of("No Gradle wrapper"), List.of("Java: x"));
        List<HealthItem> items = ProjectHealth.check(index, AssetReferenceIndex.build(assets, index, null),
                "component-schema.json is missing", build);

        assertThat(items).extracting(HealthItem::group).containsExactly(
                HealthItem.Group.MISSING_ID, HealthItem.Group.MISSING_REGION, HealthItem.Group.MISSING_FILE,
                HealthItem.Group.MISSING_FILE, HealthItem.Group.UNREADABLE, HealthItem.Group.SCHEMA,
                HealthItem.Group.BUILD, HealthItem.Group.BUILD, HealthItem.Group.UNUSED);
        assertThat(items.get(0).message()).isEqualTo("scene main · entity (e1) · B.t = \"tex.typo\": not in the manifest");
        assertThat(items.get(0).opener().key()).isEqualTo("e1");
        assertThat(items.get(1).message()).contains("has no region \"ruby\"");
        assertThat(items.get(2).message()).isEqualTo("maps/m.tmx · image: maps/nope.png does not exist");
        assertThat(items.get(3).message()).contains("tex.gone points to gfx/gone.png");
        assertThat(items.get(4).file()).isEqualTo("prefabs/bad.json");
        assertThat(items.get(8).message()).isEqualTo("tex.unused (texture, gfx/unused.png)");
        assertThat(items).filteredOn(i -> i.group() == HealthItem.Group.UNUSED).extracting(HealthItem::message)
                .noneMatch(m -> m.startsWith("scene.main"))
                .noneMatch(m -> m.startsWith("tex.coin"));
        assertThat(ProjectHealth.isProblem(items.get(6), build)).isTrue();
        assertThat(ProjectHealth.isProblem(items.get(7), build)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"demo-rpg", "demo-platformer", "demo-editor-features", "demo-scene-settings"})
    void builtInDemosHaveNoBrokenReferences(String demo) throws IOException {
        Path dir = repoRoot().resolve("demos/" + demo + "/core/assets");
        AssetIndex index = AssetIndex.scan(dir);
        List<HealthItem> items = ProjectHealth.check(index, AssetReferenceIndex.build(dir, index, null), null, null);

        assertThat(items).filteredOn(i -> i.group() != HealthItem.Group.UNUSED).isEmpty();
    }

    @Test
    void indexingDemoRpgStaysWithinBudget() throws IOException {
        Path dir = repoRoot().resolve("demos/demo-rpg/core/assets");
        AssetReferenceIndex.build(dir, AssetIndex.scan(dir), null);   // warm up class loading and the file cache
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            long start = System.nanoTime();
            AssetIndex index = AssetIndex.scan(dir);
            AssetReferenceIndex.build(dir, index, null);
            best = Math.min(best, System.nanoTime() - start);
        }
        assertThat(best / 1_000_000).as("ms for an uncached build of demo-rpg").isLessThan(100);
    }
}
