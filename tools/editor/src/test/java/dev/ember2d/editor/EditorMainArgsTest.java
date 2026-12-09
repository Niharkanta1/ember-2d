package dev.ember2d.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.editor.app.ScreenshotRun;
import org.junit.jupiter.api.Test;

class EditorMainArgsTest {

    @Test
    void noArgumentsIsANormalStart() {
        assertThat(EditorMain.screenshotRun(new String[0])).isNull();
    }

    @Test
    void screenshotNeedsProjectAndGame() {
        ScreenshotRun run = EditorMain.screenshotRun(
                new String[] {"--screenshot", "shots", "--project", ".", "--game", "demo-platformer"});
        assertThat(run.folder().isAbsolute()).isTrue();
        assertThat(run.folder().getFileName().toString()).isEqualTo("shots");
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--screenshot", "shots"}))
                .hasMessageContaining("--project and --game");
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--screenshot", "--project", "."}))
                .hasMessageContaining("--screenshot needs a value");
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--fast"}))
                .hasMessageContaining("Unknown argument");
    }

    @Test
    void sceneOpensThatSceneFileForAnyPicture() {
        ScreenshotRun run = EditorMain.screenshotRun(new String[] {"--screenshot", "shots", "--project", ".",
                "--game", "demo-scenes", "--scene", "scene.forest"});
        assertThat(run.scene()).isEqualTo("scene.forest");
        assertThat(run.shots()).hasSize(4);
        assertThat(EditorMain.screenshotRun(new String[] {"--screenshot", "s", "--project", ".", "--game", "g"})
                .scene()).isNull();
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--scene", "scene.forest"}))
                .hasMessageContaining("--project and --game");
    }

    @Test
    void materialRunTakesOnePictureOfTheTab() {
        ScreenshotRun run = EditorMain.screenshotRun(new String[] {"--screenshot", "shots", "--project", ".",
                "--game", "demo-materials", "--material", "material.glow"});
        assertThat(run.material()).isEqualTo("material.glow");
        assertThat(run.shots()).singleElement().extracting(ScreenshotRun.Shot::file)
                .isEqualTo("material-material.glow.png");
        assertThat(EditorMain.screenshotRun(new String[] {"--screenshot", "s", "--project", ".", "--game", "g"})
                .shots()).hasSize(4);
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--material", "material.glow"}))
                .hasMessageContaining("--project and --game");
    }

    @Test
    void sceneViewLightingRunTakesOneLitPicture() {
        ScreenshotRun run = EditorMain.screenshotRun(new String[] {"--screenshot", "shots", "--project", ".",
                "--scene-view-lighting", "--game", "demo-lighting"});
        assertThat(run.sceneViewLighting()).isTrue();
        assertThat(run.material()).isNull();
        assertThat(run.shots()).singleElement().extracting(ScreenshotRun.Shot::file).isEqualTo("scene-view-lit.png");
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--screenshot", "s", "--project", ".",
                "--game", "g", "--material", "m", "--scene-view-lighting"})).hasMessageContaining("give one");
    }

    @Test
    void particleRunsTakeOnePictureOfTheTabOrTheSceneView() {
        ScreenshotRun tab = EditorMain.screenshotRun(new String[] {"--screenshot", "shots", "--project", ".",
                "--game", "demo-particles", "--particle", "fx.smoke"});
        assertThat(tab.particle()).isEqualTo("fx.smoke");
        assertThat(tab.sceneViewParticles()).isFalse();
        assertThat(tab.shots()).singleElement().extracting(ScreenshotRun.Shot::file).isEqualTo("particle-fx.smoke.png");

        ScreenshotRun view = EditorMain.screenshotRun(new String[] {"--screenshot", "shots", "--project", ".",
                "--game", "demo-particles", "--scene-view-particles"});
        assertThat(view.sceneViewParticles()).isTrue();
        assertThat(view.particle()).isNull();
        assertThat(view.shots()).singleElement().extracting(ScreenshotRun.Shot::file)
                .isEqualTo("scene-view-particles.png");

        ScreenshotRun both = EditorMain.screenshotRun(new String[] {"--screenshot", "shots", "--project", ".",
                "--game", "g", "--scene-view-lighting", "--scene-view-particles"});
        assertThat(both.sceneViewLighting()).isTrue();
        assertThat(both.sceneViewParticles()).isTrue();
        assertThat(both.shots()).singleElement().extracting(ScreenshotRun.Shot::file).isEqualTo("scene-view-lit.png");
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--screenshot", "s", "--project", ".",
                "--game", "g", "--particle", "p", "--material", "m"})).hasMessageContaining("give one");
    }

    @Test
    void uiLayoutRunTakesOnePictureOfTheTabAtAProfile() {
        ScreenshotRun run = EditorMain.screenshotRun(new String[] {"--screenshot", "shots", "--project", ".",
                "--game", "demo-ui-layout", "--ui-layout", "ui.options", "--profile", "phone"});
        assertThat(run.uiLayout()).isEqualTo("ui.options");
        assertThat(run.profile()).isEqualTo("phone");
        assertThat(run.shots()).singleElement().extracting(ScreenshotRun.Shot::file).isEqualTo("ui-ui.options-phone.png");
        assertThat(EditorMain.screenshotRun(new String[] {"--screenshot", "s", "--project", ".", "--game", "g",
                "--ui-layout", "ui.hud"}).shots()).singleElement().extracting(ScreenshotRun.Shot::file)
                .isEqualTo("ui-ui.hud.png");
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--screenshot", "s", "--project", ".",
                "--game", "g", "--profile", "phone"})).hasMessageContaining("--profile needs --ui-layout");
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--screenshot", "s", "--project", ".",
                "--game", "g", "--ui-layout", "ui.hud", "--particle", "fx.smoke"})).hasMessageContaining("give one");
    }

    @Test
    void inputRunTakesOnePictureOfTheInputTab() {
        ScreenshotRun run = EditorMain.screenshotRun(new String[] {"--screenshot", "out", "--project", ".",
                "--game", "demo-input", "--input"});
        assertThat(run.input()).isTrue();
        assertThat(run.shots()).singleElement().extracting(ScreenshotRun.Shot::file).isEqualTo("input.png");
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--screenshot", "out", "--project", ".",
                "--game", "g", "--input", "--material", "m"})).hasMessageContaining("give one");
    }
}
