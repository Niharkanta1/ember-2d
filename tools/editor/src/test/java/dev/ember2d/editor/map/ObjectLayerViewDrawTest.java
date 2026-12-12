package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import dev.ember2d.editor.scene.ComponentSchemaDocument;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.type.ImInt;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Draws the Map tab's object view (F-074) in a real ImGui context without a window: toolbar, object list, inspector
 * with typed prefab fields, the canvas overlays and a click with each tool.
 */
class ObjectLayerViewDrawTest {

    @TempDir
    Path temp;

    @BeforeEach
    void createContext() {
        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setIniFilename(null);   // never write imgui.ini from a test
        io.setDisplaySize(1280, 720);
        io.setDeltaTime(1f / 60f);
        io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
    }

    @AfterEach
    void destroyContext() {
        ImGui.destroyContext();
        MapEditorSession.clearObjectClipboard();
    }

    private static MapEditorPanel.Host host(ComponentSchemaDocument schema) {
        return new MapEditorPanel.Host() {
            @Override
            public List<Path> gameMaps() {
                return List.of();
            }

            @Override
            public List<String> sceneRenderLayers() {
                return List.of();
            }

            @Override
            public String tiledPath() {
                return null;
            }

            @Override
            public void tiledPathChanged(String path) {
            }

            @Override
            public List<Path> autotileTables() {
                return List.of();
            }

            @Override
            public Path autotileTileset(Path table) {
                return null;
            }

            @Override
            public List<String> prefabIds() {
                return List.of("walker", "plain");
            }

            @Override
            public ComponentSchemaDocument componentSchema() {
                return schema;
            }
        };
    }

    /** A canvas at 2 screen pixels per map pixel, origin at (100, 50). */
    private static final ObjectLayerView.Canvas CANVAS = new ObjectLayerView.Canvas() {
        @Override
        public float[] screen(String layer, float px, float py) {
            return new float[] {100f + px * 2f, 50f + py * 2f};
        }

        @Override
        public float[] map(String layer, float sx, float sy) {
            return new float[] {(sx - 100f) / 2f, (sy - 50f) / 2f};
        }

        @Override
        public float zoom() {
            return 2f;
        }
    };

    private void frame(ObjectLayerView view, MapEditorPanel.Host host, float mouseX, float mouseY, boolean down) {
        ImGuiIO io = ImGui.getIO();
        io.setMousePos(mouseX, mouseY);
        io.setMouseDown(0, down);
        ImGui.newFrame();
        ImGui.begin("Map");
        view.drawToolbar(host);
        ImGui.newLine();
        view.drawSide(host);
        view.drawOverlays(ImGui.getWindowDrawList(), CANVAS, host);
        view.handleInput(CANVAS, true, ImGui.isMouseClicked(0), false);
        ImGui.end();
        ImGui.render();
    }

    @Test
    void drawsAndPlacesWithEachTool() throws IOException {
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("test-map.tmx"),
                MapTestSupport.fixtures().resolve("test-tiles.png"), MapTestSupport.fixtures().resolve("test-sky.png"));
        MapEditorSession session = MapEditorSession.open(temp.resolve("test-map.tmx"), null);
        session.layerPath("entities");
        ComponentSchemaDocument schema = ComponentSchemaDocument.parse(ObjectInspectorTest.SCHEMA, "schema.json");
        MapEditorPanel.Host host = host(schema);
        ObjectLayerView view = new ObjectLayerView(session);

        // Point tool: a click at map (40, 24) -> snapped to half tiles (40, 24)
        session.objectTool(MapEditorSession.ObjectTool.POINT);
        session.newObjectType("walker");
        float[] at = CANVAS.screen("entities", 40f, 24f);
        frame(view, host, at[0], at[1], false);
        frame(view, host, at[0], at[1], true);
        frame(view, host, at[0], at[1], false);
        assertThat(session.objects()).hasSize(2);
        MapObjectData point = session.objectOps().object(2);
        assertThat(point.type()).isEqualTo("walker");
        assertThat(List.of(point.x(), point.y())).containsExactly(40f, 24f);

        // Rectangle tool: a drag from (16, 16) to (48, 30) -> (16, 16) .. (48, 32)
        session.objectTool(MapEditorSession.ObjectTool.RECTANGLE);
        float[] a = CANVAS.screen("entities", 17f, 15f);
        float[] b = CANVAS.screen("entities", 47f, 30f);
        frame(view, host, a[0], a[1], false);
        frame(view, host, a[0], a[1], true);
        frame(view, host, b[0], b[1], true);
        frame(view, host, b[0], b[1], false);
        MapObjectData rect = session.objectOps().object(3);
        assertThat(List.of(rect.x(), rect.y(), rect.width(), rect.height())).containsExactly(16f, 16f, 32f, 16f);

        // Select tool: drag the rectangle one tile to the right
        session.objectTool(MapEditorSession.ObjectTool.SELECT);
        float[] inside = CANVAS.screen("entities", 30f, 24f);
        float[] moved = CANVAS.screen("entities", 46f, 24f);
        frame(view, host, inside[0], inside[1], false);
        frame(view, host, inside[0], inside[1], true);
        frame(view, host, moved[0], moved[1], true);
        frame(view, host, moved[0], moved[1], false);
        assertThat(session.selectedIds()).containsExactly(3);
        assertThat(session.objectOps().object(3).x()).isEqualTo(32f);

        // the inspector with typed fields draws for the selected walker
        session.selectObjects(List.of(2), false);
        assertThatCode(() -> {
            for (int i = 0; i < 3; i++) {
                frame(view, host, 5f, 5f, false);
            }
        }).doesNotThrowAnyException();
        assertThat(view.problem()).isNull();
    }
}
