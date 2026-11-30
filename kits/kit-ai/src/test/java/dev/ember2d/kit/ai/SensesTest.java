package dev.ember2d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.kit.common.Damaged;
import dev.ember2d.kit.common.Health;
import org.junit.jupiter.api.Test;

/** The built-in senses and tile line of sight (F-038, I-1000). */
class SensesTest {

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final AiLibrary library = new AiLibrary(AiFixtures.assets());
    /** 20 x 10 cells of 1 unit; a wall at x = 10 from y = 0 to 5. */
    final TileGrid grid = new TileGrid(20, 10, 1f, 1f);

    SensesTest() {
        for (int y = 0; y <= 5; y++) {
            grid.setSolid(10, y, true);
        }
    }

    @Test
    void tileLineOfSightIsBlockedByWallsBetweenTheEnds() {
        TileLineOfSight los = new TileLineOfSight(grid);
        assertThat(los.clear(5.5f, 2.5f, 15.5f, 2.5f)).as("through the wall").isFalse();
        assertThat(los.clear(5.5f, 7.5f, 15.5f, 7.5f)).as("above the wall").isTrue();
        assertThat(los.clear(5.5f, 2.5f, 15.5f, 8.5f)).as("diagonal through the wall").isFalse();
        assertThat(los.clear(9.5f, 2.5f, 9.5f, 8.5f)).as("along it").isTrue();
        assertThat(los.clear(10.5f, 2.5f, 15.5f, 2.5f)).as("from inside the wall cell (an end)").isTrue();
        assertThat(los.clear(3f, 3f, 3f, 3f)).isTrue();
        assertThat(los.clear(-5f, 2.5f, 25f, 2.5f)).as("outside the grid does not block").isFalse();
    }

    @Test
    void sightPicksTheNearestVisibleEnemyAndRemembers() {
        int soldier = AiFixtures.soldier(world, library, 5.5f, 2.5f);
        Blackboard board = world.get(soldier, Blackboard.class);
        SightSense sight = new SightSense(new TileLineOfSight(grid));
        int behindWall = AiFixtures.body(world, 2, 15.5f, 2.5f);
        int friend = AiFixtures.body(world, 1, 6.5f, 2.5f);
        int behind = AiFixtures.body(world, 2, 2.5f, 2.5f);   // outside the cone (facing +x)
        sight.sense(world, soldier, board, 0.125f);
        assertThat(board.getEntity(board.key("threat"))).isEqualTo(World.NONE);
        assertThat(board.getBool(board.key("see_visible"))).isFalse();

        int open = AiFixtures.body(world, 2, 9.5f, 7.5f);
        int near = AiFixtures.body(world, 2, 8.5f, 4.5f);
        sight.sense(world, soldier, board, 0.125f);
        assertThat(board.getEntity(board.key("see_target"))).as("the nearest of two").isEqualTo(near);
        assertThat(board.getBool(board.key("see_visible"))).isTrue();
        assertThat(board.getPoint(board.key("see_point"), new Vector2())).isEqualTo(new Vector2(8.5f, 4.5f));
        assertThat(board.getFloat(board.key("see_distance"))).isCloseTo((float) Math.sqrt(13), within(1e-5f));

        world.get(near, Health.class).dead = true;
        sight.sense(world, soldier, board, 0.125f);
        assertThat(board.getEntity(board.key("threat"))).isEqualTo(open);

        world.get(open, Transform.class).teleport(30f, 7.5f);   // out of range
        sight.sense(world, soldier, board, 2f);
        assertThat(board.getBool(board.key("see_visible"))).isFalse();
        assertThat(board.getEntity(board.key("threat"))).as("remembered").isEqualTo(open);
        assertThat(board.getFloat(board.key("see_age"))).isEqualTo(2f);
        sight.sense(world, soldier, board, 4f);
        assertThat(board.getEntity(board.key("threat"))).as("forgotten after 5 s").isEqualTo(World.NONE);
        assertThat(board.getPoint(board.key("see_point"), new Vector2())).as("the last seen point stays")
                .isEqualTo(new Vector2(9.5f, 7.5f));

        world.get(soldier, Sight.class).facing.set(-1f, 0f);
        sight.sense(world, soldier, board, 0.125f);
        assertThat(board.getEntity(board.key("threat"))).as("turned round").isEqualTo(behind);
        assertThat(friend).isNotEqualTo(behindWall);
    }

