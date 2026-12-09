package dev.ember2d.editor.input;

import java.util.List;

/**
 * A screen to preview and check touch controls on (F-063): size in pixels, density (pixels per dp) and the safe-area
 * insets in pixels, as the runtime gets them from the device.
 */
public record TouchProfile(String name, int width, int height, float density, float insetLeft, float insetTop,
        float insetRight, float insetBottom) {

    public static final TouchProfile PHONE_LANDSCAPE = new TouchProfile("Phone (landscape)", 2400, 1080, 2.625f,
            100, 0, 0, 0);
    public static final TouchProfile PHONE_PORTRAIT = new TouchProfile("Phone (portrait)", 1080, 2400, 2.625f,
            0, 100, 0, 0);
    public static final TouchProfile SMALL_PHONE = new TouchProfile("Small phone", 1280, 720, 2f, 0, 0, 0, 0);
    public static final TouchProfile TABLET = new TouchProfile("Tablet", 2048, 1536, 2f, 0, 0, 0, 0);

    public static final List<TouchProfile> ALL = List.of(PHONE_LANDSCAPE, PHONE_PORTRAIT, SMALL_PHONE, TABLET);

    /** The safe area's width in pixels. */
    public float safeWidth() {
        return width - insetLeft - insetRight;
    }

    /** The safe area's height in pixels. */
    public float safeHeight() {
        return height - insetTop - insetBottom;
    }
}
