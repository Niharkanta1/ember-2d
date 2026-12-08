package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.map.TileShapeDocument.Kind;
import dev.ember2d.editor.map.TileShapeDocument.Shape;
import dev.ember2d.editor.map.TileShapeDocument.Use;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileShape;
import dev.ember2d.tilemap.TileShapeUse;
import dev.ember2d.tilemap.TileShapes;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Per-tile shapes in the Map tab (F-067 slice 3): reading and writing a tile's object group as Tiled writes it
 * (TSX, embedded TMX and TMJ), the Tile Shapes tool's edits with undo, the round-trip gate, and the runtime reading
 * the editor's output; the overlay places shapes on flipped cells exactly where the game does.
 */
class TileShapeDocumentTest {

    @TempDir
    Path temp;

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    /** demo-tile-shapes room.tmx with its external tiles.tsx and image in a temporary folder. */
    private Path room() throws IOException {
        Path maps = MapTestSupport.repoRoot().resolve("demos/demo-tile-shapes/core/assets/maps");
        MapTestSupport.copyInto(temp, maps.resolve("room.tmx"), maps.resolve("tiles.tsx"), maps.resolve("tiles.png"));
        return temp.resolve("room.tmx");
    }

    /** The file as the document would save it (write() leaves out files that would not change). */
    private static String text(MapDocument doc, Path file) throws IOException {
        Map<Path, byte[]> files = doc.write();
        byte[] bytes = files.get(file);
        return bytes == null ? Files.readString(file, StandardCharsets.UTF_8) : new String(bytes, StandardCharsets.UTF_8);
    }

    @Test
    void readsShapesAsTheRuntimeDoes() throws IOException {
        MapDocument doc = MapDocument.load(room());
        MapDocument.Tileset ts = doc.tilesets().get(0);

        List<Shape> slope = TileShapeDocument.read(doc, ts, 1);
        assertThat(slope).singleElement().satisfies(s -> {
            assertThat(s.kind()).isEqualTo(Kind.POLYGON);
            assertThat(s.x()).isZero();
            assertThat(s.y()).isEqualTo(16f);
            assertThat(s.points()).containsExactly(0f, 0f, 16f, -16f, 16f, 0f);
            assertThat(s.uses()).containsExactly(Use.COLLISION, Use.OCCLUDER, Use.NAV);
        });
        assertThat(TileShapeDocument.read(doc, ts, 3).get(0).kind()).isEqualTo(Kind.ELLIPSE);
        assertThat(TileShapeDocument.read(doc, ts, 4).get(0).uses()).containsExactly(Use.OCCLUDER, Use.NAV);
        assertThat(TileShapeDocument.read(doc, ts, 5).get(0).oneWay()).isTrue();
        assertThat(TileShapeDocument.read(doc, ts, 0)).as("a tile with only properties").isEmpty();
        assertThat(TileShapeDocument.all(doc, ts).keySet()).containsExactly(1, 2, 3, 4, 5);

        MapDocument fixture = MapDocument.load(MapTestSupport.fixtures().resolve("shapes.tmx"));
        List<Shape> mixed = TileShapeDocument.read(fixture, fixture.tilesets().get(0), 2);
        assertThat(mixed).extracting(Shape::kind).containsExactly(Kind.ELLIPSE, Kind.OTHER, Kind.RECTANGLE,
                Kind.RECTANGLE);
        assertThat(mixed.get(2).uses()).as("unknown class: ignored").isEmpty();
        Shape untagged = TileShapeDocument.read(fixture, fixture.tilesets().get(0), 0).get(0);
        assertThat(untagged.uses()).as("no class: collision").containsExactly(Use.COLLISION);
        Shape turned = TileShapeDocument.read(fixture, fixture.tilesets().get(0), 3).get(1);
        assertThat(turned.rotation()).isEqualTo(90f);
    }

    @Test
    void writingTheSameShapesChangesNoByte() throws IOException {
        MapDocument doc = MapDocument.load(room());
        MapDocument.Tileset ts = doc.tilesets().get(0);
        String before = Files.readString(temp.resolve("tiles.tsx"), StandardCharsets.UTF_8);
        for (int tile = 0; tile < ts.tileCount(); tile++) {
            TileShapeDocument.write(doc, ts, tile, TileShapeDocument.read(doc, ts, tile), "Same");
        }
        assertThat(text(doc, temp.resolve("tiles.tsx"))).isEqualTo(before);
    }

