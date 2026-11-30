package dev.ember2d.kit.ai.tree;

import dev.ember2d.core.PublicApi;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Named behaviour tree leaves (F-038), like the component registry: trees name actions and conditions, the registry
 * makes one instance per tree node. No reflection, so Android release builds need no keep rules. Comes with the
 * built-in actions ({@code wait}, {@code set}, {@code move_to}, {@code face}, {@code emit}, {@code say},
 * {@code play}) and the condition {@code check}; kits and games add their own.
 */
@PublicApi
public final class ActionRegistry {

    private final Map<String, Supplier<? extends Action>> actions = new LinkedHashMap<>();
    private final Map<String, Supplier<? extends Condition>> conditions = new LinkedHashMap<>();

    public ActionRegistry() {
        BuiltIns.register(this);
    }

    /**
     * Registers an action; a name already registered is replaced (a game may override a built-in). Returns this.
     */
    public ActionRegistry action(String name, Supplier<? extends Action> factory) {
        actions.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(factory, "factory"));
        return this;
    }

    /** Registers a condition; a name already registered is replaced. Returns this. */
    public ActionRegistry condition(String name, Supplier<? extends Condition> factory) {
        conditions.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(factory, "factory"));
        return this;
    }

    public Set<String> actionNames() {
        return actions.keySet();
    }

    public Set<String> conditionNames() {
        return conditions.keySet();
    }

    /** A new action instance, or null for an unknown name. */
    Action newAction(String name) {
        Supplier<? extends Action> f = actions.get(name);
        return f == null ? null : f.get();
    }

    /** A new condition instance, or null for an unknown name (for utility guards and schedules). */
    public Condition newCondition(String name) {
        Supplier<? extends Condition> f = conditions.get(name);
        return f == null ? null : f.get();
    }
}
