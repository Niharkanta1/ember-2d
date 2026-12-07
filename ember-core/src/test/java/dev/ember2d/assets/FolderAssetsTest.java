package dev.ember2d.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import dev.ember2d.HeadlessGdx;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Opening a game's assets folder from a tool (F-050): same manifest, IDs and loaders as the runtime. */
class FolderAssetsTest {

    private static final String FOLDER = Path.of("src/test/resources/assets-test").toAbsolutePath().toString();

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    @Test
    void opensAFolderAndLoadsGroupsById() {
        FolderAssets assets = FolderAssets.open(FOLDER);
        try {
            assertThat(assets.contains("tex.square")).isTrue();
            assertThat(assets.groupsOf("atlas.sheet")).containsExactly("global", "level1");
            assertThat(assets.groupsOf("nothing")).isEmpty();
            assertThat(assets.typeOf("font.test")).isEqualTo("font");
            assertThat(assets.typeOf("nothing")).isNull();
            assertThat(assets.isLoaded("tex.square")).isFalse();

            assets.loadGroup("global").finish();

            assertThat(assets.get("tex.square", Texture.class).getWidth()).isEqualTo(4);
            assertThat(assets.get("font.test", BitmapFont.class)).isNotNull();
            assertThat(assets.region("tex.square").getRegionWidth()).isEqualTo(4);
            assertThat(assets.path("tex.square")).isEqualTo("square.png");
            assertThat(assets.ids()).contains("tex.square", "atlas.sheet");
        } finally {
            assets.dispose();
        }
        assertThat(assets.isLoaded("tex.square")).isFalse();
    }

    @Test
    void aMissingFolderOrManifestIsReported() {
        assertThatThrownBy(() -> FolderAssets.open(Path.of("src/test/resources/no-such-folder").toAbsolutePath()
                .toString())).isInstanceOf(AssetLoadException.class).hasMessageContaining("not found");
        assertThatThrownBy(() -> FolderAssets.open(Path.of("src/test/resources/assets-test/maps").toAbsolutePath()
                .toString())).isInstanceOf(AssetLoadException.class).hasMessageContaining("manifest");
    }
}