    @Test
    void theToolAddsMovesAndDeletesShapesWithUndo() throws IOException {
        Path map = room();
        Path tsx = temp.resolve("tiles.tsx");
        String original = Files.readString(tsx, StandardCharsets.UTF_8);
        String nl = original.contains("\r\n") ? "\r\n" : "\n";
        MapEditorSession session = MapEditorSession.open(map, null);
        MapDocument.Tileset ts = session.document().tilesets().get(0);
        TileShapeTool tool = new TileShapeTool(session);
        tool.open(ts, 6);

        tool.mode(TileShapeTool.Mode.RECTANGLE);
        tool.press(2f, 2f, 0.5f);
        tool.dragTo(10.4f, 12.6f);
        assertThat(tool.createDraft()).containsExactly(2f, 2f, 8f, 11f);
        tool.release();
        assertThat(tool.shapes()).singleElement().satisfies(s -> {
            assertThat(s.id()).isEqualTo(1);
            assertThat(s.kind()).isEqualTo(Kind.RECTANGLE);
        });
        assertThat(tool.selected()).isZero();
        assertThat(session.document().changedTilesets()).containsExactly(tsx);
        assertThat(text(session.document(), tsx)).contains(" <tile id=\"6\">" + nl
                + "  <objectgroup draworder=\"index\">" + nl
                + "   <object id=\"1\" type=\"collision\" x=\"2\" y=\"2\" width=\"8\" height=\"11\"/>" + nl
                + "  </objectgroup>" + nl
                + " </tile>" + nl + "</tileset>");

        tool.mode(TileShapeTool.Mode.SELECT);
        tool.press(5f, 5f, 0.5f);
        tool.dragTo(7.2f, 5f);
        tool.release();
        assertThat(tool.shapes().get(0).x()).isEqualTo(4f);
        tool.press(12f, 13f, 1f);   // the bottom-right handle
        tool.dragTo(16f, 16f);
        tool.release();
        assertThat(tool.shapes().get(0)).extracting(Shape::x, Shape::y, Shape::width, Shape::height)
                .containsExactly(4f, 2f, 12f, 14f);
        assertThat(session.history().undoLabel()).isEqualTo("Reshape rectangle on tile 6");

        tool.deleteSelected();
        assertThat(tool.shapes()).isEmpty();
        assertThat(text(session.document(), tsx)).as("the emptied tile is removed").isEqualTo(original);

        assertThat(session.undo()).isTrue();
        assertThat(tool.shapes().get(0).width()).isEqualTo(12f);
        assertThat(session.undo()).isTrue();
        assertThat(session.undo()).isTrue();
        assertThat(tool.shapes().get(0).x()).isEqualTo(2f);
        assertThat(session.undo()).isTrue();
        assertThat(tool.shapes()).isEmpty();
        assertThat(text(session.document(), tsx)).isEqualTo(original);
        assertThat(session.redo()).isTrue();
        assertThat(tool.shapes()).hasSize(1);
    }

    @Test
    void polygonsNeedThreePointsAndSnapToTheTile() throws IOException {
        MapEditorSession session = MapEditorSession.open(room(), null);
        MapDocument.Tileset ts = session.document().tilesets().get(0);
        TileShapeTool tool = new TileShapeTool(session);
        tool.open(ts, 7);
        tool.mode(TileShapeTool.Mode.POLYGON);
        tool.snap(TileShapeTool.Snap.QUARTER);

        tool.press(0.9f, 15.2f, 0.5f);
        tool.press(7.1f, 9f, 0.5f);
        tool.closePolygon();
        assertThat(tool.status()).isEqualTo("A polygon needs at least 3 points; not saved.");
        assertThat(tool.shapes()).isEmpty();
        assertThat(session.history().canUndo()).isFalse();

        tool.press(0.9f, 15.2f, 0.5f);
        tool.press(15f, 9f, 0.5f);
        tool.press(15.6f, 16.4f, 0.5f);
        assertThat(tool.polygonDraft()).hasSize(3);
        tool.press(0.2f, 16.1f, 1f);   // on the first point: closes
        Shape s = tool.shapes().get(0);
        assertThat(s.kind()).isEqualTo(Kind.POLYGON);
        assertThat(s.x()).isZero();
        assertThat(s.y()).isEqualTo(16f);
        assertThat(s.points()).containsExactly(0f, 0f, 16f, -8f, 16f, 0f);
        assertThat(text(session.document(), temp.resolve("tiles.tsx")))
                .contains("<object id=\"1\" type=\"collision\" x=\"0\" y=\"16\">")
                .contains("<polygon points=\"0,0 16,-8 16,0\"/>");

        tool.mode(TileShapeTool.Mode.RECTANGLE);
        tool.press(3f, 3f, 0.5f);
        tool.release();
        assertThat(tool.status()).contains("Drag to draw a rectangle");
        assertThat(tool.shapes()).hasSize(1);
    }

