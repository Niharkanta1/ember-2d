package dev.ember2d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.XmlReader;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.kit.procgen.build.MapBuilder;
import dev.ember2d.kit.procgen.build.TmxWriter;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.tilemap.TileMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** kit-procgen core: random numbers, grid, pipelines, attempts, map building, TMX export (F-040, I-1200). */
class CoreTest {

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final StepRegistry steps = new StepRegistry();
    final LevelGenerator generator;

    CoreTest() {
        ProcgenKit.register(steps);
        generator = new LevelGenerator(assets, steps);
        assets.put("levelgen/box", """
                {"version": 1, "size": [12, 8], "kinds": ["empty", "floor", "wall"], "tiles": "map.tiles",
                 "steps": [{"step": "fill", "kind": "floor"},
                           {"step": "border"},
                           {"step": "rect", "x": 5, "y": 2, "w": 2, "h": 3, "kind": "wall"},
                           {"step": "mark", "name": "start", "x": 1, "y": 1},
                           {"step": "mark", "name": "exit", "x": 10, "y": 6},
                           {"step": "tiles", "layer": "ground", "tiles": {"floor": [1, 2], "wall": 1}},
                           {"step": "tiles", "layer": "walls", "tiles": {"wall": 3},
                            "properties": {"renderLayer": "floor"}}]}
                """);
    }

