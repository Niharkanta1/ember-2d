package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.type.ImInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Draws the room tools (F-074) in a real ImGui context without a window: a drag with the Connector tool on a room
 * map's connectors layer, and the New Room dialog.
 */
class RoomDrawTest {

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
    }

    private static final MapEditorPanel.Host HOST = new MapEditorPanel.Host() {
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
    };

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

    private static void frame(ObjectLayerView view, float x, float y, boolean down) {
        ImGuiIO io = ImGui.getIO();
        io.setMousePos(x, y);
        io.setMouseDown(0, down);
        ImGui.newFrame();
        ImGui.begin("Map");
        view.drawToolbar(HOST);
        ImGui.newLine();
        view.drawSide(HOST);
        view.drawOverlays(ImGui.getWindowDrawList(), CANVAS, HOST);
        view.handleInput(CANVAS, true, ImGui.isMouseClicked(0), false);
        ImGui.end();
        ImGui.render();
    }

    @Test
    void theConnectorToolPlacesAnOpeningOnTheEdge() throws IOException {
        Path rooms = temp.resolve("rooms");
        Files.createDirectories(rooms);
        Path demo = MapTestSupport.repoRoot().resolve("demos/demo-level-graphs/core/assets");
        Files.copy(demo.resolve("rooms/hall.tmx"), rooms.resolve("hall.tmx"));
        Files.createDirectories(temp.resolve("maps"));
        Files.copy(demo.resolve("maps/dungeon.tsx"), temp.resolve("maps/dungeon.tsx"));
        Files.copy(demo.resolve("maps/dungeon.png"), temp.resolve("maps/dungeon.png"));
        MapEditorSession session = MapEditorSession.open(rooms.resolve("hall.tmx"), null);
        session.layerPath(RoomView.CONNECTORS);
        session.objectTool(MapEditorSession.ObjectTool.RECTANGLE);
        ObjectLayerView view = new ObjectLayerView(session);
        float[] a = CANVAS.screen(RoomView.CONNECTORS, 3f, 66f);
        float[] b = CANVAS.screen(RoomView.CONNECTORS, 5f, 76f);
        frame(view, a[0], a[1], false);
        frame(view, a[0], a[1], true);
        frame(view, b[0], b[1], true);
        frame(view, b[0], b[1], false);
        assertThat(session.objects()).hasSize(3);
        MapObjectData c = session.selectedObjects().get(0);
        assertThat(List.of(c.x(), c.y(), c.width(), c.height())).containsExactly(0f, 64f, 16f, 16f);
        assertThat(c.properties().get("side").value()).isEqualTo("left");
        assertThatCode(() -> frame(view, 5f, 5f, false)).doesNotThrowAnyException();
        assertThat(view.problem()).isNull();
    }

    @Test
    void theNewRoomDialogDraws() throws IOException {
        Path maps = temp.resolve("maps");
        Files.createDirectories(maps);
        Path demo = MapTestSupport.repoRoot().resolve("demos/demo-level-graphs/core/assets");
        Files.copy(demo.resolve("maps/dungeon.tsx"), maps.resolve("dungeon.tsx"));
        NewRoomDialog dialog = new NewRoomDialog();
        dialog.open(temp);
        assertThatCode(() -> {
            for (int i = 0; i < 3; i++) {
                ImGui.newFrame();
                ImGui.begin("Dialogs");
                dialog.draw(file -> { });
                ImGui.end();
                ImGui.render();
            }
        }).doesNotThrowAnyException();
    }
}
