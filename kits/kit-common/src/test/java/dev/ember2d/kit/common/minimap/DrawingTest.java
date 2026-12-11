package dev.ember2d.kit.common.minimap;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
import dev.ember2d.input.Input;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The minimap painter into a recording batch, and the full map's pan, zoom and markers (F-081). */
class DrawingTest {

    final MinimapData world = MinimapData.ofWorld(Maps.castle(), 20f, 12f, Maps::room);
    final TextureRegion white = new TextureRegion();
    final MinimapStyle style = MinimapStyle.plain(white);
    final List<float[]> rects = new ArrayList<>();
    final List<Color> colours = new ArrayList<>();
    final Color current = new Color(Color.WHITE);

    /** Records draw(region, x, y, w, h) calls with the colour set at the time. */
    final Batch batch = (Batch) Proxy.newProxyInstance(Batch.class.getClassLoader(), new Class<?>[] {Batch.class},
            (proxy, m, args) -> {
                switch (m.getName()) {
                    case "draw" -> {
                        if (args.length == 5 && args[0] instanceof TextureRegion) {
                            rects.add(new float[] {(Float) args[1], (Float) args[2], (Float) args[3], (Float) args[4]});
                            colours.add(new Color(current));
                        }
                        return null;
                    }
                    case "setColor" -> {
                        if (args.length == 1) {
                            current.set((Color) args[0]);
                        } else {
                            current.set((Float) args[0], (Float) args[1], (Float) args[2], (Float) args[3]);
                        }
                        return null;
                    }
                    case "getColor" -> {
                        return current;
                    }
                    case "getPackedColor" -> {
                        return current.toFloatBits();
                    }
                    case "setPackedColor" -> {
                        Color.abgr8888ToColor(current, (Float) args[0]);
                        return null;
                    }
                    default -> {
                        return m.getReturnType() == boolean.class ? false : m.getReturnType() == float.class ? 0f
                                : m.getReturnType() == int.class ? 0 : null;
                    }
                }
            });

    @Test
    void onlyShownCellsAreDrawnWithTheirStateColour() {
        Exploration e = new Exploration(world);
        MinimapPainter p = new MinimapPainter();
        p.draw(batch, world, e, style, 0f, 0f, 96f, 64f, 10f, -6f, style.pixelsPerUnit(world), Float.NaN, Float.NaN, 1f);
        assertThat(p.drawnCells).as("nothing explored").isZero();
        assertThat(rects).isEmpty();

        e.visit(10f, -6f);   // hall visited, gallery seen
        p.draw(batch, world, e, style, 0f, 0f, 96f, 64f, 10f, -6f, style.pixelsPerUnit(world), 10f, -6f, 1f);
        assertThat(p.drawnCells).as("hall and the gallery's first cells in the 96 x 64 box").isEqualTo(3);
        // the hall's cell: 12 px wide, centred in the box
        float[] hall = rects.get(0);
        assertThat(hall[0]).isEqualTo(42f);
        assertThat(hall[1]).isCloseTo(32f - 3.6f, org.assertj.core.data.Offset.offset(1e-4f));
        assertThat(hall[2]).isEqualTo(12f);
        assertThat(hall[3]).isCloseTo(7.2f, org.assertj.core.data.Offset.offset(1e-4f));
        assertThat(colours.get(0)).isEqualTo(style.visited);
        assertThat(colours).contains(style.seen);
        // the hall's three walls are drawn, the exit side is open
        long walls = colours.stream().filter(c -> c.equals(style.wall)).count();
        assertThat(walls).isEqualTo(3);
        // the save icon, the chest and the door icon, and the player dot last
        assertThat(colours.get(colours.size() - 1)).isEqualTo(style.player);
        float[] player = rects.get(rects.size() - 1);
        assertThat(player[0] + player[2] / 2f).isEqualTo(48f);
        assertThat(player[1] + player[3] / 2f).isEqualTo(32f);
    }

    @Test
    void theCornerViewOnlyCoversItsBox() {
        MinimapData big = MinimapData.ofColours(filled(200, 200), 200, 200, 1f, 1f);
        Exploration e = new Exploration(big);
        e.reveal(new com.badlogic.gdx.math.Rectangle(0f, 0f, 200f, 200f));
        MinimapPainter p = new MinimapPainter();
        p.draw(batch, big, e, style, 0f, 0f, 96f, 64f, 100f, 100f, style.pixelsPerUnit(big), Float.NaN, Float.NaN, 1f);
        assertThat(p.drawnCells).as("2 px dots: 49 x 33 blocks touch the box, not 40,000").isEqualTo(49 * 33);
    }

