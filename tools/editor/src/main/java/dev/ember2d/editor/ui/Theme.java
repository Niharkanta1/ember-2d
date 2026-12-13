package dev.ember2d.editor.ui;

import imgui.ImGui;
import imgui.ImGuiStyle;
import imgui.flag.ImGuiCol;
import java.util.Locale;

/**
 * The editor's two themes (F-068, decision 3): a palette of named colour tokens turned into an {@link ImGuiStyle},
 * and the status colours (warning, error, success) panels use for their text.
 */
public final class Theme {

    public enum Kind {
        DARK, LIGHT;

        /** {@code "light"} or {@code "dark"} (anything else). */
        public static Kind of(String name) {
            return "light".equalsIgnoreCase(name) ? LIGHT : DARK;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * Colour tokens as {@code 0xRRGGBB}. {@code bg0}: menu bar, toolbar, tab bar and status bar; {@code bg1}: panels;
     * {@code bg2}: fields and buttons.
     */
    public record Palette(int bg0, int bg1, int bg2, int border, int text, int textDim, int accent, int accentHover,
                          int selection, int success, int warning, int error) {
    }

    private static final Palette DARK = new Palette(
			0x202127, // bg0: Main application chrome
			0x282A31, // bg1: Panels and windows
			0x32353E, // bg2: Inputs and buttons
			0x41444F, // border
			0xE8EAF0, // text
			0xA4A8B4, // textDim
			0xF08A4B, // accent
			0xFFA66F, // accentHover
			0x493629, // selection
			0x79C99A, // success
			0xE9BD63, // warning
			0xF07878  // error
	);

	private static final Palette LIGHT = new Palette(
			0xE8EAF0, // bg0
			0xF7F8FA, // bg1
			0xECEEF2, // bg2
			0xD5D8E0, // border
			0x242630, // text
			0x656B78, // textDim
			0xC65E28, // accent
			0xE0783E, // accentHover
			0xF6DDCC, // selection
			0x267747, // success
			0x946000, // warning
			0xBD3939  // error
	);

    private static Kind current = Kind.DARK;

    private Theme() {
    }

    public static Palette palette(Kind kind) {
        return kind == Kind.LIGHT ? LIGHT : DARK;
    }

    /** The theme last applied. */
    public static Kind current() {
        return current;
    }

    public static Palette palette() {
        return palette(current);
    }

    /** Writes the theme's colours and sizes (times {@code scale}) into the style; the font scale follows. */
    public static void apply(ImGuiStyle style, Kind kind, float scale) {
        current = kind;
        Palette p = palette(kind);
        float s = scale;
        style.setFontScaleMain(scale);
        style.setWindowRounding(6f * s);
        style.setChildRounding(6f * s);
        style.setPopupRounding(6f * s);
        style.setFrameRounding(6f * s);
        style.setGrabRounding(6f * s);
        style.setScrollbarRounding(6f * s);
        style.setTabRounding(6f * s);
        style.setScrollbarSize(12f * s);
        style.setGrabMinSize(10f * s);
        style.setWindowBorderSize(1f);
        style.setChildBorderSize(1f);
        style.setPopupBorderSize(1f);
        style.setFrameBorderSize(0f);
        style.setTabBorderSize(0f);
        style.setWindowPadding(10f * s, 10f * s);
        style.setFramePadding(9f * s, 5f * s);
        style.setItemSpacing(8f * s, 6f * s);
        style.setItemInnerSpacing(6f * s, 4f * s);
        style.setCellPadding(6f * s, 4f * s);
        style.setIndentSpacing(18f * s);
        style.setWindowTitleAlign(0f, 0.5f);

        boolean dark = kind == Kind.DARK;
        set(style, ImGuiCol.Text, p.text(), 1f);
        set(style, ImGuiCol.TextDisabled, p.textDim(), 1f);
        set(style, ImGuiCol.WindowBg, p.bg1(), 1f);
        set(style, ImGuiCol.ChildBg, p.bg1(), 0f);
        set(style, ImGuiCol.PopupBg, p.bg1(), 0.98f);
        set(style, ImGuiCol.Border, p.border(), 1f);
        set(style, ImGuiCol.BorderShadow, 0x000000, 0f);
        set(style, ImGuiCol.FrameBg, p.bg2(), 1f);
        set(style, ImGuiCol.FrameBgHovered, mix(p.bg2(), p.text(), 0.06f), 1f);
        set(style, ImGuiCol.FrameBgActive, mix(p.bg2(), p.accent(), 0.15f), 1f);
        set(style, ImGuiCol.TitleBg, p.bg0(), 1f);
        set(style, ImGuiCol.TitleBgActive, p.bg0(), 1f);
        set(style, ImGuiCol.TitleBgCollapsed, p.bg0(), 1f);
        set(style, ImGuiCol.MenuBarBg, p.bg0(), 1f);
        set(style, ImGuiCol.ScrollbarBg, p.bg1(), 0f);
        set(style, ImGuiCol.ScrollbarGrab, mix(p.bg2(), p.text(), 0.15f), 1f);
        set(style, ImGuiCol.ScrollbarGrabHovered, mix(p.bg2(), p.text(), 0.25f), 1f);
        set(style, ImGuiCol.ScrollbarGrabActive, p.accent(), 1f);
        set(style, ImGuiCol.CheckMark, p.accent(), 1f);
        set(style, ImGuiCol.SliderGrab, p.accent(), 1f);
        set(style, ImGuiCol.SliderGrabActive, p.accentHover(), 1f);
        set(style, ImGuiCol.Button, p.bg2(), 1f);
        set(style, ImGuiCol.ButtonHovered, mix(p.bg2(), p.text(), dark ? 0.09f : 0.07f), 1f);
        set(style, ImGuiCol.ButtonActive, mix(p.bg2(), p.accent(), 0.35f), 1f);
        set(style, ImGuiCol.Header, p.selection(), 1f);
        set(style, ImGuiCol.HeaderHovered, mix(p.bg1(), p.text(), 0.07f), 1f);
        set(style, ImGuiCol.HeaderActive, mix(p.selection(), p.accent(), 0.25f), 1f);
        set(style, ImGuiCol.Separator, p.border(), 1f);
        set(style, ImGuiCol.SeparatorHovered, p.accent(), 0.6f);
        set(style, ImGuiCol.SeparatorActive, p.accent(), 1f);
        set(style, ImGuiCol.ResizeGrip, p.border(), 0.5f);
        set(style, ImGuiCol.ResizeGripHovered, p.accent(), 0.6f);
        set(style, ImGuiCol.ResizeGripActive, p.accent(), 1f);
        set(style, ImGuiCol.Tab, p.bg0(), 1f);
        set(style, ImGuiCol.TabHovered, mix(p.bg1(), p.text(), 0.07f), 1f);
        set(style, ImGuiCol.TabSelected, p.bg1(), 1f);
        set(style, ImGuiCol.TabSelectedOverline, p.accent(), 1f);
        set(style, ImGuiCol.TabDimmed, p.bg0(), 1f);
        set(style, ImGuiCol.TabDimmedSelected, p.bg1(), 1f);
        set(style, ImGuiCol.TabDimmedSelectedOverline, p.border(), 1f);
        set(style, ImGuiCol.DockingPreview, p.accent(), 0.45f);
        set(style, ImGuiCol.DockingEmptyBg, p.bg0(), 1f);
        set(style, ImGuiCol.TableHeaderBg, p.bg0(), 1f);
        set(style, ImGuiCol.TableBorderStrong, p.border(), 1f);
        set(style, ImGuiCol.TableBorderLight, mix(p.border(), p.bg1(), 0.5f), 1f);
        set(style, ImGuiCol.TableRowBg, 0x000000, 0f);
        set(style, ImGuiCol.TableRowBgAlt, mix(p.bg1(), p.text(), 0.025f), 1f);
        set(style, ImGuiCol.TextSelectedBg, p.accent(), 0.35f);
        set(style, ImGuiCol.NavCursor, p.accent(), 1f);
        set(style, ImGuiCol.ModalWindowDimBg, 0x000000, dark ? 0.55f : 0.3f);
        set(style, ImGuiCol.PlotLines, p.accent(), 1f);
        set(style, ImGuiCol.PlotHistogram, p.accent(), 1f);
    }

    // ---- status text ----

    public static void warning(String text) {
        colored(palette().warning(), text);
    }

    public static void error(String text) {
        colored(palette().error(), text);
    }

    public static void success(String text) {
        colored(palette().success(), text);
    }

    public static void accent(String text) {
        colored(palette().accent(), text);
    }

    /** Wrapped warning text (long messages in narrow panels). */
    public static void warningWrapped(String text) {
        wrapped(palette().warning(), text);
    }

    /** Wrapped error text. */
    public static void errorWrapped(String text) {
        wrapped(palette().error(), text);
    }

    private static void colored(int rgb, String text) {
        ImGui.textColored(r(rgb), g(rgb), b(rgb), 1f, text);
    }

    private static void wrapped(int rgb, String text) {
        ImGui.pushStyleColor(ImGuiCol.Text, r(rgb), g(rgb), b(rgb), 1f);
        ImGui.textWrapped(text);
        ImGui.popStyleColor();
    }

    /** Pushes a status colour for the text of the next items; pop with {@code ImGui.popStyleColor()}. */
    public static void pushText(int rgb) {
        ImGui.pushStyleColor(ImGuiCol.Text, r(rgb), g(rgb), b(rgb), 1f);
    }

    /** A packed ABGR colour for draw lists. */
    public static int u32(int rgb, float alpha) {
        return ImGui.colorConvertFloat4ToU32(r(rgb), g(rgb), b(rgb), alpha);
    }

    /** The window clear colour behind the dock space, as r, g, b. */
    public static float[] clearColor() {
        int c = palette().bg0();
        return new float[] {r(c), g(c), b(c)};
    }

    // ---- colour arithmetic ----

    /** WCAG contrast ratio of two colours (1 to 21). */
    public static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    static double luminance(int rgb) {
        return 0.2126 * channel(rgb >> 16) + 0.7152 * channel(rgb >> 8) + 0.0722 * channel(rgb);
    }

    private static double channel(int c) {
        double v = (c & 0xFF) / 255.0;
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    /** {@code a} moved toward {@code b} by {@code t}. */
    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private static void set(ImGuiStyle style, int col, int rgb, float alpha) {
        style.setColor(col, r(rgb), g(rgb), b(rgb), alpha);
    }

    static float r(int rgb) {
        return ((rgb >> 16) & 0xFF) / 255f;
    }

    static float g(int rgb) {
        return ((rgb >> 8) & 0xFF) / 255f;
    }

    static float b(int rgb) {
        return (rgb & 0xFF) / 255f;
    }
}
