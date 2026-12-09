package dev.ember2d.editor.assets;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.assets.AssetPreviews.Kind;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Preview kinds, size limits, the preview slot and table sorting (F-054); no GL needed. */
class AssetPreviewsTest {

    private static AssetItem item(String path, String type) {
        return new AssetItem(path, null, type, List.of(), 1, AssetStatus.OK, null, 0);
    }

    private static Kind kind(String path) {
        return AssetPreviews.kindOf(item(path, null));
    }

    @Test
    void kindsFollowTheFileName() {
        assertThat(kind("gfx/hero.png")).isEqualTo(Kind.TEXTURE);
        assertThat(kind("gfx/hero.JPG")).isEqualTo(Kind.TEXTURE);
        assertThat(kind("gfx/fx.atlas")).isEqualTo(Kind.ATLAS);
        assertThat(kind("fonts/ui.fnt")).isEqualTo(Kind.BITMAP_FONT);
        assertThat(kind("fonts/ui.ttf")).isEqualTo(Kind.FREETYPE);
        assertThat(kind("fonts/ui.otf")).isEqualTo(Kind.FREETYPE);
        assertThat(kind("sfx/jump.wav")).isEqualTo(Kind.SOUND);
        assertThat(kind("music/theme.ogg")).isEqualTo(Kind.MUSIC);
        assertThat(AssetPreviews.kindOf(item("audio/theme.ogg", "music"))).isEqualTo(Kind.MUSIC);
        assertThat(kind("fx/hit.p")).isEqualTo(Kind.PARTICLE);
        assertThat(kind("data/items.json")).isEqualTo(Kind.TEXT);
        assertThat(kind("shaders/glow.frag")).isEqualTo(Kind.TEXT);
        assertThat(kind("maps/level1.tmx")).isEqualTo(Kind.MAP);
        assertThat(kind("anim/hero.clips.json")).isEqualTo(Kind.ANIMATION);
        assertThat(kind("anim/hero.asm.json")).isEqualTo(Kind.ANIMATION);
        assertThat(kind("tiles/ground.autotile.json")).isEqualTo(Kind.AUTOTILE);
        assertThat(kind("prefabs/enemy/bat.json")).isEqualTo(Kind.PREFAB);
        assertThat(kind("bin/blob.dat")).isEqualTo(Kind.NONE);
        assertThat(Kind.MAP.opensElsewhere()).isTrue();
        assertThat(Kind.TEXTURE.opensElsewhere()).isFalse();
    }

    @Test
    void openTargetsMatchTheKinds() {
        assertThat(AssetsPanel.openTarget(item("maps/a.tmx", "map"))).isEqualTo(AssetsPanel.OpenTarget.MAP);
        assertThat(AssetsPanel.openTarget(item("a.clips.json", "clips"))).isEqualTo(AssetsPanel.OpenTarget.ANIMATION);
        assertThat(AssetsPanel.openTarget(item("t.autotile.json", "json"))).isEqualTo(AssetsPanel.OpenTarget.AUTOTILE);
        assertThat(AssetsPanel.openTarget(item("prefabs/bat.json", "prefab"))).isEqualTo(AssetsPanel.OpenTarget.PREFAB);
        assertThat(AssetsPanel.openTarget(item("gfx/a.png", "texture"))).isNull();
        // F-070: scene files open in the World
        assertThat(AssetsPanel.openTarget(item("scenes/levels/forest.scene.json", "scene")))
                .isEqualTo(AssetsPanel.OpenTarget.SCENE);
        assertThat(AssetsPanel.openLabel(Kind.SCENE)).isEqualTo("Open in World");
        // F-063: the game's input.json opens in the Input tab; other JSON files do not
        assertThat(AssetsPanel.openTarget(item("input.json", "json"))).isEqualTo(AssetsPanel.OpenTarget.INPUT);
        assertThat(AssetsPanel.openTarget(item("data/input.json", "json"))).isNull();
        assertThat(AssetsPanel.openLabel(Kind.INPUT)).isEqualTo("Open in Input tab");
    }

    @Test
    void tooLargeFilesAreNotOpened() {
        assertThat(AssetPreviews.tooLarge(Kind.TEXT, AssetPreviews.TEXT_LIMIT, 0, 0, 0)).isNull();
        assertThat(AssetPreviews.tooLarge(Kind.TEXT, AssetPreviews.TEXT_LIMIT + 1, 0, 0, 0)).contains("Too large");
        assertThat(AssetPreviews.tooLarge(Kind.TEXTURE, 10, 4096, 4096, 4096)).isNull();
        assertThat(AssetPreviews.tooLarge(Kind.TEXTURE, 10, 8192, 16, 4096)).contains("8192 x 16");
        assertThat(AssetPreviews.tooLarge(Kind.TEXTURE, 10, 8192, 16, 0)).as("limit unknown").isNull();
        assertThat(AssetPreviews.tooLarge(Kind.SOUND, Long.MAX_VALUE, 0, 0, 0)).isNull();
    }

