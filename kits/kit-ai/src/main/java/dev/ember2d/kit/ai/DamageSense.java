package dev.ember2d.kit.ai;

import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.event.Subscription;
import dev.ember2d.kit.common.Damaged;
import java.util.Objects;

/**
 * Damage (F-038): when kit-common's {@link Damaged} arrives for an agent with a bound {@link Blackboard}, writes
 * {@code hurt_by} (entity), {@code hurt_point} (point: where the attacker was), {@code hurt_age} (float seconds) and
 * raises {@code under_fire} (float, 0..1) by {@link #HIT_FIRE}; under fire fades by {@link #FIRE_DECAY} per second.
 * Dispose it with the scene.
 */
@PublicApi
public final class DamageSense implements Sense, Disposable {

    public static final String BY = "hurt_by";
    public static final String POINT = "hurt_point";
    public static final String AGE = "hurt_age";
    public static final String UNDER_FIRE = "under_fire";
    public static final float HIT_FIRE = 0.5f;
    public static final float FIRE_DECAY = 0.5f;

    private final World world;
    private final Subscription subscription;

    public DamageSense(World world, EventBus events) {
        this.world = Objects.requireNonNull(world, "world");
        subscription = events.on(Damaged.class, this::hurt);
    }

    private void hurt(Damaged d) {
        if (!world.isAlive(d.target()) || !world.has(d.target(), Blackboard.class)) {
            return;
        }
        Blackboard board = world.get(d.target(), Blackboard.class);
        if (!board.isBound()) {
            return;
        }
        int by = board.key(BY);
        int point = board.key(POINT);
        int age = board.key(AGE);
        int fire = board.key(UNDER_FIRE);
        if (by != BlackboardLayout.NO_KEY) {
            board.setEntity(by, d.source());
        }
        if (point != BlackboardLayout.NO_KEY && world.isAlive(d.source()) && world.has(d.source(), Transform.class)) {
            Transform t = world.get(d.source(), Transform.class);
            board.setPoint(point, t.position.x, t.position.y);
        }
        if (age != BlackboardLayout.NO_KEY) {
            board.set(age, 0f);
        }
        if (fire != BlackboardLayout.NO_KEY) {
            board.set(fire, Math.min(1f, board.getFloat(fire) + HIT_FIRE));
        }
    }

    @Override
    public void sense(World world, int agent, Blackboard board, float delta) {
        int age = board.key(AGE);
        if (age != BlackboardLayout.NO_KEY) {
            board.set(age, Math.min(board.getFloat(age) + delta, 1e9f));
        }
        int fire = board.key(UNDER_FIRE);
        if (fire != BlackboardLayout.NO_KEY) {
            board.set(fire, Math.max(0f, board.getFloat(fire) - FIRE_DECAY * delta));
        }
    }

    @Override
    public void dispose() {
        subscription.cancel();
    }
}
