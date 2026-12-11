package dev.ember2d.editor.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.project.GameTags;
import dev.ember2d.editor.project.ProjectInspector;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiCond;
import imgui.type.ImInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Draws the Workspace panel's Games list in a real ImGui context without a window, and clicks through it. */
class GamesPanelDrawTest {

    @TempDir
    Path dir;
    private final List<String> calls = new ArrayList<>();
    private boolean busy;
    private List<ProjectInspector.GameProject> games;
    private GamesPanel panel;

    @BeforeEach
    void setUp() {
        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setDisplaySize(1280, 900);
        io.setDeltaTime(1f / 60f);
        io.setIniFilename(null);
        io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
        games = List.of(demo("demo-platformer"), demo("demo-rpg"), demo("demo-shooter"), demo("demo-minimap"),
                new ProjectInspector.GameProject("my-game", dir.resolve("projects/my-game"), true));
        panel = new GamesPanel(tagsFile(), host());
        panel.spots = new HashMap<>();
    }

    @AfterEach
    void tearDown() {
        ImGui.destroyContext();
    }

    private Path tagsFile() {
        return dir.resolve("editor/game-tags.json");
    }

    private ProjectInspector.GameProject demo(String name) {
        return new ProjectInspector.GameProject(name, dir.resolve("demos").resolve(name), false);
    }

    private GamesPanel.Host host() {
        return new GamesPanel.Host() {
            @Override
            public boolean busy() {
                return busy;
            }

            @Override
            public boolean isOpen(ProjectInspector.GameProject game) {
                return game.name().equals("demo-rpg");
            }

            @Override
            public void run(ProjectInspector.GameProject game) {
                calls.add("run " + game.name());
            }

            @Override
            public void openWorld(ProjectInspector.GameProject game) {
                calls.add("world " + game.name());
            }

            @Override
            public void delete(ProjectInspector.GameProject game) {
                calls.add("delete " + game.name());
            }
        };
    }

    private void frame() {
        ImGui.newFrame();
        ImGui.setNextWindowPos(0, 0, ImGuiCond.Always);
        ImGui.setNextWindowSize(420, 880, ImGuiCond.Always);
        ImGui.begin("Workspace");
        panel.draw(games);
        ImGui.end();
        ImGui.render();
    }

    private void frames(int n) {
        for (int i = 0; i < n; i++) {
            frame();
        }
    }

    /** Moves the mouse onto the item, presses and releases it. */
    private void click(String spot) {
        assertThat(panel.spots).as("drawn: " + spot).containsKey(spot);
        float[] at = panel.spots.get(spot);
        ImGuiIO io = ImGui.getIO();
        io.addMousePosEvent(at[0], at[1]);
        frames(2);
        io.addMouseButtonEvent(0, true);
        frame();
        io.addMouseButtonEvent(0, false);
        frames(2);
    }

    @Test
    void drawsProjectsAndDemosWithTheirDefaultTags() {
        frames(2);
        assertThat(panel.visible(games)).extracting(ProjectInspector.GameProject::name)
                .containsExactly("my-game", "demo-platformer", "demo-rpg", "demo-shooter", "demo-minimap");
        assertThat(panel.spots).containsKeys("chip my-game Custom", "chip demo-platformer Platformer",
                "chip demo-rpg RPG", "chip demo-shooter Shooter", "chip demo-minimap Demo", "Tags");
        assertThat(panel.problem()).isNull();
        // five games are taller than the box: the last ones are below it, reached by scrolling
        float boxBottom = panel.spots.get("Tags")[1] + GamesPanel.LIST_HEIGHT;
        assertThat(panel.spots.get("chip demo-minimap Demo")[1]).isGreaterThan(boxBottom);
        busy = true;
        frames(2);   // the list still draws while a task runs
    }

    @Test
    void theTagFilterMenuShowsOnlyGamesWithATickedTag() {
        frames(2);
        click("Tags");
        click("filter Platformer");
        assertThat(panel.filter()).containsExactly("Platformer");
        click("filter RPG");
        assertThat(panel.filter()).containsExactly("Platformer", "RPG");
        assertThat(panel.visible(games)).extracting(ProjectInspector.GameProject::name)
                .containsExactly("demo-platformer", "demo-rpg");
        panel.search().set("rpg");
        frames(2);
        assertThat(panel.visible(games)).extracting(ProjectInspector.GameProject::name).containsExactly("demo-rpg");
        panel.filter().add("Shooter");
        panel.search().set("");
        panel.filter().removeIf(t -> !t.equals("Shooter"));
        frames(2);   // the "Showing:" row and a filter with matches
        assertThat(panel.visible(games)).extracting(ProjectInspector.GameProject::name).containsExactly("demo-shooter");
        panel.search().set("nothing-matches");
        frames(2);   // the empty message
        assertThat(panel.visible(games)).isEmpty();
    }

    @Test
    void clickingATagOnAGameFiltersByItAndClickingAgainClears() {
        frames(2);
        click("chip demo-platformer Demo");
        assertThat(panel.filter()).containsExactly("Demo");
        assertThat(panel.visible(games)).extracting(ProjectInspector.GameProject::name)
                .containsExactly("demo-platformer", "demo-rpg", "demo-shooter", "demo-minimap");
        click("chip demo-platformer Demo");
        assertThat(panel.filter()).isEmpty();
    }

    @Test
    void theGameMenuAddsATagAndSavesIt() throws IOException {
        frames(2);
        click("... my-game");
        click("menu Tags");
        click("tag Platformer");
        assertThat(panel.tags().tags(games.get(4))).containsExactly("Custom", "Platformer");
        assertThat(Files.readString(tagsFile())).contains("Platformer");
        assertThat(new GameTags(tagsFile()).load().tags(games.get(4))).containsExactly("Custom", "Platformer");
        assertThat(panel.problem()).isNull();
    }

    @Test
    void aBrokenTagsFileIsShownAndTheDefaultsAreUsed() throws IOException {
        Files.createDirectories(tagsFile().getParent());
        Files.writeString(tagsFile(), "{ games: [");
        panel = new GamesPanel(tagsFile(), host());
        frames(2);
        assertThat(panel.problem()).startsWith("Game tags not read:");
        assertThat(panel.tags().tags(games.get(0))).containsExactly("Demo", "Platformer");
    }
}
