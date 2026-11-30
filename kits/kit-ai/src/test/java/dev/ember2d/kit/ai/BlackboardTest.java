package dev.ember2d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.ecs.World;
import org.junit.jupiter.api.Test;

/** Blackboard layouts and slots (F-038, I-1000). */
class BlackboardTest {

    static BlackboardLayout parse(String json) {
        return BlackboardLayout.parse(new JsonReader().parse(json), "ai/test.board", "ai/test.board.json");
    }

    @Test
    void slotsAreTypedAndStartEmpty() {
        BlackboardLayout layout = parse(AiFixtures.SOLDIER);
        assertThat(layout.size()).isEqualTo(16);
        Blackboard board = new Blackboard();
        board.use(layout);
        int health = board.key("health");
        int ammo = board.key("ammo");
        int crouched = board.key("crouched");
        int threat = board.key("threat");
        int point = board.key("see_point");
        assertThat(BlackboardLayout.type(point)).isEqualTo(SlotType.POINT);
        assertThat(board.getFloat(health)).isZero();
        assertThat(board.getInt(ammo)).isZero();
        assertThat(board.getBool(crouched)).isFalse();
        assertThat(board.getEntity(threat)).isEqualTo(World.NONE);
        assertThat(board.getPoint(point, new Vector2())).isEqualTo(new Vector2(0f, 0f));

        board.set(health, 0.75f);
        board.set(ammo, 12);
        board.set(crouched, true);
        board.setEntity(threat, 42);
        board.setPoint(point, 3f, -4f);
        board.set(board.key("see_age"), 1.5f);
        assertThat(board.getFloat(health)).isEqualTo(0.75f);
        assertThat(board.getInt(ammo)).isEqualTo(12);
        assertThat(board.getBool(crouched)).isTrue();
        assertThat(board.getEntity(threat)).isEqualTo(42);
        assertThat(board.getPoint(point, new Vector2())).isEqualTo(new Vector2(3f, -4f));
        assertThat(board.getFloat(board.key("see_age"))).as("the point's neighbour is untouched").isEqualTo(1.5f);
        assertThat(board.number(crouched)).isEqualTo(1f);
        assertThat(board.key("see_target")).as("an alias").isEqualTo(threat);
        assertThat(board.key("nothing")).isEqualTo(BlackboardLayout.NO_KEY);

        board.use(layout);
        assertThat(board.getFloat(health)).as("binding again resets").isZero();
        assertThat(board.getEntity(threat)).isEqualTo(World.NONE);
    }

    @Test
    void theWrongTypeOrAMissingSlotIsAnError() {
        Blackboard board = new Blackboard();
        board.use(parse(AiFixtures.SOLDIER));
        int health = board.key("health");
        assertThatThrownBy(() -> board.getBool(health)).hasMessageContaining("is a float, not a bool")
                .hasMessageContaining("ai/test.board");
        assertThatThrownBy(() -> board.getFloat(BlackboardLayout.NO_KEY)).hasMessage("No such blackboard slot");
        assertThat(new Blackboard().key("health")).as("unbound").isEqualTo(BlackboardLayout.NO_KEY);
    }

    @Test
    void everyLayoutProblemIsListedWithItsPath() {
        AiDataException e = catchThrowableOfType(AiDataException.class, () -> parse("""
                {"version": 2, "slots": {"a": "float", "b": "vector", "c": 3},
                 "aliases": {"x": "nothing", "a": "a"}}
                """));
        assertThat(e.getMessage()).startsWith("Bad AI data ai/test.board.json:");
        assertThat(e.problems()).containsExactly(
                "version: must be 1",
                "slots.b: must be float, int, bool, entity or point",
                "slots.c: must be float, int, bool, entity or point",
                "aliases.x: must name a slot of this layout",
                "aliases.a: is already a slot");
        assertThatThrownBy(() -> parse("[]")).isInstanceOf(AiDataException.class);
    }

    @Test
    void theLibraryBindsByAssetIdAndReloads() {
        AiFixtures.FakeAssets assets = AiFixtures.assets();
        AiLibrary library = new AiLibrary(assets);
        Blackboard board = new Blackboard();
        board.layout = "ai/soldier.board";
        library.bind(board);
        assertThat(board.isBound()).isTrue();
        assertThat(library.layout("ai/soldier.board")).isSameAs(board.boundLayout());

        assets.put("ai/soldier.board", "{\"version\": 1, \"slots\": {\"health\": \"float\", \"fear\": \"float\"}}");
        assets.generation++;
        assertThat(library.layout("ai/soldier.board").key("fear")).isNotEqualTo(BlackboardLayout.NO_KEY);
        assets.put("ai/soldier.board", "{\"version\": 1}");
        assets.generation++;
        assertThat(library.layout("ai/soldier.board").key("fear")).as("bad data: kept")
                .isNotEqualTo(BlackboardLayout.NO_KEY);

        Blackboard unset = new Blackboard();
        assertThatThrownBy(() -> library.bind(unset)).hasMessageContaining("set Blackboard.layout");
        unset.layout = "ai/ghost.board";
        assertThatThrownBy(() -> library.bind(unset)).hasMessageContaining("no JSON asset \"ai/ghost.board\"");
    }
}
