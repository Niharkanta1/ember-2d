package dev.ember2d.editor.uilayout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The UI Layout tab's document (F-062): paths, edits, and a stable text. */
class UiLayoutDocumentTest {

    @TempDir
    Path dir;

    static UiLayoutDocument menu() throws IOException {
        return UiLayoutDocument.parse(UiLayoutTemplates.text("Menu"));
    }

    @Test
    void templatesAndTheDemoLayoutsReadBackToTheSameText() throws IOException {
        for (String t : UiLayoutTemplates.names()) {
            String text = UiLayoutTemplates.text(t);
            assertThat(UiLayoutDocument.parse(text).toJson()).as(t).isEqualTo(text);
        }
        Path demo = UiLayoutTestSupport.repoRoot().resolve("demos/demo-ui-layout/core/assets/ui");
        List<Path> files;
        try (Stream<Path> list = Files.list(demo)) {
            files = list.filter(p -> p.toString().endsWith(UiLayoutTemplates.SUFFIX)).sorted().toList();
        }
        assertThat(files).hasSizeGreaterThanOrEqualTo(3);
        for (Path f : files) {
            String text = Files.readString(f, StandardCharsets.UTF_8).replace("\r\n", "\n");
            assertThat(UiLayoutDocument.parse(text).toJson()).as(f.toString()).isEqualTo(text);
        }
    }

    @Test
    void theMenuTemplateIsATitleAndAMenu() throws IOException {
        UiLayoutDocument doc = menu();
        assertThat(doc.paths()).containsExactly("root", "root/children/0", "root/children/1",
                "root/children/1/items/0", "root/children/1/items/1", "root/children/1/items/2");
        assertThat(doc.type("root/children/1")).isEqualTo("Menu");
        assertThat(doc.caption("root/children/0")).isEqualTo("title");
        assertThat(doc.node("root/children/0").get("text").getString("key")).isEqualTo("menu.title");
        assertThat(doc.names()).contains("menu", "title", "main", "play", "options", "quit");
        assertThat(doc.pathOfName("quit")).isEqualTo("root/children/1/items/2");
        assertThat(UiLayoutDocument.parentPath("root/children/1/items/2")).isEqualTo("root/children/1");
        assertThat(UiLayoutDocument.indexOf("root/children/1/items/2")).isEqualTo(2);
        assertThat(UiLayoutDocument.parentPath("root/children/3/child")).isEqualTo("root/children/3");
        assertThat(UiLayoutDocument.parentPath("root/tabs/2/page")).isEqualTo("root");
        assertThat(UiLayoutDocument.indexOf("root/tabs/2/page")).isEqualTo(2);
        assertThat(UiLayoutDocument.parentPath("root")).isNull();
        assertThat(doc.version()).isEqualTo(1);
    }

    @Test
    void addingRemovingAndShifting() throws IOException {
        UiLayoutDocument doc = menu();
        String label = doc.addAfter("root/children/0", "Label");
        assertThat(label).isEqualTo("root/children/1");
        assertThat(doc.type("root/children/2")).isEqualTo("Menu");
        assertThat(doc.shift(label, -1)).isEqualTo("root/children/0");
        assertThat(doc.caption("root/children/1")).isEqualTo("title");
        assertThat(doc.shift("root/children/0", -1)).as("already first").isEqualTo("root/children/0");
        doc.remove("root/children/0");
        assertThat(doc.children("root")).hasSize(2);
        assertThatThrownBy(() -> doc.remove("root")).hasMessageContaining("root");

        String item = doc.add("root/children/1", "TextButton");
        assertThat(item).isEqualTo("root/children/1/items/3");
        assertThat(doc.canAccept("root/children/1", "Label")).isFalse();
        assertThatThrownBy(() -> doc.add("root/children/1", "Label")).hasMessageContaining("cannot hold");
        String container = doc.add("root", "Container");
        assertThat(doc.canAccept(container, "Label")).isTrue();
        doc.add(container, "Label");
        assertThat(doc.canAccept(container, "Label")).as("one child").isFalse();
        assertThat(doc.children(container)).containsExactly(container + "/child");
        assertThat(doc.canAccept("root/children/0", "Label")).as("a Label holds nothing").isFalse();
    }

    @Test
    void setPropertiesAndCellsKeepTheirOrder() throws IOException {
        UiLayoutDocument doc = menu();
        doc.set("root", "align", "top");
        doc.set("root", "pad", 4f);
        assertThat(doc.toJson()).contains("{\n    \"type\": \"Table\",\n    \"name\": \"menu\",\n    \"align\": \"top\","
                + "\n    \"pad\": 4,\n    \"children\": [");
        doc.set("root", "pad", 2.5);
        assertThat(doc.node("root").getFloat("pad")).isEqualTo(2.5f);
        doc.clear("root", "pad");
        assertThat(doc.node("root").has("pad")).isFalse();
        doc.setCell("root/children/1", "grow", true);
        doc.setCell("root/children/1", "width", 0.1f);
        assertThat(doc.node("root/children/1").get("cell").getFloat("width")).isEqualTo(0.1f);
        assertThat(doc.toJson()).contains("\"width\": 0.1, \"grow\": true}");
        doc.setCell("root/children/1", "width", null);
        doc.setCell("root/children/1", "grow", null);
        assertThat(doc.node("root/children/1").has("cell")).isFalse();
        doc.setSkin(null);
        assertThat(doc.skin()).isNull();
        doc.setSkin(UiLayoutTestSupport.json("{\"pixel\": \"font.ui\"}"));
        assertThat(doc.toJson()).startsWith("{\n  \"version\": 1,\n  \"skin\": {\"pixel\": \"font.ui\"},\n  \"root\"");
    }

