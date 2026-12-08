package dev.ember2d.editor.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Moving and renaming an asset (F-055), and the byte-keeping JSON string patcher. */
class AssetRenameTest {

    @TempDir
    Path assets;

    private static final String SCENE = "{\r\n\"version\": 1,\r\n\"entities\": [\r\n\t{ \"id\": \"a7\", \"name\": \"Coin\", "
            + "\"components\": { \"Sprite\": { \"regionId\": \"tex.coin\", \"z\": 1.50 } } }\r\n]\r\n}\r\n";

    void write(String path, String text) throws IOException {
        Path file = assets.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    String read(String path) throws IOException {
        return Files.readString(assets.resolve(path), StandardCharsets.UTF_8);
    }

    @BeforeEach
    void setUp() throws IOException {
        write("manifest.json", "{ \"version\": 1, \"assets\": [\n"
                + "  {\"id\": \"tex.coin\", \"path\": \"gfx/coin.png\", \"type\": \"texture\", \"group\": [\"level\"]},\n"
                + "  {\"id\": \"tex.gem\", \"path\": \"gfx/gem.png\", \"type\": \"texture\"},\n"
                + "  {\"id\": \"atlas.items\", \"path\": \"gfx/items.atlas\", \"type\": \"atlas\"},\n"
                + "  {\"id\": \"coin\", \"path\": \"prefabs/coin.json\", \"type\": \"prefab\"}\n] }\n");
        write("gfx/coin.png", "png");
        write("gfx/gem.png", "png");
        write("gfx/items.atlas", "\nitems.png\nsize: 1,1\ngem\n");
        write("gfx/items.png", "png");
        write("prefabs/coin.json", "{\n \"version\": 1,\n \"components\": {\n  \"Sprite\": {\n   \"regionId\": \"tex.coin\"\n  }\n }\n}\n");
        write("scenes/main.scene.json", SCENE);
        write("maps/level1.tmx", "<?xml version=\"1.0\"?>\n<map><properties><property name=\"icon\" value=\"tex.coin\"/>"
                + "</properties><imagelayer id=\"1\"><image source=\"../gfx/coin.png\"/></imagelayer></map>\n");
    }

    private AssetRename.Plan plan(String from, String to, String id) throws IOException {
        AssetIndex index = AssetIndex.scan(assets);
        return AssetRename.plan(assets, index, AssetReferenceIndex.build(assets, index, null), from, to, id);
    }

    @Test
    void suggestsTheManifestIdForTheNewPath() throws IOException {
        AssetIndex index = AssetIndex.scan(assets);
        assertThat(AssetRename.suggestedId(assets, index, "gfx/items/coin.png", "tex.coin")).isEqualTo("tex.items_coin");
        assertThat(AssetRename.suggestedId(assets, index, "gfx/gem.png", "tex.coin")).isEqualTo("tex.gem_2");
        assertThat(AssetRename.suggestedId(assets, index, "gfx/coin.png", "tex.coin")).isEqualTo("tex.coin");
    }

    @Test
    void plansUpdatesAndManualFixes() throws IOException {
        AssetRename.Plan p = plan("gfx/coin.png", "gfx/items/coin.png", "tex.items_coin");

        assertThat(p.blockers()).isEmpty();
        assertThat(p.updates()).extracting(AssetRef::user)
                .containsExactlyInAnyOrder("prefabs/coin.json", "scenes/main.scene.json");
        assertThat(p.manual()).extracting(AssetRef::location)
                .containsExactlyInAnyOrder("maps/level1.tmx · property icon", "maps/level1.tmx · image");

        AssetRename.Plan keepId = plan("gfx/coin.png", "gfx/items/coin.png", "tex.coin");
        assertThat(keepId.updates()).as("same ID: no JSON changes").isEmpty();
        assertThat(keepId.manual()).extracting(AssetRef::location).containsExactly("maps/level1.tmx · image");
    }

    @Test
    void blocksWhatCannotWork() throws IOException {
        assertThat(plan("gfx/coin.png", "gfx/gem.png", "tex.x").blockers()).contains("gfx/gem.png already exists.");
        assertThat(plan("gfx/coin.png", "gfx/c.png", "tex.gem").blockers()).contains("The ID tex.gem is taken.");
        assertThat(plan("gfx/coin.png", "gfx/c.png", "material.wind").blockers()).contains("The ID material.wind is taken.");
        assertThat(plan("gfx/coin.png", "../c.png", "tex.c").blockers()).anyMatch(b -> b.contains("inside core/assets"));
        assertThat(plan("gfx/coin.png", "gfx/coin.jpg", "tex.c").blockers()).contains("Keep the file extension (.png).");
        assertThat(plan("gfx/coin.png", "gfx/coin.png", "tex.coin").blockers()).contains("Nothing to change.");
        assertThat(plan("gfx/coin.png", "gfx/c.png", "tex c").blockers()).contains("IDs cannot contain '/' or spaces.");
        assertThat(plan("gfx/items.atlas", "atlases/items.atlas", "atlas.items").blockers())
                .anyMatch(b -> b.contains("within gfx"));
        assertThat(plan("gfx/items.atlas", "gfx/loot.atlas", "atlas.loot").blockers()).isEmpty();
        assertThat(plan("prefabs/coin.json", "prefabs/c.json", "c").blockers())
                .contains("Rename prefabs in the Prefabs panel.");
        assertThat(plan("gfx/items.png", "gfx/i.png", "x").blockers())
                .contains("Only files listed in the manifest can be renamed here.");
    }

    @Test
    void renamesTheFileTheManifestEntryAndOnlyTheListedValues() throws IOException {
        String manifestBefore = read("manifest.json");
        AssetRename.Plan p = plan("gfx/coin.png", "gfx/items/coin.png", "tex.items_coin");

        AssetRename.Result result = AssetRename.execute(assets, p);

        assertThat(result.failure()).isNull();
        assertThat(result.written()).containsExactly("gfx/coin.png -> gfx/items/coin.png", "manifest.json",
                "prefabs/coin.json", "scenes/main.scene.json");
        assertThat(Files.exists(assets.resolve("gfx/coin.png"))).isFalse();
        assertThat(read("gfx/items/coin.png")).isEqualTo("png");
        assertThat(read("manifest.json")).isEqualTo(manifestBefore
                .replace("{\"id\": \"tex.coin\", \"path\": \"gfx/coin.png\"",
                        "{\"id\": \"tex.items_coin\", \"path\": \"gfx/items/coin.png\""));
        assertThat(read("scenes/main.scene.json")).as("tabs, CRLF and 1.50 kept")
                .isEqualTo(SCENE.replace("tex.coin", "tex.items_coin"));
        assertThat(read("prefabs/coin.json")).contains("\"regionId\": \"tex.items_coin\"");
        assertThat(read("maps/level1.tmx")).as("Tiled files are never rewritten").contains("value=\"tex.coin\"");
        assertThat(AssetIndex.scan(assets).problems()).isEmpty();
    }

    @Test
    void regionReferencesKeepTheirRegion() throws IOException {
        write("prefabs/gem.json", "{ \"components\": { \"Sprite\": { \"regionId\": \"atlas.items/gem\" } } }");
        AssetRename.Plan p = plan("gfx/items.atlas", "gfx/loot.atlas", "atlas.loot");

        assertThat(AssetRename.execute(assets, p).failure()).isNull();
        assertThat(read("prefabs/gem.json")).contains("\"atlas.loot/gem\"");
    }

    @Test
    void aUserThatIsNotPlainJsonStopsTheRenameBeforeAnyChange() throws IOException {
        write("prefabs/coin.json", "{ components: { \"Sprite\": { \"regionId\": \"tex.coin\" } } }");   // lenient JSON
        AssetRename.Plan p = plan("gfx/coin.png", "gfx/c.png", "tex.c");

        AssetRename.Result result = AssetRename.execute(assets, p);

        assertThat(result.written()).isEmpty();
        assertThat(result.failure()).startsWith("Nothing was changed: prefabs/coin.json: Not plain JSON");
        assertThat(Files.exists(assets.resolve("gfx/coin.png"))).isTrue();
    }

    @Test
    void aFailurePartWayListsWhatWasWritten() throws IOException {
        AssetRename.Plan p = plan("gfx/coin.png", "gfx/c.png", "tex.c");
        // a folder where the scene's temporary file goes makes that write fail after the move and manifest
        Files.createDirectories(assets.resolve("scenes/main.scene.json.rename.tmp/x"));

        AssetRename.Result result = AssetRename.execute(assets, p);

        assertThat(result.failure()).startsWith("Stopped while writing scenes/main.scene.json");
        assertThat(result.written()).contains("gfx/coin.png -> gfx/c.png", "manifest.json");
    }

    @Test
    void jsonStringsReplacesByPathAndKeepsEverythingElse() throws IOException {
        String text = "{\n  \"a\": [1, {\"b\": \"x\\\"y\"}],\n  \"c\" : \"keep\"\n}";
        assertThat(JsonStrings.replace(text, Map.of(List.of("a", "#1", "b"), "new \"q\"")))
                .isEqualTo("{\n  \"a\": [1, {\"b\": \"new \\\"q\\\"\"}],\n  \"c\" : \"keep\"\n}");
        assertThatThrownBy(() -> JsonStrings.replace(text, Map.of(List.of("a", "#0"), "z")))
                .hasMessageContaining("No string at a.#0");
        assertThatThrownBy(() -> JsonStrings.replace("{ a: 1 }", Map.of())).hasMessageContaining("Not plain JSON");
    }
}
