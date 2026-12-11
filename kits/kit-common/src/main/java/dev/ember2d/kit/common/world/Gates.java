package dev.ember2d.kit.common.world;

import dev.ember2d.core.PublicApi;
import dev.ember2d.save.WorldFlags;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The player's keys, abilities and flags for gated exits (F-080), kept in {@link WorldFlags} so they are saved with
 * the game: {@code key:<name>} counts keys, {@code ability:<name>} and {@code flag:<name>} are true once granted. A
 * lock that opened stays open ({@code open:<lock>}), a pickup taken stays taken ({@code taken:<room>/<object>}).
 * Gating names are comma separated in the {@code requires} and {@code grants} properties of Tiled objects.
 */
@PublicApi
public final class Gates {

    public static final String OPEN = "open:";
    public static final String TAKEN = "taken:";

    private final WorldFlags flags;

    public Gates(WorldFlags flags) {
        this.flags = Objects.requireNonNull(flags, "flags");
    }

    public WorldFlags flags() {
        return flags;
    }

    /** Whether every name in {@code requires} holds (blank: always). */
    public boolean open(String requires) {
        return missing(requires).isEmpty();
    }

    /** The names in {@code requires} that do not hold, in order. */
    public List<String> missing(String requires) {
        List<String> out = new ArrayList<>();
        for (String n : names(requires)) {
            if (!holds(n)) {
                out.add(n);
            }
        }
        return out;
    }

    /** Gives every name in {@code grants}: a key one more, an ability or flag true. */
    public void grant(String grants) {
        for (String n : names(grants)) {
            if (n.startsWith("key:")) {
                flags.add(n, 1);
            } else {
                flags.set(n, true);
            }
        }
    }

    /** How many of a key the player holds. */
    public int keys(String keyName) {
        return flags.getInt(keyName, 0);
    }

    /** Whether a lock has been opened. */
    public boolean opened(String lockId) {
        return flags.getBool(OPEN + lockId, false);
    }

    /**
     * Passes a lock: true if it is open already, or if {@code requires} holds; then a lock with keys and
     * {@code consumes} uses one of each key, and the lock stays open from now on.
     */
    public boolean pass(String lockId, String requires, boolean consumes) {
        List<String> names = names(requires);
        if (names.isEmpty() || opened(lockId)) {
            return true;
        }
        if (!open(requires)) {
            return false;
        }
        if (consumes) {
            for (String n : names) {
                if (n.startsWith("key:")) {
                    flags.add(n, -1);
                }
            }
        }
        flags.set(OPEN + lockId, true);
        return true;
    }

    /** Whether a pickup was taken. */
    public boolean taken(String room, String object) {
        return flags.getBool(TAKEN + room + "/" + object, false);
    }

    void take(String room, String object) {
        flags.set(TAKEN + room + "/" + object, true);
    }

    private boolean holds(String n) {
        return n.startsWith("key:") ? flags.getInt(n, 0) > 0 : flags.getBool(n, false);
    }

    /**
     * The names in a {@code requires} or {@code grants} value.
     *
     * @throws IllegalArgumentException for a name that is not {@code key:}, {@code ability:} or {@code flag:} with a
     *     name of letters, digits, {@code _} and {@code -}
     */
    public static List<String> names(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return out;
        }
        for (String part : text.split(",")) {
            String n = part.trim();
            if (n.isEmpty()) {
                continue;
            }
            if (!valid(n)) {
                throw new IllegalArgumentException("\"" + n + "\" is not key:<name>, ability:<name> or flag:<name>");
            }
            if (!out.contains(n)) {
                out.add(n);
            }
        }
        return out;
    }

    private static boolean valid(String n) {
        int colon = n.indexOf(':');
        if (colon < 0) {
            return false;
        }
        String kind = n.substring(0, colon);
        String rest = n.substring(colon + 1);
        if (!(kind.equals("key") || kind.equals("ability") || kind.equals("flag")) || rest.isEmpty()) {
            return false;
        }
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '_' || c == '-')) {
                return false;
            }
        }
        return true;
    }
}
