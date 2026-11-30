package dev.ember2d.kit.procgen;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import java.util.LinkedHashMap;
import java.util.Map;

/** Fakes for the kit-procgen tests. */
public final class ProcgenFixtures {

    private ProcgenFixtures() {
    }

    /** JSON assets by ID, and any other objects (a tile source map). */
    public static final class FakeAssets implements Assets {
        public final Map<String, Object> objects = new LinkedHashMap<>();
        public int generation;

        public void put(String id, String json) {
            objects.put(id, new JsonReader().parse(json));
        }

        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(objects.get(id));
        }

        @Override
        public TextureRegion region(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return objects.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return objects.containsKey(id);
        }

        @Override
        public int generation() {
            return generation;
        }

        @Override
        public String path(String id) {
            return id + ".json";
        }
    }
}
