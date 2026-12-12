package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.objects.PointMapObject;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import dev.ember2d.editor.map.MapDocument.LayerKind;
import dev.ember2d.tilemap.TileMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Object edits (F-074): add, move, resize, delete, duplicate, paste, name, type, properties and the layer's spawn
 * toggle; each undoes in one step, ids and {@code nextobjectid} stay consistent, and the saved file loads in the
 * runtime with the same objects.
 */
class ObjectLayerOpsTest {

    @TempDir
    Path temp;

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    private MapEditorSession open(String name) throws IOException {
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve(name));
        if (!Files.exists(temp.resolve("test-tiles.png"))) {
            MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("test-tiles.png"),
                    MapTestSupport.fixtures().resolve("test-sky.png"));
        }
        MapEditorSession s = MapEditorSession.open(temp.resolve(name), null);
        s.layerPath("entities");
        return s;
    }

    private static MapEditorSession reopen(MapEditorSession s) throws IOException {
        s.save();
        MapEditorSession again = MapEditorSession.open(s.document().file(), null);
        again.layerPath("entities");
        return again;
    }

    private static int nextObjectId(MapDocument doc) {
        return (int) MapDocument.parseFloat(MapDocument.attr(doc.root(), "nextobjectid"), 0f);
    }

    @ParameterizedTest
    @ValueSource(strings = {"test-map.tmx", "test-map.tmj"})
    void readsTheFixtureObject(String name) throws IOException {
        MapEditorSession s = open(name);
        assertThat(s.objectOps().objectLayers()).containsExactly("entities");
        assertThat(s.objectLayer()).isEqualTo("entities");
        List<MapObjectData> objects = s.objects();
        assertThat(objects).hasSize(1);
        MapObjectData spawn = objects.get(0);
        assertThat(spawn.id()).isEqualTo(1);
        assertThat(spawn.name()).isEqualTo("spawn");
        assertThat(spawn.point()).isTrue();
        assertThat(spawn.x()).isEqualTo(24f);
        assertThat(spawn.y()).isEqualTo(72f);
    }

    @ParameterizedTest
    @ValueSource(strings = {"test-map.tmx", "test-map.tmj"})
    void addsPointsAndRectanglesWithNewIdsAndUndoes(String name) throws IOException {
        MapEditorSession s = open(name);
        s.newObjectType("coin");
        assertThat(s.placePoint(40f, 56f)).isTrue();
        assertThat(s.selectedIds()).containsExactly(2);
        assertThat(nextObjectId(s.document())).isEqualTo(3);
        assertThat(s.placeRectangle(64f, 32f, 32f, 16f)).isTrue();   // corners in any order
        MapObjectData rect = s.objectOps().object(3);
        assertThat(rect.point()).isFalse();
        assertThat(List.of(rect.x(), rect.y(), rect.width(), rect.height())).containsExactly(32f, 16f, 32f, 16f);
        assertThat(rect.type()).isEqualTo("coin");
        assertThat(s.placeRectangle(10f, 10f, 10f, 30f)).isFalse();   // empty
        assertThat(nextObjectId(s.document())).isEqualTo(4);

        assertThat(s.undo()).isTrue();
        assertThat(s.objectOps().object(3)).isNull();
        assertThat(nextObjectId(s.document())).isEqualTo(3);
        assertThat(s.redo()).isTrue();

        MapEditorSession again = reopen(s);
        assertThat(again.objects()).extracting(MapObjectData::id).containsExactly(1, 2, 3);
        assertThat(again.objectOps().object(2).point()).isTrue();
        assertThat(again.objectOps().object(2).type()).isEqualTo("coin");
        assertThat(nextObjectId(again.document())).isEqualTo(4);

        MapTestSupport.installGdx();
        TileMap map = MapTestSupport.runtimeMap(again.document().file(), 16f);
        var objects = map.tiled().getLayers().get("entities").getObjects();
        assertThat(objects.getCount()).isEqualTo(3);
        MapObject point = objects.get(1);
        assertThat(point).isInstanceOf(PointMapObject.class);
        assertThat(point.getProperties().get("type", String.class)).isEqualTo("coin");
        assertThat(objects.get(2)).isInstanceOf(RectangleMapObject.class);
        // libGDX flips y: the rectangle's bottom edge
        assertThat(((RectangleMapObject) objects.get(2)).getRectangle().y).isEqualTo(6 * 16f - 32f);
    }

    @ParameterizedTest
    @ValueSource(strings = {"test-map.tmx", "test-map.tmj"})
    void movesResizesDeletesAndDuplicatesInOneUndoStepEach(String name) throws IOException {
        MapEditorSession s = open(name);
        s.placeRectangle(16f, 16f, 48f, 32f);   // id 2
        s.selectObjects(List.of(1, 2), false);
        assertThat(s.moveSelectedObjects(16f, -8f)).isTrue();
        assertThat(s.objectOps().object(1).x()).isEqualTo(40f);
        assertThat(s.objectOps().object(2).y()).isEqualTo(8f);
        s.undo();
        assertThat(s.objectOps().object(1).x()).isEqualTo(24f);
        assertThat(s.objectOps().object(2).y()).isEqualTo(16f);

        assertThat(s.setObjectBounds(2, 0f, 0f, 64f, -5f)).isTrue();
        MapObjectData r = s.objectOps().object(2);
        assertThat(List.of(r.width(), r.height())).containsExactly(64f, 0f);
        s.undo();

        s.selectObjects(List.of(2), false);
        assertThat(s.duplicateSelectedObjects()).isTrue();
        assertThat(s.selectedIds()).containsExactly(3);
        MapObjectData copy = s.objectOps().object(3);
        assertThat(List.of(copy.x(), copy.y(), copy.width())).containsExactly(32f, 32f, 32f);

        s.selectObjects(List.of(1, 3), false);
        assertThat(s.deleteSelectedObjects()).isTrue();
        assertThat(s.objects()).extracting(MapObjectData::id).containsExactly(2);
        assertThat(nextObjectId(s.document())).isEqualTo(4);   // ids are never reused
        s.undo();
        assertThat(s.objects()).extracting(MapObjectData::id).containsExactly(1, 2, 3);
    }

    @Test
    void copyAndPasteWorkBetweenMapsOfBothFormats() throws IOException {
        Path a = Files.createDirectories(temp.resolve("a"));
        Path b = Files.createDirectories(temp.resolve("b"));
        MapTestSupport.copyInto(a, MapTestSupport.fixtures().resolve("test-map.tmx"),
                MapTestSupport.fixtures().resolve("test-tiles.png"), MapTestSupport.fixtures().resolve("test-sky.png"));
        MapTestSupport.copyInto(b, MapTestSupport.fixtures().resolve("test-map.tmj"),
                MapTestSupport.fixtures().resolve("test-tiles.png"), MapTestSupport.fixtures().resolve("test-sky.png"));
        MapEditorSession tmx = MapEditorSession.open(a.resolve("test-map.tmx"), null);
        MapEditorSession tmj = MapEditorSession.open(b.resolve("test-map.tmj"), null);
        tmx.layerPath("entities");
        tmj.layerPath("entities");
        tmx.newObjectType("hero");
        tmx.placeRectangle(0f, 0f, 16f, 32f);
        tmx.setObjectProperty(2, "Health.max", "int", "4");
        tmx.selectObjects(List.of(1, 2), false);
        assertThat(tmx.copyObjects()).isTrue();

        assertThat(tmj.pasteObjects(new float[] {80f, 16f})).isTrue();
        assertThat(tmj.selectedIds()).containsExactly(2, 3);
        MapObjectData point = tmj.objectOps().object(2);
        MapObjectData hero = tmj.objectOps().object(3);
        assertThat(point.point()).isTrue();
        assertThat(point.x()).isEqualTo(80f + 24f);   // the group's top-left corner lands at (80, 16)
        assertThat(hero.x()).isEqualTo(80f);
        assertThat(hero.y()).isEqualTo(16f);
        assertThat(hero.type()).isEqualTo("hero");
        assertThat(hero.properties().get("Health.max")).isEqualTo(new MapObjectData.TypedValue("int", "4"));
        MapEditorSession.clearObjectClipboard();
    }

    @ParameterizedTest
    @ValueSource(strings = {"test-map.tmx", "test-map.tmj"})
    void namesTypesAndTypedPropertiesAreWrittenAsTiledDoes(String name) throws IOException {
        MapEditorSession s = open(name);
        s.setObjectName(1, "start");
        s.setObjectType(1, "hero");
        s.setObjectProperty(1, "Health.max", "int", " 9 ");
        s.setObjectProperty(1, "Walker.speed", "float", "2.50");
        s.setObjectProperty(1, "Health.boss", "bool", "true");
        s.setObjectProperty(1, "Sprite.tint", "color", "#FF336699");
        s.setObjectProperty(1, "label", "string", "Hello <world>");
        s.setObjectProperty(1, "target", "object", "1");
        assertThatThrownBy(() -> s.setObjectProperty(1, "Health.max", "int", "nine"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("int");
        assertThatThrownBy(() -> s.setObjectProperty(1, "Health.boss", "bool", "yes"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.setObjectProperty(1, "Sprite.tint", "color", "red"))
                .isInstanceOf(IllegalArgumentException.class);

        MapEditorSession again = reopen(s);
        MapObjectData o = again.objectOps().object(1);
        assertThat(o.name()).isEqualTo("start");
        assertThat(o.type()).isEqualTo("hero");
        assertThat(o.properties()).containsEntry("Health.max", new MapObjectData.TypedValue("int", "9"))
                .containsEntry("Walker.speed", new MapObjectData.TypedValue("float", "2.5"))
                .containsEntry("Health.boss", new MapObjectData.TypedValue("bool", "true"))
                .containsEntry("Sprite.tint", new MapObjectData.TypedValue("color", "#ff336699"))
                .containsEntry("label", new MapObjectData.TypedValue("string", "Hello <world>"))
                .containsEntry("target", new MapObjectData.TypedValue("object", "1"));

        again.setObjectProperty(1, "label", "string", null);
        again.setObjectType(1, "");
        MapObjectData cleared = again.objectOps().object(1);
        assertThat(cleared.properties()).doesNotContainKey("label");
        assertThat(cleared.type()).isEmpty();

        MapTestSupport.installGdx();
        again.save();
        TileMap map = MapTestSupport.runtimeMap(again.document().file(), 16f);
        MapObject loaded = map.tiled().getLayers().get("entities").getObjects().get(0);
        assertThat(loaded.getProperties().get("Health.max")).isEqualTo(9);
        assertThat(loaded.getProperties().get("Walker.speed")).isEqualTo(2.5f);
        assertThat(loaded.getProperties().get("Health.boss")).isEqualTo(true);
    }

    @Test
    void theTmxObjectKeepsTiledsAttributeOrderAndLayout() throws IOException {
        MapEditorSession s = open("test-map.tmx");
        s.setObjectType(1, "hero");
        s.placeRectangle(0f, 0f, 16f, 16f);
        s.setObjectProperty(2, "Health.max", "int", "3");
        s.save();
        String text = Files.readString(s.document().file(), StandardCharsets.UTF_8);
        assertThat(text).contains("<object id=\"1\" name=\"spawn\" type=\"hero\" x=\"24\" y=\"72\"><point/></object>");
        assertThat(text).contains("\n  <object id=\"2\" x=\"0\" y=\"0\" width=\"16\" height=\"16\">\n"
                + "   <properties>\n"
                + "    <property name=\"Health.max\" type=\"int\" value=\"3\"/>\n"
                + "   </properties>\n"
                + "  </object>\n"
                + " </objectgroup>");
        assertThat(text).contains("nextobjectid=\"3\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"test-map.tmx", "test-map.tmj"})
    void theSpawnToggleWritesSpawnFalse(String name) throws IOException {
        MapEditorSession s = open(name);
        assertThat(s.objectOps().spawnOff("entities")).isFalse();
        s.record(s.objectOps().setSpawnOff("entities", true));
        assertThat(s.objectOps().spawnOff("entities")).isTrue();
        MapEditorSession again = reopen(s);
        assertThat(again.objectOps().spawnOff("entities")).isTrue();
        assertThat(MapDocument.propertyType(again.document().layer("entities"), "spawn")).isEqualTo("bool");
        again.record(again.objectOps().setSpawnOff("entities", false));
        assertThat(MapDocument.property(again.document().layer("entities"), "spawn")).isNull();
        again.undo();
        assertThat(again.objectOps().spawnOff("entities")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"test-map.tmx", "test-map.tmj"})
    void aNewObjectLayerTakesObjects(String name) throws IOException {
        MapEditorSession s = open(name);
        s.record(s.layerOps().add("", 0, "markers", LayerKind.OBJECTS));
        s.layerPath("markers");
        assertThat(s.objectLayer()).isEqualTo("markers");
        s.placePoint(8f, 8f);
        MapEditorSession again = reopen(s);
        again.layerPath("markers");
        assertThat(again.objects()).extracting(MapObjectData::id).containsExactly(2);
        MapTestSupport.installGdx();
        TileMap map = MapTestSupport.runtimeMap(again.document().file(), 16f);
        assertThat(map.tiled().getLayers().get("markers").getObjects().getCount()).isEqualTo(1);
    }

    @Test
    void otherShapesAreKeptAndRefused() throws IOException {
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("placement.tmx"),
                MapTestSupport.fixtures().resolve("icons.tsx"), MapTestSupport.fixtures().resolve("walker.tx"),
                MapTestSupport.fixtures().resolve("test-tiles.png"));
        MapEditorSession s = MapEditorSession.open(temp.resolve("placement.tmx"), null);
        s.layerPath("entities");
        List<MapObjectData> all = s.objects();
        assertThat(all).extracting(MapObjectData::shape).containsExactly(MapObjectData.Shape.OTHER,
                MapObjectData.Shape.OTHER, MapObjectData.Shape.RECTANGLE, MapObjectData.Shape.OTHER,
                MapObjectData.Shape.POINT, MapObjectData.Shape.RECTANGLE, MapObjectData.Shape.OTHER);
        assertThat(all.get(2).properties().get("Health").type()).isEqualTo("class");
        assertThat(s.readOnly()).isFalse();
        s.selectObjects(List.of(4), false);
        assertThat(s.moveSelectedObjects(16f, 0f)).isFalse();   // only points and rectangles move
        assertThatThrownBy(() -> s.objectOps().move(List.of(4), 16f, 0f))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Tiled");
        assertThat(s.copyObjects()).isFalse();
        assertThatThrownBy(() -> s.setObjectProperty(3, "Health", "class", "")).isInstanceOf(
                IllegalArgumentException.class);
        // a class property's members are kept when other properties change
        s.setObjectProperty(3, "Health.armor", "float", "1");
        s.save();
        String text = Files.readString(s.document().file(), StandardCharsets.UTF_8);
        assertThat(text).contains("<properties><property name=\"max\" type=\"int\" value=\"9\"/></properties>");
        assertThat(text).contains("<polyline points=\"0,0 32,0\"/>");
        assertThat(text).contains("gid=\"2147483650\"");
        // the template instance can still be deleted
        s.selectObjects(List.of(1), false);
        assertThat(s.deleteSelectedObjects()).isTrue();
    }
}
