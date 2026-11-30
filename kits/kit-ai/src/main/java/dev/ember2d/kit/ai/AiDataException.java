package dev.ember2d.kit.ai;

import dev.ember2d.core.PublicApi;
import java.util.List;

/** AI data Ember2D cannot use (F-038); the message names the file and lists every problem with its JSON path. */
@PublicApi
public final class AiDataException extends RuntimeException {

    private final List<String> problems;

    public AiDataException(String file, List<String> problems) {
        super("Bad AI data " + file + ":\n  " + String.join("\n  ", problems));
        this.problems = List.copyOf(problems);
    }

    /** Each problem, starting with its JSON path. */
    public List<String> problems() {
        return problems;
    }
}
