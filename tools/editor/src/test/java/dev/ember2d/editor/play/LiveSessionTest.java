package dev.ember2d.editor.play;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.ComponentSchemaDocumentTest;
import dev.ember2d.editor.scene.EcsSceneDocument;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The editor's view of the linked game and the Apply to scene rules (F-051). */
class LiveSessionTest {

    private static LinkMessage message(String line) {
        return LinkProtocol.decode(line);
    }

    private static EcsSceneDocument scene(EcsSceneDocument.EntityDocument... entities) {
        return new EcsSceneDocument(List.of(entities));
    }

    private static EcsSceneDocument.EntityDocument entity(String id, String name, String prefab,
            Map<String, String> components) {
        return new EcsSceneDocument.EntityDocument(id, name, List.of(), prefab, 1f, 2f, components);
    }

    @Test
    void messagesUpdateTheStateTheListAndTheSelectedValues() {
        LiveSession live = new LiveSession();
        assertThat(live.status(GameLink.State.WAITING)).isEqualTo("Link not connected");
        live.handle(message("{\"type\":\"hello\",\"token\":\"t\",\"protocol\":1}"));
        assertThat(live.status(GameLink.State.CONNECTED)).isEqualTo("Linked");
        live.handle(message("{\"type\":\"ok\",\"paused\":false,\"timeScale\":1.0}"));
        assertThat(live.status(GameLink.State.CONNECTED)).isEqualTo("Linked · running ×1.0");

        live.handle(message("{\"type\":\"entities\",\"id\":2,\"paused\":true,\"timeScale\":0.5,\"list\":["
                + "{\"entity\":1048588,\"name\":\"Player\",\"tags\":[\"player\"],\"components\":[\"Transform\"]},"
                + "{\"entity\":3,\"name\":null,\"tags\":[],\"components\":[]}]}"));
        assertThat(live.status(GameLink.State.CONNECTED)).isEqualTo("Linked · paused");
        assertThat(live.timeScale()).isEqualTo(0.5f);
        assertThat(live.entities()).extracting(LiveSession.LiveEntity::label).containsExactly("12 Player #player", "3");

        live.select(1048588);
        assertThat(live.selectedName()).isEqualTo("Player");
        assertThat(live.valuesReceived()).isFalse();
        live.handle(message("{\"type\":\"components\",\"id\":3,\"entity\":3,\"values\":{\"Transform\":{}}}"));
        assertThat(live.valuesReceived()).as("another entity's answer is ignored").isFalse();
        live.handle(message("{\"type\":\"components\",\"id\":3,\"entity\":1048588,\"name\":\"Player\","
                + "\"values\":{\"Transform\":{\"position\":[3.5,2.0],\"rotation\":0.0}}}"));
        assertThat(live.values()).containsOnlyKeys("Transform");
        assertThat(new JsonReader().parse(live.values().get("Transform")).get("position").asFloatArray())
                .containsExactly(3.5f, 2f);

        live.handle(message("{\"type\":\"error\",\"id\":4,\"reason\":\"entity 12 is gone\"}"));
        assertThat(live.problem()).isEqualTo("entity 12 is gone");
        live.reset();
        assertThat(live.entities()).isEmpty();
        assertThat(live.selected()).isEqualTo(LiveSession.NONE);
        assertThat(live.status(GameLink.State.LOST)).isEqualTo("Link lost");
    }

    @Test
    void aLiveEntityMatchesTheOnlySceneEntityWithItsName() {
        EcsSceneDocument scene = scene(entity("e1", "Player", null, Map.of()), entity("e2", "Coin", null, Map.of()),
                entity("e3", "Coin", null, Map.of()));
        assertThat(LiveSession.match(scene, "Player")).isEqualTo(new LiveSession.Match("e1", null));
        assertThat(LiveSession.match(scene, "Coin").reason()).isEqualTo("2 scene entities are named Coin");
        assertThat(LiveSession.match(scene, "Bullet").reason()).isEqualTo("no scene entity is named Bullet");
        assertThat(LiveSession.match(scene, null).reason()).isEqualTo("the live entity has no name");
    }

    @Test
    void applyingTransformMovesTheSceneEntity() {
        EcsSceneDocument scene = scene(entity("e1", "Player", "player", Map.of()));
        LiveSession.Applied applied = LiveSession.apply(scene, null, "e1", "Transform",
                "{\"position\": [3.5, 2.25], \"previous\": [3, 2], \"rotation\": 0}");
        assertThat(applied.reason()).isNull();
        EcsSceneDocument.EntityDocument moved = applied.document().entity("e1");
        assertThat(moved.x()).isEqualTo(3.5f);
        assertThat(moved.y()).isEqualTo(2.25f);
        assertThat(moved.prefab()).isEqualTo("player");

        assertThat(LiveSession.apply(applied.document(), null, "e1", "Transform", "{\"position\": [3.5, 2.25]}")
                .reason()).isEqualTo("the scene already has this position");
    }

    @Test
    void applyingAComponentWritesOnlyTheValuesThatDiffer() throws IOException {
        ComponentSchemaDocument schema = ComponentSchemaDocument.parse(ComponentSchemaDocumentTest.SCHEMA, "s.json");
        // the sign prefab gives text "Hello" and align CENTER; the scene sets size 2
        EcsSceneDocument scene = scene(entity("e1", "Sign", "sign", Map.of("Text", "{\"size\": 2}")),
                entity("e2", "Plain", "sign", Map.of()));
        String live = "{\"text\": \"Hello\", \"align\": \"CENTER\", \"color\": \"#FF0000FF\", \"size\": 2.0,"
                + " \"thing\": \"x\"}";

        LiveSession.Applied applied = LiveSession.apply(scene, schema, "e1", "Text", live);
        assertThat(applied.reason()).isNull();
        assertThat(new JsonReader().parse(applied.document().entity("e1").components().get("Text")).toJson(
                com.badlogic.gdx.utils.JsonWriter.OutputType.json)).isEqualTo("{\"size\":2,\"color\":\"#FF0000FF\"}");
        assertThat(LiveSession.apply(applied.document(), schema, "e1", "Text",
                live.replace("#FF0000FF", "#ff0000ff")).reason()).isEqualTo("the scene already has these values");

        // a component that only came from the prefab is added with the differing values
        LiveSession.Applied added = LiveSession.apply(scene, schema, "e2", "Text",
                "{\"text\": \"Bye\", \"align\": \"CENTER\"}");
        assertThat(added.document().entity("e2").components()).containsKey("Text");
        assertThat(new JsonReader().parse(added.document().entity("e2").components().get("Text")).getString("text"))
                .isEqualTo("Bye");

        assertThat(LiveSession.apply(scene, schema, "e1", "Glow", "{}").reason())
                .isEqualTo("the component schema does not know Glow");
        assertThat(LiveSession.apply(scene, null, "e1", "Text", live).reason()).isEqualTo("there is no component schema");
    }

    @Test
    void valuesCompareAsTheRuntimeReadsThem() {
        JsonReader reader = new JsonReader();
        assertThat(LiveSession.same("1", reader.parse("[1.0000001]").child)).isTrue();
        assertThat(LiveSession.same("{\"x\": 1, \"y\": 2}", reader.parse("[1.0, 2.0]"))).isTrue();
        assertThat(LiveSession.same("[1, 2]", reader.parse("[1.0, 2.5]"))).isFalse();
        assertThat(LiveSession.same("\"LEFT\"", reader.parse("[\"left\"]").child)).isFalse();
        assertThat(LiveSession.same("null", reader.parse("[null]").child)).isTrue();
    }
}