    @Test
    void xoroshiroMatchesTheReferenceAndSeedsAreStable() {
        RandomXS r = RandomXS.ofState(1L, 2L);
        assertThat(new long[] {r.nextLong(), r.nextLong(), r.nextLong(), r.nextLong()})
                .containsExactly(5760L, 97769243520L, -8739881946231848064L, -9223296562248771662L);
        RandomXS a = new RandomXS(42L);
        RandomXS b = new RandomXS(42L);
        for (int i = 0; i < 100; i++) {
            assertThat(a.nextLong()).isEqualTo(b.nextLong());
        }
        assertThat(new RandomXS(42L).nextLong()).as("stored: the same on every platform")
                .isEqualTo(new RandomXS(42L).nextLong());
        RandomXS c = new RandomXS(7L);
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            int v = c.nextInt(6);
            assertThat(v).isBetween(0, 5);
            seen.add(v);
            float f = c.nextFloat();
            assertThat(f).isGreaterThanOrEqualTo(0f).isLessThan(1f);
        }
        assertThat(seen).hasSize(6);
        assertThat(new RandomXS(7L).split("rooms").nextLong()).isEqualTo(new RandomXS(7L).split("rooms").nextLong())
                .isNotEqualTo(new RandomXS(7L).split("caves").nextLong());
        assertThatThrownBy(() -> RandomXS.ofState(0L, 0L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void gridAndKinds() {
        IntGrid g = new IntGrid(4, 3);
        g.fill(1);
        g.fill(1, 1, 5, 5, 2);
        assertThat(g.count(2)).isEqualTo(6);
        assertThat(g.get(-1, 0)).isEqualTo(IntGrid.OUTSIDE);
        g.mark("start", 0, 0);
        g.region("room", 1, 1, 2, 2);
        IntGrid copy = new IntGrid(4, 3);
        copy.copyFrom(g);
        assertThat(copy.get(3, 2)).isEqualTo(2);
        assertThat(copy.mark("start").x).isZero();
        assertThat(copy.regions().first().contains(2, 2)).isTrue();
        CellKinds kinds = new CellKinds(List.of("empty", "floor"));
        assertThat(kinds.id("floor")).isEqualTo(1);
        assertThatThrownBy(() -> kinds.id("lava")).hasMessageContaining("unknown cell kind \"lava\"");
        assertThatThrownBy(() -> new CellKinds(List.of("a", "a"))).hasMessageContaining("listed twice");
    }

    @Test
    void pipelineErrorsListEveryProblemWithItsPath() {
        assets.put("levelgen/bad", """
                {"version": 2, "size": [1], "kinds": ["empty", "empty"], "colour": 1, "attempts": 0,
                 "steps": [{"step": "nope"}, {"kind": "floor"}, {"step": "rect", "x": 1}, {"step": "fill", "kind": "x"}]}
                """);
        ProcgenDataException e = catchThrowableOfType(ProcgenDataException.class,
                () -> generator.pipeline("levelgen/bad"));
        assertThat(e).hasMessageContaining("levelgen/bad.json");
        assertThat(e.problems()).contains("version: must be 1", "size: required, [width, height] in cells",
                "colour: unknown field (fields: [version, size, tileSize, kinds, tiles, steps, attempts])",
                "attempts: must be at least 1");
        assertThat(e.problems()).anyMatch(p -> p.startsWith("kinds: cell kind \"empty\" is listed twice"));
        assertThat(e.problems()).anyMatch(p -> p.startsWith("steps[0].step: unknown step \"nope\""));
        assertThat(e.problems()).anyMatch(p -> p.startsWith("steps[1].step: required"));
        assertThatThrownBy(() -> generator.pipeline("levelgen/ghost")).hasMessageContaining("no JSON asset");
    }

    @Test
    void theSameSeedGivesTheSameLevel() {
        GeneratedLevel a = generator.generate("levelgen/box", 99L, null);
        GeneratedLevel b = generator.generate("levelgen/box", 99L, null);
        GeneratedLevel c = generator.generate("levelgen/box", 100L, null);
        assertThat(a.checksum()).isEqualTo(b.checksum()).isNotEqualTo(c.checksum());
        assertThat(a.attempts()).isEqualTo(1);
        assertThat(a.grid().get(0, 0)).isEqualTo(a.kinds().id("wall"));
        assertThat(a.grid().get(5, 3)).isEqualTo(a.kinds().id("wall"));
        assertThat(a.grid().get(2, 2)).isEqualTo(a.kinds().id("floor"));
        assertThat(a.layers().find("ground").get(2, 2)).isIn(1, 2);
        assertThat(a.layers().find("walls").get(2, 2)).isZero();
        assertThat(a.stepCount()).isEqualTo(7);
        assertThat(a.stepName(0)).isEqualTo("fill");
    }

    @Test
    void failedChecksRetryWithDerivedSeedsAndReportEveryOne() {
        steps.step("flaky", () -> c -> {
            if (c.rng().nextInt(3) != 0) {
                throw c.fail("unlucky");
            }
        });
        steps.step("never", () -> c -> {
            throw c.fail("no exit");
        });
        assets.put("levelgen/flaky", """
                {"version": 1, "size": [4, 4], "kinds": ["empty"], "steps": [{"step": "flaky"}], "attempts": 50}
                """);
        assets.put("levelgen/never", """
                {"version": 1, "size": [4, 4], "kinds": ["empty"], "steps": [{"step": "never"}], "attempts": 3}
                """);
        int moreThanOne = 0;
        for (long seed = 0; seed < 20; seed++) {
            GeneratedLevel level = generator.generate("levelgen/flaky", seed, null);
            moreThanOne += level.attempts() > 1 ? 1 : 0;
            assertThat(level.attemptSeed()).isEqualTo(GenerationJob.attemptSeed(seed, level.attempts() - 1));
            assertThat(generator.generate("levelgen/flaky", seed, null).attempts()).isEqualTo(level.attempts());
        }
        assertThat(moreThanOne).isGreaterThan(5);
        LevelGenerationException e = catchThrowableOfType(LevelGenerationException.class,
                () -> generator.generate("levelgen/never", 5L, null));
        assertThat(e.seeds()).hasSize(3).startsWith(5L);
        assertThat(e).hasMessageContaining("never: no exit").hasMessageContaining("3 attempt(s)");
    }

    @Test
    void jobsWorkALittleAtATime() {
        steps.step("slow", () -> c -> {
            long until = System.nanoTime() + 2_000_000L;
            while (System.nanoTime() < until) {
                Thread.onSpinWait();
            }
        });
        assets.put("levelgen/slow", """
                {"version": 1, "size": [4, 4], "kinds": ["empty"],
                 "steps": [{"step": "slow"}, {"step": "slow"}, {"step": "slow"}, {"step": "slow"}]}
                """);
        GenerationJob job = generator.generateAsync("levelgen/slow", 1L, new GenParams());
        assertThat(job.work(0.5f)).isFalse();
        assertThat(job.progress()).isEqualTo(0.25f);
        assertThatThrownBy(job::result).isInstanceOf(IllegalStateException.class);
        while (!job.work(1f)) {
            assertThat(job.progress()).isLessThan(1f);
        }
        assertThat(job.result().attempts()).isEqualTo(1);
        GenerationJob cancelled = generator.generateAsync("levelgen/slow", 1L, null);
        cancelled.cancel();
        assertThat(cancelled.done()).isTrue();
    }

    /** A tile source with three tiles: 1 and 2 floor, 3 a solid wall. */
    static TiledMap tiles() {
        TiledMap source = new TiledMap();
        TiledMapTileSet set = new TiledMapTileSet();
        set.setName("test");
        set.getProperties().put("firstgid", 1);
        set.getProperties().put("tilewidth", 16);
        set.getProperties().put("tileheight", 16);
        set.getProperties().put("imagewidth", 48);
        set.getProperties().put("imageheight", 16);
        set.getProperties().put("imagesource", "test.png");
        for (int id = 1; id <= 3; id++) {
            StaticTiledMapTile tile = new StaticTiledMapTile(new TextureRegion());
            tile.setId(id);
            if (id == 3) {
                tile.getProperties().put("solid", true);
            }
            set.putTile(id, tile);
        }
        source.getTileSets().addTileSet(set);
        return source;
    }

    @Test
    void theBuiltMapIsAnOrdinaryTileMap() {
        assets.objects.put("map.tiles", tiles());
        GeneratedLevel level = generator.generate("levelgen/box", 3L, null);
        level.objects().add("bat", 3.5f, 2.5f).name = "bat1";
        level.objects().add("place", 2.5f, 5.5f).name = "box/corner";
        level.finish(16f);
        TileMap map = level.map();
        assertThat(map.width()).isEqualTo(12);
        assertThat(map.layerNames()).containsExactly("ground", "walls", "objects", "markers");
        TileGrid grid = map.collision();
        assertThat(grid.solid(0, 0)).isTrue();
        assertThat(grid.solid(5, 2)).isTrue();
        assertThat(grid.solid(2, 2)).isFalse();
        assertThat(map.tiled().getLayers().get("walls").getProperties().get("renderLayer")).isEqualTo("floor");
        MapLayer objects = map.tiled().getLayers().get("objects");
        MapObject bat = objects.getObjects().get("bat1");
        assertThat(bat.getProperties().get("type")).isEqualTo("bat");
        assertThat(bat.getProperties().get("x", Float.class)).isEqualTo(56f);
        assertThat(bat.getProperties().get("y", Float.class)).isEqualTo(40f);
        assertThat(map.tiled().getLayers().get("markers").getProperties().get("spawn")).isEqualTo(false);
        assertThat(level.start(new com.badlogic.gdx.math.Vector2())).isEqualTo(new com.badlogic.gdx.math.Vector2(1.5f, 1.5f));

        String tmx = TmxWriter.write(map.tiled());
        XmlReader.Element root = new XmlReader().parse(tmx);
        assertThat(root.getAttribute("width")).isEqualTo("12");
        assertThat(root.getChildByName("tileset").getChildByName("image").getAttribute("source")).isEqualTo("test.png");
        assertThat(root.getChildByName("tileset").getChildrenByName("tile").size).isEqualTo(1);
        XmlReader.Element walls = root.getChildrenByName("layer").get(1);
        String[] rows = walls.getChildByName("data").getText().trim().split("\n");
        assertThat(rows).hasSize(8);
        assertThat(rows[0].replace(",", "")).as("the top row first: all wall").isEqualTo("333333333333");
        assertThat(rows[5].split(",")[5]).as("the inner block, row y = 2").isEqualTo("3");
        XmlReader.Element group = root.getChildrenByName("objectgroup").get(0);
        assertThat(group.getChildByName("object").getAttribute("type")).isEqualTo("bat");
        assertThat(group.getChildByName("object").getFloatAttribute("y")).as("y down in TMX").isEqualTo(88f);
        level.dispose();
    }
}
