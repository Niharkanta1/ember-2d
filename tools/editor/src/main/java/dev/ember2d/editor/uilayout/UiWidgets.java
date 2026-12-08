package dev.ember2d.editor.uilayout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The UI Layout tab's table of widget types and their properties (F-062): the panel draws its fields from it, the
 * palette lists its types, and a test checks that the runtime ({@code UiLayouts}) accepts every property in it.
 */
final class UiWidgets {

    /** How a property is edited. */
    enum Kind {
        /** A string ({@code name}, {@code event}, {@code back}). */
        STRING,
        /** A literal or {@code {"key": "..."}}. */
        TEXT,
        BOOL,
        FLOAT,
        INT,
        /** One of {@link Property#choices()}. */
        CHOICE,
        /** A style name of the widget's style class in the skin. */
        STYLE,
        /** A skin drawable name, {@code {"region": id}} or {@code {"ninePatch": id, "split": [l, r, t, b]}}. */
        DRAWABLE,
        /** {@code {"up": drawable, ...}}. */
        LOOK,
        /** A registered check box action ({@code fullscreen}). */
        ACTION
    }

    /** One property: its JSON key, its label, how it is edited, the value it has when absent, and its choices. */
    record Property(String key, String label, Kind kind, Object defaultValue, List<String> choices) {
        Property(String key, String label, Kind kind, Object defaultValue) {
            this(key, label, kind, defaultValue, List.of());
        }
    }

    /** Where a widget's children go: none, a list ({@code children}, {@code items}), one ({@code child}) or tabs. */
    enum Slot {
        NONE, CHILDREN, CHILD, ITEMS, TABS
    }

    static final List<String> ALIGN = List.of("center", "top", "bottom", "left", "right", "topLeft", "topRight",
            "bottomLeft", "bottomRight");
    static final List<String> LOOK_KEYS = List.of("up", "over", "down", "focused", "disabled", "checked");

    private static final Map<String, List<Property>> PROPERTIES = new LinkedHashMap<>();
    private static final List<Property> COMMON = List.of(
            new Property("name", "Name", Kind.STRING, null),
            new Property("visible", "Visible", Kind.BOOL, true),
            new Property("touchable", "Touchable", Kind.CHOICE, "enabled", List.of("enabled", "disabled",
                    "childrenOnly")));
    private static final List<Property> CELL = List.of(
            new Property("row", "End row after", Kind.BOOL, false),
            new Property("colspan", "Column span", Kind.INT, 1),
            new Property("grow", "Grow", Kind.BOOL, false),
            new Property("expandX", "Expand X", Kind.BOOL, false),
            new Property("expandY", "Expand Y", Kind.BOOL, false),
            new Property("fillX", "Fill X", Kind.BOOL, false),
            new Property("fillY", "Fill Y", Kind.BOOL, false),
            new Property("align", "Align", Kind.CHOICE, "center", ALIGN),
            new Property("pad", "Pad", Kind.FLOAT, 0f),
            new Property("padTop", "Pad top", Kind.FLOAT, 0f),
            new Property("padLeft", "Pad left", Kind.FLOAT, 0f),
            new Property("padBottom", "Pad bottom", Kind.FLOAT, 0f),
            new Property("padRight", "Pad right", Kind.FLOAT, 0f),
            new Property("width", "Width", Kind.FLOAT, null),
            new Property("height", "Height", Kind.FLOAT, null),
            new Property("minWidth", "Min width", Kind.FLOAT, null),
            new Property("minHeight", "Min height", Kind.FLOAT, null));
    /** The keys a {@code Menu} item takes (it is always a {@code TextButton}, without a cell or a look). */
    static final List<String> MENU_ITEM_KEYS = List.of("name", "text", "event", "disabled");

