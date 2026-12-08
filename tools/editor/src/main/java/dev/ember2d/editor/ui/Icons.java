package dev.ember2d.editor.ui;

import java.util.List;
import java.util.Locale;

/**
 * Lucide icon glyphs (ISC licence) merged into the UI fonts (F-068, decision 2). When the icon font could not be
 * loaded, {@link #label} and {@link #title} leave the icon out.
 */
public final class Icons {

    public static final String SAVE = "";
    public static final String UNDO = "";
    public static final String REDO = "";
    public static final String PLAY = "";
    public static final String PAUSE = "";
    public static final String STEP = "";
    public static final String STOP = "";
    public static final String SPINNER = "";
    public static final String FOLDER = "";
    public static final String FOLDER_OPEN = "";
    public static final String FILE = "";
    public static final String FILE_TEXT = "";
    public static final String IMAGE = "";
    public static final String PREFAB = "";
    public static final String MAP = "";
    public static final String ANIMATION = "";
    public static final String WARNING = "";
    public static final String ERROR = "";
    public static final String OK = "";
    public static final String INFO = "";
    public static final String SEARCH = "";
    public static final String SETTINGS = "";
    public static final String SUN = "";
    public static final String MOON = "";
    public static final String ADD = "";
    public static final String DELETE = "";
    public static final String REFRESH = "";
    public static final String PREVIEW = "";
    public static final String LAYERS = "";
    public static final String AUDIO = "";
    public static final String TILES = "";
    public static final String PIPELINE = "";
    public static final String HEALTH = "";
    public static final String TERMINAL = "";
    public static final String LIST = "";
    public static final String WORLD = "";
    public static final String ASSETS = "";
    public static final String COMPONENT = "";
    public static final String GAME = "";
    public static final String LOG = "";
    public static final String LINK = "";
    public static final String UNLINK = "";
    public static final String FONT = "";
    public static final String INSPECTOR = "";
    public static final String WORKSPACE = "";

    /** Every icon, for the font test. */
    public static final List<String> ALL = List.of(SAVE, UNDO, REDO, PLAY, PAUSE, STEP, STOP, SPINNER, FOLDER,
            FOLDER_OPEN, FILE, FILE_TEXT, IMAGE, PREFAB, MAP, ANIMATION, WARNING, ERROR, OK, INFO, SEARCH, SETTINGS,
            SUN, MOON, ADD, DELETE, REFRESH, PREVIEW, LAYERS, AUDIO, TILES, PIPELINE, HEALTH, TERMINAL, LIST, WORLD,
            ASSETS, COMPONENT, GAME, LOG, LINK, UNLINK, FONT, INSPECTOR, WORKSPACE);

    private static volatile boolean available;

    private Icons() {
    }

    /** Whether the icon font is loaded (set by {@link Fonts#load}). */
    public static boolean available() {
        return available;
    }

    static void setAvailable(boolean value) {
        available = value;
    }

    /** {@code icon  text}, or the text alone without the icon font. */
    public static String label(String icon, String text) {
        return available ? icon + "  " + text : text;
    }

    /** A window title with an icon and a fixed ID: {@code icon  text###id}. */
    public static String title(String icon, String text, String id) {
        return label(icon, text) + id;
    }

    /** The icon for an asset row: by manifest type, else by file extension. */
    public static String forAsset(String type, String path) {
        if (type != null) {
            switch (type) {
                case "texture", "atlas":
                    return IMAGE;
                case "sound", "music":
                    return AUDIO;
                case "map":
                    return MAP;
                case "prefab":
                    return PREFAB;
                case "font":
                    return FONT;
                case "clips", "asm", "particle":
                    return ANIMATION;
                case "scene":
                    return WORLD;
                case "shader":
                    return LAYERS;
                default:
                    break;
            }
        }
        String p = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (p.endsWith(".png") || p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".atlas")) {
            return IMAGE;
        }
        if (p.endsWith(".ogg") || p.endsWith(".wav") || p.endsWith(".mp3")) {
            return AUDIO;
        }
        if (p.endsWith(".tmx") || p.endsWith(".tsx")) {
            return MAP;
        }
        if (p.endsWith(".prefab.json")) {
            return PREFAB;
        }
        if (p.endsWith(".clips.json") || p.endsWith(".asm.json")) {
            return ANIMATION;
        }
        if (p.endsWith(".json") || p.endsWith(".txt") || p.endsWith(".properties")) {
            return FILE_TEXT;
        }
        return FILE;
    }
}
