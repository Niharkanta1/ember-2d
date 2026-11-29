package dev.ember2d.light;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.Array;
import dev.ember2d.collision.Actor;
import dev.ember2d.collision.Collider;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.light.internal.Contour;
import dev.ember2d.light.internal.ShadowBuilder;
import org.junit.jupiter.api.Test;

/** Occluders and shadow geometry (F-031, I-720), headless. */
class ShadowsTest {

    final ShadowBuilder shadows = new ShadowBuilder();
    final OccluderIndex index = new OccluderIndex(4f);
    final Array<Contour> found = new Array<>(Contour[]::new);

    Contour box(float x, float y, float w, float h, OccluderMode mode) {
        found.clear();
        index.clear();
        index.addBox(x, y, w, h, 1, mode);
        index.query(-100f, -100f, 100f, 100f, 1, found);
        return found.first();
    }

    /** Whether a point is inside any full-shadow (alpha 1 at all corners) triangle. */
    boolean inUmbra(float px, float py) {
        float[] v = shadows.vertices;
        for (int t = 0; t < shadows.vertexCount; t += 3) {
            int o = t * 3;
            if (v[o + 2] < 1f || v[o + 5] < 1f || v[o + 8] < 1f) {
                continue;
            }
            if (inTriangle(px, py, v[o], v[o + 1], v[o + 3], v[o + 4], v[o + 6], v[o + 7])) {
                return true;
            }
        }
        return false;
    }

