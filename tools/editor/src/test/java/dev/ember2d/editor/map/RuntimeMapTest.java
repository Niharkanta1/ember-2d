package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.tilemap.TileMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The canvas shows what the game would load (F-056): unsaved tile edits are patched into the runtime map exactly as
 * libGDX's loader builds the cells (flip bits included), other edits reload from the unsaved text, and the
 * collision tint equals the game's collision grid.
 */
class RuntimeMapTest {

    @TempDir
    Path temp;

    private MapEditorSession session;

    @BeforeEach
    void open() throws IOException {
        MapTestSupport.installGdx();
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("test-map.tmx"),
                MapTestSupport.fixtures().resolve("test-tiles.png"), MapTestSupport.fixtures().resolve("test-sky.png"));
        session = MapEditorSession.open(temp.resolve("test-map.tmx"), null);
        session.layerPath("ground");
    }

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    @Test
    void tileEditsArePatchedLikeTheLoaderBuildsThem() throws IOException {
        RuntimeMap runtime = new RuntimeMap(session.document(), 16f);
        assertThat(runtime.sync()).isTrue();
        TileMap before = runtime.map();
        int[] gids = {1, 2 | TilePaint.FLIP_H, 3 | TilePaint.FLIP_V, 4 | TilePaint.FLIP_D,
            1 | TilePaint.FLIP_H | TilePaint.FLIP_D, 2 | TilePaint.FLIP_V | TilePaint.FLIP_D,
            3 | TilePaint.FLIP_H | TilePaint.FLIP_V | TilePaint.FLIP_D, 4 | TilePaint.FLIP_H | TilePaint.FLIP_V, 0};
        session.brush(new int[][] {gids});
        session.brushAt(1, 1);
        session.eraseAt(0, 0);
        assertThat(runtime.sync()).isTrue();
        assertThat(runtime.map()).as("patched, not reloaded").isSameAs(before);
        assertThat(runtime.sync()).isFalse();

        session.save();
        TileMap fresh = MapTestSupport.runtimeMap(temp.resolve("test-map.tmx"), 16f);
        TiledMapTileLayer patched = (TiledMapTileLayer) runtime.layer("ground");
        TiledMapTileLayer loaded = (TiledMapTileLayer) fresh.tiled().getLayers().get("ground");
        for (int y = 0; y < loaded.getHeight(); y++) {
            for (int x = 0; x < loaded.getWidth(); x++) {
                TiledMapTileLayer.Cell a = patched.getCell(x, y);
                TiledMapTileLayer.Cell b = loaded.getCell(x, y);
                String at = "cell " + x + ", " + y;
                assertThat(a == null).as(at).isEqualTo(b == null);
                if (a != null) {
                    assertThat(a.getTile().getId()).as(at).isEqualTo(b.getTile().getId());
                    assertThat(a.getFlipHorizontally()).as(at).isEqualTo(b.getFlipHorizontally());
                    assertThat(a.getFlipVertically()).as(at).isEqualTo(b.getFlipVertically());
                    assertThat(a.getRotation()).as(at).isEqualTo(b.getRotation());
                }
            }
        }
        runtime.dispose();
    }

    @Test
    void otherEditsReloadFromTheUnsavedText() throws IOException {
        RuntimeMap runtime = new RuntimeMap(session.document(), 16f);
        runtime.sync();
        String onDisk = Files.readString(temp.resolve("test-map.tmx"));
        session.record(session.layerOps().add("", 0, "added", MapDocument.LayerKind.TILES));
        session.record(session.layerOps().setParallax("ground", 0.5f, 0.5f));
        session.record(session.layerOps().setRenderLayer("ground", "background"));
        assertThat(runtime.sync()).isTrue();

        assertThat(runtime.map().layerNames()).contains("added");
        MapLayer ground = runtime.layer("ground");
        assertThat(ground.getParallaxX()).isEqualTo(0.5f);
        assertThat(ground.getProperties().get("renderLayer")).isEqualTo("background");
        assertThat(runtime.layer("front/leaves")).isNotNull();
        assertThat(Files.readString(temp.resolve("test-map.tmx"))).as("nothing saved").isEqualTo(onDisk);
        runtime.dispose();
    }

    @Test
    void collisionTintMatchesTheGame() throws IOException {
        session.brush(new int[][] {{2, 1}});
        session.brushAt(6, 2);
        session.save();
        byte[] preview = CollisionPreview.of(session.document());
        TileMap map = MapTestSupport.runtimeMap(temp.resolve("test-map.tmx"), 16f);
        TileGrid grid = map.collision();
        int w = session.document().width();
        int h = session.document().height();
        int solid = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                byte c = preview[y * w + x];
                String at = "cell " + x + ", " + y;
                assertThat(c == CollisionPreview.SOLID).as(at).isEqualTo(grid.solid(x, h - 1 - y));
                assertThat(c == CollisionPreview.ONE_WAY).as(at).isEqualTo(grid.oneWay(x, h - 1 - y));
                solid += c == CollisionPreview.SOLID ? 1 : 0;
            }
        }
        assertThat(solid).as("the bottom row, the collision layer cell and the painted tile").isGreaterThan(10);
    }
}
