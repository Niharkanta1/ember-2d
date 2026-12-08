package dev.ember2d.editor.prefab;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A prefab written by the editor loads through the runtime's PrefabLibrary with the same values (F-053, F-010). */
class PrefabRuntimeTest {

    /** A test component with a few field kinds. */
    public static final class Health {
        public int max;
        public float armor;
        public boolean boss;
        public String label;
    }

    @TempDir
    Path assets;

    @Test
    void anEditorWrittenPrefabSpawnsWithItsValues() throws IOException {
        PrefabStore store = new PrefabStore(assets, p -> { });
        PrefabDocument created = store.create("enemies/slime", 1);
        store.save(created.addComponent("Health")
                .updateComponent("Health", "{\"max\": 7, \"armor\": 0.25, \"boss\": true, \"label\": \"Slime\"}"));

        ComponentRegistry registry = new ComponentRegistry();
        registry.register(Health.class, Health::new);
        PrefabLibrary library = new PrefabLibrary(registry, new FolderOfPrefabs(store), new DefaultEventBus(false));
        World world = new World(false);
        int entity = library.spawn(world, "enemies/slime", 2f, 3f);

        Health health = world.get(entity, Health.class);
        assertThat(health.max).isEqualTo(7);
        assertThat(health.armor).isEqualTo(0.25f);
        assertThat(health.boss).isTrue();
        assertThat(health.label).isEqualTo("Slime");
    }

    /** Serves prefab IDs from the store's files, as the asset manifest would. */
    private record FolderOfPrefabs(PrefabStore store) implements Assets {
        @Override
        public <T> T get(String id, Class<T> type) {
            try {
                return type.cast(new JsonReader().parse(Files.readString(store.fileOf(id), StandardCharsets.UTF_8)));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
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
            return Files.isRegularFile(store.fileOf(id));
        }

        @Override
        public String path(String id) {
            return PrefabStore.label(id);
        }
    }
}
