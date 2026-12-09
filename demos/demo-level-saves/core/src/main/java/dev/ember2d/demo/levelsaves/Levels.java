package dev.ember2d.demo.levelsaves;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import java.util.List;

/**
 * The demo's generator (F-073), shared by the scenes and the tests. With {@code changedRooms} the room set
 * {@code rooms/dungeon} is read from {@code rooms/dungeon_changed}: the dungeon as a later version of the game might
 * generate it, so old saves no longer match.
 */
final class Levels {

    static final String GRAPH = "levelgen/dungeon";
    static final String ROOMS = "rooms/dungeon";
    static final String CHANGED_ROOMS = "rooms/dungeon_changed";
    /** The first level's seed. */
    static final long FIRST_SEED = 0x7F3A21C9L;

    private Levels() {
    }

    static LevelGenerator generator(Assets assets, boolean changedRooms) {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        return new LevelGenerator(changedRooms ? new ChangedRooms(assets) : assets, steps);
    }

    static long nextSeed(long seed) {
        return seed * 6364136223846793005L + 1442695040888963407L;
    }

    /** The game's assets with the changed room set in place of the original one. */
    private static final class ChangedRooms implements Assets {
        private final Assets assets;

        ChangedRooms(Assets assets) {
            this.assets = assets;
        }

        private static String id(String id) {
            return ROOMS.equals(id) ? CHANGED_ROOMS : id;
        }

        @Override
        public <T> T get(String id, Class<T> type) {
            return assets.get(id(id), type);
        }

        @Override
        public TextureRegion region(String id) {
            return assets.region(id);
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            return assets.loadGroup(group);
        }

        @Override
        public void unloadGroup(String group) {
            assets.unloadGroup(group);
        }

        @Override
        public boolean isLoaded(String id) {
            return assets.isLoaded(id(id));
        }

        @Override
        public boolean contains(String id) {
            return assets.contains(id(id));
        }

        @Override
        public int generation() {
            return assets.generation();
        }

        @Override
        public List<String> ids() {
            return assets.ids();
        }

        @Override
        public String path(String id) {
            return assets.path(id(id));
        }
    }
}
