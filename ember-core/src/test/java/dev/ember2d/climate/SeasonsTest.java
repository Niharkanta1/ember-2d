package dev.ember2d.climate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.GLOnlyTextureData;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import dev.ember2d.HeadlessGdx;
import dev.ember2d.climate.ClimateFixtures.FakeAssets;
import dev.ember2d.climate.ClimateFixtures.FakeDevice;
import dev.ember2d.climate.ClimateFixtures.RecordingEvents;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.render.Sprite;
import dev.ember2d.tilemap.TileMap;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Seasonal tiles and sprites (F-039, I-1140). Fixture seasons: spring, summer, autumn, winter. */
class SeasonsTest {

    @BeforeAll
    static void gdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clear() {
        HeadlessGdx.clear();
    }

    static Texture texture(int w, int h) {
        return new Texture(new GLOnlyTextureData(w, h, 0, GL20.GL_RGBA, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE));
    }

    final FakeAssets assets = new FakeAssets();
    final TimeState time = new TimeState(1f / 60f);
    final Climate climate;

    SeasonsTest() {
        assets.put("climate.calendar", ClimateFixtures.CALENDAR);
        climate = new Climate(ClimateSettings.fromPrefix("climate"), assets, new RecordingEvents(), time,
                new FakeDevice(20_000, 0, 0));
    }

    /** A 2x1 map with a seasonal "terrain" tileset (two tiles) and a plain "props" tileset. */
    static TiledMap map(Texture terrain, Texture props) {
        TiledMap map = new TiledMap();
        map.getProperties().put("orientation", "orthogonal");
        map.getProperties().put("width", 2);
        map.getProperties().put("height", 1);
        map.getProperties().put("tilewidth", 16);
        map.getProperties().put("tileheight", 16);
        TiledMapTileSet seasonal = new TiledMapTileSet();
        seasonal.setName("terrain");
        seasonal.getProperties().put("seasonal", true);
        seasonal.putTile(1, new StaticTiledMapTile(new TextureRegion(terrain, 0, 0, 16, 16)));
        seasonal.putTile(2, new StaticTiledMapTile(new TextureRegion(terrain, 16, 0, 16, 16)));
        map.getTileSets().addTileSet(seasonal);
        TiledMapTileSet plain = new TiledMapTileSet();
        plain.setName("props");
        plain.putTile(3, new StaticTiledMapTile(new TextureRegion(props, 0, 0, 16, 16)));
        map.getTileSets().addTileSet(plain);
        return map;
    }

    @Test
    void seasonalTilesetsSwapTheirTextureAndKeepTheLayout() {
        Texture terrain = texture(32, 16);
        Texture winter = texture(32, 16);
        Texture props = texture(16, 16);
        assets.objects.put("terrain_winter", winter);
        assets.objects.put("props_winter", texture(16, 16));   // props is not seasonal: ignored
        TiledMap tiled = map(terrain, props);
        SeasonalTiles tiles = new SeasonalTiles(TileMap.of(tiled, "town.tmx", 16f), assets);
        assertThat(tiles.tilesets()).containsExactly("terrain");

        TextureRegion second = tiled.getTileSets().getTile(2).getTextureRegion();
        float u = second.getU();
        tiles.apply("winter");
        assertThat(tiles.season()).isEqualTo("winter");
        assertThat(tiled.getTileSets().getTile(1).getTextureRegion().getTexture()).isSameAs(winter);
        assertThat(second.getTexture()).isSameAs(winter);
        assertThat(second.getU()).as("same place in the image").isEqualTo(u);
        assertThat(tiled.getTileSets().getTile(3).getTextureRegion().getTexture()).isSameAs(props);

        tiles.apply("spring");   // no terrain_spring: the tileset's own image
        assertThat(second.getTexture()).isSameAs(terrain);
        tiles.apply("winter");
        assertThat(second.getTexture()).isSameAs(winter);
    }

    @Test
    void aVariantOfAnotherSizeIsReportedWithBothSizes() {
        assets.objects.put("terrain_winter", texture(64, 16));
        SeasonalTiles tiles = new SeasonalTiles(TileMap.of(map(texture(32, 16), texture(16, 16)), "town.tmx", 16f),
                assets);
        assertThatThrownBy(() -> tiles.apply("winter")).isInstanceOf(ClimateDataException.class)
                .hasMessageContaining("town.tmx")
                .hasMessageContaining("\"terrain_winter\" is 64x16 but the tileset image is 32x16");
    }

