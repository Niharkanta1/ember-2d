package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;
import java.util.List;

/** Climate data Ember2D cannot use (F-039); the message names the file and lists every problem with its path. */
@PublicApi
public final class ClimateDataException extends RuntimeException {

    private final List<String> problems;

    public ClimateDataException(String file, List<String> problems) {
        super("Bad climate data " + file + ":\n  " + String.join("\n  ", problems));
        this.problems = List.copyOf(problems);
    }

    /** Each problem, starting with its JSON path. */
    public List<String> problems() {
        return problems;
    }
}
