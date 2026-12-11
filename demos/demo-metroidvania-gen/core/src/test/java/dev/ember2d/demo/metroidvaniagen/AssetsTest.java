package dev.ember2d.demo.metroidvaniagen;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.input.InputBindings;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The demo's data files: the input bindings parse, and every object type the generator writes is a prefab. */
class AssetsTest {

    @Test
    void inputBindingsParse() {
        InputBindings b = InputBindings.parse(HeadlessAssets.json("input.json"), "input.json");
        assertThat(b).isNotNull();
    }

    @Test
    void everyGeneratedObjectTypeIsAPrefab() {
        Set<String> prefabs = new HashSet<>();
        for (JsonValue e = HeadlessAssets.json("manifest.json").get("assets").child; e != null; e = e.next) {
            if ("prefab".equals(e.getString("type"))) {
                prefabs.add(e.getString("id"));
            }
        }
        var p = GenWorlds.params();
        assertThat(prefabs).containsAll(p.pickups.values()).contains(p.goalType, "hero");
    }
}
