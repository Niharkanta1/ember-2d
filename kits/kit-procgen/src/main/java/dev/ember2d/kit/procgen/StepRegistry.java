package dev.ember2d.kit.procgen;

import dev.ember2d.core.PublicApi;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * The pipeline steps by name (F-040): {@link ProcgenKit#register} adds the built-in ones; games add their own.
 * No reflection: a step is created by its factory.
 */
@PublicApi
public final class StepRegistry {

    private final Map<String, Supplier<? extends Step>> steps = new TreeMap<>();

    /** Registers (or replaces) a step. Returns this. */
    public StepRegistry step(String name, Supplier<? extends Step> factory) {
        steps.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(factory, "factory"));
        return this;
    }

    public boolean has(String name) {
        return steps.containsKey(name);
    }

    /** A new step, or null for an unknown name. */
    public Step create(String name) {
        Supplier<? extends Step> f = steps.get(name);
        return f == null ? null : f.get();
    }

    public Set<String> names() {
        return Collections.unmodifiableSet(steps.keySet());
    }

    private final Map<String, dev.ember2d.kit.procgen.check.Reachability> reaches = new TreeMap<>();

    /** Registers (or replaces) a reachability by name, for {@code check} and {@code place} ({@code "reach"}). */
    public StepRegistry reach(String name, dev.ember2d.kit.procgen.check.Reachability reachability) {
        reaches.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(reachability, "reachability"));
        return this;
    }

    /** A reachability by name, or null. */
    public dev.ember2d.kit.procgen.check.Reachability reach(String name) {
        return reaches.get(name);
    }

    public Set<String> reachNames() {
        return Collections.unmodifiableSet(reaches.keySet());
    }
}
