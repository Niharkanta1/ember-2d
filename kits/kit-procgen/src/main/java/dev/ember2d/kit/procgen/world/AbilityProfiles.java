package dev.ember2d.kit.procgen.world;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.check.Reachability;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Where the player can get to with each set of abilities (F-080): one {@link Reachability} per combination the world
 * uses, keyed by the abilities' bare names joined with {@code +} in name order ({@code ""} for none,
 * {@code "dash+double_jump"}). kit-platformer's {@code JumpReachability.profiles} builds them from a body's tuning;
 * top-down games add walk reachabilities with more passable kinds ({@code swim}: water).
 */
@PublicApi
public final class AbilityProfiles {

    private final Map<String, Reachability> byKey = new LinkedHashMap<>();
    private final Map<String, Set<String>> sets = new LinkedHashMap<>();

    /** One reachability for every set of abilities. */
    public static AbilityProfiles of(Reachability reach) {
        return new AbilityProfiles().add("", reach);
    }

    /**
     * Adds (or replaces) the profile for a set of abilities. Returns this.
     *
     * @param abilitiesKey bare ability names joined with {@code +} in any order; {@code ""} for none
     */
    public AbilityProfiles add(String abilitiesKey, Reachability reach) {
        Set<String> set = parseKey(abilitiesKey);
        String key = key(set);
        byKey.put(key, Objects.requireNonNull(reach, "reach"));
        sets.put(key, set);
        return this;
    }

    /**
     * The profile for the abilities the player has: the one whose abilities are all held and that has the most of
     * them (the first added on a tie).
     *
     * @param abilities bare names ({@code dash}) or full names ({@code ability:dash})
     * @throws IllegalStateException if no profile fits (add one for {@code ""})
     */
    public Reachability forAbilities(Set<String> abilities) {
        Set<String> held = new TreeSet<>();
        for (String a : abilities) {
            held.add(Requirements.isAbility(a) ? Requirements.bare(a) : a);
        }
        String best = null;
        for (Map.Entry<String, Set<String>> e : sets.entrySet()) {
            if (held.containsAll(e.getValue()) && (best == null || e.getValue().size() > sets.get(best).size())) {
                best = e.getKey();
            }
        }
        if (best == null) {
            throw new IllegalStateException("no ability profile for " + held + " (profiles: " + byKey.keySet()
                    + "); add one for \"\"");
        }
        return byKey.get(best);
    }

    /** The profile keys in the order added. */
    public List<String> keys() {
        return new ArrayList<>(byKey.keySet());
    }

    /** Every ability some profile uses. */
    public Set<String> abilities() {
        Set<String> out = new LinkedHashSet<>();
        sets.values().forEach(out::addAll);
        return out;
    }

    /** The key of a set of bare ability names: sorted, joined with {@code +}. */
    public static String key(Collection<String> abilities) {
        return String.join("+", new TreeSet<>(abilities));
    }

    private static Set<String> parseKey(String key) {
        Set<String> set = new TreeSet<>();
        for (String s : Objects.requireNonNull(key, "abilitiesKey").split("\\+")) {
            String a = s.trim();
            if (!a.isEmpty()) {
                set.add(Requirements.isAbility(a) ? Requirements.bare(a) : a);
            }
        }
        return set;
    }
}
