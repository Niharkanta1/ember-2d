package dev.ember2d.demo.mapworld;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.assets.Assets;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.camera.CameraRig;
import dev.ember2d.collision.Collision;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.kit.common.world.RoomListener;
import dev.ember2d.kit.common.world.RoomRunner;
import dev.ember2d.kit.common.world.WorldProgress;
import dev.ember2d.save.SaveData;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** The scripted walk through the stored world, headless, with the real room runner (F-079 criteria 3 to 6). */
class WalkTest {

    static final float DT = 1f / 60f;

    final Set<String> groups = new TreeSet<>();
    final Assets assets = HeadlessAssets.create(groups);
    final MapWorld map = MapWorld.load(assets, "world.castle", 16f);
    final World world = new World(false);
    final DefaultEventBus bus = new DefaultEventBus(false);
    final Collision collision = new Collision(world, bus);
    final TimeState time = new TimeState(DT);
    final int hero = world.create();
    final CameraRig rig = new CameraRig();
    final CameraFollow follow = new CameraFollow();
    final List<String> entered = new ArrayList<>();
    final List<String> left = new ArrayList<>();
    int coins;

    WalkTest() {
        world.add(hero, Transform.class);
        rig.viewSize.set(20f, 11.25f);
        follow.target = world.ref(hero);
    }

    RoomRunner runner() {
        return new RoomRunner(assets, time, world, collision, map, hero, new RoomListener() {
            @Override
            public void roomEntered(WorldRoom room, TileMap tiles) {
                entered.add(room.name());
            }

            @Override
            public void roomLeft(WorldRoom room, TileMap tiles) {
                left.add(room.name());
            }
        }).spawner(this::spawn).camera(rig, follow);
    }

    /** Stands in for MapSpawner: one entity per typed object (the coins). */
    IntArray spawn(World w, TileMap tiles) {
        IntArray out = new IntArray();
        for (MapLayer layer : tiles.tiled().getLayers()) {
            for (MapObject o : layer.getObjects()) {
                if (o.getProperties().get("type") != null) {
                    out.add(w.create());
                    coins++;
                }
            }
        }
        return out;
    }

    @Test
    void theWalkVisitsEveryRoomThroughEdgesAndDoors() {
        RoomRunner rooms = runner();
        rooms.enter(WorldScene.START_ROOM, WorldScene.START_X, WorldScene.START_Y);
        Walk walk = new Walk();
        int frames = 0;
        while (!walk.done() && frames < 60 * 120) {
            walk.update(rooms, world, hero, DT);
            rooms.update(DT);
            frames++;
        }
        assertThat(walk.done()).as("walk finished in " + frames + " frames").isTrue();
        assertThat(entered).containsExactly("hall", "crypt", "vault", "crypt", "hall", "gallery", "tower", "garden");
        assertThat(rooms.progress().visited()).containsExactly("hall", "crypt", "vault", "gallery", "tower", "garden");
        assertThat(left).hasSize(entered.size() - 1);
        assertThat(rooms.room().name()).isEqualTo("garden");
        assertThat(world.get(hero, Transform.class).position.x).isEqualTo(15f);
        assertThat(rooms.spawned().size).as("the garden's coin").isEqualTo(1);
        assertThat(groups).as("the garden and its only neighbour").containsExactly("room.garden", "room.tower");
        assertThat(time.paused()).isFalse();
        assertThat(coins).isPositive();

        // save and continue
        SaveData save = SaveData.parse(new SaveData().put("world", rooms.progress(), WorldProgress.CODEC).toJson());
        rooms.dispose();
        assertThat(groups).isEmpty();
        WorldProgress saved = save.get("world", WorldProgress.CODEC, null);
        RoomRunner again = runner();
        again.restore(saved);
        again.enter(saved.room(), saved.x(), saved.y());
        assertThat(again.room().name()).isEqualTo("garden");
        assertThat(world.get(hero, Transform.class).position.x).isEqualTo(15f);
        assertThat(again.progress().visited()).hasSize(6);
    }
}
