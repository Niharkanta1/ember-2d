package dev.ember2d.kit.topdown.shooter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.kit.bullets.BulletPatterns;
import dev.ember2d.kit.bullets.BulletSystem;
import dev.ember2d.kit.bullets.BulletTypes;
import dev.ember2d.kit.bullets.BulletWorld;
import dev.ember2d.kit.common.Health;
import dev.ember2d.kit.common.HealthSystem;
import dev.ember2d.kit.common.Team;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Throwable weapons (F-038, I-1050): the arc, the fuse, area damage, landing on free cells. */
class ThrowTest {

    static final class FakeAssets implements Assets {
        final Map<String, JsonValue> files = new HashMap<>();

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
            return true;
        }

        @Override
        public boolean contains(String id) {
            return files.containsKey(id);
        }
    }

    static final String GRENADE = """
            {"version": 1, "fireRate": 1, "muzzle": 0.5,
             "throw": {"range": 6, "speed": 10, "arc": 2, "fuse": 1, "radius": 2, "damage": 2, "knockback": 3}}
            """;

    final BulletTypes types = BulletTypes.parse(new JsonReader().parse(
            "{ \"version\": 1, \"types\": { \"pellet\": { \"region\": \"tex.p\", \"radius\": 0.1, \"lifetime\": 30 } } }"),
            "bullets.json");
    final FakeAssets assets = new FakeAssets();
    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(1f / 60f);
    final BulletSystem bulletSystem = new BulletSystem(world, new BulletWorld(64, types),
            new BulletPatterns(assets, types), events, null, time);
    final WeaponLibrary weapons = new WeaponLibrary(assets, types);
    final WeaponSystem weaponSystem = new WeaponSystem(world, bulletSystem, weapons, events, null);
    final HealthSystem health = new HealthSystem(world, events);
    final ThrowSystem throwing = new ThrowSystem(world, health, events);
    final List<String> seen = new ArrayList<>();

    ThrowTest() {
        assets.files.put("gun.grenade", new JsonReader().parse(GRENADE));
        weaponSystem.setThrowSystem(throwing);
        world.addSystem(weaponSystem);
        world.addSystem(throwing);
        world.addSystem(health);
        events.onGlobal(ShotEvents.Thrown.class, e -> seen.add("thrown " + e.x + "," + e.y));
        events.onGlobal(ShotEvents.Exploded.class, e -> seen.add("exploded " + e.hits));
        events.beginFrame();
    }

    int body(int team, float x, float y) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        world.add(e, new Team()).id = team;
        world.add(e, new Health()).max = 5;
        return e;
    }

    void steps(int n) {
        for (int i = 0; i < n; i++) {
            world.runPhase(Phase.FIXED, time);
            events.flush();
        }
    }

    int thrownEntity() {
        return world.family(Thrown.class).entities().size == 0 ? World.NONE
                : world.family(Thrown.class).entities().first();
    }

    @Test
    void aThrownGrenadeArcsLandsAndHurtsTheOtherTeamInItsRadius() {
        int thrower = body(1, 2f, 3f);
        Weapon w = world.add(thrower, new Weapon());
        w.weapon = "gun.grenade";
        w.throwDistance = 4f;
        int foe = body(2, 7f, 3f);
        int ally = body(1, 6f, 3f);
        int far = body(2, 12f, 3f);
        w.trigger = true;
        steps(1);
        w.trigger = false;
        assertThat(seen).containsExactly("thrown 6.5,3.0");
        steps(1);
        int g = thrownEntity();
        assertThat(g).isNotEqualTo(World.NONE);
        steps(10);   // flight 0.4 s: halfway or later
        Thrown t = world.get(g, Thrown.class);
        assertThat(t.height).as("in the air").isGreaterThan(0f);
        assertThat(world.get(g, Transform.class).position.x).isBetween(2.5f, 6.5f);
        steps(20);
        assertThat(t.landed).isTrue();
        assertThat(t.height).isZero();
        assertThat(world.get(g, Transform.class).position.x).isCloseTo(6.5f, within(1e-4f));
        assertThat(health.isInvulnerable(foe)).isFalse();
        steps(40);   // past the 1 s fuse
        assertThat(seen).containsExactly("thrown 6.5,3.0", "exploded 1");
        assertThat(world.isAlive(g)).isFalse();
        assertThat(world.get(foe, Health.class).current).isEqualTo(3);
        assertThat(world.get(ally, Health.class).current).as("no friendly fire").isIn(-1, 5);
        assertThat(world.get(far, Health.class).current).as("out of the radius").isIn(-1, 5);
    }

    @Test
    void throwsLandOnFreeCellsAndAreClampedToTheRange() {
        TileGrid grid = new TileGrid(20, 6, 1f, 1f);
        grid.setSolid(8, 3, true);
        throwing.setGrid(grid);
        ThrowDef def = weapons.get("gun.grenade").thrown;
        throwing.launch(World.NONE, def, 3.5f, 3.5f, 1f, 0f, 5f);
        assertThat(seen.get(0)).as("lands short of the wall cell, flying over nothing").startsWith("thrown 7.");
        throwing.launch(World.NONE, def, 3.5f, 3.5f, 1f, 0f, 50f);
        assertThat(seen.get(1)).as("the range is 6").isEqualTo("thrown 9.5,3.5");
    }

    @Test
    void badDefinitionsAndAMissingThrowSystemAreReported() {
        assets.files.put("gun.both", new JsonReader().parse("""
                {"version": 1, "fireRate": 1, "emit": {"type": "single", "bullet": "pellet", "speed": 10},
                 "throw": {"range": -1, "colour": 3}}
                """));
        assertThatThrownBy(() -> weapons.get("gun.both")).hasMessageContaining("\"emit\" or \"throw\", not both")
                .hasMessageContaining("unknown field \"colour\"").hasMessageContaining("must be > 0");

        World other = new World(false);
        WeaponSystem plain = new WeaponSystem(other, bulletSystem, weapons, events, null);
        other.addSystem(plain);
        int e = other.create();
        other.add(e, new Transform());
        Weapon w = other.add(e, new Weapon());
        w.weapon = "gun.grenade";
        w.trigger = true;
        assertThatThrownBy(() -> other.runPhase(Phase.FIXED, time)).hasMessageContaining("setThrowSystem");
    }
}
