package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.editor.io.JsonTree;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** F-075: the Level Graph tab's document: lossless reading and writing, edits, undo and the problems of parse. */
class GraphDocumentTest {

    @TempDir
    Path temp;
    private Path assets;

    @BeforeEach
    void copy() throws IOException {
        assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
    }

    private GraphDocument flooded() throws IOException {
        return GraphDocument.load(assets.resolve("levelgen/flooded_dungeon.graph.json"));
    }

    @Test
    void unchangedFilesSaveByteForByte() throws IOException {
        for (String name : List.of("flooded_dungeon", "dungeon_graph", "platformer")) {
            Path file = assets.resolve("levelgen/" + name + ".graph.json");
            String before = Files.readString(file, StandardCharsets.UTF_8);
            GraphDocument doc = GraphDocument.load(file);
            assertThat(doc.text()).as(name).isEqualTo(before);
            assertThat(doc.dirty()).isFalse();
            assertThat(doc.problems()).as(name).isEmpty();
        }
    }

    @Test
    void readsNodesHeaderAndParams() throws IOException {
        GraphDocument doc = flooded();
        assertThat(doc.nodes()).extracting(GraphDocument.Node::id).containsExactly("base", "dungeon", "caves",
                "flood", "water", "enemies", "playable", "out");
        GraphDocument.Node flood = doc.node("flood");
        assertThat(flood.merge()).isTrue();
        assertThat(flood.inputs()).containsExactly(Map.entry("a", "dungeon"), Map.entry("b", "caves"));
        assertThat(flood.x()).isEqualTo(440f);
        assertThat(doc.width()).isEqualTo(56);
        assertThat(doc.height()).isEqualTo(40);
        assertThat(doc.kinds()).containsExactly("empty", "floor", "wall", "water");
        assertThat(doc.tiles()).isEqualTo("map.tiles_flooded");
        assertThat(doc.attempts()).isEqualTo(30);
        assertThat(doc.params()).extracting(GraphDocument.Param::name).containsExactly("rooms", "loops", "lakes");
        assertThat(NodeForm.reference(doc.params("caves").get("fill"))).isEqualTo("lakes");
        assertThat(doc.params("caves")).doesNotContainKeys("id", "type", "editor");
    }

    @Test
    void editsAreUndoableAndSavedFilesParse() throws IOException {
        GraphDocument doc = flooded();
        String original = doc.text();
        int v = doc.version();
        // add and connect a node between "water" and "enemies"
        String id = doc.addNode("decorate", 700, 200);
        assertThat(id).isEqualTo("decorate");
        doc.connect("water", id, GraphDocument.IN);
        doc.connect(id, "enemies", GraphDocument.IN);
        doc.setParam(id, "layer", JsonTree.Node.string("floor"));
        doc.setParam(id, "tiles", NodeForm.value(dev.ember2d.kit.procgen.ParamInfo.Type.LIST, "[61, 62]"));
        assertThat(doc.node("enemies").inputs()).containsEntry("in", id);
        assertThat(doc.problems()).isEmpty();
        // move, bypass, label, a form value
        doc.moveNodes(Map.of(id, new float[] {720.4f, 210.6f}));
        assertThat(doc.node(id).x()).isEqualTo(720f);
        assertThat(doc.node(id).y()).isEqualTo(211f);
        doc.setEnabled("caves", false);
        assertThat(doc.node("caves").enabled()).isFalse();
        doc.setLabel("caves", "Lakes");
        assertThat(doc.node("caves").label()).isEqualTo("Lakes");
        doc.setParam("caves", "smooth", JsonTree.Node.number(5));
        assertThat(doc.problems()).isEmpty();
        assertThat(doc.version()).isGreaterThan(v);

        // a new field goes before "editor"; the bypass after "type"
        String text = doc.text();
        assertThat(text.indexOf("\"layer\"")).isLessThan(text.indexOf("\"editor\"", text.indexOf("\"decorate\"")));
        int caves = text.indexOf("\"id\": \"caves\"");
        assertThat(text.indexOf("\"enabled\": false", caves)).isLessThan(text.indexOf("\"fill\"", caves));

        // save, read back, parse
        doc.save(null);
        assertThat(doc.dirty()).isFalse();
        GraphDocument again = GraphDocument.load(doc.file());
        assertThat(again.text()).isEqualTo(text);
        assertThat(again.problems()).isEmpty();

        // undo everything, back to the original text
        while (doc.canUndo()) {
            doc.undo();
        }
        assertThat(doc.text()).isEqualTo(original);
        doc.redo();
        assertThat(doc.node("decorate")).isNotNull();
    }

    @Test
    void deletingDisconnectsAndProblemsNameTheNode() throws IOException {
        GraphDocument doc = flooded();
        doc.removeNodes(List.of("playable"));
        assertThat(doc.node("playable")).isNull();
        assertThat(doc.node("out").inputs()).isEmpty();
        assertThat(doc.problems()).anySatisfy(p -> {
            assertThat(p.message()).contains("output needs an input");
            assertThat(p.nodeId()).isEqualTo("out");
        });
        doc.undo();
        assertThat(doc.problems()).isEmpty();
        doc.disconnect("flood", "b");
        assertThat(doc.node("flood").inputs()).containsOnlyKeys("a");
        assertThat(doc.problems()).anyMatch(p -> "flood".equals(p.nodeId()) && p.message().contains("a and b"));
    }

