package dev.ember2d.kit.procgen.graph;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.Step;
import java.util.List;

/** One node of a level graph as written in the file (F-072). */
@PublicApi
public final class GraphNode {

    final String id;
    final String type;
    final String label;
    final List<String> inputs;
    final boolean enabled;
    final JsonValue params;
    final float editorX;
    final float editorY;
    final int index;
    /** The step's parameter object as a pipeline step's: {@code "step"} first, then the node's own fields. */
    final JsonValue stepParams;
    final Step step;
    final boolean references;

    GraphNode(String id, String type, String label, List<String> inputs, boolean enabled, JsonValue params,
            float editorX, float editorY, int index, JsonValue stepParams, Step step, boolean references) {
        this.id = id;
        this.type = type;
        this.label = label;
        this.inputs = List.copyOf(inputs);
        this.enabled = enabled;
        this.params = params;
        this.editorX = editorX;
        this.editorY = editorY;
        this.index = index;
        this.stepParams = stepParams;
        this.step = step;
        this.references = references;
    }

    public String id() {
        return id;
    }

    /** The node type: a step name in the {@code StepRegistry}, {@code merge} or {@code output}. */
    public String type() {
        return type;
    }

    /** The label shown in tools; the ID when the file has none. */
    public String label() {
        return label;
    }

    /** The input node IDs in port order: {@code [in]}, {@code [a, b]} for {@code merge}, or empty for a source. */
    public List<String> inputs() {
        return inputs;
    }

    /** False when bypassed: the first input passes through unchanged (a source gives an empty level). */
    public boolean enabled() {
        return enabled;
    }

    /** The node's own parameters (every field but the reserved ones), with {@code $} references unresolved. */
    public JsonValue params() {
        return params;
    }

    /** Layout in the editor's node canvas; games ignore it. */
    public float editorX() {
        return editorX;
    }

    public float editorY() {
        return editorY;
    }

    @Override
    public String toString() {
        return id + " (" + type + ")";
    }
}
