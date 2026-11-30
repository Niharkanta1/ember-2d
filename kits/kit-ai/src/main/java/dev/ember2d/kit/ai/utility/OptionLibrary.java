package dev.ember2d.kit.ai.utility;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.ai.AiDataException;
import dev.ember2d.kit.ai.AiLibrary;
import dev.ember2d.kit.ai.BlackboardLayout;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Utility option sets by asset ID (F-038), with the custom {@link Input}s they may read. Parsed on first use and
 * again after a hot reload (a reload with errors keeps the previous set). An option set's {@code board} (a layout
 * asset ID) lets the loader check that slot inputs exist.
 */
@PublicApi
public final class OptionLibrary {

    private static final Log LOG = Log.get("ai");

    private final Assets assets;
    private final ActionRegistry conditions;
    private final AiLibrary layouts;
    private final Map<String, Input> inputs = new LinkedHashMap<>();
    private final ObjectMap<String, OptionSet> sets = new ObjectMap<>();
    private int generation;

    public OptionLibrary(Assets assets, ActionRegistry conditions, AiLibrary layouts) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.conditions = Objects.requireNonNull(conditions, "conditions");
        this.layouts = Objects.requireNonNull(layouts, "layouts");
        generation = assets.generation();
    }

    /** Registers a custom input by name (replacing one of that name). Returns this. */
    public OptionLibrary input(String name, Input input) {
        inputs.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(input, "input"));
        return this;
    }

    /** A registered input, or null (then the blackboard slot of that name is read). */
    public Input inputFor(String name) {
        return inputs.get(name);
    }

    /**
     * An option set by asset ID.
     *
     * @throws AiDataException for an unknown ID or invalid data
     */
    public OptionSet set(String id) {
        OptionSet set = sets.get(id);
        if (set == null) {
            set = parse(id);
            sets.put(id, set);
        }
        return set;
    }

    /** Reads changed option sets again after a hot reload; true if there was one. */
    public boolean checkReload() {
        if (assets.generation() == generation) {
            return false;
        }
        generation = assets.generation();
        for (ObjectMap.Entry<String, OptionSet> e : new ObjectMap<>(sets).entries()) {
            try {
                sets.put(e.key, parse(e.key));
            } catch (AiDataException ex) {
                LOG.error(ex.getMessage() + "\n  (keeping the previous option set)");
            }
        }
        return true;
    }

    private OptionSet parse(String id) {
        if (!assets.contains(id)) {
            throw new AiDataException(assets.path(id), List.of("the manifest has no JSON asset \"" + id + "\""));
        }
        JsonValue json = assets.get(id, JsonValue.class);
        String board = json.isObject() ? json.getString("board", null) : null;
        BlackboardLayout layout = board == null ? null : layouts.layout(board);
        return OptionSet.parse(json, id, assets.path(id), conditions, inputs.keySet(), layout);
    }
}
