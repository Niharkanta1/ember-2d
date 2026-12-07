package dev.ember2d.editor.map;

import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.maps.MapGroupLayer;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapLayers;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileSets;
import com.badlogic.gdx.maps.tiled.TmjMapLoader;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.tilemap.TileMap;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The map as the game loads it (F-009 {@link TileMap}), kept in step with an edited {@link MapDocument} for the
 * canvas (F-056). A tile edit sets the changed cells; any other change (layers, properties, tilesets, size) loads
 * the map again through libGDX's Tiled loader from the document's unsaved text, so the canvas always shows what a
 * save would give the game. Owns the loaded textures.
 */
final class RuntimeMap implements Disposable {

    private final MapDocument doc;
    private final float pixelsPerUnit;
    private TiledMap tiled;
    private TileMap map;
    private int loadedStructure = Integer.MIN_VALUE;
    private int loadedVersion = Integer.MIN_VALUE;
    private final Map<String, int[]> synced = new HashMap<>();
    private String problem;

    RuntimeMap(MapDocument doc, float pixelsPerUnit) {
        this.doc = doc;
        this.pixelsPerUnit = pixelsPerUnit;
    }

    /** Brings the runtime map up to date; true when anything changed (the canvas redraws). */
    boolean sync() {
        if (doc.structure != loadedStructure) {
            reload();
            return true;
        }
        if (doc.version != loadedVersion) {
            patch();
            loadedVersion = doc.version;
            return true;
        }
        return false;
    }

    /** The loaded map, or null when loading failed (see {@link #problem()}). */
    TileMap map() {
        return map;
    }

    String problem() {
        return problem;
    }

    private void reload() {
        loadedStructure = doc.structure;
        loadedVersion = doc.version;
        synced.clear();
        TiledMap old = tiled;
        tiled = null;
        map = null;
        try {
            Map<Path, byte[]> overlay = new HashMap<>();
            for (Map.Entry<Path, byte[]> e : doc.write().entrySet()) {
                overlay.put(e.getKey().toAbsolutePath().normalize(), e.getValue());
            }
            FileHandleResolver resolver = name -> new OverlayHandle(new File(name), overlay);
            String path = doc.file().toAbsolutePath().normalize().toString();
            tiled = doc.json() ? new TmjMapLoader(resolver).load(path) : new TmxMapLoader(resolver).load(path);
            map = TileMap.of(tiled, doc.file().getFileName().toString(), pixelsPerUnit);
            for (MapDocument.TileLayerRef ref : doc.tileLayers()) {
                synced.put(ref.path(), doc.gids(ref));
            }
            problem = null;
        } catch (RuntimeException e) {
            if (tiled != null) {
                tiled.dispose();
            }
            tiled = null;
            map = null;
            problem = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        } finally {
            if (old != null) {
                old.dispose();
            }
        }
    }

    private void patch() {
        if (tiled == null) {
            return;
        }
        TiledMapTileSets sets = tiled.getTileSets();
        for (MapDocument.TileLayerRef ref : doc.tileLayers()) {
            int[] before = synced.get(ref.path());
            if (!(layer(ref.path()) instanceof TiledMapTileLayer layer) || before == null) {
                continue;
            }
            int[] now = doc.grid(ref).gids;
            int w = ref.width();
            int h = ref.height();
            for (int i = 0; i < now.length && i < before.length; i++) {
                if (now[i] != before[i]) {
                    layer.setCell(i % w, h - 1 - i / w, cell(sets, now[i]));
                    before[i] = now[i];
                }
            }
        }
    }

    /** The runtime layer at a document path ("ground", "bg/far"), or null. */
    MapLayer layer(String path) {
        if (tiled == null) {
            return null;
        }
        MapLayers layers = tiled.getLayers();
        MapLayer found = null;
        for (String part : path.split("/", -1)) {
            found = null;
            for (MapLayer l : layers) {
                if (part.equals(l.getName())) {
                    found = l;
                    break;
                }
            }
            if (found == null) {
                return null;
            }
            if (found instanceof MapGroupLayer group) {
                layers = group.getLayers();
            }
        }
        return found;
    }

    /** Every layer, groups included. */
    List<MapLayer> allLayers() {
        List<MapLayer> out = new ArrayList<>();
        if (tiled != null) {
            collect(tiled.getLayers(), out);
        }
        return out;
    }

    private static void collect(MapLayers layers, List<MapLayer> out) {
        for (MapLayer l : layers) {
            out.add(l);
            if (l instanceof MapGroupLayer g) {
                collect(g.getLayers(), out);
            }
        }
    }

    /** The tile for a gid (flip bits ignored), or null. */
    TiledMapTile tile(int gid) {
        return tiled == null ? null : tiled.getTileSets().getTile(gid & TilePaint.GID_MASK);
    }

    /** A cell for a gid with Tiled's flip bits, as libGDX's Tiled loader builds it; null for an empty gid. */
    static TiledMapTileLayer.Cell cell(TiledMapTileSets sets, int gid) {
        if (gid == 0) {
            return null;
        }
        TiledMapTile tile = sets.getTile(gid & TilePaint.GID_MASK);
        if (tile == null) {
            return null;
        }
        boolean h = (gid & TilePaint.FLIP_H) != 0;
        boolean v = (gid & TilePaint.FLIP_V) != 0;
        boolean d = (gid & TilePaint.FLIP_D) != 0;
        TiledMapTileLayer.Cell cell = new TiledMapTileLayer.Cell();
        cell.setTile(tile);
        if (d) {
            if (h && v) {
                cell.setFlipHorizontally(true);
                cell.setRotation(TiledMapTileLayer.Cell.ROTATE_270);
            } else if (h) {
                cell.setRotation(TiledMapTileLayer.Cell.ROTATE_270);
            } else if (v) {
                cell.setRotation(TiledMapTileLayer.Cell.ROTATE_90);
            } else {
                cell.setFlipVertically(true);
                cell.setRotation(TiledMapTileLayer.Cell.ROTATE_270);
            }
        } else {
            cell.setFlipHorizontally(h);
            cell.setFlipVertically(v);
        }
        return cell;
    }

    @Override
    public void dispose() {
        if (tiled != null) {
            tiled.dispose();
        }
        tiled = null;
        map = null;
        synced.clear();
        loadedStructure = Integer.MIN_VALUE;
    }

    /** A file handle that reads the document's unsaved text for the map and changed tilesets, and disk otherwise. */
    private static final class OverlayHandle extends FileHandle {
        private final Map<Path, byte[]> overlay;

        OverlayHandle(File file, Map<Path, byte[]> overlay) {
            super(file, FileType.Absolute);
            this.overlay = overlay;
        }

        private byte[] bytes() {
            return overlay.get(file.toPath().toAbsolutePath().normalize());
        }

        @Override
        public InputStream read() {
            byte[] b = bytes();
            return b != null ? new ByteArrayInputStream(b) : super.read();
        }

        @Override
        public boolean exists() {
            return bytes() != null || super.exists();
        }

        @Override
        public long length() {
            byte[] b = bytes();
            return b != null ? b.length : super.length();
        }

        @Override
        public FileHandle child(String name) {
            return new OverlayHandle(new File(file, name), overlay);
        }

        @Override
        public FileHandle sibling(String name) {
            return new OverlayHandle(new File(file.getParentFile(), name), overlay);
        }

        @Override
        public FileHandle parent() {
            File parent = file.getAbsoluteFile().getParentFile();
            return new OverlayHandle(parent != null ? parent : file.getAbsoluteFile(), overlay);
        }
    }
}
