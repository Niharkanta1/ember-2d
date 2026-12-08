package dev.ember2d.editor.lighting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.light.LightType;
import dev.ember2d.light.OccluderShape;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The Scene View's light and occluder gizmos (F-060): positions, handles, drags and the document edits. */
class LightGizmosTest {

    static final Map<String, Map<String, String>> PREFABS = Map.of(
            "lamp", Map.of("Light", "{ \"radius\": 3, \"offset\": [1, 0] }", "Transform", "{ \"rotation\": 90 }"),
            "crate", Map.of("LightOccluder", "{ \"shape\": \"CIRCLE\", \"radius\": 0.5 }"));

    static EcsSceneDocument doc() {
        return new EcsSceneDocument(List.of(
                LightingWorldTest.entity("point", null, 2, 3, Map.of("Light", "{ \"radius\": 4 }")),
                LightingWorldTest.entity("spot", null, 0, 0, Map.of("Light",
                        "{ \"type\": \"SPOT\", \"radius\": 10, \"angle\": 90, \"innerAngle\": 10, \"outerAngle\": 20 }")),
                LightingWorldTest.entity("lamp1", "lamp", 5, 5, Map.of()),
                LightingWorldTest.entity("box", null, 10, 0, Map.of("LightOccluder",
                        "{ \"shape\": \"BOX\", \"box\": { \"x\": -1, \"y\": -1, \"width\": 2, \"height\": 2 } }")),
                LightingWorldTest.entity("barrel", "crate", 0, 10, Map.of()),
                LightingWorldTest.entity("wall", null, 0, 0, Map.of("LightOccluder",
                        "{ \"shape\": \"POLYLINE\", \"points\": [0, 0, 4, 0] }"))));
    }

    static LightGizmos.Gizmos gizmos(EcsSceneDocument doc) {
        return LightGizmos.of(LightingWorld.build(doc, id -> PREFABS.getOrDefault(id, Map.of()), id -> true));
    }

    @Test
    void lightsAndOccludersAreWhereTheRuntimePutsThem() {
        LightGizmos.Gizmos g = gizmos(doc());
        assertThat(g.lights()).extracting(LightGizmos.LightGizmo::entityId).containsExactly("point", "spot", "lamp1");
        assertThat(g.occluders()).extracting(LightGizmos.OccluderGizmo::entityId)
                .containsExactly("box", "barrel", "wall");

        LightGizmos.LightGizmo lamp = g.light("lamp1");
        assertThat(lamp.radius()).isEqualTo(3f);
        assertThat(lamp.x()).isCloseTo(5f, within(1e-4f));   // offset (1, 0) turned by the prefab's 90°
        assertThat(lamp.y()).isCloseTo(6f, within(1e-4f));
        assertThat(g.light("spot").type()).isEqualTo(LightType.SPOT);
        assertThat(g.light("spot").direction()).isEqualTo(90f);

        LightGizmos.OccluderGizmo box = g.occluder("box");
        assertThat(box.outline()).containsExactly(9f, -1f, 11f, -1f, 11f, 1f, 9f, 1f);
        assertThat(box.closed()).isTrue();
        assertThat(g.occluder("barrel").shape()).isEqualTo(OccluderShape.CIRCLE);
        assertThat(g.occluder("barrel").radius()).isEqualTo(0.5f);
        assertThat(g.occluder("wall").outline()).containsExactly(0f, 0f, 4f, 0f);
        assertThat(g.occluder("wall").closed()).isFalse();
    }

    @Test
    void handlesSitOnTheShapes() {
        LightGizmos.Gizmos g = gizmos(doc());
        assertThat(LightGizmos.handles(g, "point")).singleElement()
                .satisfies(h -> assertThat(h.handle()).isEqualTo(LightGizmos.Handle.RADIUS))
                .satisfies(h -> assertThat(h.x()).isEqualTo(6f))
                .satisfies(h -> assertThat(h.y()).isEqualTo(3f));
        List<LightGizmos.HandlePoint> spot = LightGizmos.handles(g, "spot");
        assertThat(spot).extracting(LightGizmos.HandlePoint::handle).containsExactly(LightGizmos.Handle.RADIUS,
                LightGizmos.Handle.OUTER, LightGizmos.Handle.INNER);
        assertThat(spot.get(0).x()).isCloseTo(0f, within(1e-4f));
        assertThat(spot.get(0).y()).isCloseTo(10f, within(1e-4f));
        assertThat(LightGizmos.handles(g, "box")).singleElement()
                .satisfies(h -> assertThat(h.x()).isEqualTo(11f)).satisfies(h -> assertThat(h.y()).isEqualTo(1f));
        assertThat(LightGizmos.handles(g, "barrel")).singleElement()
                .satisfies(h -> assertThat(h.handle()).isEqualTo(LightGizmos.Handle.CIRCLE_RADIUS));
        assertThat(LightGizmos.handles(g, "wall")).isEmpty();

        List<LightGizmos.HandlePoint> handles = LightGizmos.handles(g, "spot");
        assertThat(LightGizmos.hit(handles, 0.1f, 9.9f, 0.5f).handle()).isEqualTo(LightGizmos.Handle.RADIUS);
        assertThat(LightGizmos.hit(handles, 3f, 3f, 0.5f)).isNull();
    }

