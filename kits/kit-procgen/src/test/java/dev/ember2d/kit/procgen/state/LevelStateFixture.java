package dev.ember2d.kit.procgen.state;

import dev.ember2d.save.SaveData;

/** Level states without generating a level, read from their save format. */
final class LevelStateFixture {

    private LevelStateFixture() {
    }

    static LevelState state(String source, long seed) {
        SaveData d = new SaveData().set("v", LevelState.VERSION).set("source", source).set("seed", Hex.of(seed))
                .set("attempt", Hex.of(seed)).set("fingerprint", Hex.of(7L));
        return LevelState.CODEC.read(d);
    }
}
