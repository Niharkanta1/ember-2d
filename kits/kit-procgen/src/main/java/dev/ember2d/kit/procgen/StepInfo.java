package dev.ember2d.kit.procgen;

import dev.ember2d.core.PublicApi;
import java.util.List;
import java.util.Objects;

/**
 * What tools show for a step (F-075): its palette category, a help line and its parameters. Registered with the step
 * ({@link StepRegistry#step(String, java.util.function.Supplier, StepInfo)}); a step without one gets raw JSON fields
 * in the editor's form.
 *
 * @param category {@link #SHAPE}, {@link #ROOMS}, {@link #PAINT}, {@link #PLACE}, {@link #CHECK}, {@link #FLOW} or a
 *     game's own
 * @param help one line for the palette
 * @param params the parameters in the order a form shows them
 * @param freeFields true when the step also reads fields it does not list (the {@code marks} step: each other field
 *     names a mark)
 */
@PublicApi
public record StepInfo(String category, String help, List<ParamInfo> params, boolean freeFields) {

    public static final String SHAPE = "Shape";
    public static final String ROOMS = "Rooms";
    public static final String PAINT = "Paint";
    public static final String PLACE = "Place";
    public static final String CHECK = "Check";
    public static final String FLOW = "Flow";

    /** The built-in categories in palette order. */
    public static final List<String> CATEGORIES = List.of(SHAPE, ROOMS, PAINT, PLACE, CHECK, FLOW);

    public StepInfo {
        Objects.requireNonNull(category, "category");
        help = help == null ? "" : help;
        params = List.copyOf(params);
    }

    /** A step that reads only the listed fields. */
    public StepInfo(String category, String help, List<ParamInfo> params) {
        this(category, help, params, false);
    }

    /** A parameter by name, or null. */
    public ParamInfo param(String name) {
        for (ParamInfo p : params) {
            if (p.name().equals(name)) {
                return p;
            }
        }
        return null;
    }
}
