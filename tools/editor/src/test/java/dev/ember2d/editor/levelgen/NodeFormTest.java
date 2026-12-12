package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.kit.procgen.ParamInfo;
import dev.ember2d.kit.procgen.ParamInfo.Type;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepInfo;
import dev.ember2d.kit.procgen.StepRegistry;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** F-075: the node form's values: each type's text to JSON, references, and values the game's parser accepts. */
class NodeFormTest {

    @TempDir
    Path temp;

    @Test
    void textBecomesTheTypesValue() {
        assertThat(NodeForm.value(Type.INT, " 7 ").text).isEqualTo("7");
        assertThat(NodeForm.value(Type.FLOAT, "0.600").text).isEqualTo("0.6");
        assertThat(NodeForm.value(Type.FLOAT, "3").text).isEqualTo("3");
        assertThat(NodeForm.value(Type.BOOL, "false").type).isEqualTo(JsonTree.Type.BOOLEAN);
        assertThat(NodeForm.value(Type.KIND, "water").type).isEqualTo(JsonTree.Type.STRING);
        JsonTree.Node kinds = NodeForm.value(Type.KIND_LIST, "floor, water,");
        assertThat(kinds.items).extracting(n -> n.text).containsExactly("floor", "water");
        assertThat(NodeForm.value(Type.LIST, "[1, 4]").items).hasSize(2);
        assertThat(NodeForm.value(Type.OBJECT, "{\"wall\": [43]}").get("wall")).isNotNull();
        assertThat(NodeForm.value(Type.INT, "  ")).as("blank: the step's default").isNull();
        assertThatThrownBy(() -> NodeForm.value(Type.INT, "1.5")).hasMessageContaining("whole number");
        assertThatThrownBy(() -> NodeForm.value(Type.FLOAT, "NaN")).hasMessageContaining("finite");
        assertThatThrownBy(() -> NodeForm.value(Type.BOOL, "yes")).hasMessageContaining("true or false");
        assertThatThrownBy(() -> NodeForm.value(Type.LIST, "{}")).hasMessageContaining("list");
        assertThatThrownBy(() -> NodeForm.value(Type.OBJECT, "[")).hasMessageContaining("JSON object");
        assertThat(NodeForm.raw("[1, 2]").type).isEqualTo(JsonTree.Type.ARRAY);
        assertThat(NodeForm.raw("plain words").text).isEqualTo("plain words");
    }

    @Test
    void referencesAndCompatibleParameters() {
        JsonTree.Node ref = NodeForm.referenceTo("lakes");
        assertThat(NodeForm.reference(ref)).isEqualTo("lakes");
        assertThat(NodeForm.text(Type.OBJECT, ref)).isEqualTo("{ \"$\": \"lakes\" }");
        assertThat(NodeForm.reference(JsonTree.Node.string("lakes"))).isNull();
        assertThat(NodeForm.compatible(Type.FLOAT, "int")).isTrue();
        assertThat(NodeForm.compatible(Type.INT, "float")).isFalse();
        assertThat(NodeForm.compatible(Type.KIND, "string")).isTrue();
        assertThat(NodeForm.compatible(Type.LIST, "string")).isFalse();
    }

    @Test
    void everyDefaultIsAValueTheFormCanWrite() {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        for (String name : steps.names()) {
            for (ParamInfo p : steps.info(name).params()) {
                if (p.defaultValue() != null) {
                    JsonTree.Node v = NodeForm.value(p.type(), p.defaultValue());
                    assertThat(v).as(name + "." + p.name()).isNotNull();
                    assertThat(NodeForm.value(p.type(), NodeForm.text(p.type(), v)).sameAs(v))
                            .as(name + "." + p.name() + " round trip").isTrue();
                }
            }
        }
    }

    /** Every described field of the demos' graphs, written back through the form, gives a graph that parses. */
    @Test
    void formValuesAreValuesTheParserAccepts() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        int written = 0;
        for (String name : List.of("flooded_dungeon", "dungeon_graph", "platformer")) {
            GraphDocument doc = GraphDocument.load(assets.resolve("levelgen/" + name + ".graph.json"));
            String before = doc.text();
            for (GraphDocument.Node n : doc.nodes()) {
                StepInfo info = steps.info(n.type());
                for (Map.Entry<String, JsonTree.Node> f : doc.params(n.id()).entrySet()) {
                    ParamInfo p = info.param(f.getKey());
                    if (p == null || NodeForm.reference(f.getValue()) != null) {
                        continue;
                    }
                    doc.setParam(n.id(), f.getKey(), NodeForm.value(p.type(), NodeForm.text(p.type(),
                            f.getValue())));
                    written++;
                }
            }
            assertThat(doc.problems()).as(name).isEmpty();
            assertThat(doc.text()).as(name + ": the form writes the values as they were").isEqualTo(before);
        }
        assertThat(written).isGreaterThan(30);
    }
}
