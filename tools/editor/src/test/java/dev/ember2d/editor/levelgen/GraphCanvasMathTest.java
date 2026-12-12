package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember2d.editor.levelgen.GraphCanvasMath.Box;
import dev.ember2d.editor.levelgen.GraphCanvasMath.Pin;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** F-075: the node canvas's view, hit tests, box select, frame all and link drags. */
class GraphCanvasMathTest {

    @TempDir
    Path temp;

    private static GraphDocument.Node node(String id, String type, float x, float y) {
        return new GraphDocument.Node(0, id, type, id, true, Map.of(), x, y);
    }

    @Test
    void zoomKeepsThePointUnderTheMouseAndStaysInRange() {
        GraphCanvasMath.View v = new GraphCanvasMath.View();
        float gx = v.graphX(100f, 400f);
        float gy = v.graphY(50f, 300f);
        v.zoomAt(1.5f, 100f, 50f, 400f, 300f);
        assertThat(v.zoom).isEqualTo(1.5f);
        assertThat(v.graphX(100f, 400f)).isCloseTo(gx, within(0.001f));
        assertThat(v.graphY(50f, 300f)).isCloseTo(gy, within(0.001f));
        for (int i = 0; i < 40; i++) {
            v.zoomAt(1.1f, 0, 0, 0, 0);
        }
        assertThat(v.zoom).isEqualTo(GraphCanvasMath.MAX_ZOOM);
        for (int i = 0; i < 80; i++) {
            v.zoomAt(0.9f, 0, 0, 0, 0);
        }
        assertThat(v.zoom).isEqualTo(GraphCanvasMath.MIN_ZOOM);
        v.zoom = 1f;
        v.panX = 0f;
        v.pan(10f, -5f);
        assertThat(v.screenX(0f, 0f)).isEqualTo(10f);
        assertThat(v.screenY(0f, 0f)).isEqualTo(v.panY);
    }

    @Test
    void boxesPinsAndHits() {
        List<Box> boxes = GraphCanvasMath.boxes(List.of(node("a", "cave", 0, 0), node("m", "merge", 300, 0),
                node("out", "output", 600, 0)));
        Box a = boxes.get(0);
        Box m = boxes.get(1);
        Box out = boxes.get(2);
        assertThat(a.ports()).containsExactly("in");
        assertThat(m.ports()).containsExactly("a", "b");
        assertThat(m.h()).isGreaterThan(a.h());
        assertThat(out.outputPin()).as("the output node has no output pin").isNull();
        assertThat(GraphCanvasMath.hitBox(boxes, 10, 10).id()).isEqualTo("a");
        assertThat(GraphCanvasMath.hitBox(boxes, 200, 10)).isNull();

        float[] o = a.outputPin();
        assertThat(GraphCanvasMath.hitPin(boxes, o[0] + 2, o[1] - 2, 6f)).isEqualTo(new Pin("a", GraphCanvasMath.OUT));
        float[] b = m.inputPin(1);
        assertThat(GraphCanvasMath.hitPin(boxes, b[0], b[1] + 1, 6f)).isEqualTo(new Pin("m", "b"));
        assertThat(GraphCanvasMath.hitPin(boxes, 80, 30, 6f)).isNull();
    }

    @Test
    void topmostBoxWinsAndBoxSelectTouches() {
        List<Box> boxes = GraphCanvasMath.boxes(List.of(node("under", "cave", 0, 0), node("over", "cave", 20, 10)));
        assertThat(GraphCanvasMath.hitBox(boxes, 30, 20).id()).isEqualTo("over");
        assertThat(GraphCanvasMath.boxSelect(boxes, -10, -10, 5, 5)).containsExactly("under");
        assertThat(GraphCanvasMath.boxSelect(boxes, 400, 400, 10, 15)).containsExactly("under", "over");
        assertThat(GraphCanvasMath.boxSelect(boxes, 500, 500, 600, 600)).isEmpty();
    }

    @Test
    void frameAllFitsEveryBox() {
        List<Box> boxes = GraphCanvasMath.boxes(List.of(node("a", "cave", -500, 0), node("b", "cave", 1500, 900)));
        GraphCanvasMath.View v = new GraphCanvasMath.View();
        GraphCanvasMath.frameAll(v, boxes, 800, 500);
        float[] r = GraphCanvasMath.bounds(boxes);
        assertThat(v.screenX(0, r[0])).isBetween(0f, 800f);
        assertThat(v.screenX(0, r[2])).isBetween(0f, 800f);
        assertThat(v.screenY(0, r[1])).isBetween(0f, 500f);
        assertThat(v.screenY(0, r[3])).isBetween(0f, 500f);
        assertThat(v.zoom).isBetween(GraphCanvasMath.MIN_ZOOM, 1f);
        GraphCanvasMath.frameAll(v, List.of(), 800, 500);
        assertThat(v.zoom).isEqualTo(1f);
    }

    @Test
    void linksAreCurvesYouCanClick() {
        float[] c = GraphCanvasMath.link(0, 0, 200, 100);
        assertThat(GraphCanvasMath.bezier(c, 0f)).containsExactly(0f, 0f);
        assertThat(GraphCanvasMath.bezier(c, 1f)).containsExactly(200f, 100f);
        float[] mid = GraphCanvasMath.bezier(c, 0.5f);
        assertThat(GraphCanvasMath.distanceToLink(c, mid[0], mid[1])).isLessThan(1f);
        assertThat(GraphCanvasMath.distanceToLink(c, 0, 100)).isGreaterThan(20f);
    }

    @Test
    void dragsFromPinsConnectMoveAndDisconnect() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
        GraphDocument doc = GraphDocument.load(assets.resolve("levelgen/flooded_dungeon.graph.json"));
        // output pin onto the input of another node: connect
        GraphCanvas.finishLink(doc, new Pin("base", GraphCanvasMath.OUT), null, new Pin("caves", "in"));
        assertThat(doc.node("caves").inputs()).containsEntry("in", "base");
        // an input pin's link dropped on nothing: disconnect
        GraphCanvas.finishLink(doc, new Pin("caves", "in"), "base", null);
        assertThat(doc.node("caves").inputs()).isEmpty();
        // an input pin dragged onto an output pin: connect the other way round
        GraphCanvas.finishLink(doc, new Pin("caves", "in"), null, new Pin("base", GraphCanvasMath.OUT));
        assertThat(doc.node("caves").inputs()).containsEntry("in", "base");
        // an input pin's link moved to another input: b of the merge now reads base
        GraphCanvas.finishLink(doc, new Pin("caves", "in"), "base", new Pin("flood", "b"));
        assertThat(doc.node("caves").inputs()).isEmpty();
        assertThat(doc.node("flood").inputs()).containsEntry("b", "base");
        // onto its own node: nothing
        int v = doc.version();
        GraphCanvas.finishLink(doc, new Pin("base", GraphCanvasMath.OUT), null, new Pin("base", "in"));
        assertThat(doc.version()).isEqualTo(v);
    }
}
