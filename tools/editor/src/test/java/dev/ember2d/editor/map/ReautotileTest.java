package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.assets.loaders.resolvers.AbsoluteFileHandleResolver;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import dev.ember2d.editor.autotile.AutotileTableDocument;
import dev.ember2d.editor.autotile.AutotileTableDocument.WeightedTile;
import dev.ember2d.editor.autotile.Masks;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Re-autotile (F-057) equals {@link TerrainPainter#autotile} on the runtime-loaded map with the same seed, for a
 * bitmask table and for a Wang set, as one undo step; a missing output layer is created.
 */
class ReautotileTest {

    private static final int W = 14;
    private static final int H = 9;

    @TempDir
    Path temp;

    @BeforeEach
    void gdx() {
        MapTestSupport.installGdx();
    }

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    private static int[] terrain(long seed, boolean allCells) {
        Random r = new Random(seed);
        int[] g = new int[W * H];
        for (int i = 0; i < g.length; i++) {
            int v = r.nextInt(10);
            g[i] = v < 5 ? AutotileFixture.ROCK : v < 8 || allCells ? AutotileFixture.DIRT : 0;
        }
        return g;
    }

    private static AutotileTableDocument table() {
        AutotileTableDocument t = AutotileTableDocument.create(Masks.WANG16, "rock", "rock.autotile.json");
        for (int m = 0; m < 16; m++) {
            t = t.withTiles(m, List.of(new WeightedTile(16 + m, 1f)));
        }
        return t.withTiles(15, List.of(new WeightedTile(40, 2f), new WeightedTile(41, 1f)));
    }

    /** The runtime's autotile on the map as saved before the command. */
    private static int[] runtime(Path map, TerrainPainter painter, String out, long seed) {
        TiledMap tiled = new TmxMapLoader(new AbsoluteFileHandleResolver()).load(map.toAbsolutePath().toString());
        painter.autotile(tiled, "terrain", out, 1, new RandomXS(seed));
        TiledMapTileLayer layer = (TiledMapTileLayer) tiled.getLayers().get(out);
        int[] gids = new int[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                TiledMapTileLayer.Cell c = layer.getCell(x, H - 1 - y);
                gids[y * W + x] = c == null || c.getTile() == null ? 0 : c.getTile().getId();
            }
        }
        tiled.dispose();
        return gids;
    }

    private void check(TerrainPainter painter, boolean allCells, long seed) throws IOException {
        Path map = AutotileFixture.write(temp, W, H,
                AutotileFixture.layers("terrain", terrain(seed, allCells), "ground", new int[W * H]));
        int[] expected = runtime(map, painter, "ground", seed);
        assertThat(java.util.Arrays.stream(expected).anyMatch(g -> g != 0)).as("the fixture paints something").isTrue();

        MapEditorSession session = MapEditorSession.open(map, null);
        assertThat(session.readOnly()).isFalse();
        MapDocument doc = session.document();
        MapDocument.TileLayerRef ground = AutotileFixture.layer(doc, "ground");
        int[] terrainBefore = doc.gids(AutotileFixture.layer(doc, "terrain"));
        session.record(Reautotile.run(doc, "terrain", "ground", painter, 1, seed));
        assertThat(doc.gids(ground)).isEqualTo(expected);
        assertThat(doc.gids(AutotileFixture.layer(doc, "terrain"))).isEqualTo(terrainBefore);
        assertThat(session.history().size()).isEqualTo(1);

        session.undo();
        assertThat(doc.gids(ground)).containsOnly(0);
        session.redo();
        assertThat(doc.gids(ground)).isEqualTo(expected);
        session.save();
        assertThat(Files.readString(map)).doesNotContain("visible=\"0\"");
    }

    @Test
    void aBitmaskTableEqualsTheRuntime() throws IOException {
        AutotileTableDocument t = table();
        assertThat(t.problems()).isEmpty();
        check(t.painter(), false, 1);
        check(t.painter(), false, 99);
    }

    @Test
    void aWangSetEqualsTheRuntime() throws IOException {
        TerrainPainter wang = TerrainPainter.fromWangSet(AutotileFixture.tsx(), "ground", "tiles.tsx");
        assertThat(wang.terrains()).containsExactly("dirt", "rock");
        check(wang, true, 5);
    }

    @Test
    void aMissingOutputLayerIsCreatedAndUndoneInOneStep() throws IOException {
        long seed = 3;
        Path map = AutotileFixture.write(temp, W, H, AutotileFixture.layers("terrain", terrain(seed, false)));
        TerrainPainter painter = table().painter();
        int[] expected = runtime(map, painter, "painted", seed);

        MapEditorSession session = MapEditorSession.open(map, null);
        MapDocument doc = session.document();
        session.record(Reautotile.run(doc, "terrain", "painted", painter, 1, seed));
        assertThat(AutotileFixture.layer(doc, "painted")).isNotNull();
        assertThat(doc.layers().stream().map(MapDocument.LayerInfo::path)).containsExactly("terrain", "painted");
        assertThat(doc.gids(AutotileFixture.layer(doc, "painted"))).isEqualTo(expected);
        assertThat(session.history().size()).isEqualTo(1);

        session.undo();
        assertThat(AutotileFixture.layer(doc, "painted")).isNull();
        session.redo();
        assertThat(doc.gids(AutotileFixture.layer(doc, "painted"))).isEqualTo(expected);

        session.save();
        TiledMap saved = new TmxMapLoader(new AbsoluteFileHandleResolver()).load(map.toAbsolutePath().toString());
        TiledMapTileLayer layer = (TiledMapTileLayer) saved.getLayers().get("painted");
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                TiledMapTileLayer.Cell c = layer.getCell(x, H - 1 - y);
                assertThat(c == null ? 0 : c.getTile().getId()).as("saved cell " + x + ", " + y)
                        .isEqualTo(expected[y * W + x]);
            }
        }
        saved.dispose();
    }

    @Test
    void aMissingTerrainLayerChangesNothing() throws IOException {
        Path map = AutotileFixture.write(temp, W, H, AutotileFixture.layers("ground", new int[W * H]));
        MapDocument doc = MapDocument.load(map);
        int version = doc.version;
        assertThatThrownBy(() -> Reautotile.run(doc, "terrain", "ground", table().painter(), 1, 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("terrain");
        assertThatThrownBy(() -> Reautotile.run(doc, "ground", "ground", table().painter(), 1, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(doc.version).isEqualTo(version);
    }
}
