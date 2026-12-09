package dev.ember2d.kit.common.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.save.SaveData;
import org.junit.jupiter.api.Test;

class WorldProgressTest {

    @Test
    void roundTripsThroughSaveData() {
        WorldProgress p = new WorldProgress();
        assertThat(p.visit("hall")).isTrue();
        assertThat(p.visit("tower")).isTrue();
        assertThat(p.visit("hall")).as("only the first visit counts").isFalse();
        p.set("tower", 2.5f, 11f);
        SaveData save = new SaveData().put("world", p, WorldProgress.CODEC);
        WorldProgress back = SaveData.parse(save.toJson()).get("world", WorldProgress.CODEC, null);
        assertThat(back).isEqualTo(p);
        assertThat(back.visited()).containsExactly("hall", "tower");
        assertThat(back.visited("tower")).isTrue();
        assertThat(back.visited("attic")).isFalse();
    }

    @Test
    void anEmptyProgressRoundTrips() {
        WorldProgress p = new WorldProgress();
        WorldProgress back = new SaveData().put("w", p, WorldProgress.CODEC).get("w", WorldProgress.CODEC, null);
        assertThat(back).isEqualTo(p);
        assertThat(back.room()).isNull();
        assertThat(back.visited()).isEmpty();
    }

    @Test
    void newerFormatsAreRefused() {
        SaveData d = new SaveData();
        d.child("w").set("v", 2);
        assertThatThrownBy(() -> d.get("w", WorldProgress.CODEC, null)).hasMessageContaining("format 2");
    }
}
