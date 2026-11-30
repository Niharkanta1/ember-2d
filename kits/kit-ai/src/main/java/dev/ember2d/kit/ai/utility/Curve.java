package dev.ember2d.kit.ai.utility;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import java.util.List;

/**
 * A response curve for a consideration (F-038): maps a normalised input (0..1) to a score (0..1).
 *
 * <ul>
 *   <li>{@code linear}: x; {@code inverse}: 1 - x;</li>
 *   <li>{@code quadratic}: x to the power {@code exponent} (default 2);</li>
 *   <li>{@code logistic}: an S rising around {@code midpoint} (0.5) with {@code steepness} (10);</li>
 *   <li>{@code step}: 0 below {@code at} (0.5), 1 from it;</li>
 *   <li>{@code bell}: 1 at {@code center} (0.5), falling over {@code width} (0.25);</li>
 *   <li>{@code {"points": [[x, y], ...]}}: piecewise linear through the points (x ascending).</li>
 * </ul>
 * The curve's parameters sit on the consideration next to {@code "curve"}.
 */
@PublicApi
public final class Curve {

    enum Kind { LINEAR, INVERSE, QUADRATIC, LOGISTIC, STEP, BELL, POINTS }

    final Kind kind;
    final float a;
    final float b;
    final float[] xs;
    final float[] ys;

    private Curve(Kind kind, float a, float b, float[] xs, float[] ys) {
        this.kind = kind;
        this.a = a;
        this.b = b;
        this.xs = xs;
        this.ys = ys;
    }

    public static Curve linear() {
        return new Curve(Kind.LINEAR, 0f, 0f, null, null);
    }

    /** The score for a normalised input, 0..1. */
    public float apply(float x) {
        x = MathUtils.clamp(x, 0f, 1f);
        float y = switch (kind) {
            case LINEAR -> x;
            case INVERSE -> 1f - x;
            case QUADRATIC -> (float) Math.pow(x, a);
            case LOGISTIC -> 1f / (1f + (float) Math.exp(-a * (x - b)));
            case STEP -> x >= a ? 1f : 0f;
            case BELL -> {
                float d = (x - a) / b;
                yield (float) Math.exp(-d * d);
            }
            case POINTS -> points(x);
        };
        return MathUtils.clamp(y, 0f, 1f);
    }

    private float points(float x) {
        if (x <= xs[0]) {
            return ys[0];
        }
        for (int i = 1; i < xs.length; i++) {
            if (x <= xs[i]) {
                float t = (x - xs[i - 1]) / (xs[i] - xs[i - 1]);
                return ys[i - 1] + (ys[i] - ys[i - 1]) * t;
            }
        }
        return ys[ys.length - 1];
    }

    /** Parses the curve of a consideration object ({@code curve} and its parameters). */
    static Curve parse(JsonValue consideration, String path, List<String> problems) {
        JsonValue c = consideration.get("curve");
        if (c == null) {
            return linear();
        }
        if (c.isObject()) {
            JsonValue pts = c.get("points");
            if (pts == null || !pts.isArray() || pts.size < 2) {
                problems.add(path + ".curve.points: must be at least two [x, y] pairs");
                return linear();
            }
            float[] xs = new float[pts.size];
            float[] ys = new float[pts.size];
            int i = 0;
            for (JsonValue p = pts.child; p != null; p = p.next, i++) {
                if (!p.isArray() || p.size != 2 || !p.child.isNumber() || !p.child.next.isNumber()) {
                    problems.add(path + ".curve.points[" + i + "]: must be [x, y]");
                    return linear();
                }
                xs[i] = p.child.asFloat();
                ys[i] = p.child.next.asFloat();
                if (i > 0 && xs[i] <= xs[i - 1]) {
                    problems.add(path + ".curve.points[" + i + "]: x must be greater than the point before");
                }
            }
            return new Curve(Kind.POINTS, 0f, 0f, xs, ys);
        }
        String name = c.isString() ? c.asString() : "";
        switch (name) {
            case "linear":
                return linear();
            case "inverse":
                return new Curve(Kind.INVERSE, 0f, 0f, null, null);
            case "quadratic":
                return new Curve(Kind.QUADRATIC, consideration.getFloat("exponent", 2f), 0f, null, null);
            case "logistic":
                return new Curve(Kind.LOGISTIC, consideration.getFloat("steepness", 10f),
                        consideration.getFloat("midpoint", 0.5f), null, null);
            case "step":
                return new Curve(Kind.STEP, consideration.getFloat("at", 0.5f), 0f, null, null);
            case "bell": {
                float width = consideration.getFloat("width", 0.25f);
                if (!(width > 0f)) {
                    problems.add(path + ".width: must be > 0");
                    width = 0.25f;
                }
                return new Curve(Kind.BELL, consideration.getFloat("center", 0.5f), width, null, null);
            }
            default:
                problems.add(path + ".curve: must be linear, inverse, quadratic, logistic, step, bell or "
                        + "{\"points\": [[x, y], ...]}");
                return linear();
        }
    }
}
