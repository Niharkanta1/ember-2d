package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.tilemap.TileMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every repository map with object layers (demos and fixtures, every object kind): an object added in the editor and
 * saved leaves every other object exactly as it was, the gate still passes, and the game loads the map with the new
 * object (F-074).
 */
class ObjectRoundTripTest {

    @TempDir
    Path temp;

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    static Stream<Path> mapsWithObjects() throws IOException {
        List<Path> out = new ArrayList<>();
        for (Path map : MapTestSupport.repositoryMaps()) {
            String text = Files.readString(map);
            if (text.contains("<objectgroup") || text.contains("\"objectgroup\"")) {
                out.add(map);
            }
        }
        return out.stream();
    }

    private static Map<String, List<MapObjectData>> objects(MapEditorSession s) {
        Map<String, List<MapObjectData>> out = new LinkedHashMap<>();
        for (String layer : s.objectOps().objectLayers()) {
            out.put(layer, s.objectOps().objects(layer));
        }
        return out;
    }

    @ParameterizedTest
    @MethodSource("mapsWithObjects")
    void addingAnObjectKeepsEveryOtherObject(Path original) throws IOException {
        Path dir = Files.createDirectories(temp.resolve("map"));
        // the map and everything next to it (tilesets, images, templates)
        try (Stream<Path> siblings = Files.list(original.getParent())) {
            for (Path f : siblings.filter(Files::isRegularFile).toList()) {
                Files.copy(f, dir.resolve(f.getFileName()));
            }
        }
        Path file = dir.resolve(original.getFileName());
        MapEditorSession s;
        try {
            s = MapEditorSession.open(file, null);
        } catch (IOException e) {
            return;   // maps the editor cannot open are covered by the map tests
        }
        if (s.readOnly() || s.objectOps().objectLayers().isEmpty()) {
            return;
        }
        Map<String, List<MapObjectData>> before = objects(s);
        // the game must load the edited map whenever it loads the copied original (images in other folders and
        // class properties without the Tiled project do not load from the copy)
        MapTestSupport.installGdx();
        boolean loadable;
        try {
            MapTestSupport.runtimeMap(file, 16f);
            loadable = true;
        } catch (RuntimeException e) {
            loadable = false;
        }
        String layer = s.objectOps().objectLayers().get(0);
        s.layerPath(layer);
        int next = Math.max(1, (int) MapDocument.parseFloat(MapDocument.attr(s.document().root(), "nextobjectid"), 0f));
        assertThat(s.placePoint(8f, 8f)).isTrue();
        int added = s.selectedIds().get(0);
        assertThat(added).isGreaterThanOrEqualTo(next);
        for (List<MapObjectData> list : before.values()) {
            assertThat(list).noneMatch(o -> o.id() == added);
        }
        s.save();

        MapEditorSession again = MapEditorSession.open(file, null);
        assertThat(again.readOnly()).as("gate after the edit").isFalse();
        Map<String, List<MapObjectData>> after = objects(again);
        for (Map.Entry<String, List<MapObjectData>> e : before.entrySet()) {
            List<MapObjectData> kept = new ArrayList<>(after.get(e.getKey()));
            kept.removeIf(o -> o.id() == added);
            assertThat(kept).as(e.getKey()).isEqualTo(e.getValue());
        }
        assertThat(again.objectOps().object(added).point()).isTrue();

        if (loadable) {
            TileMap map = MapTestSupport.runtimeMap(file, 16f);
            assertThat(map.tiled().getLayers().get(layer)).isNotNull();
        }
    }
}
