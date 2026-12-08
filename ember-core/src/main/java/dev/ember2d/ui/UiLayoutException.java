package dev.ember2d.ui;

import dev.ember2d.core.PublicApi;
import java.util.List;

/** A UI layout that cannot be built (F-062): every problem, each as "Layout id, path: message". */
@PublicApi
public final class UiLayoutException extends RuntimeException {

    private final transient List<String> problems;

    public UiLayoutException(String layoutId, List<String> problems) {
        super("UI layout " + layoutId + " has " + problems.size() + " problem(s):\n  " + String.join("\n  ", problems));
        this.problems = List.copyOf(problems);
    }

    /** Every problem, in file order. */
    public List<String> problems() {
        return problems;
    }
}
