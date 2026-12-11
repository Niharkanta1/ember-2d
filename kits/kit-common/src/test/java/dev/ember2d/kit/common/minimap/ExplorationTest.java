package dev.ember2d.kit.common.minimap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.kit.common.minimap.Exploration.State;
import dev.ember2d.save.SaveData;
import org.junit.jupiter.api.Test;

class ExplorationTest {

    final MinimapData world = MinimapData.ofWorld(Maps.castle(), 20f, 12f, Maps::room);

    @Test
    void visitingARoomShowsItAndTheRoomsBehindItsExits() {
        Exploration e = new Exploration(world);
        assertThat(e.shown(world.cellAt(10f, -6f))).isFalse();
        e.visit(10f, -6f);   // the hall
        assertThat(e.state(world.cellAt(10f, -6f))).isEqualTo(State.VISITED);
        assertThat(e.state(world.cellAt(30f, -6f))).as("the gallery, behind the hall's exit").isEqualTo(State.SEEN);
        assertThat(e.state(world.cellAt(50f, -6f))).as("all of it").isEqualTo(State.SEEN);
        assertThat(e.state(world.cellAt(70f, -6f))).as("the tower is two rooms away").isEqualTo(State.UNSEEN);
        assertThat(e.state(world.cellAt(10f, -42f))).as("doors show no room").isEqualTo(State.UNSEEN);
        e.visit(50f, -6f);   // the gallery
        assertThat(e.state(world.cellAt(30f, -6f))).isEqualTo(State.VISITED);
        assertThat(e.state(world.cellAt(70f, -18f))).as("the whole tower is seen").isEqualTo(State.SEEN);
        assertThat(e.visitedCount()).isEqualTo(3);
        int changes = e.changes();
        e.visit(40f, -6f);
        assertThat(e.changes()).as("nothing new").isEqualTo(changes);
        assertThat(e.seeRoom("crypt")).isTrue();
        assertThat(e.state(world.cellAt(10f, -42f))).isEqualTo(State.SEEN);
        assertThat(e.seeRoom("nope")).isFalse();
    }

    @Test
    void tileMapsRevealARadius() {
        MinimapData tiles = MinimapData.ofColours(new int[40 * 30], 40, 30, 1f, 1f);
        Exploration e = new Exploration(tiles).revealRadius(3f);
        e.visit(10.5f, 10.5f);
        assertThat(e.state(tiles.cellAt(10.5f, 10.5f))).isEqualTo(State.VISITED);
        assertThat(e.state(tiles.cellAt(13.5f, 10.5f))).isEqualTo(State.VISITED);
        assertThat(e.state(tiles.cellAt(14.5f, 10.5f))).isEqualTo(State.UNSEEN);
        assertThat(e.state(tiles.cellAt(12.5f, 12.5f))).as("inside the circle").isEqualTo(State.VISITED);
        assertThat(e.state(tiles.cellAt(13.5f, 13.5f))).as("outside the circle").isEqualTo(State.UNSEEN);
        assertThat(e.visitedCount()).isEqualTo(29);   // cells whose centres lie within 3 units
        e.reveal(new Rectangle(30f, 20f, 2f, 1f));
        assertThat(e.state(tiles.cellAt(31.5f, 21.5f))).isEqualTo(State.VISITED);
        e.visit(-100f, -100f);   // off the map: clamped, nothing within the radius
        assertThat(e.visitedCount()).isEqualTo(29 + 6);
    }

    @Test
    void savesRoundTripAndAreSmall() {
        Exploration e = new Exploration(world);
        e.visit(10f, -6f);
        e.reveal(new Rectangle(60f, -24f, 1f, 1f));
        assertThat(e.addMarker(12f, -4f, "star")).isTrue();
        SaveData save = SaveData.parse(new SaveData().put("map", e, Exploration.codec(world)).toJson());
        Exploration back = save.get("map", Exploration.codec(world), null);
        for (int i = 0; i < world.cellCount(); i++) {
            assertThat(back.state(i)).as("cell " + i).isEqualTo(e.state(i));
        }
        assertThat(back.markers()).containsExactly(new Exploration.Marker(12f, -4f, "star"));

        MinimapData big = MinimapData.ofColours(new int[64 * 64], 64, 64, 1f, 1f);
        Exploration cave = new Exploration(big).revealRadius(6f);
        for (int i = 0; i < 40; i++) {
            cave.visit(5f + i * 1.3f, 8f + (i % 7) * 4f);
        }
        String json = new SaveData().put("map", cave, Exploration.codec(big)).toJson();
        assertThat(json.length()).as("a 64 x 64 exploration").isLessThan(1024);
        Exploration caveBack = SaveData.parse(json).get("map", Exploration.codec(big), null);
        assertThat(caveBack.visitedCount()).isEqualTo(cave.visitedCount());
    }

    @Test
    void savesForAnotherMapAreRefused() {
        MinimapData other = MinimapData.ofColours(new int[4], 2, 2, 1f, 1f);
        SaveData save = new SaveData().put("map", new Exploration(other), Exploration.codec(other));
        assertThatThrownBy(() -> save.get("map", Exploration.codec(world), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("TILES map of 2 x 2")
                .hasMessageContaining("ROOM_CELLS 4 x 4");
    }

    @Test
    void markersAreLimitedAndRemovable() {
        Exploration e = new Exploration(world);
        for (int i = 0; i < Exploration.MAX_MARKERS; i++) {
            assertThat(e.addMarker(i, 0f, null)).isTrue();
        }
        assertThat(e.addMarker(99f, 0f, null)).isFalse();
        assertThat(e.markers().get(0).icon()).isEqualTo("marker");
        assertThat(e.removeMarker(3.2f, 0.1f, 0.5f)).isTrue();
        assertThat(e.markers()).hasSize(Exploration.MAX_MARKERS - 1);
        assertThat(e.removeMarker(50f, 50f, 0.5f)).isFalse();
    }

    @Test
    void runLengthText() {
        byte[] states = {0, 0, 2, 2, 2, 1, 0};
        assertThat(Exploration.runs(states, State.VISITED)).isEqualTo("2*0,3*1,2*0");
        assertThat(Exploration.runs(states, State.SEEN)).isEqualTo("5*0,1*1,1*0");
        byte[] back = new byte[7];
        Exploration.apply("2*0,3*1,2*0", back, State.VISITED);
        assertThat(back).containsExactly(0, 0, 2, 2, 2, 0, 0);
        assertThatThrownBy(() -> Exploration.apply("9*1", back, State.SEEN)).hasMessageContaining("more cells");
    }
}
