package dev.ember2d.kit.ai;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.common.Health;
import dev.ember2d.kit.common.Team;
import java.util.LinkedHashMap;
import java.util.Map;

/** Test data and fakes for the kit-ai tests. */
final class AiFixtures {

    static final String SOLDIER = """
            {"version": 1,
             "slots": {"health": "float", "ammo": "int", "crouched": "bool", "threat": "entity",
                       "see_visible": "bool", "see_point": "point", "see_age": "float", "see_distance": "float",
                       "heard_point": "point", "heard_loudness": "float", "heard_source": "entity", "heard_age": "float",
                       "hurt_by": "entity", "hurt_point": "point", "hurt_age": "float", "under_fire": "float"},
             "aliases": {"see_target": "threat"}}
            """;

    private AiFixtures() {
    }

    static final class FakeAssets implements Assets {
        final Map<String, JsonValue> files = new LinkedHashMap<>();
        int generation;

        void put(String id, String json) {
            files.put(id, new JsonReader().parse(json));
        }

        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(files.get(id));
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
            return files.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return files.containsKey(id);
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

    static FakeAssets assets() {
        FakeAssets assets = new FakeAssets();
        assets.put("ai/soldier.board", SOLDIER);
        return assets;
    }

    /** A living entity of a team at a position. */
    static int body(World world, int team, float x, float y) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        world.add(e, new Team()).id = team;
        world.add(e, new Health());
        return e;
    }

    /** A soldier agent (team 1) with sight facing +x, hearing and a bound blackboard. */
    static int soldier(World world, AiLibrary library, float x, float y) {
        int e = body(world, 1, x, y);
        world.add(e, new Brain());
        Blackboard board = world.add(e, new Blackboard());
        board.layout = "ai/soldier.board";
        library.bind(board);
        world.add(e, new Sight());
        world.add(e, new Hearing());
        return e;
    }
}
