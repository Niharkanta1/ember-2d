package dev.ember2d.editor.play;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.editor.scene.EcsSceneDocument;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * The editor–game link end to end (F-051), without a window: the dev tools' {@code LinkTestGame} (a headless game
 * wrapped with {@code DevTools.wrap}, whose Player moves one unit per second of game time) runs in its own JVM with
 * {@code EMBER_EDITOR_LINK} set, as Play starts a game, and the editor's {@link GameLink} and {@link LiveSession} drive
 * it. The build passes the file with the game's class path in
 * {@code ember.linkTestGameClasspathFile}.
 */
@Timeout(90)
class GameLinkEndToEndTest {

    private static final String CLASSPATH = classpath();
    private static final float STEP = 1f / 60f;   // EngineConfig's default fixed step

    @TempDir
    Path dir;

    /** The game's class path, written by {@code :ember-devtools:linkTestGameClasspath}; null outside Gradle. */
    private static String classpath() {
        String file = System.getProperty("ember.linkTestGameClasspathFile");
        try {
            return file == null ? null : Files.readString(Path.of(file), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return null;
        }
    }

    private final LiveSession live = new LiveSession();
    private GameLink link;
    private Process game;
    private int snapshots;

    @AfterEach
    void stop() throws InterruptedException {
        if (link != null) {
            link.close();
        }
        if (game != null) {
            game.destroyForcibly();
            game.waitFor();
        }
    }

    private Process start(Map<String, String> environment, long runMillis) throws IOException {
        assumeThat(CLASSPATH).as("run through Gradle, which passes the game's class path").isNotNull();
        Path workDir = Files.createDirectories(dir.resolve("link-game"));
        // the game's assets are its working directory (headless internal files): an empty manifest
        Files.writeString(workDir.resolve("manifest.json"), "{\"version\":1,\"assets\":[]}", StandardCharsets.UTF_8);
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        ProcessBuilder builder = new ProcessBuilder(java, "-cp", CLASSPATH, "dev.ember2d.devtools.LinkTestGame",
                Long.toString(runMillis));
        builder.directory(workDir.toFile());
        builder.redirectErrorStream(true);
        builder.redirectOutput(dir.resolve("game.log").toFile());
        builder.environment().remove(LinkProtocol.ENVIRONMENT);
        builder.environment().putAll(environment);
        return builder.start();
    }

    private String gameLog() throws IOException {
        return Files.readString(dir.resolve("game.log"), StandardCharsets.UTF_8);
    }

    /** Takes the link's messages into the live session (as the editor's frames do), counting snapshots. */
    private void pump() {
        for (LinkMessage m : link.drain()) {
            live.handle(m);
            if (m.type().equals("components")) {
                snapshots++;
            }
        }
    }

    /** Pumps until the condition holds; fails after 30 s, or at once if the game process has ended. */
    private void until(String what, BooleanSupplier condition) throws IOException {
        until(what, condition, true);
    }

    private void until(String what, BooleanSupplier condition, boolean gameMustRun) throws IOException {
        long end = System.nanoTime() + 30_000_000_000L;
        while (true) {
            pump();
            if (condition.getAsBoolean()) {
                return;
            }
            if (System.nanoTime() > end || (gameMustRun && !game.isAlive())) {
                throw new AssertionError("Timed out waiting for " + what + "; link " + link.state() + "; game log:\n"
                        + gameLog());
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
    }

    private float playerX() {
        String transform = live.values().get("Transform");
        return new JsonReader().parse(transform).get("position").asFloatArray()[0];
    }

    /** Waits for a snapshot newer than the current values and returns the player's x. */
    private float nextX() throws IOException {
        int before = snapshots;
        until("a live snapshot", () -> snapshots > before);
        return playerX();
    }

    @Test
    void theEditorControlsAndInspectsARealGame() throws Exception {
        link = GameLink.listen();
        game = start(Map.of(LinkProtocol.ENVIRONMENT, link.environmentValue()), 60_000L);
        until("the game to connect", link::connected);
        assertThat(link.game()).isEqualTo("link-game");

        link.requestEntities();
        until("the entity list", () -> !live.entities().isEmpty());
        LiveSession.LiveEntity player = live.entities().stream().filter(e -> "Player".equals(e.name()))
                .findFirst().orElseThrow();
        assertThat(player.tags()).containsExactly("player");
        assertThat(player.components()).contains("Transform");

        live.select(player.entity());
        link.subscribe(player.entity(), 10);
        float running = nextX();
        assertThat(nextX()).as("the player moves while the game runs").isGreaterThan(running);

        link.pause();
        until("the pause", live::paused);
        assertThat(live.status(link.state())).isEqualTo("Linked · paused");
        float paused = nextX();
        assertThat(nextX()).as("paused: no movement").isEqualTo(paused);
        assertThat(nextX()).isEqualTo(paused);

        link.step();
        until("the step", () -> playerX() != paused);
        assertThat(playerX() - paused).as("one fixed step of game time").isCloseTo(STEP, org.assertj.core.data.Offset
                .offset(1e-4f));
        assertThat(nextX()).as("still paused after the step").isEqualTo(playerX());

        link.timeScale(2f);
        until("the time scale", () -> live.timeScale() == 2f);
        link.resume();
        until("the resume", () -> !live.paused());
        assertThat(live.status(link.state())).isEqualTo("Linked · running ×2.0");
        float resumed = nextX();
        assertThat(nextX()).isGreaterThan(resumed);

        // Apply to scene: the live position goes into the scene entity of the same name, as one edit
        link.pause();
        until("the second pause", live::paused);
        float x = nextX();
        EcsSceneDocument scene = new EcsSceneDocument(List.of(
                new EcsSceneDocument.EntityDocument("e1", "Player", List.of(), null, 0f, 0f, Map.of())));
        LiveSession.Match match = LiveSession.match(scene, live.selectedName());
        assertThat(match.entityId()).isEqualTo("e1");
        LiveSession.Applied applied = LiveSession.apply(scene, null, "e1", "Transform",
                live.values().get("Transform"));
        assertThat(applied.reason()).isNull();
        assertThat(applied.document().entity("e1").x()).isEqualTo(x);
        assertThat(applied.document().entity("e1").y()).isEqualTo(2f);

        // the game ends: the link is lost and no process is left
        game.destroy();
        assertThat(game.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        until("the lost link", () -> link.state() == GameLink.State.LOST, false);
        assertThat(live.status(link.state())).isEqualTo("Link lost");
    }

    @Test
    void aGameStartedWithoutTheEditorRunsUnlinked() throws Exception {
        game = start(Map.of(), 1_500L);
        assertThat(game.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)).as("the game ran and exited").isTrue();
        assertThat(game.exitValue()).isZero();
        String log = gameLog();
        assertThat(log).contains("LinkTestGame running").contains("Starting Ember2D").doesNotContain("Exception");
        assertThat(log.toLowerCase(java.util.Locale.ROOT)).doesNotContain("editor link")
                .doesNotContain("linked to the editor");
    }
}