    @Test
    void movingIntoAMenuKeepsOnlyItemKeysAndOutOfATableDropsTheCell() throws IOException {
        UiLayoutDocument doc = menu();
        String button = doc.add("root", "TextButton");
        doc.set(button, "style", "default");
        doc.set(button, "visible", false);
        doc.setCell(button, "width", 50);
        String moved = doc.move(button, "root/children/1", 0);
        assertThat(moved).isEqualTo("root/children/1/items/0");
        assertThat(doc.node(moved).has("style")).isFalse();
        assertThat(doc.node(moved).has("cell")).isFalse();
        assertThat(doc.node(moved).has("visible")).isFalse();
        assertThat(doc.node(moved).getString("text")).isEqualTo("Button");

        String stack = doc.add("root", "Stack");
        doc.setCell("root/children/0", "padBottom", 3);
        String label = doc.move("root/children/0", stack, -1);
        assertThat(label).as("the stack moved up one place when the title left").isEqualTo(
                "root/children/1/children/0");
        assertThat(doc.node(label).has("cell")).isFalse();
        assertThatThrownBy(() -> doc.move("root/children/1", "root/children/1/children/0", -1))
                .hasMessageContaining("into itself");
        assertThatThrownBy(() -> doc.move("root/children/1", "root/children/0", -1))
                .hasMessageContaining("cannot hold");
    }

    @Test
    void reorderingInOneListAndTabsKeepTheirTitles() throws IOException {
        UiLayoutDocument doc = menu();
        assertThat(doc.move("root/children/1/items/0", "root/children/1", 3)).isEqualTo("root/children/1/items/2");
        assertThat(doc.caption("root/children/1/items/2")).isEqualTo("play");
        String tabs = doc.add("root", "Tabs");
        doc.set(tabs + "/tabs/1", "title", "Second");
        String page = doc.move(tabs + "/tabs/1/page", tabs, 0);
        assertThat(page).isEqualTo(tabs + "/tabs/0/page");
        assertThat(doc.node(tabs + "/tabs/0").getString("title")).isEqualTo("Second");
        assertThat(doc.caption(page)).isEqualTo("tab \"Second\"");
        String added = doc.add(tabs, "Label");
        assertThat(added).isEqualTo(tabs + "/tabs/2/page");
        assertThat(doc.node(tabs + "/tabs/2").getString("title")).isEqualTo("Tab 3");
        doc.remove(added);
        assertThat(doc.children(tabs)).hasSize(2);
    }

    @Test
    void duplicatingClearsNames() throws IOException {
        UiLayoutDocument doc = menu();
        String copy = doc.duplicate("root/children/1");
        assertThat(copy).isEqualTo("root/children/2");
        assertThat(doc.node(copy).has("name")).isFalse();
        assertThat(doc.node(copy + "/items/0").has("name")).isFalse();
        assertThat(doc.node(copy + "/items/0").getString("event")).isEqualTo("play");
        assertThatThrownBy(() -> doc.duplicate("root")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void textIsEscapedAndNotAnObjectIsRefused() throws IOException {
        UiLayoutDocument doc = menu();
        doc.set("root/children/0", "text", "Say \"hi\"\n\\ok");
        UiLayoutDocument again = UiLayoutDocument.parse(doc.toJson());
        assertThat(again.node("root/children/0").getString("text")).isEqualTo("Say \"hi\"\n\\ok");
        assertThat(again).isEqualTo(doc);
        assertThatThrownBy(() -> UiLayoutDocument.parse("[1, 2]")).isInstanceOf(IOException.class)
                .hasMessageContaining("JSON object");
        assertThatThrownBy(() -> UiLayoutDocument.parse("{ \"root\": ")).isInstanceOf(IOException.class);
    }

    @Test
    void newLayoutsAreWrittenUnderUi() throws IOException {
        Path file = UiLayoutTemplates.create("HUD", "hud", dir);
        assertThat(file).isEqualTo(dir.resolve("ui/hud.ui.json"));
        assertThat(Files.readString(file)).isEqualTo(UiLayoutTemplates.text("HUD"));
        assertThat(UiLayoutTemplates.nameProblem("hud", dir)).contains("already exists");
        assertThat(UiLayoutTemplates.nameProblem("Main Menu", dir)).contains("lower-case");
        assertThat(UiLayoutTemplates.nameProblem("main_menu", dir)).isNull();
        assertThatThrownBy(() -> UiLayoutTemplates.create("HUD", "hud", dir)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> UiLayoutTemplates.text("Fancy")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theTemplatesBuildInTheRuntime() throws IOException {
        try (UiLayoutTestSupport gdx = new UiLayoutTestSupport()) {
            for (String t : UiLayoutTemplates.names()) {
                assertThat(gdx.check(UiLayoutDocument.parse(UiLayoutTemplates.text(t)))).as(t).isEmpty();
            }
        }
    }
}
