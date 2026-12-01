package dev.ember2d.kit.procgen.build;

import com.badlogic.gdx.utils.Array;
import dev.ember2d.core.PublicApi;

/**
 * The painted tile layers of a generated level (F-040): per layer, a Tiled global tile id per cell (0 for none) of the
 * pipeline's tile source map, in the order they are drawn. Painters write them; {@link MapBuilder} turns them into
 * tile layers.
 */
@PublicApi
public final class TileLayers {

    /** One painted layer. */
    public static final class Layer {
        public final String name;
        final int width;
        final int[] gids;
        /** Layer properties copied to the built layer, for example {@code renderLayer}. */
        public final com.badlogic.gdx.utils.ObjectMap<String, String> properties =
                new com.badlogic.gdx.utils.ObjectMap<>();

        Layer(String name, int width, int height) {
            this.name = name;
            this.width = width;
            gids = new int[width * height];
        }

        public int get(int x, int y) {
            return gids[y * width + x];
        }

        public void set(int x, int y, int gid) {
            gids[y * width + x] = gid;
        }

        public int width() {
            return width;
        }

        public int height() {
            return gids.length / width;
        }

        int[] gids() {
            return gids;
        }
    }

    private final int width;
    private final int height;
    private final Array<Layer> layers = new Array<>();

    public TileLayers(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /** The layer with this name, created (empty) if missing. */
    public Layer layer(String name) {
        for (Layer l : layers) {
            if (l.name.equals(name)) {
                return l;
            }
        }
        Layer l = new Layer(name, width, height);
        layers.add(l);
        return l;
    }

    /** The layer, or null. */
    public Layer find(String name) {
        for (Layer l : layers) {
            if (l.name.equals(name)) {
                return l;
            }
        }
        return null;
    }

    public Array<Layer> all() {
        return layers;
    }

    public void clear() {
        layers.clear();
    }

    /** Copies another set of layers (same size). */
    public void copyFrom(TileLayers other) {
        layers.clear();
        for (Layer l : other.layers) {
            Layer c = layer(l.name);
            System.arraycopy(l.gids, 0, c.gids, 0, l.gids.length);
            c.properties.putAll(l.properties);
        }
    }

    /** Whether no layer has a tile at the cell. */
    public boolean emptyAt(int x, int y) {
        for (Layer l : layers) {
            if (l.get(x, y) != 0) {
                return false;
            }
        }
        return true;
    }

    /** Adds the layers' names and tiles to a {@link Checksum}. */
    public long checksum(long h) {
        for (Layer l : layers) {
            h = Checksum.add(h, l.name);
            for (int g : l.gids) {
                h = Checksum.add(h, g);
            }
        }
        return h;
    }
}