    @Test
    void usesAndOptionsAreWrittenAsTheRuntimeReadsThem() throws IOException {
        MapEditorSession session = MapEditorSession.open(room(), null);
        MapDocument doc = session.document();
        MapDocument.Tileset ts = doc.tilesets().get(0);
        TileShapeTool tool = new TileShapeTool(session);
        tool.open(ts, 6);
        tool.uses(EnumSet.of(Use.OCCLUDER));
        tool.fullTile();
        String tsx = text(doc, temp.resolve("tiles.tsx"));
        assertThat(tsx).contains("<object id=\"1\" type=\"occluder\" x=\"0\" y=\"0\" width=\"16\" height=\"16\"/>");

        tool.uses(EnumSet.of(Use.COLLISION, Use.NAV));
        tool.options(true, 3, "behind");
        tsx = text(doc, temp.resolve("tiles.tsx"));
        assertThat(tsx).contains("<object id=\"1\" type=\"collision\" x=\"0\" y=\"0\" width=\"16\" height=\"16\">")
                .contains("<property name=\"use\" value=\"collision,nav\"/>")
                .contains("<property name=\"oneWay\" type=\"bool\" value=\"true\"/>")
                .contains("<property name=\"occluderLayers\" type=\"int\" value=\"3\"/>")
                .contains("<property name=\"occluderMode\" value=\"behind\"/>");
        assertThat(TileShapeDocument.read(doc, ts, 6).get(0))
                .extracting(Shape::uses, Shape::oneWay, Shape::occluderLayers, Shape::occluderMode)
                .containsExactly(EnumSet.of(Use.COLLISION, Use.NAV), true, 3, "behind");

        tool.uses(EnumSet.noneOf(Use.class));
        assertThat(tool.status()).isEqualTo("A shape needs at least one use.");

        tool.copy();
        tool.open(ts, 7);
        tool.paste();
        assertThat(TileShapeDocument.read(doc, ts, 7)).singleElement()
                .extracting(Shape::id, Shape::oneWay).containsExactly(1, true);

        assertThatThrownBy(() -> TileShapeDocument.write(doc, ts, 8,
                List.of(Shape.polygon(new float[] {0f, 0f, 4f, 4f}, Set.of(Use.NAV))), "Bad"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("3 points");
    }

    @Test
    void embeddedXmlAndJsonTilesetsAreWrittenInTheMap() throws IOException {
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("test-map.tmx"),
                MapTestSupport.fixtures().resolve("test-map.tmj"));
        for (String name : List.of("test-map.tmx", "test-map.tmj")) {
            Path file = temp.resolve(name);
            MapDocument doc = MapDocument.load(file);
            MapDocument.Tileset ts = doc.tilesets().get(0);
            assertThat(ts.file()).isNull();
            TileShapeDocument.write(doc, ts, 2, List.of(Shape.rectangle(0f, 8f, 16f, 8f, Set.of(Use.COLLISION)),
                    Shape.polygon(new float[] {0f, 0f, 8f, 0f, 0f, 8f}, Set.of(Use.OCCLUDER, Use.NAV)),
                    Shape.ellipse(4f, 4f, 8f, 8f, Set.of(Use.NAV))), "Shapes");
            Files.write(file, doc.write().get(file));

            MapDocument again = MapDocument.load(file);
            assertThat(again.check().reasons()).as(name + " passes the gate").isEmpty();
            List<Shape> read = TileShapeDocument.read(again, again.tilesets().get(0), 2);
            assertThat(read).as(name).extracting(Shape::id, Shape::kind).containsExactly(
                    org.assertj.core.groups.Tuple.tuple(1, Kind.RECTANGLE),
                    org.assertj.core.groups.Tuple.tuple(2, Kind.POLYGON),
                    org.assertj.core.groups.Tuple.tuple(3, Kind.ELLIPSE));
            assertThat(read.get(1).uses()).containsExactly(Use.OCCLUDER, Use.NAV);
            assertThat(read.get(1).points()).containsExactly(0f, 0f, 8f, 0f, 0f, 8f);

            TileShapeDocument.write(again, again.tilesets().get(0), 2, List.of(), "Clear");
            String cleared = new String(again.write().get(file), StandardCharsets.UTF_8);
            String original = Files.readString(MapTestSupport.fixtures().resolve(name), StandardCharsets.UTF_8);
            if (name.endsWith(".tmx")) {
                assertThat(cleared).isEqualTo(original);
            } else {   // the TMJ writer lays out data arrays its own way; the values must match
                assertThat(JsonTree.parse(cleared, name).sameAs(JsonTree.parse(original, name))).as(name).isTrue();
            }
        }
    }

    @Test
    void theRuntimeReadsWhatTheEditorWrites() throws IOException {
        Path map = room();
        MapEditorSession session = MapEditorSession.open(map, null);
        MapDocument doc = session.document();
        MapDocument.Tileset ts = doc.tilesets().get(0);
        TileShapeDocument.write(doc, ts, 6, List.of(
                Shape.rectangle(0f, 12f, 16f, 4f, Set.of(Use.COLLISION)).withOptions(true, -1, null),
                Shape.polygon(new float[] {0f, 0f, 8f, 0f, 0f, 8f}, Set.of(Use.OCCLUDER, Use.NAV))
                        .withOptions(false, 2, "full"),
                Shape.ellipse(6f, 6f, 4f, 4f, Set.of(Use.NAV))), "Shapes");
        for (var e : doc.write().entrySet()) {
            Files.write(e.getKey(), e.getValue());
        }
        assertThat(MapDocument.load(map).check().reasons()).as("the round-trip gate passes").isEmpty();

        // a probe map with tile 6 in all eight flip combinations
        Path probe = temp.resolve("probe.tmx");
        Files.writeString(probe, NewMap.tmx(new NewMap.NewMapSpec("probe", 8, 1, 16, 16, temp.resolve("tiles.tsx"),
                NewMap.LayerPreset.EMPTY), "tiles.tsx", 1));
        MapDocument probeDoc = MapDocument.load(probe);
        int gid = 7;
        int[] flips = {0, TilePaint.FLIP_H, TilePaint.FLIP_V, TilePaint.FLIP_H | TilePaint.FLIP_V, TilePaint.FLIP_D,
            TilePaint.FLIP_D | TilePaint.FLIP_H, TilePaint.FLIP_D | TilePaint.FLIP_V,
            TilePaint.FLIP_D | TilePaint.FLIP_H | TilePaint.FLIP_V};
        int[] gids = new int[8];
        int[] cells = new int[8];
        for (int i = 0; i < 8; i++) {
            gids[i] = gid | flips[i];
            cells[i] = i;
        }
        probeDoc.setTiles(MapDocumentRoundTripTest.layer(probeDoc, "ground"), cells, gids, "Paint");
        Files.write(probe, probeDoc.write().get(probe));

        MapTestSupport.installGdx();
        TileMap runtime = MapTestSupport.runtimeMap(probe, 16f);
        TileShapes shapes = runtime.shapes();
        assertThat(shapes.size()).isEqualTo(24);
        assertThat(shapes.count(TileShapeUse.COLLISION)).isEqualTo(8);
        assertThat(shapes.count(TileShapeUse.OCCLUDER)).isEqualTo(8);
        assertThat(shapes.count(TileShapeUse.NAV)).isEqualTo(16);
        for (int i = 0; i < shapes.size(); i++) {
            TileShape s = shapes.get(i);
            if (s.kind() == TileShape.Kind.RECTANGLE) {
                assertThat(s.oneWay()).isTrue();
            } else if (s.kind() == TileShape.Kind.POLYGON) {
                assertThat(s.occluderLayers()).isEqualTo(2);
                assertThat(s.occluderMode()).isEqualTo("FULL");
                assertThat(s.has(TileShapeUse.NAV)).isTrue();
            }
        }
        assertOverlayMatches(MapDocument.load(probe), runtime, 1);
    }

    @Test
    void theOverlayPlacesFlippedShapesWhereTheGameDoes() throws IOException {
        Path fixture = MapTestSupport.fixtures().resolve("shapes.tmx");
        MapTestSupport.installGdx();
        TileMap runtime = MapTestSupport.runtimeMap(fixture, 16f);
        MapDocument doc = MapDocument.load(fixture);
        assertOverlayMatches(doc, runtime, 3);

        List<TileShapeOverlay.Placed> hiddenFront = TileShapeOverlay.placed(doc, "front"::equals);
        assertThat(hiddenFront).noneMatch(p -> p.layer().equals("front"));
        assertThat(TileShapeOverlay.placed(doc, p -> false)).anyMatch(p -> p.layer().equals("front"));
    }

    /** Every overlay shape equals the runtime's shape at the same cell (point sets; bounds for ellipses). */
    private static void assertOverlayMatches(MapDocument doc, TileMap runtime, int mapHeight) {
        List<TileShapeOverlay.Placed> overlay = TileShapeOverlay.placed(doc, p -> false);
        TileShapes shapes = runtime.shapes();
        assertThat(overlay).hasSize(shapes.size());
        List<TileShape> unmatched = new ArrayList<>();
        for (int i = 0; i < shapes.size(); i++) {
            unmatched.add(shapes.get(i));
        }
        for (TileShapeOverlay.Placed p : overlay) {
            float[] world = new float[p.points().length];
            for (int i = 0; i < world.length; i += 2) {
                world[i] = p.cellX() + p.points()[i] / 16f;
                world[i + 1] = (mapHeight - 1 - p.cellY()) + p.points()[i + 1] / 16f;
            }
            TileShape match = null;
            for (TileShape s : unmatched) {
                if (s.cellX() == p.cellX() && s.cellY() == mapHeight - 1 - p.cellY() && s.layer().equals(p.layer())
                        && same(s, world)) {
                    match = s;
                    break;
                }
            }
            assertThat(match).as("runtime shape for " + p.layer() + " cell " + p.cellX() + "," + p.cellY() + " "
                    + java.util.Arrays.toString(world)).isNotNull();
            for (Use u : p.uses()) {
                assertThat(match.has(TileShapeUse.valueOf(u.name()))).isTrue();
            }
            unmatched.remove(match);
        }
        assertThat(unmatched).isEmpty();
    }

    private static boolean same(TileShape s, float[] world) {
        float[] v = s.vertices();
        if (s.kind() == TileShape.Kind.ELLIPSE) {
            Rectangle b = s.bounds(new Rectangle());
            float minX = Float.MAX_VALUE;
            float minY = Float.MAX_VALUE;
            float maxX = -Float.MAX_VALUE;
            float maxY = -Float.MAX_VALUE;
            for (int i = 0; i < world.length; i += 2) {
                minX = Math.min(minX, world[i]);
                maxX = Math.max(maxX, world[i]);
                minY = Math.min(minY, world[i + 1]);
                maxY = Math.max(maxY, world[i + 1]);
            }
            return near(b.x, minX) && near(b.y, minY) && near(b.x + b.width, maxX) && near(b.y + b.height, maxY);
        }
        if (v.length != world.length) {
            return false;
        }
        List<float[]> a = pairs(v);
        List<float[]> b = pairs(world);
        for (int i = 0; i < a.size(); i++) {
            if (!near(a.get(i)[0], b.get(i)[0]) || !near(a.get(i)[1], b.get(i)[1])) {
                return false;
            }
        }
        return true;
    }

    private static List<float[]> pairs(float[] v) {
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < v.length; i += 2) {
            out.add(new float[] {Math.round(v[i] * 1e4f) / 1e4f, Math.round(v[i + 1] * 1e4f) / 1e4f});
        }
        out.sort(Comparator.<float[]>comparingDouble(p -> p[0]).thenComparingDouble(p -> p[1]));
        return out;
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 1e-3f;
    }

