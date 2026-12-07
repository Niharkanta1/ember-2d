package dev.ember2d.editor.animation;

import dev.ember2d.event.EventBus;
import dev.ember2d.event.Subscription;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The simulator's event bus (F-058): the runtime's animation systems queue {@code AnimationStateEntered},
 * {@code AnimationStateExited} and {@code AnimationEvent}; this bus keeps them in order until the simulator takes
 * them for its log. Nothing subscribes in the editor.
 */
final class SimEvents implements EventBus {

    private final List<Object> queued = new ArrayList<>();

    /** The events queued since the last call, in order. */
    List<Object> drain() {
        List<Object> out = List.copyOf(queued);
        queued.clear();
        return out;
    }

    @Override
    public <E> Subscription on(Class<E> type, Consumer<E> handler) {
        throw new UnsupportedOperationException("Nothing subscribes to the simulator's events");
    }

    @Override
    public <E> Subscription onGlobal(Class<E> type, Consumer<E> handler) {
        throw new UnsupportedOperationException("Nothing subscribes to the simulator's events");
    }

    @Override
    public void publish(Object event) {
        queued.add(event);
    }

    @Override
    public void queue(Object event) {
        queued.add(event);
    }

    @Override
    public Subscription monitor(Consumer<Object> monitor) {
        throw new UnsupportedOperationException("Nothing monitors the simulator's events");
    }
}
