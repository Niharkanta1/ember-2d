package dev.ember2d.kit.procgen.world;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.ProcgenDataException;
import java.util.ArrayList;
import java.util.List;

/**
 * Gating names (F-080): {@code key:<name>}, {@code ability:<name>} or {@code flag:<name>}, comma separated in the
 * {@code requires} property of a door, edge gate or lock, and in the {@code grants} property of a pickup. Names are
 * letters, digits, {@code _} and {@code -}.
 */
@PublicApi
public final class Requirements {

    /** Object properties. */
    public static final String REQUIRES = "requires";
    public static final String GRANTS = "grants";
    /** On a lock: whether a key is used up when it opens (default true; abilities and flags are never used up). */
    public static final String CONSUMES = "consumes";
    /** On a door: reported by the check, which treats every door as two-way. */
    public static final String ONE_WAY = "oneWay";

    public static final String KEY = "key";
    public static final String ABILITY = "ability";
    public static final String FLAG = "flag";

    private Requirements() {
    }

    /**
     * The names in a {@code requires} or {@code grants} value; blank or null gives none.
     *
     * @param where the map and object, for the message
     * @throws ProcgenDataException for a malformed name
     */
    public static List<String> parse(String text, String where) {
        List<String> out = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        parse(text, where, out, problems);
        if (!problems.isEmpty()) {
            throw new ProcgenDataException(where, problems);
        }
        return out;
    }

    /** As {@link #parse(String, String)}, adding malformed names to {@code problems}. */
    static void parse(String text, String where, List<String> out, List<String> problems) {
        if (text == null || text.isBlank()) {
            return;
        }
        for (String part : text.split(",")) {
            String name = part.trim();
            if (name.isEmpty()) {
                continue;
            }
            if (valid(name)) {
                if (!out.contains(name)) {
                    out.add(name);
                }
            } else {
                problems.add(where + ": \"" + name + "\" is not key:<name>, ability:<name> or flag:<name>");
            }
        }
    }

    /** Whether a name is well formed. */
    public static boolean valid(String name) {
        int colon = name.indexOf(':');
        if (colon < 0) {
            return false;
        }
        String kind = name.substring(0, colon);
        String rest = name.substring(colon + 1);
        if (!(kind.equals(KEY) || kind.equals(ABILITY) || kind.equals(FLAG)) || rest.isEmpty()) {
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

    public static boolean isKey(String name) {
        return name.startsWith(KEY + ":");
    }

    public static boolean isAbility(String name) {
        return name.startsWith(ABILITY + ":");
    }

    /** The part after the colon: {@code dash} for {@code ability:dash}. */
    public static String bare(String name) {
        return name.substring(name.indexOf(':') + 1);
    }
}
