package dev.ember2d.editor.ui;

import dev.ember2d.core.Log;
import imgui.ImFont;
import imgui.ImFontConfig;
import imgui.ImGui;
import imgui.ImGuiIO;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Loads the editor's fonts once (F-068, decision 1): Inter Regular and SemiBold for the UI, JetBrains Mono for paths
 * and logs, each with the Lucide icons merged in. A missing bundled font falls back to the system UI font (and no
 * icons), with a warning in the log.
 */
public final class Fonts {

    /** Base UI font size in pixels at 100 %. */
    public static final float SIZE = 18f;
    static final String DIR = "dev/ember2d/editor/fonts/";
    static final String REGULAR = DIR + "Inter-Regular.ttf";
    static final String SEMIBOLD = DIR + "Inter-SemiBold.ttf";
    static final String MONO = DIR + "JetBrainsMono-Regular.ttf";
    static final String ICONS = DIR + "lucide.ttf";
    /** The Lucide glyphs the editor uses (Unicode private use area); left out of the text faces. */
    static final short[] ICON_RANGE = {(short) 0xE000, (short) 0xE5FF, 0};

    private static final Log LOG = Log.get("editor.ui");

    /** The loaded faces; {@code bundled} is false when the system fallback was used. */
    public record Loaded(ImFont ui, ImFont uiBold, ImFont mono, boolean bundled) {
    }

    private static Loaded loaded;

    private Fonts() {
    }

    /** Adds the fonts to the atlas and makes the UI face the default; {@code density} is the framebuffer scale. */
    public static Loaded load(ImGuiIO io, float density) {
        byte[] regular = resource(REGULAR);
        byte[] semibold = resource(SEMIBOLD);
        byte[] mono = resource(MONO);
        byte[] icons = resource(ICONS);
        if (regular == null || semibold == null || mono == null) {
            LOG.warn("Bundled editor fonts not found; using the system UI font");
            ImFont system = systemFont(io, density);
            Icons.setAvailable(false);
            loaded = new Loaded(system, system, system, false);
        } else {
            ImFont ui = face(io, regular, icons, density);
            ImFont bold = face(io, semibold, icons, density);
            ImFont code = face(io, mono, icons, density);
            Icons.setAvailable(icons != null);
            if (icons == null) {
                LOG.warn("Icon font not found; menus and panels show text only");
            }
            loaded = new Loaded(ui, bold, code, true);
        }
        io.setFontDefault(loaded.ui());
        return loaded;
    }

    /** The fonts from {@link #load}, or null before. */
    public static Loaded loaded() {
        return loaded;
    }

    /** Draws {@code body} with the mono font. */
    public static void mono(Runnable body) {
        with(loaded == null ? null : loaded.mono(), body);
    }

    /** Draws {@code body} with the SemiBold font. */
    public static void bold(Runnable body) {
        with(loaded == null ? null : loaded.uiBold(), body);
    }

    private static void with(ImFont font, Runnable body) {
        if (font == null) {
            body.run();
            return;
        }
        ImGui.pushFont(font, 0f);
        try {
            body.run();
        } finally {
            ImGui.popFont();
        }
    }

    private static ImFont face(ImGuiIO io, byte[] data, byte[] icons, float density) {
        ImFontConfig config = config(density);
        ImFont font;
        try {
            if (icons != null) {
                config.setGlyphExcludeRanges(ICON_RANGE.clone());   // Inter has its own glyphs there; Lucide's win
            }
            font = io.getFonts().addFontFromMemoryTTF(data, SIZE, config);
        } finally {
            config.destroy();
        }
        if (icons != null) {
            ImFontConfig merge = config(density);
            try {
                merge.setMergeMode(true);
                merge.setGlyphMinAdvanceX(SIZE);
                merge.setGlyphOffset(0f, 2f);
                io.getFonts().addFontFromMemoryTTF(icons, SIZE - 2f, merge, ICON_RANGE);
            } finally {
                merge.destroy();
            }
        }
        return font;
    }

    private static ImFontConfig config(float density) {
        ImFontConfig config = new ImFontConfig();
        config.setRasterizerDensity(density);
        config.setOversampleH(2);
        config.setOversampleV(2);
        config.setPixelSnapH(true);
        return config;
    }

    private static ImFont systemFont(ImGuiIO io, float density) {
        Path path = findSystemFont();
        ImFontConfig config = config(density);
        try {
            config.setRasterizerMultiply(1.15f);
            return path == null ? io.getFonts().addFontDefault(config)
                    : io.getFonts().addFontFromFileTTF(path.toString(), 20f, config);
        } finally {
            config.destroy();
        }
    }

    /** A bundled font's bytes, or null when it is missing. */
    static byte[] resource(String name) {
        try (InputStream in = Fonts.class.getClassLoader().getResourceAsStream(name)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            LOG.warn("Could not read " + name + ": " + e.getMessage());
            return null;
        }
    }

    static Path findSystemFont() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        List<Path> candidates;
        if (os.contains("win")) {
            String windows = System.getenv("WINDIR");
            if (windows == null) {
                windows = System.getenv("SystemRoot");
            }
            if (windows == null) {
                return null;
            }
            candidates = List.of(Path.of(windows, "Fonts", "segoeui.ttf"), Path.of(windows, "Fonts", "arial.ttf"));
        } else if (os.contains("mac")) {
            candidates = List.of(Path.of("/System/Library/Fonts/Supplemental/Arial.ttf"),
                    Path.of("/System/Library/Fonts/SFNS.ttf"));
        } else {
            candidates = List.of(Path.of("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"),
                    Path.of("/usr/share/fonts/truetype/liberation2/LiberationSans-Regular.ttf"),
                    Path.of("/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf"));
        }
        return candidates.stream().filter(Files::isRegularFile).findFirst().orElse(null);
    }
}
