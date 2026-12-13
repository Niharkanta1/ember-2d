package dev.ember2d.demo.worldview;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.StepSetup;
import java.util.List;
import java.util.ServiceLoader;
import org.junit.jupiter.api.Test;

/**
 * F-082: the castle checks clean with the hero's profiles: the red gate on the tower's edge to the garden opens with
 * the key from the vault (through the hall's door to the crypt); the setup the World tab loads is on the classpath.
 */
class WorldViewDemoTest {

    @Test
    void theGamesSetupRegistersTheHeroProfilesForTheWorldTab() {
        List<StepSetup> setups = ServiceLoader.load(StepSetup.class).stream().map(ServiceLoader.Provider::get).toList();
        assertThat(setups).hasSize(1).first().isInstanceOf(WorldViewSteps.class);
        StepRegistry steps = new StepRegistry();
        setups.get(0).register(steps);
        assertThat(steps.profileNames()).containsExactly(WorldViewSteps.HERO);
        assertThat(steps.profiles(WorldViewSteps.HERO).keys()).contains("", "double_jump");
    }

    @Test
    void theCastleIsFinishableWithTheKeyBeforeTheGate() {
        WorldViewScene.Checked c = WorldViewScene.check(HeadlessAssets.create(), 16f);
        assertThat(c.world().rooms()).hasSize(6);
        assertThat(c.result().problems()).isEmpty();
        assertThat(c.result().finishable()).isTrue();
        List<String> order = c.result().order();
        int key = order.indexOf("take key:red in vault");
        int garden = order.indexOf("room garden");
        assertThat(key).as(String.join("\n", order)).isNotNegative();
        assertThat(garden).isGreaterThan(key);
        assertThat(order.subList(key, garden)).anyMatch(s -> s.startsWith("open key:red: tower -> garden"));
        assertThat(order.indexOf("room vault")).isLessThan(key);
        assertThat(c.data().rooms()).hasSize(6);
        assertThat(c.data().icons()).anyMatch(i -> "key".equals(i.icon()));
    }

    @Test
    void theRoomGroupsItLoadsAreTheManifestsGroups() throws java.io.IOException {
        java.util.Set<String> loaded = new java.util.HashSet<>();
        WorldViewScene.check(HeadlessAssets.create(loaded), 16f);
        String manifest = java.nio.file.Files.readString(java.nio.file.Path.of("assets/manifest.json"));
        assertThat(loaded).hasSize(6).allSatisfy(g -> assertThat(manifest).contains("\"group\": \"" + g + "\""));
    }
}
