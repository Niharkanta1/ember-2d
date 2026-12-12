package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.EntityRef;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.tilemap.TileMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A map edited in the Map tab spawns headless as the inspector says (F-074): objects placed with a prefab type, typed
 * {@code Component.field} values (int, float, bool, string, color, enum), object references picked on the canvas
 * (an entity, a point's position, a rectangle's bounds), and a layer with {@code spawn = false} left out.
 */
class ObjectSpawnTest {

    public enum Mode { WALK, RUN }

    /** A test component with the field kinds the inspector writes. */
    public static final class Slime {
        public int max;
        public float armor;
        public boolean boss;
        public String label;
        public final Color tint = new Color(1f, 1f, 1f, 1f);
        public Mode mode = Mode.WALK;
        public EntityRef target;
        public final Vector2 home = new Vector2();
        public Rectangle zone;
    }

    private static final Map<String, String> PREFABS = Map.of(
            "slime", "{\"version\": 1, \"components\": {\"Transform\": {}, \"Slime\": {\"max\": 2, \"label\": \"s\"}}}",
            "marker", "{\"version\": 1, \"components\": {\"Transform\": {}}}");

    @TempDir
    Path temp;

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    @ParameterizedTest
    @ValueSource(strings = {"test-map.tmx", "test-map.tmj"})
    void anEditedMapSpawnsWhatTheInspectorSet(String name) throws IOException {
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve(name),
                MapTestSupport.fixtures().resolve("test-tiles.png"), MapTestSupport.fixtures().resolve("test-sky.png"));
        MapEditorSession s = MapEditorSession.open(temp.resolve(name), null);
        s.layerPath("entities");
        s.newObjectType("slime");
        s.placeRectangle(32f, 64f, 48f, 80f);   // id 2: the slime, its bottom edge on row 5
        s.newObjectType("marker");
        s.placePoint(8f, 8f);                   // id 3: its target
        s.newObjectType("");
        s.placePoint(40f, 24f);                 // id 4: a point for Vector2
        s.placeRectangle(0f, 0f, 32f, 16f);     // id 5: a zone for Rectangle
        s.setObjectName(2, "slime_1");
        s.setObjectProperty(2, "Slime.max", "int", ObjectLayerOps.check("int", "9"));
        s.setObjectProperty(2, "Slime.armor", "float", "0.5");
        s.setObjectProperty(2, "Slime.boss", "bool", "true");
        s.setObjectProperty(2, "Slime.label", "string", "King");
        s.setObjectProperty(2, "Slime.tint", "color", "#ff336699");
        s.setObjectProperty(2, "Slime.mode", "string", "RUN");
        s.setObjectProperty(2, "Slime.target", "object", "3");
        s.setObjectProperty(2, "Slime.home", "object", "4");
        s.setObjectProperty(2, "Slime.zone", "object", "5");
        // a markers layer that is not spawned
        s.record(s.layerOps().add("", 0, "markers", MapDocument.LayerKind.OBJECTS));
        s.record(s.objectOps().setSpawnOff("markers", true));
        s.layerPath("markers");
        s.newObjectType("slime");
        s.placePoint(16f, 16f);
        s.save();

        MapTestSupport.installGdx();
        TileMap map = MapTestSupport.runtimeMap(temp.resolve(name), 16f);
        ComponentRegistry registry = new ComponentRegistry();
        registry.register(Slime.class, Slime::new);
        PrefabLibrary library = new PrefabLibrary(registry, new Prefabs(), new DefaultEventBus(false));
        World world = new World(false);
        IntArray spawned = new MapSpawner(library).spawn(world, map);

        assertThat(spawned.size).isEqualTo(2);   // the slime and the marker; nothing from "markers"
        int slime = spawned.get(0);
        assertThat(world.name(slime)).isEqualTo("slime_1");
        Slime c = world.get(slime, Slime.class);
        assertThat(c.max).isEqualTo(9);
        assertThat(c.armor).isEqualTo(0.5f);
        assertThat(c.boss).isTrue();
        assertThat(c.label).isEqualTo("King");
        assertThat(c.tint).isEqualTo(Color.valueOf("336699ff"));
        assertThat(c.mode).isEqualTo(Mode.RUN);
        assertThat(c.target).isNotNull();
        assertThat(c.target.entity(world)).isEqualTo(spawned.get(1));
        assertThat(c.home).isEqualTo(new Vector2(40f / 16f, (96f - 24f) / 16f));
        assertThat(c.zone).isEqualTo(new Rectangle(0f, (96f - 16f) / 16f, 2f, 1f));
        Transform t = world.get(slime, Transform.class);
        assertThat(t.position.x).isEqualTo((32f + 8f) / 16f);   // the rectangle's centre bottom
        assertThat(t.position.y).isEqualTo((96f - 80f) / 16f);
    }

    private static final class Prefabs implements Assets {
        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(new JsonReader().parse(PREFABS.get(id)));
        }

        @Override
        public TextureRegion region(String id) {
            return null;
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            return null;
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return contains(id);
        }

        @Override
        public boolean contains(String id) {
            return PREFABS.containsKey(id);
        }

        @Override
        public String path(String id) {
            return "prefabs/" + id + ".json";
        }
    }
}