    @Test
    void aSeasonalTilesetMustBeOneImage() {
        TiledMap tiled = map(texture(32, 16), texture(16, 16));
        tiled.getTileSets().getTileSet("terrain").putTile(9, new StaticTiledMapTile(new TextureRegion(texture(16, 16))));
        assertThatThrownBy(() -> new SeasonalTiles(TileMap.of(tiled, "town.tmx", 16f), assets))
                .hasMessageContaining("\"terrain\" uses more than one image");
    }

    World world() {
        World world = new World(false);
        world.addSystem(new SeasonalSystem(world, climate));
        return world;
    }

    int tree(World world, String regionId, TextureRegion region) {
        int e = world.create();
        world.add(e, new Transform());
        Sprite sprite = world.add(e, new Sprite());
        sprite.regionId = regionId;
        sprite.region = region;
        Seasonal seasonal = world.add(e, new Seasonal());
        seasonal.regions.put("winter", "trees/bare");
        seasonal.palettes.put("autumn", "palette.autumn");
        return e;
    }

    void season(World world, int seasonIndex) {
        climate.clock().set(1, seasonIndex, 1, 600f);
        world.runPhase(Phase.UPDATE, time);
    }

    @Test
    void seasonalSpritesChangeRegionAndPaletteAndComeBack() {
        World world = world();
        int e = tree(world, "trees/oak", null);
        Sprite sprite = world.get(e, Sprite.class);
        season(world, 0);
        assertThat(sprite.regionId).isEqualTo("trees/oak");
        assertThat(sprite.paletteId).isNull();
        sprite.region = new TextureRegion();   // resolved by the renderer
        season(world, 3);
        assertThat(sprite.regionId).isEqualTo("trees/bare");
        assertThat(sprite.region).as("resolved again from the new ID").isNull();
        season(world, 2);
        assertThat(sprite.regionId).isEqualTo("trees/oak");
        assertThat(sprite.paletteId).isEqualTo("palette.autumn");
        season(world, 0);
        assertThat(sprite.paletteId).isNull();
    }

    @Test
    void aSpriteWithADirectRegionGetsItBack() {
        World world = world();
        TextureRegion own = new TextureRegion();
        int e = tree(world, null, own);
        Sprite sprite = world.get(e, Sprite.class);
        season(world, 3);
        assertThat(sprite.regionId).isEqualTo("trees/bare");
        season(world, 1);
        assertThat(sprite.regionId).isNull();
        assertThat(sprite.region).isSameAs(own);
    }

    @Test
    void prefabsFillTheSeasonMaps() {
        ComponentRegistry registry = new ComponentRegistry().register(Seasonal.class, Seasonal::new);
        assets.put("tree", """
                { "version": 1, "components": { "Sprite": { "regionId": "trees/oak" },
                  "Seasonal": { "regions": { "winter": "trees/bare" }, "palettes": { "autumn": "palette.autumn" } } } }
                """);
        PrefabLibrary prefabs = new PrefabLibrary(registry, assets, new DefaultEventBus(false));
        World world = world();
        int e = prefabs.spawn(world, "tree", 0f, 0f);
        assertThat(world.get(e, Seasonal.class).regions.get("winter")).isEqualTo("trees/bare");
        season(world, 2);
        assertThat(world.get(e, Sprite.class).paletteId).isEqualTo("palette.autumn");
    }

    @Test
    void anUnchangedSeasonCostsNothing() {
        World world = world();
        for (int i = 0; i < 200; i++) {
            tree(world, "trees/oak", null);
        }
        season(world, 3);
        for (int i = 0; i < 100; i++) {
            world.runPhase(Phase.UPDATE, time);
        }
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long before = mx.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 1000; i++) {
            world.runPhase(Phase.UPDATE, time);
        }
        assertThat(mx.getThreadAllocatedBytes(tid) - before).as("bytes over 1,000 frames of 200 trees")
                .isLessThan(8 * 1024);
    }
}
