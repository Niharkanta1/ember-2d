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

    private final Map<String, StepInfo> infos = new TreeMap<>();

    /** Registers (or replaces) a step; a replaced step's {@link StepInfo} is dropped. Returns this. */
    public StepRegistry step(String name, Supplier<? extends Step> factory) {
        steps.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(factory, "factory"));
        infos.remove(name);
        return this;
    }

    /** Registers (or replaces) a step with its description for tools (F-075). Returns this. */
    public StepRegistry step(String name, Supplier<? extends Step> factory, StepInfo info) {
        step(name, factory);
        infos.put(name, Objects.requireNonNull(info, "info"));
        return this;
    }

    /**
     * Describes a registered step for tools (F-075). Returns this.
     *
     * @throws IllegalArgumentException for a name that is not registered
     */
    public StepRegistry describe(String name, StepInfo info) {
        if (!steps.containsKey(name)) {
            throw new IllegalArgumentException("no step \"" + name + "\" to describe");
        }
        infos.put(name, Objects.requireNonNull(info, "info"));
        return this;
    }

    /** A step's description for tools, or null when it has none. */
    public StepInfo info(String name) {
        return infos.get(name);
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

    private final Map<String, dev.ember2d.kit.procgen.world.AbilityProfiles> profiles = new java.util.LinkedHashMap<>();

    /**
     * Registers (or replaces) a world's ability profiles by name (F-082), so tools run the progression check as the
     * game does (the editor's World tab). Returns this.
     */
    public StepRegistry profiles(String name, dev.ember2d.kit.procgen.world.AbilityProfiles abilityProfiles) {
        profiles.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(abilityProfiles, "abilityProfiles"));
        return this;
    }

    /** Ability profiles by name, or null. */
    public dev.ember2d.kit.procgen.world.AbilityProfiles profiles(String name) {
        return profiles.get(name);
    }

    /** The profile names in the order registered. */
    public Set<String> profileNames() {
        return Collections.unmodifiableSet(profiles.keySet());
    }
}
