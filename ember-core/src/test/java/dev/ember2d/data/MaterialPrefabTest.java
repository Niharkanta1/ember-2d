package dev.ember2d.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.render.Sprite;
import org.junit.jupiter.api.Test;

/** Sprite materials from prefabs (F-035, I-850): {@code materialId} and per-sprite {@code params}. */
class MaterialPrefabTest {

    final ComponentRegistry registry = new ComponentRegistry();
    final PrefabLibraryTest.FakeAssets assets = new PrefabLibraryTest.FakeAssets();
    final PrefabLibrary prefabs = new PrefabLibrary(registry, assets, new DefaultEventBus(false));
    final World world = new World(false);

    @Test
    void aPrefabSetsTheMaterialAndItsValues() {
        assets.put("tuft", """
                { "version": 1, "components": { "Sprite": { "materialId": "material.wind",
                  "params": { "u_phase": 0.3, "u_offset": [1, 2], "u_tint": "#ff8000" } } } }
                """);
        int e = prefabs.spawn(world, "tuft", 0f, 0f);
        Sprite s = world.get(e, Sprite.class);
        assertThat(s.materialId).isEqualTo("material.wind");
        assertThat(s.params.size()).isEqualTo(3);
        assertThat(s.params.get("u_phase", 0f)).isEqualTo(0.3f);
        assertThat(s.params.get("u_offset", 0f)).isEqualTo(1f);
        assertThat(s.params.get("u_tint", 0f)).isEqualTo(1f);
    }

    @Test
    void badValuesAreReported() {
        assets.put("bad", """
                { "version": 1, "components": { "Sprite": { "params": { "u_x": { "a": 1 } } } } }
                """);
        assertThatThrownBy(() -> prefabs.spawn(world, "bad", 0f, 0f)).hasMessageContaining("u_x");
    }
}
