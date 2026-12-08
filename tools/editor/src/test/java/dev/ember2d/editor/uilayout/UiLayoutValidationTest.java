package dev.ember2d.editor.uilayout;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The UI Layout tab's checks (F-062): runtime problems with their widget, missing keys per language, empty events. */
class UiLayoutValidationTest {

    @Test
    void runtimeProblemsKeepTheirPathAndPointAtTheirWidget() throws IOException {
        UiLayoutDocument doc = UiLayoutDocument.parse(UiLayoutTemplates.text("Menu"));
        List<UiLayoutValidation.Finding> found = UiLayoutValidation.check(List.of(
                "Layout ui.menu, root/children/1/items/0/style: TextButton style \"big\" is not in the skin",
                "Layout ui.menu, extra: unknown key (keys: version, skin, root)",
                "Layout ui.menu: no layout"), doc, Map.of());
        assertThat(found).extracting(UiLayoutValidation.Finding::path)
                .containsExactly("root/children/1/items/0/style", "extra", "");
        assertThat(found.get(0).widgetPath(doc)).isEqualTo("root/children/1/items/0");
        assertThat(found.get(1).widgetPath(doc)).isEmpty();
        assertThat(found.get(0).error()).isTrue();
        assertThat(found.get(0).text("ui.menu")).isEqualTo(
                "Layout ui.menu, root/children/1/items/0/style: TextButton style \"big\" is not in the skin");
        assertThat(found.get(2).text("ui.menu")).isEqualTo("Layout ui.menu: no layout");
    }

    @Test
    void aKeyMissingInALanguageAndAnEmptyEventAreWarnings() throws IOException {
        UiLayoutDocument doc = UiLayoutDocument.parse(UiLayoutTemplates.text("Menu"));
        doc.set("root/children/1/items/0", "text", UiLayoutTestSupport.json("{\"key\": \"menu.play\"}"));
        doc.set("root/children/1/items/1", "event", " ");
        String tabs = doc.add("root", "Tabs");
        doc.set(tabs + "/tabs/0", "title", UiLayoutTestSupport.json("{\"key\": \"tab.audio\"}"));
        List<UiLayoutValidation.Finding> found = UiLayoutValidation.check(List.of(), doc, Map.of(
                "en", Set.of("menu.title", "menu.play"), "de", Set.of("menu.title")));
        assertThat(found).allMatch(f -> !f.error());
        assertThat(found).extracting(f -> f.text("ui.menu")).containsExactlyInAnyOrder(
                "Layout ui.menu, root/children/1/items/0/text: string key \"menu.play\" is missing in de (the game "
                        + "shows [menu.play])",
                "Layout ui.menu, root/children/1/items/1/event: the event name is empty (leave it out for none)",
                "Layout ui.menu, " + tabs + "/tabs/0/title: string key \"tab.audio\" is missing in "
                        + (found.toString().contains("in en, de") ? "en, de" : "de, en") + " (the game shows "
                        + "[tab.audio])");
        assertThat(UiLayoutValidation.check(List.of(), UiLayoutDocument.parse(UiLayoutTemplates.text("Menu")),
                Map.of())).as("no string tables: nothing to compare").isEmpty();
    }
}
