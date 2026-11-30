package dev.ember2d.kit.ai;

import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.event.Subscription;
import java.util.Objects;

/**
 * Hearing (F-038): when a {@link Noise} is delivered, every agent with {@link Hearing}, a bound {@link Blackboard} and
 * a {@link Transform} within {@code range x loudness} notes it, if it is at least as loud as what it last heard or
 * that is over a second old. Writes {@code heard_point} (point), {@code heard_loudness} (float), {@code heard_source}
 * (entity) and {@code heard_age} (float seconds; grows at each think). Dispose it with the scene (it holds an event
 * subscription).
 */
@PublicApi
public final class HearingSense implements Sense, Disposable {

    public static final String POINT = "heard_point";
    public static final String LOUDNESS = "heard_loudness";
    public static final String SOURCE = "heard_source";
    public static final String AGE = "heard_age";
    /** A heard noise can be replaced by a quieter one after this many seconds. */
    static final float FRESH_SECONDS = 1f;

    private final World world;
    private final Family listeners;
    private final Subscription subscription;

    public HearingSense(World world, EventBus events) {
        this.world = Objects.requireNonNull(world, "world");
        listeners = world.family(Hearing.class, Blackboard.class, Transform.class);
        subscription = events.on(Noise.class, this::heard);
    }

    private void heard(Noise noise) {
        IntArray list = listeners.entities();
        for (int i = 0; i < list.size; i++) {
            int e = list.get(i);
            if (e == noise.source) {
                continue;
            }
            Blackboard board = world.get(e, Blackboard.class);
            if (!board.isBound()) {
                continue;
            }
            Transform t = world.get(e, Transform.class);
            float reach = world.get(e, Hearing.class).range * noise.loudness;
            float dx = noise.x - t.position.x;
            float dy = noise.y - t.position.y;
            if (dx * dx + dy * dy > reach * reach) {
                continue;
            }
            int loud = board.key(LOUDNESS);
            int age = board.key(AGE);
            boolean replace = loud == BlackboardLayout.NO_KEY || age == BlackboardLayout.NO_KEY
                    || noise.loudness >= board.getFloat(loud) || board.getFloat(age) > FRESH_SECONDS;
            if (!replace) {
                continue;
            }
            int point = board.key(POINT);
            int source = board.key(SOURCE);
            if (point != BlackboardLayout.NO_KEY) {
                board.setPoint(point, noise.x, noise.y);
            }
            if (loud != BlackboardLayout.NO_KEY) {
                board.set(loud, noise.loudness);
            }
            if (source != BlackboardLayout.NO_KEY) {
                board.setEntity(source, noise.source);
            }
            if (age != BlackboardLayout.NO_KEY) {
                board.set(age, 0f);
            }
        }
    }

    @Override
    public void sense(World world, int agent, Blackboard board, float delta) {
        int age = board.key(AGE);
        if (age != BlackboardLayout.NO_KEY) {
            board.set(age, Math.min(board.getFloat(age) + delta, 1e9f));
        }
    }

    @Override
    public void dispose() {
        subscription.cancel();
    }
}
