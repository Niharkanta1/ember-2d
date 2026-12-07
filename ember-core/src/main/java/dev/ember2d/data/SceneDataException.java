package dev.ember2d.data;

import dev.ember2d.core.PublicApi;
import java.util.List;

/**
 * An invalid scene data file (F-045): lists every problem, each naming the file, the entity, and the component and
 * field. Nothing was spawned.
 */
@PublicApi
public final class SceneDataException extends RuntimeException {

    private final List<String> problems;

    public SceneDataException(String summary, List<String> problems) {
        super(summary + ":\n  " + String.join("\n  ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