    @Test
    void linksRefuseLoopsAndUnknownPorts() throws IOException {
        GraphDocument doc = flooded();
        assertThatThrownBy(() -> doc.connect("out", "base", GraphDocument.IN)).hasMessageContaining("loop");
        assertThatThrownBy(() -> doc.connect("base", "base", GraphDocument.IN)).hasMessageContaining("loop");
        assertThatThrownBy(() -> doc.connect("base", "flood", GraphDocument.IN)).hasMessageContaining("no input");
        doc.connect("base", "flood", "b");
        assertThat(doc.node("flood").inputs()).containsExactly(Map.entry("a", "dungeon"), Map.entry("b", "base"));
    }

    @Test
    void renameFollowsLinksAndUnknownFieldsAreKept() throws IOException {
        GraphDocument doc = flooded();
        doc.setParam("caves", "comment", JsonTree.Node.string("kept"));
        doc.renameNode("caves", "lakes");
        assertThat(doc.node("flood").inputs()).containsEntry("b", "lakes");
        assertThatThrownBy(() -> doc.renameNode("lakes", "dungeon")).hasMessageContaining("already");
        assertThatThrownBy(() -> doc.renameNode("lakes", "a/b")).hasMessageContaining("letters");
        assertThatThrownBy(() -> doc.setParam("lakes", "in", JsonTree.Node.string("x")))
                .isInstanceOf(IllegalArgumentException.class);
        doc.setParam("lakes", "fill", JsonTree.Node.number("0.6"));
        assertThat(doc.params("lakes").get("comment").text).isEqualTo("kept");
        assertThat(doc.text()).contains("\"comment\": \"kept\"");
    }

    @Test
    void duplicateAndPasteGiveNewIdsAndKeepInnerLinks() throws IOException {
        GraphDocument doc = flooded();
        List<String> made = doc.duplicate(List.of("water", "enemies"));
        assertThat(made).containsExactly("water2", "enemies2");
        assertThat(doc.node("enemies2").inputs()).containsEntry("in", "water2");
        assertThat(doc.node("water2").inputs()).containsEntry("in", "flood");
        assertThat(doc.node("water2").x()).isEqualTo(doc.node("water").x() + 40f);
        String clip = doc.copy(List.of("enemies"));
        GraphDocument other = GraphDocument.load(assets.resolve("levelgen/dungeon_graph.graph.json"));
        List<String> pasted = other.paste(clip, 0, 0);
        assertThat(pasted).hasSize(1);
        assertThat(other.node(pasted.get(0)).inputs()).as("a link to a node the graph lacks is dropped").isEmpty();
        assertThat(other.paste("not json", 0, 0)).isEmpty();
    }

    @Test
    void headerAndDeclaredParameters() throws IOException {
        GraphDocument doc = flooded();
        doc.setSize(60, 44);
        doc.setTileSize(32);
        doc.setAttempts(12);
        doc.setTiles(" ");
        assertThat(doc.tiles()).isNull();
        doc.setTiles("map.tiles_flooded");
        doc.setKinds(List.of("empty", "floor", "wall", "water", "lava"));
        int i = doc.addParam("depthBonus");
        doc.setParamField(i, "type", "float");
        doc.setParamField(i, "default", "0.5");
        doc.setParamField(i, "min", "0");
        doc.setParamField(i, "max", "");
        assertThat(doc.params().get(i)).isEqualTo(new GraphDocument.Param("depthBonus", "float", "0.5", "0", null));
        assertThat(doc.width()).isEqualTo(60);
        assertThat(doc.tileSize()).isEqualTo(32);
        assertThat(doc.attempts()).isEqualTo(12);
        assertThat(doc.problems()).isEmpty();
        assertThat(doc.text()).contains("\"size\": [\n  60,\n  44\n ]");   // the file's multi-line layout is kept
        doc.removeParam(i);
        assertThat(doc.params()).hasSize(3);
        assertThatThrownBy(() -> doc.setParamField(0, "name", "")).hasMessageContaining("required");
    }

    @Test
    void theViewIsSavedUnderEditorAndGamesIgnoreIt() throws IOException {
        GraphDocument doc = flooded();
        assertThat(doc.view()).isNull();
        doc.save(new float[] {0.75f, 12.4f, -30f});
        assertThat(doc.dirty()).isFalse();
        GraphDocument again = GraphDocument.load(doc.file());
        assertThat(again.view()).containsExactly(0.75f, 12f, -30f);
        assertThat(again.problems()).isEmpty();
        assertThat(again.text().indexOf("\"editor\"")).isLessThan(again.text().indexOf("\"nodes\""));
    }

    @Test
    void gameStepsAreAcceptedUnchecked() throws IOException {
        GraphDocument doc = flooded();
        String id = doc.addNode("spawn_boss", 0, 300);
        doc.connect("enemies", id, GraphDocument.IN);
        doc.connect(id, "playable", GraphDocument.IN);
        doc.setParam(id, "hp", JsonTree.Node.number(40));
        assertThat(doc.gameTypes()).containsExactly("spawn_boss");
        assertThat(doc.problems()).isEmpty();
        assertThat(doc.registry().info("spawn_boss")).isNull();
    }

    @Test
    void templatesParse() throws IOException {
        for (GraphTemplates.Template t : GraphTemplates.all()) {
            GraphDocument doc = GraphDocument.create(temp.resolve(t.name() + ".graph.json"),
                    GraphTemplates.text(t, "rooms/slots"));
            assertThat(doc.problems()).as(t.title).isEmpty();
            assertThat(doc.dirty()).isTrue();
            assertThat(doc.nodes()).anyMatch(n -> n.type().equals("output"));
        }
    }
}
