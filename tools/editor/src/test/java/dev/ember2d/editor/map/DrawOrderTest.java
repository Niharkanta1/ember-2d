package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.core.Time;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SortMode;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Draw Order view (F-056) lists exactly what the runtime draws: the order a recording batch sees from the real
 * {@link TileMapRenderer} drawing each render layer, with groups, hidden layers, the collision layer and an unknown
 * render layer name.
 */
class DrawOrderTest {

    /** Each layer paints one tile in its own column, so a drawn x position names the layer. */
    private static final String[][] LAYERS = {
        {"bg", "background"}, {"front/leaves", null}, {"front/vines", "world"}, {"ground", null},
        {"collision", null}, {"hidden", null}, {"ghosts/ghost", null}, {"odd", "mystery"},
    };

    @TempDir
    Path temp;

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    private Path writeMap() throws IOException {
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("test-tiles.png"));
        StringBuilder sb = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8"?>
                <map version="1.10" orientation="orthogonal" renderorder="right-down" width="8" height="1" \
                tilewidth="16" tileheight="16" infinite="0" nextlayerid="20" nextobjectid="1">
                 <tileset firstgid="1" name="tiles" tilewidth="16" tileheight="16" tilecount="4" columns="4">
                  <image source="test-tiles.png" width="64" height="16"/>
                 </tileset>
                """);
        String openGroup = null;
        for (int i = 0; i < LAYERS.length; i++) {
            String path = LAYERS[i][0];
            String group = path.contains("/") ? path.substring(0, path.indexOf('/')) : null;
            String name = path.substring(path.indexOf('/') + 1);
            if (openGroup != null && !openGroup.equals(group)) {
                sb.append(" </group>\n");
                openGroup = null;
            }
            if (group != null && openGroup == null) {
                sb.append(" <group id=\"").append(10 + i).append("\" name=\"").append(group).append('"')
                        .append(group.equals("ghosts") ? " visible=\"0\"" : "").append(">\n");
                if (group.equals("front")) {
                    sb.append("  <properties><property name=\"renderLayer\" value=\"foreground\"/></properties>\n");
                }
                openGroup = group;
            }
            int[] gids = new int[8];
            gids[i] = 1;
            sb.append("  <layer id=\"").append(i + 1).append("\" name=\"").append(name)
                    .append("\" width=\"8\" height=\"1\"").append(name.equals("hidden") ? " visible=\"0\"" : "")
                    .append(">\n");
            if (LAYERS[i][1] != null) {
                sb.append("   <properties><property name=\"renderLayer\" value=\"").append(LAYERS[i][1])
                        .append("\"/></properties>\n");
            }
            sb.append("   <data encoding=\"csv\">\n").append(TileData.encodeCsv(gids, 8)).append("\n</data>\n");
            sb.append("  </layer>\n");
        }
        if (openGroup != null) {
            sb.append(" </group>\n");
        }
        sb.append("</map>\n");
        Path file = temp.resolve("order.tmx");
        Files.writeString(file, sb.toString());
        return file;
    }

    @Test
    void theViewMatchesWhatTheRuntimeDraws() throws IOException {
        Path file = writeMap();
        MapDocument doc = MapDocument.load(file);
        List<String> renderLayers = List.of("background", "world", "foreground");

        Map<String, List<String>> view = new LinkedHashMap<>();
        for (DrawOrder.DrawOrderEntry e : DrawOrder.of(doc, renderLayers)) {
            assertThat(e.sprites()).isTrue();
            view.put(e.renderLayer(), e.mapLayers());
        }
        assertThat(view).containsExactly(
                Map.entry("background", List.of("bg")),
                Map.entry("world", List.of("front/vines", "ground", "odd")),
                Map.entry("foreground", List.of("front/leaves")));

        assertThat(runtimeOrder(file, renderLayers)).isEqualTo(view);
    }

    @Test
    void assumedOrderIsTheMapsNamesThenWorldThenSpriteLayers() throws IOException {
        MapDocument doc = MapDocument.load(writeMap());
        assertThat(DrawOrder.assumedRenderLayers(doc, List.of("ui", "world")))
                .containsExactly("background", "foreground", "world", "mystery", "ui");
    }

    /** Per render layer, the layers the runtime draws there, from the x of each recorded tile. */
    private static Map<String, List<String>> runtimeOrder(Path file, List<String> renderLayers) {
        MapTestSupport.installGdx();
        TileMap map = MapTestSupport.runtimeMap(file, 16f);
        List<Float> drawnX = new ArrayList<>();
        Batch batch = (Batch) Proxy.newProxyInstance(Batch.class.getClassLoader(), new Class<?>[] {Batch.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getColor" -> new Color(Color.WHITE);
                    case "getPackedColor" -> Color.WHITE.toFloatBits();
                    case "draw" -> {
                        if (args.length == 4 && args[1] instanceof float[] vertices) {
                            drawnX.add(vertices[0]);
                        }
                        yield null;
                    }
                    case "isDrawing" -> true;
                    default -> method.getReturnType() == boolean.class ? false
                            : method.getReturnType() == int.class ? 0 : method.getReturnType() == float.class ? 0f : null;
                });
        OrthographicCamera camera = new OrthographicCamera(16f, 4f);
        camera.position.set(4f, 0.5f, 0f);
        camera.update();
        MaterialLibrary materials = new MaterialLibrary(new MaterialLibrary.Frame() {
            @Override
            public float time() {
                return 0f;
            }

            @Override
            public Rectangle screen(Rectangle out) {
                return out.set(0f, 0f, 16f, 4f);
            }
        });
        List<RenderLayer> layers = new ArrayList<>();
        for (String name : renderLayers) {
            layers.add(new RenderLayer(name, SortMode.Z));
        }
        Renderer renderer = (Renderer) Proxy.newProxyInstance(Renderer.class.getClassLoader(),
                new Class<?>[] {Renderer.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "batch" -> batch;
                    case "worldCamera" -> camera;
                    case "layers" -> layers;
                    case "pixelsPerUnit" -> 16f;
                    case "materialLibrary" -> materials;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        TileMapRenderer tiles = new TileMapRenderer(map, renderer, MapTestSupport.stub(Time.class));
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (String layer : renderLayers) {
            drawnX.clear();
            tiles.drawLayer(layer, batch);
            List<String> names = new ArrayList<>();
            for (float x : drawnX) {
                names.add(LAYERS[Math.round(x)][0]);
            }
            out.put(layer, names);
        }
        return out;
    }
}
