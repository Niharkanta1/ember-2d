package dev.ember2d.kit.ai;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import java.util.List;
import java.util.Objects;

/**
 * The AI definitions a game uses (F-038), read from JSON assets by asset ID and shared by every agent: blackboard
 * layouts in this task; behaviour trees, option sets and routines join in I-1010 to I-1060. Definitions are parsed on
 * first use and again after a hot reload (asset generation changed); a reload with errors logs them and keeps the
 * previous definition. Render or logic thread only.
 */
@PublicApi
public final class AiLibrary {

    private static final Log LOG = Log.get("ai");

    private final Assets assets;
    private final ObjectMap<String, BlackboardLayout> layouts = new ObjectMap<>();
    private int generation;

    public AiLibrary(Assets assets) {
        this.assets = Objects.requireNonNull(assets, "assets");
        generation = assets.generation();
    }

    /**
     * A blackboard layout by asset ID.
     *
     * @throws AiDataException for an unknown ID or invalid data (every problem with its path)
     */
    public BlackboardLayout layout(String id) {
        checkReload();
        BlackboardLayout layout = layouts.get(id);
        if (layout == null) {
            layout = BlackboardLayout.parse(json(id), id, assets.path(id));
            layouts.put(id, layout);
        }
        return layout;
    }

    /**
     * Binds a blackboard to its {@link Blackboard#layout}.
     *
     * @throws AiDataException if the layout is not set, unknown or invalid
     */
    public void bind(Blackboard board) {
        if (board.layout == null || board.layout.isBlank()) {
            throw new AiDataException("Blackboard", List.of("layout: names no layout asset (set Blackboard.layout)"));
        }
        board.use(layout(board.layout));
    }

    /** True when a hot reload happened since the definitions were read; the next lookups read them again. */
    boolean checkReload() {
        if (assets.generation() == generation) {
            return false;
        }
        generation = assets.generation();
        ObjectMap<String, BlackboardLayout> old = new ObjectMap<>(layouts);
        layouts.clear();
        for (ObjectMap.Entry<String, BlackboardLayout> e : old.entries()) {
            try {
                layouts.put(e.key, BlackboardLayout.parse(json(e.key), e.key, assets.path(e.key)));
            } catch (AiDataException ex) {
                LOG.error(ex.getMessage() + "\n  (keeping the previous layout)");
                layouts.put(e.key, e.value);
            }
        }
        return true;
    }

    private JsonValue json(String id) {
        if (!assets.contains(id)) {
            throw new AiDataException(assets.path(id), List.of("the manifest has no JSON asset \"" + id + "\""));
        }
        return assets.get(id, JsonValue.class);
    }
}
