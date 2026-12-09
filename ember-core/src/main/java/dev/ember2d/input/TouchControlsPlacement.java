package dev.ember2d.input;

import dev.ember2d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;

/**
 * Where the on-screen controls (F-022, I-225, I-320) sit on a screen: their resting centres and radii in window
 * pixels with y up, from the bindings file's dp values, the screen density, the safe-area insets and a player's
 * {@link TouchLayout}. The game's touch controls and the editor's touch preview (F-063) both use these methods, so
 * they agree.
 *
 * <p>The joystick and D-pad are measured from the left and bottom edges, the aim stick and buttons from the right and
 * bottom edges; a button with a negative {@code y} is measured from the top edge. Every edge is the safe area's.
 */
@PublicApi
public final class TouchControlsPlacement {

    /** The layout name of the joystick. */
    public static final String JOYSTICK = "joystick";
    /** The layout name of the D-pad. */
    public static final String DPAD = "dpad";
    /** The layout name of the aim stick. */
    public static final String AIM_STICK = "aimStick";

    /**
     * One placed control.
     *
     * @param name its layout name: {@value #JOYSTICK}, {@value #DPAD}, {@value #AIM_STICK} or a button's action
     * @param button the button's index in the config, or -1 for a stick
     * @param label the button's label ("" for sticks)
     * @param x centre in window pixels from the left
     * @param y centre in window pixels from the bottom
     * @param radius in window pixels
     */
    public record Placed(String name, int button, String label, float x, float y, float radius) {
    }

    private TouchControlsPlacement() {
    }

    /**
     * Every control of {@code config} at rest (a floating joystick at its idle base), sticks first, then the aim
     * stick, then the buttons in order; controls the layout hides are left out.
     *
     * @param layout a player's changes, or null for none
     */
    public static List<Placed> place(TouchControlsConfig config, TouchLayout layout, float screenWidth,
            float screenHeight, float density, float insetLeft, float insetTop, float insetRight, float insetBottom) {
        List<Placed> out = new ArrayList<>();
        if (config == null) {
            return out;
        }
        if (hasStick(config) && visible(layout, stickName(config))) {
            out.add(new Placed(stickName(config), -1, "", stickX(config, layout, density, insetLeft),
                    stickY(config, layout, density, insetBottom), stickRadius(config, layout, density)));
        }
        if (config.aimStick() != null && visible(layout, AIM_STICK)) {
            out.add(new Placed(AIM_STICK, -1, "", aimX(config, layout, screenWidth, density, insetRight),
                    aimY(config, layout, density, insetBottom), aimRadius(config, layout, density)));
        }
        for (int i = 0; i < config.buttons().size(); i++) {
            TouchControlsConfig.Button b = config.buttons().get(i);
            if (visible(layout, b.action())) {
                out.add(new Placed(b.action(), i, b.label(),
                        buttonX(config, layout, i, screenWidth, density, insetRight),
                        buttonY(config, layout, i, screenHeight, density, insetTop, insetBottom),
                        buttonRadius(config, layout, i, density)));
            }
        }
        return out;
    }

    /** Whether the config has a joystick or a D-pad. */
    public static boolean hasStick(TouchControlsConfig config) {
        return config != null && (config.joystick() != null || config.dpad() != null);
    }

    /** The layout name of the stick: {@value #DPAD} when the config has a D-pad, else {@value #JOYSTICK}. */
    public static String stickName(TouchControlsConfig config) {
        return config != null && config.dpad() != null ? DPAD : JOYSTICK;
    }

    /** The stick's resting centre x: its default (or moved) position from the safe area's left edge. */
    public static float stickX(TouchControlsConfig config, TouchLayout layout, float density, float insetLeft) {
        TouchLayout.Entry e = entry(layout, stickName(config));
        float x = config.dpad() != null ? config.dpad().x() : config.joystick().x();
        return insetLeft + (e != null && e.moved() ? e.x() : x) * density;
    }

    /** The stick's resting centre y, from the safe area's bottom edge. */
    public static float stickY(TouchControlsConfig config, TouchLayout layout, float density, float insetBottom) {
        TouchLayout.Entry e = entry(layout, stickName(config));
        float y = config.dpad() != null ? config.dpad().y() : config.joystick().y();
        return insetBottom + (e != null && e.moved() ? e.y() : y) * density;
    }

    /** The stick's radius in pixels, with the layout's scale. */
    public static float stickRadius(TouchControlsConfig config, TouchLayout layout, float density) {
        float r = config.dpad() != null ? config.dpad().radius() : config.joystick().radius();
        return r * density * scale(layout, stickName(config));
    }

    /** The aim stick's idle centre x, from the safe area's right edge. */
    public static float aimX(TouchControlsConfig config, TouchLayout layout, float screenWidth, float density,
            float insetRight) {
        TouchLayout.Entry e = entry(layout, AIM_STICK);
        return screenWidth - insetRight - (e != null && e.moved() ? e.x() : config.aimStick().x()) * density;
    }

    /** The aim stick's idle centre y, from the safe area's bottom edge. */
    public static float aimY(TouchControlsConfig config, TouchLayout layout, float density, float insetBottom) {
        TouchLayout.Entry e = entry(layout, AIM_STICK);
        return insetBottom + (e != null && e.moved() ? e.y() : config.aimStick().y()) * density;
    }

    /** The aim stick's radius in pixels, with the layout's scale. */
    public static float aimRadius(TouchControlsConfig config, TouchLayout layout, float density) {
        return config.aimStick().radius() * density * scale(layout, AIM_STICK);
    }

    /** Button {@code i}'s centre x, from the safe area's right edge. */
    public static float buttonX(TouchControlsConfig config, TouchLayout layout, int i, float screenWidth,
            float density, float insetRight) {
        TouchControlsConfig.Button b = config.buttons().get(i);
        TouchLayout.Entry e = entry(layout, b.action());
        float x = e != null && e.moved() ? e.x() : b.x();
        return screenWidth - insetRight - x * density;
    }

    /** Button {@code i}'s centre y: from the safe area's bottom edge, or its top edge for a negative value. */
    public static float buttonY(TouchControlsConfig config, TouchLayout layout, int i, float screenHeight,
            float density, float insetTop, float insetBottom) {
        TouchControlsConfig.Button b = config.buttons().get(i);
        TouchLayout.Entry e = entry(layout, b.action());
        float y = e != null && e.moved() ? e.y() : b.y();
        return y >= 0f ? insetBottom + y * density : screenHeight - insetTop + y * density;
    }

    /** Button {@code i}'s radius in pixels, with the layout's scale. */
    public static float buttonRadius(TouchControlsConfig config, TouchLayout layout, int i, float density) {
        TouchControlsConfig.Button b = config.buttons().get(i);
        return b.radius() * density * scale(layout, b.action());
    }

    private static TouchLayout.Entry entry(TouchLayout layout, String control) {
        return layout == null ? null : layout.get(control);
    }

    private static float scale(TouchLayout layout, String control) {
        return layout == null ? 1f : layout.scaleOf(control);
    }

    private static boolean visible(TouchLayout layout, String control) {
        return layout == null || layout.visibleOf(control);
    }
}