    @Test
    void dragsSetFieldsAndCtrlSnaps() {
        assertThat(LightGizmos.radiusFromHandle(0, 0, 3, 4, false)).isEqualTo(5f);
        assertThat(LightGizmos.radiusFromHandle(0, 0, 1.1f, 0, true)).isEqualTo(1f);
        assertThat(LightGizmos.radiusFromHandle(0, 0, 0, 0, false)).isEqualTo(LightGizmos.MIN_SIZE);
        assertThat(LightGizmos.angleFromHandle(0, 0, 0, -1, 0f, false)).isCloseTo(270f, within(1e-3f));
        assertThat(LightGizmos.angleFromHandle(0, 0, 1, 0.05f, 0f, true)).isEqualTo(5f);
        assertThat(LightGizmos.angleFromHandle(0, 0, 1, 1, 45f, false)).isCloseTo(0f, within(1e-3f));
        assertThat(LightGizmos.halfAngleFromHandle(90f, 0, 0, 1, 1, false)).isCloseTo(45f, within(1e-3f));
        assertThat(LightGizmos.halfAngleFromHandle(90f, 0, 0, -1, 1, false)).isCloseTo(45f, within(1e-3f));
        assertThat(LightGizmos.halfAngleFromHandle(0f, 0, 0, -1, 0.0001f, false)).isCloseTo(180f, within(0.01f));

        LightGizmos.Gizmos g = gizmos(doc());
        LightGizmos.HandlePoint corner = LightGizmos.handles(g, "box").get(0);
        Map<String, JsonValue> fields = LightGizmos.drag(g, corner, 12.1f, 2.2f, true);
        assertThat(fields.get("box").toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json))
                .isEqualTo("{\"x\":-1,\"y\":-1,\"width\":3,\"height\":3.25}");
        Rectangle tiny = LightGizmos.boxFromCorner(g.occluder("box"), 0f, 0f, false);
        assertThat(tiny.width).isEqualTo(LightGizmos.MIN_SIZE);

        Map<String, JsonValue> tip = LightGizmos.drag(g, LightGizmos.handles(g, "spot").get(0), 6f, 6f, false);
        assertThat(tip.get("angle").asFloat()).isCloseTo(45f, within(1e-3f));   // the tip turns the spot
        assertThat(tip.get("radius").asFloat()).isCloseTo(8.485f, within(1e-3f));
        assertThat(LightGizmos.drag(g, LightGizmos.handles(g, "point").get(0), 6f, 6f, false))
                .containsOnlyKeys("radius");
        LightGizmos.HandlePoint inner = LightGizmos.handles(g, "spot").get(2);
        assertThat(LightGizmos.drag(g, inner, 10f, 0f, false).get("innerAngle").asFloat())
                .isEqualTo(20f);   // never wider than the outer angle
        assertThat(LightGizmos.component(LightGizmos.Handle.CIRCLE_RADIUS)).isEqualTo("LightOccluder");
        assertThat(LightGizmos.component(LightGizmos.Handle.OUTER)).isEqualTo("Light");
    }

    @Test
    void fieldEditsKeepOrderAndOverridePrefabs() {
        EcsSceneDocument doc = doc();
        EcsSceneDocument edited = LightGizmos.withFields(doc, "spot", "Light",
                Map.of("radius", new JsonValue(12L), "falloff", new JsonValue(2L)));
        JsonValue spot = new JsonReader().parse(edited.entity("spot").components().get("Light"));
        assertThat(spot.child.name).isEqualTo("type");
        assertThat(spot.get("radius").asFloat()).isEqualTo(12f);
        assertThat(spot.child.next.name).isEqualTo("radius");    // replaced in place
        assertThat(spot.get("falloff").asFloat()).isEqualTo(2f);  // new fields go last
        assertThat(spot.get("angle").asFloat()).isEqualTo(90f);

        EcsSceneDocument overridden = LightGizmos.withFields(doc, "barrel", "LightOccluder",
                Map.of("radius", new JsonValue(2L)));
        assertThat(new JsonReader().parse(overridden.entity("barrel").components().get("LightOccluder"))
                .get("radius").asFloat()).isEqualTo(2f);
        assertThat(gizmos(overridden).occluder("barrel").shape()).isEqualTo(OccluderShape.CIRCLE);   // from the prefab
        assertThat(gizmos(overridden).occluder("barrel").radius()).isEqualTo(2f);
    }

    @Test
    void addActionsPlaceNamedEntitiesWithDefaults() {
        LightGizmos.Added light = LightGizmos.addLight(doc(), 3.1f, 4.9f);
        EcsSceneDocument.EntityDocument e = light.document().entity(light.entityId());
        assertThat(e.name()).isEqualTo(LightGizmos.LIGHT_NAME);
        assertThat(e.x()).isEqualTo(3f);
        assertThat(e.y()).isEqualTo(5f);
        assertThat(e.components()).containsOnlyKeys("Light");
        assertThat(gizmos(light.document()).light(light.entityId()).radius()).isEqualTo(4f);   // Light's default

        LightGizmos.Added occluder = LightGizmos.addOccluder(light.document(), 0f, 0f);
        assertThat(occluder.document().entities()).hasSize(8);
        assertThat(gizmos(occluder.document()).occluder(occluder.entityId()).shape()).isEqualTo(OccluderShape.BOX);
    }
}
