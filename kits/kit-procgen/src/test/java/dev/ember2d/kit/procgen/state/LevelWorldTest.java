package dev.ember2d.kit.procgen.state;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.save.SaveData;
import org.junit.jupiter.api.Test;

/** A run through a generated world saved as one value (F-080 criterion 5). */
class LevelWorldTest {

    @Test
    void roomSeedsDependOnlyOnTheWorldSeedAndTheKey() {
        LevelWorld a = new LevelWorld("worlds/castle", 99L);
        long hall = a.seed("hall");
        assertThat(a.seed("hall")).isEqualTo(hall);
        assertThat(a.seed("vault")).isNotEqualTo(hall);
        assertThat(new LevelWorld("worlds/castle", 100L).seed("hall")).isNotEqualTo(hall);
        // adding rooms does not move the others
        a.put("crypt", LevelStateFixture.state("levelgen/crypt", a.seed("crypt")));
        assertThat(a.seed("hall")).isEqualTo(hall);
        assertThat(hall).as("fixed across platforms").isEqualTo(new LevelWorld("x", 99L).seed("hall"));
    }

    @Test
    void roundTripKeepsRoomStatesAndTheGamesProgress() {
        LevelWorld w = new LevelWorld("worlds/castle", -5L);
        w.put("crypt", LevelStateFixture.state("levelgen/crypt", 17L));
        w.put("cave", LevelStateFixture.state("levelgen/cave", 23L));
        w.progress().set("room", "r03").set("x", 4.5f).set("flags", new SaveData().set("key:red", 1));
        SaveData out = new SaveData();
        LevelWorld.CODEC.write(w, out);
        LevelWorld back = LevelWorld.CODEC.read(SaveData.parse(out.toJson()));
        assertThat(back.source()).isEqualTo("worlds/castle");
        assertThat(back.seed()).isEqualTo(-5L);
        assertThat(back.rooms()).containsExactly("crypt", "cave");
        assertThat(back.state("crypt").seed()).isEqualTo(17L);
        assertThat(back.state("cave").source()).isEqualTo("levelgen/cave");
        assertThat(back.state("hall")).isNull();
        assertThat(back.progress().getString("room", null)).isEqualTo("r03");
        assertThat(back.progress().getFloat("x", 0f)).isEqualTo(4.5f);
        assertThat(back.progress().child("flags").getInt("key:red", 0)).isEqualTo(1);
        assertThat(back.seed("hall")).isEqualTo(w.seed("hall"));
    }
}
