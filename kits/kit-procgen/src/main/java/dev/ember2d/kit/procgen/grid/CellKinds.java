package dev.ember2d.kit.procgen.grid;

import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember2d.core.PublicApi;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The cell kinds of a pipeline (F-040), from its {@code "kinds"} list: the first is id 0 (usually {@code empty}).
 * Steps look kinds up by name once and keep the ids.
 */
@PublicApi
public final class CellKinds {

    private final List<String> names;
    private final ObjectIntMap<String> ids = new ObjectIntMap<>();

    public CellKinds(List<String> names) {
        if (names.isEmpty()) {
            throw new IllegalArgumentException("a pipeline needs at least one cell kind");
        }
        this.names = Collections.unmodifiableList(new ArrayList<>(names));
        for (int i = 0; i < names.size(); i++) {
            if (ids.containsKey(names.get(i))) {
                throw new IllegalArgumentException("cell kind \"" + names.get(i) + "\" is listed twice");
            }
            ids.put(names.get(i), i);
        }
    }

    /**
     * The id of a kind.
     *
     * @throws IllegalArgumentException for an unknown kind, naming the known ones
     */
    public int id(String name) {
        int id = ids.get(name, -1);
        if (id < 0) {
            throw new IllegalArgumentException("unknown cell kind \"" + name + "\"; kinds: " + names);
        }
        return id;
    }

    /** The id, or -1. */
    public int find(String name) {
        return ids.get(name, -1);
    }

    public boolean has(String name) {
        return ids.containsKey(name);
    }

    public String name(int id) {
        return id >= 0 && id < names.size() ? names.get(id) : "?" + id;
    }

    public int size() {
        return names.size();
    }

    public List<String> names() {
        return names;
    }
}
