package dev.ember2d.kit.procgen.world;

import com.badlogic.gdx.maps.tiled.TiledMap;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.build.TmxWriter;
import dev.ember2d.tilemap.WorldRoom;
import java.util.List;

/**
 * Writes a world of rooms as Tiled files (F-080, ADR-030 3A): a {@code .world} file naming one {@code .tmx} per room
 * (the room's name), as hand-made worlds are, and each room's map as TMX text. The caller writes the files.
 */
@PublicApi
public final class WorldExport {

    private WorldExport() {
    }

    /** The {@code .world} JSON: each room's map file {@code <name>.tmx} at its pixel place. */
    public static String world(List<WorldRoom> rooms) {
        StringBuilder sb = new StringBuilder("{\n    \"maps\": [\n");
        for (int i = 0; i < rooms.size(); i++) {
            WorldRoom r = rooms.get(i);
            sb.append("        {\"fileName\": \"").append(r.name()).append(".tmx\", \"x\": ").append(r.pixelX())
                    .append(", \"y\": ").append(r.pixelY()).append(", \"width\": ").append(r.pixelWidth())
                    .append(", \"height\": ").append(r.pixelHeight()).append('}')
                    .append(i < rooms.size() - 1 ? ",\n" : "\n");
        }
        return sb.append("    ],\n    \"onlyShowAdjacentMaps\": false,\n    \"type\": \"world\"\n}\n").toString();
    }

    /** A room map as TMX text (tilesets referenced as in the tile source map). */
    public static String tmx(TiledMap map) {
        return TmxWriter.write(map);
    }
}