    @Test
    void theSlotHoldsOnePreviewAndDisposesTheOldOne() {
        List<String> disposed = new ArrayList<>();
        List<String> opened = new ArrayList<>();
        PreviewSlot slot = new PreviewSlot();

        AssetPreview a = slot.show("a.png", () -> fake("a.png", opened, disposed));
        assertThat(slot.show("a.png", () -> fake("again", opened, disposed))).isSameAs(a);
        slot.show("b.png", () -> fake("b.png", opened, disposed));
        assertThat(slot.path()).isEqualTo("b.png");
        slot.dispose();

        assertThat(opened).containsExactly("a.png", "b.png");
        assertThat(disposed).containsExactly("a.png", "b.png");
        assertThat(slot.current()).isNull();
    }

    @Test
    void panelPreviewsOnlyFilesShownThereAndDisposesOnRefresh(@org.junit.jupiter.api.io.TempDir java.nio.file.Path assets)
            throws java.io.IOException {
        java.nio.file.Files.writeString(assets.resolve("manifest.json"), "{ \"version\": 1, \"assets\": [] }");
        java.nio.file.Files.writeString(assets.resolve("a.png"), "x");
        java.nio.file.Files.writeString(assets.resolve("level.tmx"), "<map/>");
        List<String> disposed = new ArrayList<>();
        List<String> opened = new ArrayList<>();
        AssetsPanel panel = new AssetsPanel(assets, null, i -> fake(i.path(), opened, disposed));

        panel.select("level.tmx");
        assertThat(panel.preview()).as("maps open in their own tab").isNull();
        panel.select("a.png");
        assertThat(panel.preview()).isNotNull();
        assertThat(panel.preview()).as("opened once").isNotNull();
        panel.refresh();
        assertThat(disposed).containsExactly("a.png");
        assertThat(panel.selected()).isEqualTo("a.png");
        java.nio.file.Files.delete(assets.resolve("a.png"));
        panel.refresh();
        assertThat(panel.selected()).as("gone after refresh").isNull();
        panel.dispose();
        assertThat(opened).containsExactly("a.png");
    }

    @Test
    void quietRefreshKeepsThePreviewUnlessTheFileChanged(@org.junit.jupiter.api.io.TempDir java.nio.file.Path assets)
            throws java.io.IOException {
        java.nio.file.Files.writeString(assets.resolve("manifest.json"),
                "{ \"version\": 1, \"assets\": [ {\"id\": \"tex.a\", \"path\": \"a.png\", \"type\": \"texture\"} ] }");
        java.nio.file.Files.writeString(assets.resolve("a.png"), "x");
        java.nio.file.Files.writeString(assets.resolve("p.json"), "{}");
        List<String> disposed = new ArrayList<>();
        List<String> opened = new ArrayList<>();
        AssetsPanel panel = new AssetsPanel(assets, null, i -> fake(i.path(), opened, disposed));
        panel.select("a.png");
        panel.preview();

        panel.refreshQuietly();
        assertThat(disposed).isEmpty();
        assertThat(panel.itemById("tex.a").path()).isEqualTo("a.png");
        assertThat(panel.references()).isNotNull();

        java.nio.file.Files.writeString(assets.resolve("a.png"), "bigger");
        panel.refreshQuietly();
        assertThat(disposed).containsExactly("a.png");
        panel.dispose();
    }

    @Test
    void tableSortsByColumnWithBlanksLast() {
        AssetItem a = new AssetItem("b.png", "tex.b", "texture", List.of("ui"), 1, AssetStatus.OK, null, 0);
        AssetItem b = new AssetItem("a.wav", "sfx.a", "sound", List.of(), 1, AssetStatus.OK, null, 0);
        AssetItem c = new AssetItem("c.txt", null, null, List.of(), 1, AssetStatus.OTHER, null, 0);
        List<AssetItem> items = List.of(a, b, c);

        assertThat(AssetsPanel.sorted(items, 0, false)).containsExactly(b, a, c);
        assertThat(AssetsPanel.sorted(items, 0, true)).containsExactly(a, b, c);
        assertThat(AssetsPanel.sorted(items, 1, false)).containsExactly(b, a, c);
        assertThat(AssetsPanel.sorted(items, 3, false)).containsExactly(b, a, c);
        assertThat(AssetsPanel.sorted(items, 3, true)).containsExactly(c, a, b);
        assertThat(AssetsPanel.size(512)).isEqualTo("512 B");
    }

    private static AssetPreview fake(String name, List<String> opened, List<String> disposed) {
        opened.add(name);
        return new AssetPreview() {
            @Override
            public void draw(float width, float height) {
            }

            @Override
            public void dispose() {
                disposed.add(name);
            }
        };
    }
}