    static boolean inTriangle(float px, float py, float ax, float ay, float bx, float by, float cx, float cy) {
        float d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by);
        float d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy);
        float d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
        boolean neg = d1 < 0 || d2 < 0 || d3 < 0;
        boolean pos = d1 > 0 || d2 > 0 || d3 > 0;
        return !(neg && pos);
    }

    @Test
    void aBoxCastsFromItsBackEdgesAndStaysLit() {
        box(0f, 0f, 1f, 1f, OccluderMode.BEHIND);
        shadows.reset();
        shadows.point(found, -5f, 0.5f, 10f, 0.3f);

        assertThat(shadows.quads).as("bottom, right and top face away").isEqualTo(3);
        assertThat(shadows.fins).as("the two silhouette corners").isEqualTo(2);
        assertThat(inUmbra(3f, 0.5f)).as("behind the box").isTrue();
        assertThat(inUmbra(3f, 3f)).as("beside the shadow").isFalse();
        assertThat(inUmbra(0.5f, 0.5f)).as("the box itself is lit (BEHIND)").isFalse();
        assertThat(inUmbra(-1f, 0.5f)).as("in front").isFalse();
    }

    @Test
    void fullModeDarkensTheOccluderToo() {
        box(0f, 0f, 1f, 1f, OccluderMode.FULL);
        shadows.reset();
        shadows.point(found, -5f, 0.5f, 10f, 0f);

        assertThat(shadows.quads).as("only the lit face casts").isEqualTo(1);
        assertThat(shadows.fins).as("hard shadows: no fins").isZero();
        assertThat(inUmbra(0.5f, 0.5f)).isTrue();
        assertThat(inUmbra(3f, 0.5f)).isTrue();
    }

    @Test
    void aLightInsideAnOutlineOrFarAwayCastsNothing() {
        box(0f, 0f, 4f, 4f, OccluderMode.BEHIND);
        shadows.reset();
        shadows.point(found, 2f, 2f, 10f, 0.3f);
        assertThat(shadows.vertexCount).isZero();

        box(10f, 0f, 1f, 1f, OccluderMode.BEHIND);
        shadows.reset();
        shadows.point(found, 0f, 0.5f, 5f, 0.3f);   // the box is beyond the light's reach
        assertThat(shadows.quads).isZero();
        assertThat(shadows.fins).isZero();
    }

    @Test
    void anOpenLineCastsFromBothSides() {
        found.clear();
        index.clear();
        index.addStatic(new float[] {0f, -1f, 0f, 1f}, false, 1, OccluderMode.BEHIND);
        index.query(-100f, -100f, 100f, 100f, 1, found);
        shadows.reset();
        shadows.point(found, -3f, 0f, 10f, 0.2f);
        assertThat(shadows.quads).isEqualTo(1);
        assertThat(shadows.fins).isEqualTo(2);
        assertThat(inUmbra(2f, 0f)).isTrue();

        shadows.reset();
        shadows.point(found, 3f, 0f, 10f, 0f);
        assertThat(inUmbra(-2f, 0f)).as("and from the other side").isTrue();
    }

    @Test
    void theSunCastsAlongItsDirection() {
        box(0f, 0f, 1f, 1f, OccluderMode.BEHIND);
        shadows.reset();
        shadows.directional(found, 1f, 0f, 2f, 0.2f);

        assertThat(shadows.quads).as("only the right edge faces along the light").isEqualTo(1);
        assertThat(shadows.fins).isEqualTo(2);
        assertThat(inUmbra(2f, 0.5f)).isTrue();
        assertThat(inUmbra(3.5f, 0.5f)).as("beyond the shadow's length").isFalse();
        assertThat(inUmbra(0.5f, 0.5f)).as("the box is lit").isFalse();
    }

    @Test
    void tileOutlinesAreMergedWithHolesWoundTheOtherWay() {
        TileGrid row = new TileGrid(5, 1, 1f, 1f);
        for (int x = 0; x < 5; x++) {
            row.setSolid(x, 0, true);
        }
        assertThat(Occluders.fromTileGrid(index, row, 1)).isEqualTo(1);
        assertThat(index.staticSegmentCount()).as("a row of 5 tiles is 4 edges").isEqualTo(4);

        index.clear();
        TileGrid ring = new TileGrid(3, 3, 1f, 1f);
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 3; x++) {
                ring.setSolid(x, y, !(x == 1 && y == 1));
            }
        }
        assertThat(Occluders.fromTileGrid(index, ring, 1)).isEqualTo(2);
        found.clear();
        index.query(-10f, -10f, 10f, 10f, 1, found);
        float a0 = found.get(0).signedArea2();
        float a1 = found.get(1).signedArea2();
        assertThat(Math.max(a0, a1)).as("outer outline: counter-clockwise, 3 x 3").isEqualTo(18f);
        assertThat(Math.min(a0, a1)).as("hole: clockwise, 1 x 1").isEqualTo(-2f);
        assertThat(index.staticSegmentCount()).isEqualTo(8);
        Contour hole = a0 < 0 ? found.get(0) : found.get(1);
        assertThat(hole.solidInside).as("a light inside a hole (a room) is not skipped").isFalse();
        shadows.reset();
        shadows.point(found, 1.5f, 1.5f, 5f, 0f);   // inside the hole, inside the outer outline
        assertThat(shadows.quads).as("a convex room: no edge faces away").isZero();
    }

    @Test
    void theIndexFiltersByLayerAndRemoves() {
        int a = index.addBox(0f, 0f, 1f, 1f, 1, OccluderMode.BEHIND);
        index.addBox(0f, 2f, 1f, 1f, 2, OccluderMode.BEHIND);
        index.addBox(50f, 50f, 1f, 1f, 1, OccluderMode.BEHIND);
        found.clear();
        index.query(-1f, -1f, 5f, 5f, 1, found);
        assertThat(found.size).isEqualTo(1);
        found.clear();
        index.query(-1f, -1f, 5f, 5f, 3, found);
        assertThat(found.size).isEqualTo(2);
        index.removeStatic(a);
        index.removeStatic(a);
        found.clear();
        index.query(-1f, -1f, 5f, 5f, 3, found);
        assertThat(found.size).isEqualTo(1);
        assertThat(index.staticSegmentCount()).isEqualTo(8);
    }

    @Test
    void collidersGetMatchingOccluders() {
        World world = new World(false);
        world.addSystem(new OccludersFromColliders(world, 1 << 2, 4));
        int wall = world.create();
        world.add(wall, new Transform());
        Collider c = world.add(wall, new Collider());
        c.layer = 2;
        c.box.set(0f, 0f, 2f, 1f);
        int crate = world.create();
        world.add(crate, new Transform());
        world.add(crate, new Collider()).layer = 2;
        world.add(crate, new Actor());
        int ghost = world.create();
        world.add(ghost, new Transform());
        world.add(ghost, new Collider()).layer = 5;

        world.runPhase(Phase.LATE, new TimeState(1f / 60f));

        LightOccluder o = world.get(wall, LightOccluder.class);
        assertThat(o).isNotNull();
        assertThat(o.isStatic).isTrue();
        assertThat(o.layers).isEqualTo(4);
        assertThat(o.box.width).isEqualTo(2f);
        assertThat(world.get(crate, LightOccluder.class).isStatic).as("actors move").isFalse();
        assertThat(world.get(ghost, LightOccluder.class)).as("other layers").isNull();
    }
}
