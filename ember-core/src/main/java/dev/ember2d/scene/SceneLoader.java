package dev.ember2d.scene;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.assets.Assets;
import dev.ember2d.audio.Audio;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.camera.CameraRig;
import dev.ember2d.core.PublicApi;
import dev.ember2d.core.Time;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.data.SceneSettings;
import dev.ember2d.data.SceneSpawner;
import dev.ember2d.ecs.World;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import java.util.Objects;

/**
 * Applies a scene file (F-046) in one call:
 * <ol>
 *   <li>the whole file is validated first ({@link SceneSpawner#settings}); nothing happens if it has problems;</li>
 *   <li>{@code settings.map}: the map is loaded and its objects spawned ({@link MapSpawner}), then drawn through a
 *       {@link TileMapRenderer} attached to the given sprite system;</li>
 *   <li>the file's entities are spawned ({@link SceneSpawner#spawn});</li>
 *   <li>{@code settings.camera}: the rig's position and zoom; the bounds go to every {@link CameraFollow} whose
 *       {@code bounds} is unset;</li>
 *   <li>{@code settings.music}: {@link Audio#playMusic(String, float, boolean)}. Without music settings, music
 *       already playing continues.</li>
 * </ol>
 * The map must be loaded: return its asset group from {@code Scene.assetGroup()}. Collision from the map is left to
 * the game ({@link LoadedScene#map()}).
 *
 * <pre>{@code
 * LoadedScene level = new SceneLoader(context.assets(), context.prefabs(), context.renderer(), context.audio(),
 *         context.time()).load(world(), "scene.level1", sprites);
 * }</pre>
 */
@PublicApi
public final class SceneLoader {

    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final Renderer renderer;
    private final Audio audio;
    private final Time time;

    public SceneLoader(Assets assets, PrefabLibrary prefabs, Renderer renderer, Audio audio, Time time) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        this.audio = Objects.requireNonNull(audio, "audio");
        this.time = Objects.requireNonNull(time, "time");
    }

    /**
     * Loads the scene into {@code world}; the map (if any) is drawn by {@code sprites}.
     *
     * @throws dev.ember2d.data.SceneDataException if the scene file has any problem (nothing is applied)
     * @throws IllegalStateException if the scene's map is not loaded (nothing is applied)
     * @throws IllegalArgumentException if the manifest does not list the scene
     */
    public LoadedScene load(World world, String sceneId, SpriteRenderSystem sprites) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(sprites, "sprites");
        SceneSpawner spawner = new SceneSpawner(prefabs, assets);
        SceneSettings settings = spawner.settings(sceneId);

        TileMap map = null;
        IntArray mapEntities = new IntArray(0);
        if (settings.map() != null) {
            if (!assets.isLoaded(settings.map())) {
                throw new IllegalStateException("Map " + settings.map() + " of scene " + sceneId + " is not loaded: "
                        + "return its asset group from assetGroup() (the editor's Scene Settings shows it)");
            }
            map = TileMap.load(assets, settings.map(), renderer.pixelsPerUnit());
            mapEntities = new MapSpawner(prefabs).spawn(world, map);
        }
        IntArray entities = spawner.spawn(world, sceneId);
        if (map != null) {
            new TileMapRenderer(map, renderer, time).attachTo(sprites);
        }

        Rectangle bounds = settings.cameraBoundsFromMap() && map != null
                ? map.bounds(new Rectangle())
                : settings.cameraBounds();
        applyCamera(world, settings, bounds);
        if (settings.music() != null) {
            audio.playMusic(settings.music(), settings.musicFade(), settings.musicLoop());
        }
        return new LoadedScene(settings, map, mapEntities, entities, bounds);
    }

    private void applyCamera(World world, SceneSettings settings, Rectangle bounds) {
        CameraRig rig = renderer.camera();
        Vector2 position = settings.cameraPosition();
        if (position != null) {
            rig.position.set(position);
        }
        if (settings.cameraZoom() != null) {
            rig.zoom = settings.cameraZoom();
        }
        if (bounds != null) {
            IntArray followers = world.family(CameraFollow.class).entities();
            for (int i = 0; i < followers.size; i++) {
                CameraFollow follow = world.get(followers.get(i), CameraFollow.class);
                if (follow.bounds == null) {
                    follow.bounds = new Rectangle(bounds);
                }
            }
        }
    }
}
