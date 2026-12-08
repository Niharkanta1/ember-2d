package dev.ember2d.editor.uilayout;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.ui.UiLayout;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Every property the UI Layout tab offers is one the runtime accepts (F-062 acceptance). */
class UiWidgetsTest {

    UiLayoutTestSupport gdx;

    @BeforeEach
    void setUp() {
        gdx = new UiLayoutTestSupport();
    }

    @AfterEach
    void tearDown() {
        gdx.close();
    }

    static UiLayoutDocument blank() throws IOException {
        return UiLayoutDocument.parse(UiLayoutTemplates.text("Blank"));
    }

    /** A valid value for a property of {@code type}. */
    static Object sample(String type, UiWidgets.Property p) {
        return switch (p.kind()) {
            case STRING -> "x_" + p.key();
            case TEXT -> UiLayoutTestSupport.json("{\"key\": \"menu.title\"}");
            case BOOL -> !Boolean.TRUE.equals(p.defaultValue());
            case FLOAT -> switch (p.key()) {
                case "min" -> 1;
                case "max" -> 200;
                case "value" -> 5;
                case "step" -> 0.5f;
                default -> 2.5f;
            };
            case INT -> p.key().equals("colspan") ? 2 : 1;
            case CHOICE -> p.choices().get(p.choices().size() - 1);
            case STYLE -> p.defaultValue() != null ? p.defaultValue() : "default-horizontal";
            case DRAWABLE -> p.key().equals("image") ? UiLayoutTestSupport.json(
                    "{\"ninePatch\": \"tex.coin\", \"split\": [3, 3, 3, 3]}") : "panel";
            case LOOK -> UiLayoutTestSupport.json("{\"up\": \"panel\", \"over\": {\"region\": \"tex.coin\"}}");
            case ACTION -> p.choices().get(0);
        };
    }

    @Test
    void theRuntimeAcceptsEveryPropertyOfEveryType() throws IOException {
        int checked = 0;
        for (String type : UiWidgets.types()) {
            for (UiWidgets.Property p : UiWidgets.all(type)) {
                UiLayoutDocument doc = blank();
                String path = doc.add("root", type);
                if (type.equals("Image") || type.equals("ImageButton")) {
                    doc.set(path, "image", "tex.coin");
                }
                if (type.equals("Tabs") && p.key().equals("side")) {
                    doc.set(path, "orientation", "vertical");
                }
                doc.set(path, p.key(), sample(type, p));
                assertThat(gdx.check(doc)).as(type + "." + p.key() + "\n" + doc.toJson()).isEmpty();
                checked++;
            }
        }
        for (UiWidgets.Property p : UiWidgets.cell()) {
            UiLayoutDocument doc = blank();
            String path = doc.add("root", "Label");
            doc.setCell(path, p.key(), sample("Label", p));
            assertThat(gdx.check(doc)).as("cell." + p.key()).isEmpty();
            checked++;
        }
        UiLayoutDocument doc = blank();
        String menu = doc.add("root", "Menu");
        String item = doc.add(menu, "TextButton");
        for (String key : UiWidgets.MENU_ITEM_KEYS) {
            UiWidgets.Property p = UiWidgets.all("TextButton").stream().filter(q -> q.key().equals(key))
                    .findFirst().orElseThrow();
            doc.set(item, key, sample("TextButton", p));
        }
        assertThat(gdx.check(doc)).as("menu item").isEmpty();
        assertThat(checked).isGreaterThan(60);
    }

    @Test
    void everyNewWidgetIsValidExceptImagesWithoutAnImage() throws IOException {
        for (String type : UiWidgets.types()) {
            UiLayoutDocument doc = blank();
            String path = doc.add("root", type);
            List<String> problems = gdx.check(doc);
            if (type.equals("Image")) {
                assertThat(problems).singleElement().asString().contains("needs an");
                doc.set(path, "image", "tex.coin");
                problems = gdx.check(doc);
            }
            if (type.equals("ImageButton")) {
                doc.set(path, "image", "tex.coin");
                problems = gdx.check(doc);
            }
            assertThat(problems).as(type).isEmpty();
        }
    }

    @Test
    void theTablesMatchTheRuntimeKeys() {
        for (String type : UiWidgets.types()) {
            assertThat(UiWidgets.known(type)).isTrue();
            if (UiWidgets.slot(type) == UiWidgets.Slot.NONE) {
                assertThat(UiWidgets.accepts(type, "Label")).isFalse();
            }
            assertThat(UiWidgets.help(type)).isNotEmpty();
        }
        assertThat(UiWidgets.accepts("Menu", "Label")).isFalse();
        assertThat(UiWidgets.accepts("Menu", "TextButton")).isTrue();
        assertThat(UiWidgets.types()).containsExactly("Table", "Stack", "Container", "ScrollPane", "Menu", "Tabs",
                "Label", "TextButton", "ImageButton", "Image", "ProgressBar", "Slider", "CheckBox");
    }

    @Test
    void thePreviewNamesEveryWidgetByItsPathAndKeepsTheRealNames() throws IOException {
        UiLayoutDocument doc = UiLayoutDocument.parse(UiLayoutTemplates.text("Menu"));
        String tabs = doc.add("root", "Tabs");
        String page = doc.children(tabs).get(1);
        doc.add(page, "Label");
        JsonValue file = doc.json();
        Map<String, String> real = new HashMap<>();
        UiLayoutPreview.renameForPaths(file.get("root"), "root", real);
        UiLayout layout = gdx.layouts.build("ui.test", file);
        for (String path : doc.paths()) {
            assertThat(layout.has(UiLayoutPreview.PATH_NAME + path)).as(path).isTrue();
            assertThat(layout.find(UiLayoutPreview.PATH_NAME + path, Actor.class)).isNotNull();
        }
        assertThat(real).containsEntry("root", "menu").containsEntry("root/children/1/items/0", "play")
                .containsEntry(page + "/children/0", null);
    }
}
