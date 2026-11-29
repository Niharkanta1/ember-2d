package dev.ember2d.box2d;

import com.badlogic.gdx.math.MathUtils;
import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.light.LightOccluder;
import dev.ember2d.light.OccluderMode;
import dev.ember2d.light.OccluderShape;

/**
 * Keeps a {@link LightOccluder} matching every rigid body whose Box2D {@code category} is in the mask (F-031, F-006B):
 * tumbling crates and rolling barrels cast shadows that turn with them, without describing them twice.
 * <ul>
 *   <li>a {@code BOX} body becomes a {@code BOX} occluder centred like Box2D's box (at {@code offset});</li>
 *   <li>a {@code CIRCLE} body becomes a {@code CIRCLE} occluder, or a polygon when it has an offset (an occluder
 *       circle is centred on the entity);</li>
 *   <li>{@code STATIC} bodies are static occluders (indexed once); others are rebuilt each frame;</li>
 *   <li>sensors are skipped: they block nothing.</li>
 * </ul>
 * Runs in {@code LATE}, after the physics step has moved the bodies' transforms. A new body casts from the next frame.
 * Bodies already carrying a {@code LightOccluder} of your own are left alone, except for the ones this system made.
 */
@PublicApi
public final class OccludersFromRigidBodies extends EntitySystem {

    private final int categoryMask;
    private final int occluderLayers;
    private final OccluderMode mode;

    /**
     * @param categoryMask   Box2D categories whose bodies cast shadows ({@code RigidBody.category} bits)
     * @param occluderLayers the occluders' layers (matched against each light's {@code shadowLayers})
     */
    public OccludersFromRigidBodies(World world, int categoryMask, int occluderLayers) {
        this(world, categoryMask, occluderLayers, OccluderMode.BEHIND);
    }

    public OccludersFromRigidBodies(World world, int categoryMask, int occluderLayers, OccluderMode mode) {
        super(Phase.LATE, world.family(RigidBody.class, Transform.class));
        this.categoryMask = categoryMask;
        this.occluderLayers = occluderLayers;
        this.mode = mode;
    }

    @Override
    protected void process(int e, float delta) {
        RigidBody body = world().get(e, RigidBody.class);
        if (body.sensor || (body.category & categoryMask) == 0) {
            return;
        }
        LightOccluder occluder = world().get(e, LightOccluder.class);
        if (occluder == null) {
            occluder = world().add(e, new LightOccluder());   // fields set now carry over when it attaches
            occluder.isStatic = body.type == BodyType.STATIC;
            occluder.layers = occluderLayers;
            occluder.mode = mode;
            occluder.points = null;
        }
        shape(body, occluder);
    }

    /** The occluder shape that matches a body's fixture (exposed for tests). */
    static void shape(RigidBody body, LightOccluder occluder) {
        if (body.shape == BodyShape.BOX) {
            occluder.shape = OccluderShape.BOX;
            occluder.box.set(body.offset.x - body.width / 2f, body.offset.y - body.height / 2f, body.width,
                    body.height);
        } else if (body.offset.isZero()) {
            occluder.shape = OccluderShape.CIRCLE;
            occluder.radius = body.radius;
        } else {
            occluder.shape = OccluderShape.POLYGON;
            int sides = MathUtils.clamp(Math.round(12 + body.radius * 8), 12, 32);
            if (occluder.points == null || occluder.points.length != sides * 2) {
                occluder.points = new float[sides * 2];
            }
            for (int i = 0; i < sides; i++) {
                float a = MathUtils.PI2 * i / sides;
                occluder.points[i * 2] = body.offset.x + MathUtils.cos(a) * body.radius;
                occluder.points[i * 2 + 1] = body.offset.y + MathUtils.sin(a) * body.radius;
            }
        }
    }
}
