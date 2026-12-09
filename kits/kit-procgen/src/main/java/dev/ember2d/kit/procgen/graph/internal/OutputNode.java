package dev.ember2d.kit.procgen.graph.internal;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.grid.CellKinds;
import java.util.List;

/** The {@code output} node (F-072): the level a graph produces; it passes its one input through. */
public final class OutputNode implements Step {

    /** The node type. */
    public static final String TYPE = "output";

    @Override
    public void run(GenContext c) {
        // the level is the input unchanged
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        for (JsonValue f = p.child; f != null; f = f.next) {
            if (!"step".equals(f.name)) {
                problems.add(f.name + ": output takes no parameters");
            }
        }
    }
}
