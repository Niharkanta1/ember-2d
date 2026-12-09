package dev.ember2d.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.jupiter.api.Test;

/** The scene a game starts with (F-070): the first scene, or the scene for a scene file in a dev run. */
class StartSceneTest {

    static final class Named extends Scene {
        final String name;

        Named(String name) {
            this.name = name;
        }

        @Override
        protected void enter(EngineContext context) {
        }
    }

    final Set<String> assets = Set.of("scene.main", "scene.forest");

    EngineConfig config(boolean withFiles) {
        EngineConfig config = new EngineConfig();
        config.firstScene = () -> new Named("first");
        if (withFiles) {
            config.sceneForFile = Named::new;
        }
        return config;
    }

    String start(EngineConfig config, String playScene) {
        Scene scene = EmberGame.startScene(config, playScene, assets::contains);
        return scene == null ? null : ((Named) scene).name;
    }

    @Test
    void withoutTheRequestTheFirstSceneStarts() {
        assertThat(start(config(true), null)).isEqualTo("first");
        assertThat(start(config(true), " ")).isEqualTo("first");
    }

    @Test
    void aRequestedSceneFileStartsThroughSceneForFile() {
        assertThat(start(config(true), "scene.forest")).isEqualTo("scene.forest");
    }

    @Test
    void everyFallbackStartsTheFirstScene() {
        assertThat(start(config(false), "scene.forest")).as("no sceneForFile").isEqualTo("first");
        assertThat(start(config(true), "scene.cave")).as("unknown ID").isEqualTo("first");
        EngineConfig nulls = config(false);
        nulls.sceneForFile = id -> null;
        assertThat(start(nulls, "scene.forest")).as("null scene").isEqualTo("first");
    }

    @Test
    void noFirstSceneStartsNothingAndANullFirstSceneFails() {
        EngineConfig none = new EngineConfig();
        assertThat(start(none, null)).isNull();
        none.firstScene = () -> null;
        assertThatThrownBy(() -> start(none, null)).hasMessageContaining("firstScene returned null");
    }

    @Test
    void thePropertyNameIsTheOneTheEditorSets() {
        assertThat(EmberGame.PLAY_SCENE_PROPERTY).isEqualTo("ember.playScene");
    }
}
