package dev.ember2d.kit.ai.tree;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.ai.AiDataException;
import java.util.List;
import java.util.Objects;

/**
 * Behaviour tree definitions by asset ID (F-038), made with an {@link ActionRegistry} and shared by every agent.
 * Parsed on first use and again after a hot reload; a reload with errors logs them and keeps the previous tree, and
 * agents running a reloaded tree start it again at its root.
 */
@PublicApi
public final class TreeLibrary {

    private static final Log LOG = Log.get("ai");

    private final Assets assets;
    private final ActionRegistry registry;
    private final ObjectMap<String, BehaviourTree> trees = new ObjectMap<>();
    private int generation;

    public TreeLibrary(Assets assets, ActionRegistry registry) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.registry = Objects.requireNonNull(registry, "registry");
        generation = assets.generation();
    }

    public ActionRegistry registry() {
        return registry;
    }

    /**
     * A tree by asset ID.
     *
     * @throws AiDataException for an unknown ID or invalid data (every problem with its path)
     */
    public BehaviourTree tree(String id) {
        BehaviourTree tree = trees.get(id);
        if (tree == null) {
            tree = parse(id);
            trees.put(id, tree);
        }
        return tree;
    }

    /** Reads changed definitions again after a hot reload; true if there was one. */
    public boolean checkReload() {
        if (assets.generation() == generation) {
            return false;
        }
        generation = assets.generation();
        for (ObjectMap.Entry<String, BehaviourTree> e : new ObjectMap<>(trees).entries()) {
            try {
                trees.put(e.key, parse(e.key));
            } catch (AiDataException ex) {
                LOG.error(ex.getMessage() + "\n  (keeping the previous tree)");
            }
        }
        return true;
    }

    private BehaviourTree parse(String id) {
        if (!assets.contains(id)) {
            throw new AiDataException(assets.path(id), List.of("the manifest has no JSON asset \"" + id + "\""));
        }
        return BehaviourTree.parse(assets.get(id, JsonValue.class), id, assets.path(id), registry);
    }
}