    @Test
    void numbersAreWrittenAsTiledWritesThem() {
        assertThat(TileShapeDocument.number(16f)).isEqualTo("16");
        assertThat(TileShapeDocument.number(-8f)).isEqualTo("-8");
        assertThat(TileShapeDocument.number(7.5f)).isEqualTo("7.5");
        assertThat(TileShapeDocument.number(0.1f)).isEqualTo("0.1");
        assertThat(TileShapeDocument.points(new float[] {0f, 0f, 16f, -16f})).isEqualTo("0,0 16,-16");
        assertThat(TileShapeDocument.parsePoints(" 0,0  16,-16 ")).containsExactly(0f, 0f, 16f, -16f);
        assertThat(TileShapeTool.moveVertex(Shape.rectangle(2f, 2f, 4f, 4f, Set.of(Use.NAV)), 0, 8f, 8f))
                .extracting(Shape::x, Shape::y, Shape::width, Shape::height).containsExactly(6f, 6f, 2f, 2f);
        assertThat(TileShapeTool.hit(Shape.ellipse(0f, 0f, 16f, 16f, Set.of(Use.NAV)), 8f, 8f, 0f)).isTrue();
        assertThat(TileShapeTool.hit(Shape.ellipse(0f, 0f, 16f, 16f, Set.of(Use.NAV)), 0.5f, 0.5f, 0f)).isFalse();
        assertThat(TileShapeOverlay.place(Shape.rectangle(0f, 0f, 4f, 2f, Set.of(Use.NAV)), 16f, 16f, true, false,
                false)).containsExactly(16f, 16f, 12f, 16f, 12f, 14f, 16f, 14f);
    }
}