    static int[] filled(int w, int h) {
        int[] c = new int[w * h];
        java.util.Arrays.fill(c, 0x808080FF);
        return c;
    }

    @Test
    void theFullMapFitsPansZoomsAndPlacesMarkers() {
        withApp(this::fullMap);
    }

    /** Scene2D's gesture detector keeps a reference to Gdx.app; a stand-in is enough without a window. */
    static void withApp(Runnable body) {
        com.badlogic.gdx.Application old = com.badlogic.gdx.Gdx.app;
        com.badlogic.gdx.Gdx.app = (com.badlogic.gdx.Application) Proxy.newProxyInstance(
                com.badlogic.gdx.Application.class.getClassLoader(), new Class<?>[] {com.badlogic.gdx.Application.class},
                (proxy, m, args) -> m.getReturnType() == boolean.class ? false : m.getReturnType() == int.class ? 0
                        : m.getReturnType() == long.class ? 0L : null);
        try {
            body.run();
        } finally {
            com.badlogic.gdx.Gdx.app = old;
        }
    }

    void fullMap() {
        Exploration e = new Exploration(world);
        FullMapView view = new FullMapView(world, e, style);
        view.setSize(320f, 180f);
        assertThat(view.isOpen()).isFalse();
        view.setPlayer(10f, -6f);
        assertThat(view.toggle()).isTrue();
        assertThat(view.centreX()).isEqualTo(10f);
        // the map is 80 x 48 units: fitted by height, 180 / 48 * 0.9
        assertThat(view.ppu()).isEqualTo(180f / 48f * 0.9f);
        view.setZoom(10f);
        assertThat(view.zoom()).isEqualTo(FullMapView.MAX_ZOOM);
        view.setZoom(0.2f);
        assertThat(view.zoom()).isEqualTo(1f);
        view.pan(-500f, 0f);
        assertThat(view.centreX()).as("kept on the map").isEqualTo(0f);
        Vector2 w = view.toWorld(160f, 90f, new Vector2());
        assertThat(w.x).isEqualTo(0f);

        assertThat(view.toggleMarker(20f, -20f)).isTrue();
        assertThat(e.markers()).hasSize(1);
        assertThat(view.toggleMarker(20.5f, -20f)).as("a tap on a marker removes it").isFalse();
        assertThat(e.markers()).isEmpty();

        view.update(input(Set.of("move", "map_zoom_in"), 1f), 0.5f);
        assertThat(view.centreX()).as("the axis pans right").isGreaterThan(0f);
        assertThat(view.zoom()).isGreaterThan(1f);
        view.close();
        float x = view.centreX();
        view.update(input(Set.of("move"), 1f), 0.5f);
        assertThat(view.centreX()).as("closed: no input").isEqualTo(x);
    }

    @Test
    void touchesOnTheOnScreenControlsAreNotTheMaps() {
        withApp(this::touchControls);
    }

    void touchControls() {
        FullMapView view = new FullMapView(world, new Exploration(world), style);
        assertThat(view.overTouchControl(100f, 50f)).as("no input yet").isFalse();
        view.update(input(Set.of("map"), 0f), 0f);
        // the "map" button: a circle of radius 24 at (100, 50) window pixels, y up
        assertThat(view.overTouchControl(100f, 50f)).isTrue();
        assertThat(view.overTouchControl(118f, 62f)).isTrue();
        assertThat(view.overTouchControl(130f, 50f)).as("outside the circle").isFalse();
        assertThat(view.overTouchControl(300f, 150f)).isFalse();
    }

    /**
     * An input whose axis points right and whose actions are all held; its touch controls are on, with one button
     * "map" at (100, 50), radius 24.
     */
    static Input input(Set<String> names, float axisX) {
        return (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
                (proxy, m, args) -> switch (m.getName()) {
                    case "touchControlsActive" -> true;
                    case "touchControlNames" -> java.util.List.of("map");
                    case "touchControlCircle" -> {
                        if (!"map".equals(args[0])) {
                            yield false;
                        }
                        ((com.badlogic.gdx.math.Vector3) args[1]).set(100f, 50f, 24f);
                        yield true;
                    }
                    case "hasAction" -> names.contains((String) args[0]);
                    case "pressed" -> names.contains((String) args[0]);
                    case "axis2" -> ((Vector2) args[1]).set(axisX, 0f);
                    default -> m.getReturnType() == boolean.class ? false : m.getReturnType() == float.class ? 0f
                            : m.getReturnType() == int.class ? 0 : null;
                });
    }
}
