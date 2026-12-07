package dev.ember2d.editor.project;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The virtual resolution and pixels per unit the Scene View (F-050) previews a game with. They are set in the game's
 * code ({@code EngineConfig}), which the editor does not run, so they start from the literal assignments found in the
 * game's sources (or the engine defaults) and can be changed in the Scene View.
 */
public record PreviewResolution(int virtualWidth, int virtualHeight, float pixelsPerUnit) {

    /** {@code EngineConfig}'s defaults. */
    public static final PreviewResolution DEFAULT = new PreviewResolution(320, 180, 16f);

    private static final Pattern WIDTH = Pattern.compile("\\bconfig\\.virtualWidth\\s*=\\s*(\\d+)\\s*;");
    private static final Pattern HEIGHT = Pattern.compile("\\bconfig\\.virtualHeight\\s*=\\s*(\\d+)\\s*;");
    private static final Pattern PPU = Pattern.compile("\\bconfig\\.pixelsPerUnit\\s*=\\s*(\\d+(?:\\.\\d+)?)[fF]?\\s*;");

    public PreviewResolution {
        if (virtualWidth <= 0 || virtualHeight <= 0) {
            throw new IllegalArgumentException("The virtual width and height must be > 0.");
        }
        if (!(pixelsPerUnit > 0f) || Float.isInfinite(pixelsPerUnit)) {
            throw new IllegalArgumentException("Pixels per unit must be a number > 0.");
        }
    }

    /** The game camera's view width in world units at a zoom. */
    public float worldWidth(float zoom) {
        return virtualWidth / pixelsPerUnit * zoom;
    }

    /** The game camera's view height in world units at a zoom. */
    public float worldHeight(float zoom) {
        return virtualHeight / pixelsPerUnit * zoom;
    }

    /**
     * The first literal {@code config.virtualWidth = N;}, {@code config.virtualHeight = N;} and
     * {@code config.pixelsPerUnit = N;} in the game's {@code core/src/main/java}; a value that is not found keeps its
     * default. Computed values ({@code hd ? 1920 : 320}) are not matched.
     */
    public static PreviewResolution fromSources(Path gameRoot) {
        Path sources = gameRoot.resolve("core/src/main/java");
        Integer width = null;
        Integer height = null;
        Float ppu = null;
        if (Files.isDirectory(sources)) {
            List<Path> files;
            try (Stream<Path> walk = Files.walk(sources)) {
                files = walk.filter(p -> p.toString().endsWith(".java")).sorted().toList();
            } catch (IOException e) {
                return DEFAULT;
            }
            for (Path file : files) {
                String text;
                try {
                    text = Files.readString(file, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    continue;
                }
                width = width != null ? width : intOf(WIDTH.matcher(text));
                height = height != null ? height : intOf(HEIGHT.matcher(text));
                if (ppu == null) {
                    Matcher m = PPU.matcher(text);
                    ppu = m.find() ? Float.parseFloat(m.group(1)) : null;
                }
            }
        }
        try {
            return new PreviewResolution(width == null ? DEFAULT.virtualWidth : width,
                    height == null ? DEFAULT.virtualHeight : height, ppu == null ? DEFAULT.pixelsPerUnit : ppu);
        } catch (IllegalArgumentException e) {
            return DEFAULT;   // a literal 0 in the sources
        }
    }

    private static Integer intOf(Matcher m) {
        if (!m.find()) {
            return null;
        }
        try {
            return Integer.parseInt(m.group(1));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
