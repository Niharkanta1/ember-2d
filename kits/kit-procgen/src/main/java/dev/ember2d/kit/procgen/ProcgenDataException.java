package dev.ember2d.kit.procgen;

import dev.ember2d.core.PublicApi;
import java.util.List;

/** Invalid generation data (F-040): every problem with its file and JSON path. */
@PublicApi
public final class ProcgenDataException extends RuntimeException {

    private final List<String> problems;

    public ProcgenDataException(String file, List<String> problems) {
        super("Bad generation data " + file + ":\n  " + String.join("\n  ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
