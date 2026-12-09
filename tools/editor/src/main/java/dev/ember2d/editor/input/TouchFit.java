package dev.ember2d.editor.input;

import dev.ember2d.input.TouchControlsConfig;
import dev.ember2d.input.TouchControlsPlacement;
import java.util.ArrayList;
import java.util.List;

/**
 * Whether touch controls fit a screen (F-063), placed with the runtime's {@link TouchControlsPlacement}: a control
 * outside the safe area, a stick crossing into the other half (the floating joystick owns the left half, the aim stick
 * the right), and two controls that overlap. Unknown actions and axes are the runtime's own problems, not these.
 */
public final class TouchFit {

    private TouchFit() {
    }

    /** The controls placed on the profile's screen, in pixels with y up. */
    public static List<TouchControlsPlacement.Placed> place(TouchControlsConfig config, TouchProfile p) {
        return TouchControlsPlacement.place(config, null, p.width(), p.height(), p.density(), p.insetLeft(),
                p.insetTop(), p.insetRight(), p.insetBottom());
    }

    /** One message per problem, each naming the profile; empty when everything fits. */
    public static List<String> problems(TouchControlsConfig config, TouchProfile p) {
        List<String> out = new ArrayList<>();
        if (config == null) {
            return out;
        }
        List<TouchControlsPlacement.Placed> placed = place(config, p);
        float left = p.insetLeft();
        float right = p.width() - p.insetRight();
        float bottom = p.insetBottom();
        float top = p.height() - p.insetTop();
        float middle = p.width() / 2f;
        for (TouchControlsPlacement.Placed c : placed) {
            String name = label(c);
            if (c.x() - c.radius() < left - 0.5f || c.x() + c.radius() > right + 0.5f
                    || c.y() - c.radius() < bottom - 0.5f || c.y() + c.radius() > top + 0.5f) {
                out.add(p.name() + ": " + name + " is partly off the safe area");
            }
            if (c.button() < 0 && !TouchControlsPlacement.AIM_STICK.equals(c.name()) && c.x() + c.radius() > middle) {
                out.add(p.name() + ": " + name + " crosses the middle of the screen");
            }
            if (TouchControlsPlacement.AIM_STICK.equals(c.name()) && c.x() - c.radius() < middle) {
                out.add(p.name() + ": " + name + " crosses the middle of the screen");
            }
        }
        for (int i = 0; i < placed.size(); i++) {
            for (int j = i + 1; j < placed.size(); j++) {
                TouchControlsPlacement.Placed a = placed.get(i);
                TouchControlsPlacement.Placed b = placed.get(j);
                float dx = a.x() - b.x();
                float dy = a.y() - b.y();
                float r = a.radius() + b.radius();
                if (dx * dx + dy * dy < r * r - 0.5f) {
                    out.add(p.name() + ": " + label(a) + " overlaps " + label(b));
                }
            }
        }
        return out;
    }

    /** Problems on every profile. */
    public static List<String> problems(TouchControlsConfig config) {
        List<String> out = new ArrayList<>();
        for (TouchProfile p : TouchProfile.ALL) {
            out.addAll(problems(config, p));
        }
        return out;
    }

    /** "joystick", "aim stick", "button 2 (reload)". */
    static String label(TouchControlsPlacement.Placed c) {
        if (c.button() >= 0) {
            return "button " + (c.button() + 1) + " (" + c.name() + ")";
        }
        return TouchControlsPlacement.AIM_STICK.equals(c.name()) ? "aim stick"
                : TouchControlsPlacement.DPAD.equals(c.name()) ? "D-pad" : "joystick";
    }
}
