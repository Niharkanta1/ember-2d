package dev.ember2d.editor.assets;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The assets folder joined with the manifest (F-054). */
class AssetIndexTest {

    @TempDir
    Path assets;

    private void write(String path, String text) throws IOException {
        Path file = assets.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    private void manifest(String entries) throws IOException {
        write("manifest.json", "{ \"version\": 1, \"assets\": [ " + entries + " ] }");
    }

    @Test
    void joinsFilesWithManifestEntries() throws IOException {
        manifest("{\"id\": \"tex.hero\", \"path\": \"gfx/hero.png\", \"type\": \"texture\", \"group\": [\"level\", \"ui\"]},"
                + "{\"id\": \"font.ui\", \"path\": \"fonts/ui.ttf\", \"type\": \"freetype\", \"font\": {\"size\": 18}},"
                + "{\"id\": \"tex.gone\", \"path\": \"gfx/gone.png\", \"type\": \"texture\"}");
        write("gfx/hero.png", "x");
        write("fonts/ui.ttf", "xx");
        write("gfx/boss.png", "xyz");
        write("gfx/fx.atlas", "\nfx.png\nsize: 4,4\nformat: RGBA8888\nfilter: Nearest,Nearest\nrepeat: none\n");
        write("gfx/fx.png", "p");
        write("NOTES.txt", "notes");
        write(".hidden/secret.png", "h");

        AssetIndex index = AssetIndex.scan(assets);

        assertThat(index.items()).extracting(AssetItem::path).containsExactly(
                "NOTES.txt", "fonts/ui.ttf", "gfx/boss.png", "gfx/fx.atlas", "gfx/fx.png", "gfx/gone.png",
                "gfx/hero.png");
        AssetItem hero = index.item("gfx/hero.png");
        assertThat(hero.status()).isEqualTo(AssetStatus.OK);
        assertThat(hero.id()).isEqualTo("tex.hero");
        assertThat(hero.groups()).containsExactly("level", "ui");
        assertThat(hero.bytes()).isEqualTo(1);
        assertThat(hero.name()).isEqualTo("hero.png");
        assertThat(hero.folder()).isEqualTo("gfx/");
        assertThat(index.item("fonts/ui.ttf").fontSize()).isEqualTo(18);
        assertThat(index.item("fonts/ui.ttf").groups()).containsExactly("global");

        AssetItem boss = index.item("gfx/boss.png");
        assertThat(boss.status()).isEqualTo(AssetStatus.NOT_IN_MANIFEST);
        assertThat(boss.id()).as("what Update Manifest would add").isNotNull();
        assertThat(boss.type()).isEqualTo("texture");
        assertThat(index.item("gfx/fx.atlas").status()).isEqualTo(AssetStatus.NOT_IN_MANIFEST);

        AssetItem page = index.item("gfx/fx.png");
        assertThat(page.status()).isEqualTo(AssetStatus.LOADED_BY_OTHER);
        assertThat(page.loadedBy()).isEqualTo("gfx/fx.atlas");

        assertThat(index.item("NOTES.txt").status()).isEqualTo(AssetStatus.OTHER);
        assertThat(index.item("gfx/gone.png").status()).isEqualTo(AssetStatus.MISSING_FILE);
        assertThat(index.problems()).singleElement().asString().contains("tex.gone").contains("gfx/gone.png");
        assertThat(index.notInManifest()).isEqualTo(2);
    }

    @Test
    void filtersByTextAndType() throws IOException {
        manifest("{\"id\": \"tex.hero\", \"path\": \"gfx/hero.png\", \"type\": \"texture\"},"
                + "{\"id\": \"sfx.jump\", \"path\": \"sfx/jump.wav\", \"type\": \"sound\"}");
        write("gfx/hero.png", "x");
        write("sfx/jump.wav", "x");

        AssetIndex index = AssetIndex.scan(assets);

        assertThat(index.types()).containsExactly("sound", "texture");
        assertThat(index.filter("HERO", null)).extracting(AssetItem::path).containsExactly("gfx/hero.png");
        assertThat(index.filter("sfx.", "")).extracting(AssetItem::path).containsExactly("sfx/jump.wav");
        assertThat(index.filter("", "texture")).extracting(AssetItem::path).containsExactly("gfx/hero.png");
        assertThat(index.filter("hero", "sound")).isEmpty();
    }

    @Test
    void aMissingOrBrokenManifestIsAProblemNotAFailure() throws IOException {
        write("gfx/hero.png", "x");
        AssetIndex missing = AssetIndex.scan(assets);
        assertThat(missing.problems()).containsExactly("manifest.json is missing");
        assertThat(missing.item("gfx/hero.png").status()).isEqualTo(AssetStatus.NOT_IN_MANIFEST);

        write("manifest.json", "{ \"assets\": [ ");
        AssetIndex broken = AssetIndex.scan(assets);
        assertThat(broken.problems()).singleElement().asString().startsWith("manifest.json is not valid JSON");
        assertThat(broken.items()).extracting(AssetItem::path).containsExactly("gfx/hero.png");

        write("manifest.json", "{ \"version\": 1 }");
        assertThat(AssetIndex.scan(assets).problems()).containsExactly("manifest.json has no \"assets\" array");
    }

    @Test
    void aMissingFolderIsEmpty() throws IOException {
        AssetIndex index = AssetIndex.scan(assets.resolve("nowhere"));
        assertThat(index.items()).isEmpty();
        assertThat(AssetIndex.empty(assets, "boom").problems()).isEqualTo(List.of("boom"));
    }
}
