package dev.ember2d.editor.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GameTagsTest {

    @TempDir
    Path dir;

    private ProjectInspector.GameProject demo(String name) {
        return new ProjectInspector.GameProject(name, dir.resolve("demos").resolve(name), false);
    }

    private ProjectInspector.GameProject project(String name) {
        return new ProjectInspector.GameProject(name, dir.resolve("projects").resolve(name), true);
    }

    @Test
    void defaultsComeFromTheKindAndTheDemoName() {
        GameTags tags = new GameTags(null);
        assertThat(tags.tags(demo("demo-platformer"))).containsExactly("Demo", "Platformer");
        assertThat(tags.tags(demo("demo-shooter"))).containsExactly("Demo", "Shooter");
        assertThat(tags.tags(demo("demo-physics-platformer"))).containsExactly("Demo", "Platformer");
        assertThat(tags.tags(demo("demo-rpg"))).containsExactly("Demo", "RPG");
        assertThat(tags.tags(demo("demo-minimap"))).containsExactly("Demo");
        assertThat(tags.tags(project("my-game"))).containsExactly("Custom");
        assertThat(tags.edited(project("my-game"))).isFalse();
    }

    @Test
    void addRemoveAndResetKeepTagsCleanAndUnique() {
        GameTags tags = new GameTags(null);
        ProjectInspector.GameProject game = project("my-game");
        assertThat(tags.add(game, "  rpg ")).isTrue();
        assertThat(tags.add(game, "RPG")).isFalse();
        assertThat(tags.add(game, "   ")).isFalse();
        assertThat(tags.add(game, "Boss   rush")).isTrue();
        assertThat(tags.add(game, "x".repeat(40))).isTrue();
        assertThat(tags.tags(game)).containsExactly("Custom", "RPG", "Boss rush", "x".repeat(GameTags.MAX_LENGTH));
        assertThat(tags.remove(game, "custom")).isTrue();
        assertThat(tags.remove(game, "Shooter")).isFalse();
        assertThat(tags.edited(game)).isTrue();
        tags.reset(game);
        assertThat(tags.tags(game)).containsExactly("Custom");
        tags.set(game, List.of());
        assertThat(tags.tags(game)).isEmpty();   // no tags at all is kept, not the defaults
    }

    @Test
    void filterMatchesAnyTickedTagAndTheSearch() {
        GameTags tags = new GameTags(null);
        ProjectInspector.GameProject platformer = demo("demo-platformer");
        ProjectInspector.GameProject rpg = demo("demo-rpg");
        ProjectInspector.GameProject mine = project("my-game");
        tags.add(mine, "Platformer");
        List<ProjectInspector.GameProject> all = List.of(platformer, rpg, mine);

        assertThat(tags.filter(all, List.of(), "")).containsExactly(platformer, rpg, mine);
        assertThat(tags.filter(all, List.of("platformer"), null)).containsExactly(platformer, mine);
        assertThat(tags.filter(all, List.of("RPG", "Custom"), null)).containsExactly(rpg, mine);
        assertThat(tags.filter(all, List.of("Platformer"), "MY")).containsExactly(mine);
        assertThat(tags.filter(all, List.of("Shooter"), null)).isEmpty();
    }

    @Test
    void knownListsThePresetsThenCustomTagsByName() {
        GameTags tags = new GameTags(null);
        ProjectInspector.GameProject mine = project("my-game");
        tags.add(mine, "zombies");
        tags.add(mine, "Arcade");
        assertThat(tags.known(List.of(mine, demo("demo-rpg"))))
                .containsExactly("Demo", "Platformer", "Shooter", "RPG", "Custom", "Arcade", "zombies");
    }

    @Test
    void savedTagsSurviveAReloadAndTheFileIsTheOnlyOneWritten() throws IOException {
        Path file = dir.resolve("editor").resolve("game-tags.json");
        GameTags tags = new GameTags(file);
        tags.load();
        tags.add(demo("demo-minimap"), "RPG");
        tags.set(project("my-game"), List.of("Shooter", "Arcade"));
        tags.save();
        assertThat(Files.list(file.getParent()).map(p -> p.getFileName().toString())).containsExactly("game-tags.json");

        GameTags again = new GameTags(file).load();
        assertThat(again.tags(demo("demo-minimap"))).containsExactly("Demo", "RPG");
        assertThat(again.tags(project("my-game"))).containsExactly("Shooter", "Arcade");
        assertThat(again.tags(demo("demo-rpg"))).containsExactly("Demo", "RPG");   // default
        assertThat(again.edited(demo("demo-rpg"))).isFalse();
    }

    @Test
    void aMissingFileIsNoTagsAndABrokenOneIsReported() throws IOException {
        assertThat(new GameTags(dir.resolve("none.json")).load().tags(project("a"))).containsExactly("Custom");
        Path broken = dir.resolve("broken.json");
        Files.writeString(broken, "{ games: [");
        assertThatThrownBy(() -> new GameTags(broken).load()).isInstanceOf(IOException.class)
                .hasMessageContaining("broken.json");
    }

    @Test
    void theDefaultFileSitsBesideTheWorkspaceState() {
        WorkspaceStore store = new WorkspaceStore(dir.resolve("editor").resolve("workspace.json"));
        assertThat(GameTags.defaultFile(store)).isEqualTo(dir.resolve("editor").resolve("game-tags.json")
                .toAbsolutePath().normalize());
    }
}
