package dev.ember2d.devtools;

import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import dev.ember2d.app.EmberGame;
import dev.ember2d.app.EngineConfig;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;

/**
 * A tiny game for the editor's end-to-end link test (F-051), run in its own process on the libGDX headless backend
 * and wrapped with {@link DevTools#wrap} exactly as a dev launcher does. Its one scene has a "Player" that moves one
 * world unit per second of game time along x (in the fixed step), so pause, step and time scale are visible in its position. The editor
 * test starts it with {@code EMBER_EDITOR_LINK} set, or without it to check that a game runs unchanged.
 *
 * <p>Argument: how long to run in milliseconds before exiting (default 60000).
 */
public final class LinkTestGame {

    /**
     * The scene: one named, tagged entity moved in the fixed step (so a dev-tools step moves it by exactly one fixed
     * delta; {@code UPDATE} only sees the time left to the next fixed tick).
     */
    static final class PlayerScene extends Scene {
        @Override
        protected void enter(EngineContext context) {
            int e = world().create();
            world().setName(e, "Player");
            world().tag(e, "player");
            world().add(e, Transform.class).teleport(1f, 2f);
            world().addSystem(new EntitySystem(Phase.FIXED, world().family(Transform.class)) {
                @Override
                protected void process(int entity, float delta) {
                    world().get(entity, Transform.class).position.x += delta;
                }
            });
        }
    }

    private LinkTestGame() {
    }

    public static void main(String[] args) {
        long runMillis = args.length > 0 ? Long.parseLong(args[0]) : 60_000L;
        EngineConfig config = new EngineConfig();
        config.firstScene = PlayerScene::new;
        HeadlessApplicationConfiguration app = new HeadlessApplicationConfiguration();
        app.updatesPerSecond = 60;
        HeadlessApplication application = new HeadlessApplication(DevTools.wrap(new EmberGame(config)), app);
        Thread timer = new Thread(() -> {
            try {
                Thread.sleep(runMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            application.exit();
        }, "link-test-game-timer");
        timer.setDaemon(true);
        timer.start();
        System.out.println("LinkTestGame running");
    }
}