    @Test
    void hearingNotesLoudNoisesInRangeButNotItsOwn() {
        HearingSense hearing = new HearingSense(world, events);
        int soldier = AiFixtures.soldier(world, library, 0f, 0f);
        Blackboard board = world.get(soldier, Blackboard.class);
        int age = board.key("heard_age");
        board.set(age, 100f);
        events.beginFrame();
        events.queue(new Noise(20f, 0f, 1f, "footstep", World.NONE));   // 20 > 12
        events.flush();
        assertThat(board.getFloat(age)).isEqualTo(100f);
        events.queue(new Noise(20f, 0f, 2f, "gunshot", 7));             // 20 < 24
        events.queue(new Noise(1f, 0f, 1f, "own", soldier));
        events.flush();
        assertThat(board.getFloat(age)).isZero();
        assertThat(board.getPoint(board.key("heard_point"), new Vector2())).isEqualTo(new Vector2(20f, 0f));
        assertThat(board.getEntity(board.key("heard_source"))).isEqualTo(7);
        events.queue(new Noise(5f, 0f, 1f, "footstep", 8));              // quieter and the gunshot is fresh
        events.flush();
        assertThat(board.getEntity(board.key("heard_source"))).isEqualTo(7);
        hearing.sense(world, soldier, board, 1.5f);
        assertThat(board.getFloat(age)).isEqualTo(1.5f);
        events.queue(new Noise(5f, 0f, 1f, "footstep", 8));              // now the gunshot is old
        events.flush();
        assertThat(board.getEntity(board.key("heard_source"))).isEqualTo(8);
        hearing.dispose();
        events.queue(new Noise(2f, 0f, 3f, "after", 9));
        events.flush();
        assertThat(board.getEntity(board.key("heard_source"))).as("unsubscribed").isEqualTo(8);
    }

    @Test
    void damageSetsTheAttackerAndUnderFireThatFades() {
        DamageSense damage = new DamageSense(world, events);
        int soldier = AiFixtures.soldier(world, library, 0f, 0f);
        int enemy = AiFixtures.body(world, 2, 4f, 3f);
        Blackboard board = world.get(soldier, Blackboard.class);
        events.beginFrame();
        events.queue(new Damaged(soldier, enemy, 1, 2, 0f, 0f));
        events.queue(new Damaged(soldier, enemy, 1, 1, 0f, 0f));
        events.queue(new Damaged(soldier, enemy, 1, 0, 0f, 0f));
        events.flush();
        assertThat(board.getEntity(board.key("hurt_by"))).isEqualTo(enemy);
        assertThat(board.getPoint(board.key("hurt_point"), new Vector2())).isEqualTo(new Vector2(4f, 3f));
        assertThat(board.getFloat(board.key("under_fire"))).isEqualTo(1f);
        damage.sense(world, soldier, board, 1f);
        assertThat(board.getFloat(board.key("under_fire"))).isEqualTo(0.5f);
        assertThat(board.getFloat(board.key("hurt_age"))).isEqualTo(1f);
        damage.sense(world, soldier, board, 5f);
        assertThat(board.getFloat(board.key("under_fire"))).isZero();
        damage.dispose();
    }

    @Test
    void selfProbesWriteTheirSlots() {
        int soldier = AiFixtures.soldier(world, library, 0f, 0f);
        Blackboard board = world.get(soldier, Blackboard.class);
        Health health = world.get(soldier, Health.class);
        SelfSense self = new SelfSense().add("health", SelfSense.health()).add("nothing", (w, a) -> 5f);
        self.sense(world, soldier, board, 0.1f);
        assertThat(board.getFloat(board.key("health"))).as("not set up yet: full").isEqualTo(1f);
        health.max = 4;
        health.current = 1;
        self.sense(world, soldier, board, 0.1f);
        assertThat(board.getFloat(board.key("health"))).isEqualTo(0.25f);
        health.dead = true;
        self.sense(world, soldier, board, 0.1f);
        assertThat(board.getFloat(board.key("health"))).isZero();
    }
}
