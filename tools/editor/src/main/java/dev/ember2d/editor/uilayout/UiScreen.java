package dev.ember2d.editor.uilayout;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Screen profiles and the UI area a game gets on them (F-062): the preview's screen size and safe-area insets, and
 * the UI size the engine computes for them from the game's {@code uiMode}, {@code uiScale}, {@code uiReferenceHeight},
 * render mode and virtual size, as {@code EmberGame.layoutUi} and {@code ScreenLayout.compute} do. The game's values
 * come from literal assignments in its sources (as the Scene View's resolution does).
 */
final class UiScreen {

    /** A screen: its size in pixels and its safe-area insets (pixels), landscape. */
    record Profile(String id, String label, int width, int height, int insetLeft, int insetTop, int insetRight,
            int insetBottom) {

        /** This profile turned to portrait (insets turn with it: the left notch goes to the top). */
        Profile portrait() {
            return new Profile(id, label, height, width, insetBottom, insetLeft, insetTop, insetRight);
        }
    }

    static final Profile DESKTOP = new Profile("desktop", "Desktop 1280x720", 1280, 720, 0, 0, 0, 0);
    static final Profile DESKTOP_1080 = new Profile("desktop1080", "Desktop 1080p", 1920, 1080, 0, 0, 0, 0);
    static final Profile FULLSCREEN = new Profile("fullscreen", "Fullscreen (this monitor)", 1920, 1080, 0, 0, 0, 0);
    static final Profile PHONE = new Profile("phone", "Phone 2400x1080 (notch)", 2400, 1080, 100, 0, 0, 0);
    static final Profile TABLET = new Profile("tablet", "Tablet 2048x1536", 2048, 1536, 0, 0, 0, 0);
    static final Profile FREE = new Profile("free", "Free size", 1280, 720, 0, 0, 0, 0);
    static final List<Profile> PROFILES = List.of(DESKTOP, DESKTOP_1080, FULLSCREEN, PHONE, TABLET, FREE);

    /** The game's UI settings ({@code EngineConfig}). */
    record Game(boolean screenMode, float uiScale, float uiReferenceHeight, String renderMode, int virtualWidth,
            int virtualHeight) {
        static final Game DEFAULT = new Game(false, 0f, 0f, "PIXEL_PERFECT", 320, 180);
    }

    /** The UI area in UI units, its rectangle on the screen (pixels, y up) and the insets in UI units. */
    record Area(float width, float height, int x, int y, int screenWidth, int screenHeight, float insetLeft,
            float insetTop, float insetRight, float insetBottom, float scale) {
    }

    private static final Pattern UI_MODE = Pattern.compile("\\bconfig\\.uiMode\\s*=\\s*(?:UiMode\\.)?(\\w+)\\s*;");
    private static final Pattern UI_SCALE = Pattern.compile("\\bconfig\\.uiScale\\s*=\\s*(\\d+(?:\\.\\d+)?)[fF]?\\s*;");
    private static final Pattern REFERENCE = Pattern.compile(
            "\\bconfig\\.uiReferenceHeight\\s*=\\s*(\\d+(?:\\.\\d+)?)[fF]?\\s*;");
    private static final Pattern RENDER = Pattern.compile("\\bconfig\\.renderMode\\s*=\\s*(?:RenderMode\\.)?(\\w+)\\s*;");
    private static final Pattern WIDTH = Pattern.compile("\\bconfig\\.virtualWidth\\s*=\\s*(\\d+)\\s*;");
    private static final Pattern HEIGHT = Pattern.compile("\\bconfig\\.virtualHeight\\s*=\\s*(\\d+)\\s*;");

    private UiScreen() {
    }

    static Profile profile(String id) {
        for (Profile p : PROFILES) {
            if (p.id().equals(id)) {
                return p;
            }
        }
        return DESKTOP;
    }

    /** The first literal assignment of each value in the game's {@code core/src/main/java}; defaults otherwise. */
    static Game fromSources(Path gameRoot) {
        Path sources = gameRoot.resolve("core/src/main/java");
        String mode = null;
        Float scale = null;
        Float reference = null;
        String render = null;
        Integer width = null;
        Integer height = null;
        if (Files.isDirectory(sources)) {
            List<Path> files;
            try (Stream<Path> walk = Files.walk(sources)) {
                files = walk.filter(p -> p.toString().endsWith(".java")).sorted().toList();
            } catch (IOException e) {
                return Game.DEFAULT;
            }
            for (Path file : files) {
                String text;
                try {
                    text = Files.readString(file, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    continue;
                }
                mode = mode != null ? mode : group(UI_MODE.matcher(text));
                scale = scale != null ? scale : number(UI_SCALE.matcher(text));
                reference = reference != null ? reference : number(REFERENCE.matcher(text));
                render = render != null ? render : group(RENDER.matcher(text));
                width = width != null ? width : integer(WIDTH.matcher(text));
                height = height != null ? height : integer(HEIGHT.matcher(text));
            }
        }
        Game d = Game.DEFAULT;
        return new Game("SCREEN".equals(mode), scale == null ? d.uiScale() : scale,
                reference == null ? d.uiReferenceHeight() : reference, render == null ? d.renderMode() : render,
                width == null || width <= 0 ? d.virtualWidth() : width,
                height == null || height <= 0 ? d.virtualHeight() : height);
    }

    private static String group(Matcher m) {
        return m.find() ? m.group(1) : null;
    }

    private static Float number(Matcher m) {
        return m.find() ? Float.parseFloat(m.group(1)) : null;
    }

    private static Integer integer(Matcher m) {
        try {
            return m.find() ? Integer.parseInt(m.group(1)) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The UI area on a {@code screenWidth × screenHeight} screen with these insets (pixels), density 1 (a desktop
     * monitor; phones are previewed at their pixel size).
     */
    static Area area(Game game, int screenWidth, int screenHeight, int left, int top, int right, int bottom) {
        int sw = Math.max(1, screenWidth);
        int sh = Math.max(1, screenHeight);
        if (!game.screenMode()) {
            int vw = game.virtualWidth();
            int vh = game.virtualHeight();
            int whole = Math.min(sw / vw, sh / vh);
            int worldWidth;
            int width;
            int height;
            if ("SMOOTH".equals(game.renderMode()) || whole < 1) {
                float fit = Math.min((float) sw / vw, (float) sh / vh);
                worldWidth = vw;
                width = Math.round(vw * fit);
                height = Math.round(vh * fit);
            } else {
                worldWidth = "PIXEL_PERFECT_FILL".equals(game.renderMode()) ? sw / whole : vw;
                width = worldWidth * whole;
                height = vh * whole;
            }
            int x = (sw - width) / 2;
            int y = (sh - height) / 2;
            float scale = width / (float) worldWidth;
            int barRight = sw - x - width;
            int barTop = sh - y - height;
            // as the engine: the black bars count towards the insets (the result is not clamped there either)
            return new Area(worldWidth, vh, x, y, width, height, (left - x) / scale, (top - barTop) / scale,
                    (right - barRight) / scale, (bottom - y) / scale, scale);
        }
        float scale = game.uiScale() > 0f ? game.uiScale()
                : game.uiReferenceHeight() > 0f ? sh / game.uiReferenceHeight() : 1f;
        return new Area(sw / scale, sh / scale, 0, 0, sw, sh, left / scale, top / scale, right / scale,
                bottom / scale, scale);
    }
}
