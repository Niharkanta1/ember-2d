package dev.ember2d.scene;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.HeadlessGdx;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.internal.AssetManifest;
import dev.ember2d.assets.internal.GdxAssets;
import dev.ember2d.audio.Audio;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.core.Phase;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.data.SceneDataException;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.render.RenderMode;
import dev.ember2d.render.RenderTestKit;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.Text;
import dev.ember2d.render.internal.GdxRenderer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A scene file applied as a whole (F-046), headless: the real test map through the asset service and the
 * renderer test kit; scene files come from memory, music calls are recorded.
 */
class SceneLoaderTest {

    private static final FileHandleResolver RESOLVER =
            path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path);
    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "map.test", "path": "maps/test-map.tmx", "type": "map", "group": "maps" },
              { "id": "music.theme", "path": "music/theme.ogg", "type": "music", "group": "audio", "optional": true }
            ] }
            """;

    private GdxAssets gdx;
    private Assets assets;
    private final Map<String, String> scenes = new HashMap<>();
    private final List<String> music = new ArrayList<>();
    private RenderTestKit kit;
    private GdxRenderer renderer;
    private SceneLoader loader;
    private final World world = new World(false);
    private SpriteRenderSystem sprites;

    @BeforeEach
    void setUp() {
        HeadlessGdx.install();
        gdx = new GdxAssets(AssetManifest.parse(MANIFEST, "assets-test/manifest.json"), RESOLVER);
        assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> {
                    String id = args != null && args.length > 0 && args[0] instanceof String s ? s : null;
                    if (id != null && scenes.containsKey(id)) {
                        return switch (method.getName()) {
                            case "get" -> new JsonReader().parse(scenes.get(id));
                            case "contains", "isLoaded" -> true;
                            case "path" -> "scenes/" + id + ".scene.json";
                            default -> method.invoke(gdx, args);
                        };
                    }
                    return method.invoke(gdx, args);
                });
        Audio audio = (Audio) Proxy.newProxyInstance(Audio.class.getClassLoader(), new Class<?>[] {Audio.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("playMusic")) {
                        music.add(args[0] + " fade=" + args[1] + (args.length > 2 ? " loop=" + args[2] : ""));
                    }
                    return method.getReturnType() == long.class ? 0L
                            : method.getReturnType() == float.class ? 0f
                            : method.getReturnType() == boolean.class ? false : null;
                });
        ComponentRegistry registry = new ComponentRegistry();
        PrefabLibrary prefabs = new PrefabLibrary(registry, assets, new DefaultEventBus(false));
        kit = new RenderTestKit();
        renderer = kit.renderer(RenderMode.PIXEL_PERFECT);
        loader = new SceneLoader(assets, prefabs, renderer, audio, kit.time);
        sprites = new SpriteRenderSystem(world, renderer, null, kit.time);
        world.addSystem(sprites);
    }

    @AfterEach
    void tearDown() {
        gdx.dispose();
        HeadlessGdx.clear();
    }

    @Test
    void appliesMapEntitiesCameraAndMusic() {
        gdx.loadGroup("maps").finish();
        scenes.put("scene.level", """
                { "version": 1,
                  "settings": { "map": "map.test",
                                "camera": { "position": [4, 3], "zoom": 2, "bounds": "map" },
                                "music": { "id": "music.theme", "fade": 1.5, "loop": false } },
                  "entities": [
                    { "id": "c", "name": "Camera", "components": { "Text": { "text": "cam" } } },
                    { "id": "t", "name": "Title", "position": [5, 5], "components": { "Text": { "text": "Hi" } } } ] }
                """);
        int preset = world.create();                         // a follower that already has bounds keeps them
        Rectangle own = new Rectangle(1, 1, 2, 2);
        world.add(preset, new CameraFollow()).bounds = own;
        int follower = world.create();
        world.add(follower, new CameraFollow());

        LoadedScene loaded = loader.load(world, "scene.level", sprites);

        assertThat(loaded.map()).isNotNull();
        assertThat(loaded.map().width()).isEqualTo(10);
        assertThat(loaded.mapEntities().size).isZero();     // the test map's only object has no class
        assertThat(loaded.entities().size).isEqualTo(2);
        assertThat(world.get(world.findByName("Title"), Text.class).text).isEqualTo("Hi");
        assertThat(loaded.cameraBounds()).isEqualTo(new Rectangle(0, 0, 10, 6));
        assertThat(world.get(follower, CameraFollow.class).bounds).isEqualTo(new Rectangle(0, 0, 10, 6));
        assertThat(world.get(preset, CameraFollow.class).bounds).isSameAs(own);
        assertThat(renderer.camera().position.x).isEqualTo(4f);
        assertThat(renderer.camera().position.y).isEqualTo(3f);
        assertThat(renderer.camera().zoom).isEqualTo(2f);
        assertThat(music).containsExactly("music.theme fade=1.5 loop=false");

        kit.calls.clear();
        world.runPhase(Phase.RENDER, kit.time);
        assertThat(kit.calls("draw")).isNotEmpty();           // the map is drawn through the sprite system
    }

    @Test
    void aSceneWithoutSettingsOnlySpawnsEntities() {
        scenes.put("scene.plain", """
                { "version": 1, "entities": [ { "id": "a", "name": "A", "position": [1, 2] } ] }
                """);
        renderer.camera().position.set(7f, 8f);

        LoadedScene loaded = loader.load(world, "scene.plain", sprites);

        assertThat(loaded.map()).isNull();
        assertThat(loaded.mapEntities().size).isZero();
        assertThat(loaded.entities().size).isEqualTo(1);
        assertThat(loaded.cameraBounds()).isNull();
        assertThat(renderer.camera().position.x).isEqualTo(7f);   // left where it was
        assertThat(renderer.camera().zoom).isEqualTo(1f);
        assertThat(music).isEmpty();                               // playing music continues
    }

    @Test
    void customBoundsWithoutAMap() {
        scenes.put("scene.box", """
                { "version": 1, "settings": { "camera": { "bounds": [0, 0, 40, 20] } }, "entities": [] }
                """);
        int follower = world.create();
        world.add(follower, new CameraFollow());

        LoadedScene loaded = loader.load(world, "scene.box", sprites);

        assertThat(loaded.cameraBounds()).isEqualTo(new Rectangle(0, 0, 40, 20));
        assertThat(world.get(follower, CameraFollow.class).bounds).isEqualTo(new Rectangle(0, 0, 40, 20));
    }

    @Test
    void aMapWhoseGroupIsNotLoadedFailsBeforeAnything() {
        scenes.put("scene.level", """
                { "version": 1, "settings": { "map": "map.test", "music": { "id": "music.theme" } },
                  "entities": [ { "id": "a", "name": "A" } ] }
                """);

        assertThatThrownBy(() -> loader.load(world, "scene.level", sprites))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("map.test")
                .hasMessageContaining("assetGroup()");
        assertThat(world.entityCount()).isZero();
        assertThat(music).isEmpty();
    }

    @Test
    void anInvalidFileAppliesNothing() {
        gdx.loadGroup("maps").finish();
        scenes.put("scene.bad", """
                { "version": 1, "settings": { "map": "map.test", "camera": { "zoom": -1 },
                                              "music": { "id": "music.theme" } },
                  "entities": [ { "name": "NoId" } ] }
                """);

        assertThatThrownBy(() -> loader.load(world, "scene.bad", sprites)).isInstanceOf(SceneDataException.class);
        assertThat(world.entityCount()).isZero();
        assertThat(music).isEmpty();
        assertThat(renderer.camera().zoom).isEqualTo(1f);
    }
}