    static {
        PROPERTIES.put("Table", List.of(
                new Property("background", "Background", Kind.DRAWABLE, null),
                new Property("pad", "Pad", Kind.FLOAT, 0f),
                new Property("align", "Align", Kind.CHOICE, "center", ALIGN)));
        PROPERTIES.put("Stack", List.of());
        PROPERTIES.put("Container", List.of(
                new Property("background", "Background", Kind.DRAWABLE, null),
                new Property("pad", "Pad", Kind.FLOAT, 0f),
                new Property("align", "Align", Kind.CHOICE, "center", ALIGN),
                new Property("fill", "Fill", Kind.BOOL, false)));
        PROPERTIES.put("ScrollPane", List.of(
                new Property("style", "Style", Kind.STYLE, "default"),
                new Property("scrollX", "Scroll X", Kind.BOOL, false),
                new Property("scrollY", "Scroll Y", Kind.BOOL, true)));
        PROPERTIES.put("Menu", List.of(
                new Property("back", "Back event", Kind.STRING, null)));
        PROPERTIES.put("Tabs", List.of(
                new Property("orientation", "Orientation", Kind.CHOICE, "horizontal", List.of("horizontal",
                        "vertical")),
                new Property("side", "Side", Kind.CHOICE, "left", List.of("left", "right")),
                new Property("selected", "Selected", Kind.INT, 0),
                new Property("event", "Event", Kind.STRING, null),
                new Property("style", "Tab style", Kind.STYLE, "tab")));
        PROPERTIES.put("Label", List.of(
                new Property("style", "Style", Kind.STYLE, "default"),
                new Property("text", "Text", Kind.TEXT, ""),
                new Property("wrap", "Wrap", Kind.BOOL, false),
                new Property("align", "Align", Kind.CHOICE, "left", ALIGN),
                new Property("fontScale", "Font scale", Kind.FLOAT, 1f)));
        PROPERTIES.put("TextButton", List.of(
                new Property("style", "Style", Kind.STYLE, "default"),
                new Property("text", "Text", Kind.TEXT, ""),
                new Property("event", "Event", Kind.STRING, null),
                new Property("disabled", "Disabled", Kind.BOOL, false),
                new Property("look", "Look", Kind.LOOK, null)));
        PROPERTIES.put("ImageButton", List.of(
                new Property("style", "Style", Kind.STYLE, "default"),
                new Property("image", "Image", Kind.DRAWABLE, null),
                new Property("event", "Event", Kind.STRING, null),
                new Property("disabled", "Disabled", Kind.BOOL, false),
                new Property("look", "Look", Kind.LOOK, null)));
        PROPERTIES.put("Image", List.of(
                new Property("image", "Image", Kind.DRAWABLE, null),
                new Property("scaling", "Scaling", Kind.CHOICE, "fit", List.of("fit", "fill", "stretch", "none"))));
        PROPERTIES.put("ProgressBar", List.of(
                new Property("style", "Style", Kind.STYLE, null),
                new Property("vertical", "Vertical", Kind.BOOL, false),
                new Property("min", "Min", Kind.FLOAT, 0f),
                new Property("max", "Max", Kind.FLOAT, 100f),
                new Property("step", "Step", Kind.FLOAT, 1f),
                new Property("value", "Value", Kind.FLOAT, null)));
        PROPERTIES.put("Slider", List.of(
                new Property("style", "Style", Kind.STYLE, null),
                new Property("vertical", "Vertical", Kind.BOOL, false),
                new Property("min", "Min", Kind.FLOAT, 0f),
                new Property("max", "Max", Kind.FLOAT, 100f),
                new Property("step", "Step", Kind.FLOAT, 1f),
                new Property("value", "Value", Kind.FLOAT, null),
                new Property("event", "Event", Kind.STRING, null)));
        PROPERTIES.put("CheckBox", List.of(
                new Property("style", "Style", Kind.STYLE, "default"),
                new Property("text", "Text", Kind.TEXT, ""),
                new Property("checked", "Checked", Kind.BOOL, false),
                new Property("event", "Event", Kind.STRING, null),
                new Property("action", "Action", Kind.ACTION, null, List.of("fullscreen"))));
    }

    private UiWidgets() {
    }

    /** Every widget type, containers first. */
    static List<String> types() {
        return List.copyOf(PROPERTIES.keySet());
    }

    static boolean known(String type) {
        return PROPERTIES.containsKey(type);
    }

    /** The type's own properties (without the common ones and the cell). */
    static List<Property> properties(String type) {
        List<Property> p = PROPERTIES.get(type);
        if (p == null) {
            throw new IllegalArgumentException("Unknown widget type " + type);
        }
        return p;
    }

    /** {@code name}, {@code visible} and {@code touchable}. */
    static List<Property> common() {
        return COMMON;
    }

    /** The keys of {@code cell} (only inside a {@code Table}). */
    static List<Property> cell() {
        return CELL;
    }

    /** All properties a widget of this type can have, common ones first (cell keys excluded). */
    static List<Property> all(String type) {
        List<Property> out = new ArrayList<>(COMMON);
        out.addAll(properties(type));
        return out;
    }

    static Slot slot(String type) {
        return switch (type) {
            case "Table", "Stack" -> Slot.CHILDREN;
            case "Container", "ScrollPane" -> Slot.CHILD;
            case "Menu" -> Slot.ITEMS;
            case "Tabs" -> Slot.TABS;
            default -> Slot.NONE;
        };
    }

    /** Whether a widget of {@code type} can go into {@code parentType}'s slot. */
    static boolean accepts(String parentType, String type) {
        return switch (slot(parentType)) {
            case CHILDREN, CHILD -> true;
            case ITEMS -> "TextButton".equals(type);
            case TABS -> true;   // a page
            case NONE -> false;
        };
    }

    /** A short help line for the palette. */
    static String help(String type) {
        return switch (type) {
            case "Table" -> "Rows and columns; children get a cell (size, padding, alignment)";
            case "Stack" -> "Children on top of each other";
            case "Container" -> "One child (or empty, for code to fill), with a background and padding";
            case "ScrollPane" -> "One child that scrolls";
            case "Menu" -> "Text buttons moved through by keyboard and gamepad (ui_nav, ui_confirm, ui_back)";
            case "Tabs" -> "Tab buttons and one page shown at a time";
            case "Label" -> "Text, literal or a string key";
            case "TextButton" -> "A button with text; publishes its event when clicked";
            case "ImageButton" -> "A button with an image";
            case "Image" -> "A region or a nine-patch";
            case "ProgressBar" -> "A bar from min to max";
            case "Slider" -> "A bar the player drags or moves with ui_nav when it has focus";
            case "CheckBox" -> "On or off; can switch fullscreen (action)";
            default -> "";
        };
    }
}
