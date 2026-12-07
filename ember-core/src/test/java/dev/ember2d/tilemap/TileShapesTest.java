package dev.ember2d.tilemap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Array;
import dev.ember2d.HeadlessGdx;
import dev.ember2d.assets.internal.AssetManifest;
import dev.ember2d.assets.internal.GdxAssets;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.LogConfig;
import dev.ember2d.core.LogLevel;
import dev.ember2d.light.OccluderIndex;
import dev.ember2d.light.Occluders;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Per-tile shapes (F-067, I-1356) from {@code assets-test/maps/shapes.tmx}, loaded headless. */
class TileShapesTest {

    private static final FileHandleResolver RESOLVER =
            path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path);
    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "shapes.tmx", "path": "maps/shapes.tmx", "type": "map", "group": "maps" } ] }
            """;
    private static final float EPS = 1e-4f;

    private GdxAssets assets;
    private final List<String> warnings = new ArrayList<>();
    private TileMap map;

    @BeforeEach
    void setUp() {
        HeadlessGdx.install();
        LogConfig.resetToDefaults();
        LogConfig.removeSink(LogConfig.consoleSink());
        LogConfig.addSink((level, category, message, error) -> {
            if (level == LogLevel.WARN) {
                warnings.add(message);
            }
        });
        assets = new GdxAssets(AssetManifest.parse(MANIFEST, "assets-test/manifest.json"), RESOLVER);
        assets.loadGroup("maps").finish();
        map = TileMap.load(assets, "shapes.tmx", 16f);
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
        LogConfig.resetToDefaults();
        HeadlessGdx.clear();
    }

    private TileShape only(int x, int y, TileShapeUse use) {
        Array<TileShape> out = new Array<>();
        map.shapes().inCell(x, y, use, out);
        assertThat(out.size).as("shapes with " + use + " at " + x + "," + y).isEqualTo(1);
        return out.first();
    }

    private static float[][] sorted(float[] v) {
        float[][] points = new float[v.length / 2][];
        for (int i = 0; i < points.length; i++) {
            points[i] = new float[] {v[i * 2], v[i * 2 + 1]};
        }
        Arrays.sort(points, Comparator.<float[]>comparingDouble(p -> Math.round(p[0] * 1000))
                .thenComparingDouble(p -> Math.round(p[1] * 1000)));
        return points;
    }

    private static void assertSamePoints(float[] actual, float... expected) {
        float[][] a = sorted(actual);
        float[][] e = sorted(expected);
        assertThat(a.length).isEqualTo(e.length);
        for (int i = 0; i < a.length; i++) {
            assertThat(a[i][0]).as("x of point " + i).isCloseTo(e[i][0], within(EPS));
            assertThat(a[i][1]).as("y of point " + i).isCloseTo(e[i][1], within(EPS));
        }
    }

    private static boolean counterClockwise(float[] v) {
        float area = 0f;
        int n = v.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            area += v[i * 2] * v[j * 2 + 1] - v[j * 2] * v[i * 2 + 1];
        }
        return area > 0f;
    }

    @Test
    void countsUsesAcrossAllTileLayers() {
        TileShapes shapes = map.shapes();

        assertThat(shapes.size()).isEqualTo(19);
        assertThat(shapes.count(TileShapeUse.COLLISION)).isEqualTo(13);
        assertThat(shapes.count(TileShapeUse.OCCLUDER)).isEqualTo(12);
        assertThat(shapes.count(TileShapeUse.NAV)).isEqualTo(10);
        assertThat(map.shapes()).as("built once").isSameAs(shapes);
        Array<TileShape> both = new Array<>();
        shapes.inCell(0, 0, TileShapeUse.COLLISION, both);
        assertThat(both.size).isEqualTo(2);
        assertThat(both.get(0).layer()).isEqualTo("ground");
        assertThat(both.get(1).layer()).isEqualTo("front");
    }

    @Test
    void untaggedRectangleIsCollisionInWorldUnits() {
        TileShape rect = only(0, 1, TileShapeUse.COLLISION);

        assertThat(rect.kind()).isEqualTo(TileShape.Kind.RECTANGLE);
        assertThat(rect.has(TileShapeUse.OCCLUDER)).isFalse();
        assertThat(rect.bounds(new Rectangle())).isEqualTo(new Rectangle(0f, 1f, 1f, 0.5f));
        assertThat(rect.closed()).isTrue();
        assertThat(rect.oneWay()).isFalse();
        assertThat(rect.cellX()).isZero();
        assertThat(rect.cellY()).isEqualTo(1);
        assertThat(counterClockwise(rect.vertices())).isTrue();
    }

    @Test
    void occluderClassAndPropertiesAreRead() {
        TileShape triangle = only(0, 1, TileShapeUse.OCCLUDER);

        assertThat(triangle.kind()).isEqualTo(TileShape.Kind.POLYGON);
        assertThat(triangle.has(TileShapeUse.COLLISION)).isFalse();
        assertThat(triangle.occluderLayers()).isEqualTo(2);
        assertThat(triangle.occluderMode()).isEqualTo("FULL");
        assertSamePoints(triangle.vertices(), 0f, 2f, 0.5f, 2f, 0f, 1.5f);
    }

    @Test
    void useListWinsOverTheClass() {
        TileShape slope = only(0, 2, TileShapeUse.NAV);

        assertThat(slope.has(TileShapeUse.COLLISION)).isTrue();
        assertThat(slope.has(TileShapeUse.OCCLUDER)).isTrue();
        assertSamePoints(slope.vertices(), 0f, 2f, 1f, 3f, 1f, 2f);
        assertThat(slope.occluderLayers()).isEqualTo(-1);
        assertThat(slope.occluderMode()).isNull();
    }

    /** All eight flips give Tiled's result: diagonal flip first, then horizontal, then vertical (y down). */
    @Test
    void flipsMatchTiled() {
        boolean[][] flips = {   // H, V, D for columns 0..7
            {false, false, false}, {true, false, false}, {false, true, false}, {true, true, false},
            {false, false, true}, {true, false, true}, {false, true, true}, {true, true, true}};
        float[] tile = {0f, 16f, 16f, 0f, 16f, 16f};   // the slope in tile pixels, y down
        for (int col = 0; col < 8; col++) {
            float[] expected = new float[tile.length];
            for (int i = 0; i < tile.length; i += 2) {
                float x = tile[i];
                float y = tile[i + 1];
                if (flips[col][2]) {
                    float t = x;
                    x = y;
                    y = t;
                }
                if (flips[col][0]) {
                    x = 16f - x;
                }
                if (flips[col][1]) {
                    y = 16f - y;
                }
                expected[i] = col + x / 16f;
                expected[i + 1] = 2f + (16f - y) / 16f;
            }
            TileShape slope = only(col, 2, TileShapeUse.COLLISION);
            assertSamePoints(slope.vertices(), expected);
            assertThat(counterClockwise(slope.vertices())).as("winding in column " + col).isTrue();
        }
    }

    @Test
    void ellipsesAreOutlinesWithExactBounds() {
        TileShape circle = only(1, 1, TileShapeUse.NAV);

        assertThat(circle.kind()).isEqualTo(TileShape.Kind.ELLIPSE);
        assertThat(circle.vertices().length / 2).isBetween(12, 32);
        assertThat(circle.vertices().length / 2 % 4).isZero();
        Rectangle b = circle.bounds(new Rectangle());
        assertThat(b.x).isCloseTo(1.25f, within(EPS));
        assertThat(b.y).isCloseTo(1.25f, within(EPS));
        assertThat(b.width).isCloseTo(0.5f, within(EPS));
        assertThat(b.height).isCloseTo(0.5f, within(EPS));
        assertThat(map.shapes().contains(1.5f, 1.5f, TileShapeUse.NAV)).isTrue();
        assertThat(map.shapes().contains(1.5f, 1.5f, TileShapeUse.COLLISION)).isFalse();
        assertThat(map.shapes().contains(1.1f, 1.1f, TileShapeUse.NAV)).isFalse();
    }

    @Test
    void polylinesAreOpenAndOneWay() {
        TileShape line = only(2, 1, TileShapeUse.COLLISION);

        assertThat(line.kind()).isEqualTo(TileShape.Kind.POLYLINE);
        assertThat(line.closed()).isFalse();
        assertThat(line.oneWay()).isTrue();
        assertSamePoints(line.vertices(), 2f, 1.75f, 3f, 1.75f);
        assertThat(line.contains(2.5f, 1.75f)).isFalse();
    }

    @Test
    void rotatedRectangleTurnsClockwiseAboutItsTopLeft() {
        TileShape turned = only(2, 1, TileShapeUse.NAV);

        assertThat(turned.kind()).isEqualTo(TileShape.Kind.POLYGON);
        Rectangle b = turned.bounds(new Rectangle());
        assertThat(b.x).isCloseTo(2.25f, within(EPS));
        assertThat(b.y).isCloseTo(1.5f, within(EPS));
        assertThat(b.width).isCloseTo(0.25f, within(EPS));
        assertThat(b.height).isCloseTo(0.5f, within(EPS));
    }

    @Test
    void ignoredObjectsAreReportedOncePerReason() {
        map.shapes();

        assertThat(warnings).filteredOn(w -> w.contains("tile shapes")).hasSize(3);
        assertThat(warnings).anyMatch(w -> w.contains("points, text and tile objects are ignored")
                && w.contains("[3]"));
        assertThat(warnings).anyMatch(w -> w.contains("class \"foo\""));
        assertThat(warnings).anyMatch(w -> w.contains("rectangles without width or height"));
    }

    @Test
    void shapesDoNotChangeTheCollisionGrid() {
        TileGrid grid = map.collision();

        assertThat(grid.solid(0, 1)).isFalse();   // half a tile of collision shape
        assertThat(grid.solid(2, 1)).isTrue();    // the solid property
        assertThat(grid.solidCount()).isEqualTo(1);
    }

    @Test
    void navGridBlocksSolidCellsAndShapeCentres() {
        TileGrid nav = map.navGrid(4, false);

        assertThat(nav.width()).isEqualTo(32);
        assertThat(nav.height()).isEqualTo(12);
        assertThat(nav.cellWidth()).isEqualTo(0.25f);
        for (int y = 4; y < 8; y++) {
            for (int x = 8; x < 12; x++) {
                assertThat(nav.solid(x, y)).as("solid parent cell (2,1)").isTrue();
            }
        }
        // the nav circle in cell (1,1): the four sub-cells around its centre
        assertThat(nav.solid(5, 5)).isTrue();
        assertThat(nav.solid(6, 6)).isTrue();
        assertThat(nav.solid(4, 4)).isFalse();
        // collision shapes do not block unless asked
        assertThat(nav.solid(1, 4)).as("bottom half of (0,1)").isFalse();
        assertThat(map.navGrid(4, true).solid(1, 4)).isTrue();
        assertThat(map.navGrid(4, true).solid(1, 6)).as("top half of (0,1)").isFalse();
    }

    @Test
    void navGridSlopeSplitsTheCell() {
        TileGrid nav = map.navGrid(2, false);   // the slope is also a nav shape

        assertThat(nav.solid(1, 4)).as("under the slope").isTrue();
        assertThat(nav.solid(0, 5)).as("above the slope").isFalse();
    }

    @Test
    void navGridChecksSubdivisions() {
        assertThat(map.navGrid(1, false).width()).isEqualTo(8);
        assertThatThrownBy(() -> map.navGrid(3, false)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1, 2, 4 or 8");
    }

    @Test
    void occludersComeFromOccluderShapesWithTheirOwnProperties() {
        OccluderIndex index = new OccluderIndex(4f);

        int added = Occluders.fromTileShapes(index, map.shapes(), 1);

        assertThat(added).isEqualTo(12);
        assertThat(index.staticSegmentCount()).isEqualTo(12 * 3);   // twelve triangles
    }
}
