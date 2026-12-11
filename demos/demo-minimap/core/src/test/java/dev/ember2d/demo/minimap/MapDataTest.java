package dev.ember2d.demo.minimap;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.assets.Assets;
import dev.ember2d.kit.common.minimap.Exploration;
import dev.ember2d.kit.common.minimap.MapIcon;
import dev.ember2d.kit.common.minimap.MinimapData;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.MinimapGrids;
import dev.ember2d.save.SaveData;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import org.junit.jupiter.api.Test;

/** The stored castle and the generated cave as minimap data (F-081 criteria 1 and 2, the demo part). */
class MapDataTest {

    final Assets assets = HeadlessAssets.create();
    final MapWorld map = MapWorld.load(assets, "world.castle", 16f);

    MinimapData castle() {
        return MinimapData.ofWorld(map, CastleScene.CELL_W, CastleScene.CELL_H,
                room -> TileMap.load(assets, room.mapId(), 16f));
    }

    @Test
    void theCastleAsRoomCells() {
        MinimapData d = castle();
        // the world is 100 x 48 units: hall, gallery (2), tower (2 high), garden; crypt and vault 4 rows down
        assertThat(d.columns()).isEqualTo(5);
        assertThat(d.rows()).isEqualTo(4);
        assertThat(CastleScene.filledCells(d)).isEqualTo(1 + 2 + 2 + 1 + 1 + 1);
        int hall = d.cellAt(10f, -6f);
        assertThat(d.room(hall)).isEqualTo("hall");
        assertThat(d.doors(hall)).isEqualTo(MinimapData.RIGHT);
        int towerTop = d.cellAt(70f, -6f);
        int towerBottom = d.cellAt(70f, -18f);
        assertThat(d.doors(towerTop)).isEqualTo(MinimapData.LEFT);
        assertThat(d.doors(towerBottom)).isEqualTo(MinimapData.RIGHT);
        assertThat(d.walls(towerTop) & MinimapData.DOWN).as("inside the tower").isZero();
        assertThat(d.room(d.cellAt(10f, -42f))).isEqualTo("crypt");
        assertThat(d.doors(d.cellAt(10f, -42f))).isEqualTo(MinimapData.RIGHT);
        assertThat(d.icons()).extracting(MapIcon::icon)
                .containsExactlyInAnyOrder("save", "door", "chest", "shop", "door", "boss");
        assertThat(d.icons()).filteredOn(i -> i.icon().equals("chest")).singleElement()
                .satisfies(i -> assertThat(i.cell()).isEqualTo(towerTop));
    }

    @Test
    void theCaveAsTiles() {
        GeneratedLevel level = CaveScene.cave(assets, 16f);
        TileMap tiles = level.map();
        MinimapData d = MinimapData.ofTileMap(tiles, 1);
        assertThat(d.columns()).isEqualTo(128);
        assertThat(d.rows()).isEqualTo(128);
        int floor = level.kinds().id("floor");
        int wall = level.kinds().id("wall");
        int water = level.kinds().id("water");
        int[] counts = new int[4];
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                int k = level.grid().get(x, y);
                int c = d.colour(y * 128 + x);
                if (k == floor) {
                    assertThat(c).isEqualTo(0xB49C7CFF);
                    counts[0]++;
                } else if (k == wall) {
                    assertThat(c).isEqualTo(0x3A3046FF);
                    counts[1]++;
                } else if (k == water) {
                    assertThat(c).isEqualTo(0x3C78D2FF);
                    counts[2]++;
                } else {
                    assertThat(c).as("empty is not drawn").isZero();
                    counts[3]++;
                }
            }
        }
        assertThat(counts[0]).isPositive();
        assertThat(counts[1]).isPositive();
        assertThat(counts[2]).as("lakes").isPositive();
        // the same grid through kit-procgen: default colours, same shape
        int[] grid = MinimapGrids.of(level, MinimapGrids.defaults());
        MinimapData g = MinimapData.ofColours(grid, 128, 128, 1f, 1f);
        for (int i = 0; i < g.cellCount(); i++) {
            assertThat(g.filled(i)).isEqualTo(d.filled(i));
        }
        level.dispose();
    }

    @Test
    void theCaveWalkRevealsAndSavesSmall() {
        GeneratedLevel level = CaveScene.cave(assets, 16f);
        MinimapData d = MinimapData.ofTileMap(level.map(), 1);
        Exploration e = new Exploration(d);
        CaveWalk walk = new CaveWalk(level);
        assertThat(walk.length()).isGreaterThanOrEqualTo(60);
        dev.ember2d.ecs.Transform t = new dev.ember2d.ecs.Transform();
        Vector2 start = level.start(new Vector2());
        t.position.set(start);
        int frames = 0;
        while (!walk.update(t, 1f / 60f) && frames < 60 * 120) {
            e.visit(t.position.x, t.position.y);
            frames++;
        }
        assertThat(walk.done()).isTrue();
        Vector2 exit = level.exit(new Vector2());
        assertThat(t.position).isEqualTo(exit);
        assertThat(e.visitedCount()).isGreaterThan(walk.length() * 3);
        String json = new SaveData().put("cave", e, Exploration.codec(d)).toJson();
        assertThat(json.length()).as("the 128 x 128 cave's exploration").isLessThan(4096);
        level.dispose();
    }
}
