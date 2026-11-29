package dev.ember2d.light;

import dev.ember2d.collision.Actor;
import dev.ember2d.collision.Collider;
import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;

/**
 * Keeps a box {@link LightOccluder} on every collider on the given collision layers (F-031): crates, doors and walls
 * cast shadows without describing them twice. Colliders without {@link Actor} never move, so their occluders are
 * static (indexed once). Triggers are skipped. Runs in {@code LATE}; a new collider casts from the next frame.
 */
@PublicApi
public final class OccludersFromColliders extends EntitySystem {

    private final int colliderLayerMask;
    private final int occluderLayers;
    private final OccluderMode mode;

    /**
     * @param colliderLayerMask collision layers whose colliders cast shadows, as a bit mask ({@code 1 << layer})
     * @param occluderLayers    the occluders' layers (matched against each light's {@code shadowLayers})
     */
    public OccludersFromColliders(World world, int colliderLayerMask, int occluderLayers) {
        this(world, colliderLayerMask, occluderLayers, OccluderMode.BEHIND);
    }

    public OccludersFromColliders(World world, int colliderLayerMask, int occluderLayers, OccluderMode mode) {
        super(Phase.LATE, world.family(Collider.class, Transform.class));
        this.colliderLayerMask = colliderLayerMask;
        this.occluderLayers = occluderLayers;
        this.mode = mode;
    }

    @Override
    protected void process(int e, float delta) {
        Collider collider = world().get(e, Collider.class);
        boolean wanted = !collider.trigger && (colliderLayerMask & (1 << collider.layer)) != 0;
        LightOccluder occluder = world().get(e, LightOccluder.class);
        if (!wanted) {
            return;
        }
        if (occluder == null) {
            occluder = world().add(e, new LightOccluder());   // fields set now carry over when it attaches
            occluder.isStatic = !world().has(e, Actor.class);
            occluder.layers = occluderLayers;
            occluder.mode = mode;
        }
        occluder.shape = OccluderShape.BOX;
        occluder.box.set(collider.box);
    }
}
