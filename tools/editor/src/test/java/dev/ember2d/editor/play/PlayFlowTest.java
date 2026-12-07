package dev.ember2d.editor.play;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Play from the editor (F-047): save first, wait for the manifest task, start, stop, and failures. */
class PlayFlowTest {

    /** A scripted task runner and scene: one task slot, as in {@code GradleTaskRunner}. */
    static final class FakeHost implements PlayFlow.Host {
        final List<String> calls = new ArrayList<>();
        String saveProblem;
        boolean saveStartsManifestTask;
        boolean running;
        long version;
        Integer exit;
        RuntimeException startFails;

        void startTask(String name) {
            calls.add(name);
            version++;
            running = true;
            exit = null;
        }

        void finishTask(int code) {
            running = false;
            exit = code;
        }

        @Override
        public String save() {
            calls.add("save");
            if (saveProblem == null && saveStartsManifestTask) {
                startTask("manifest");
            }
            return saveProblem;
        }

        @Override
        public boolean taskRunning() {
            return running;
        }

        @Override
        public long taskVersion() {
            return version;
        }

        @Override
        public Integer exitCode() {
            return exit;
        }

        @Override
        public void startGame() {
            if (startFails != null) {
                throw startFails;
            }
            startTask("game");
        }

        @Override
        public void cancelTask() {
            calls.add("cancel");
            finishTask(1);
        }
    }

    private final FakeHost host = new FakeHost();
    private final PlayFlow flow = new PlayFlow(host);

    @Test
    void aDirtyWritableSceneIsSavedBeforeTheGameStarts() {
        flow.play("my-game", true, false);

        assertThat(host.calls).containsExactly("save", "game");
        assertThat(flow.isPlaying()).isTrue();
        assertThat(flow.status()).startsWith("Playing my-game");
        assertThat(flow.canPlay()).isFalse();
    }

    @Test
    void aCleanOrReadOnlySceneIsNotSaved() {
        flow.play("demo-x", true, true);
        assertThat(host.calls).containsExactly("game");
        assertThat(flow.status()).isEqualTo("Playing demo-x (Shift+F5 stops)");
        flow.stop();

        flow.update();
        flow.play("my-game", false, false);
        assertThat(host.calls).containsExactly("game", "cancel", "game");
    }

    @Test
    void theFirstSaveWaitsForTheManifestTaskThenStarts() {
        host.saveStartsManifestTask = true;

        flow.play("my-game", true, false);
        assertThat(flow.state()).isEqualTo(PlayFlow.State.WAITING_FOR_MANIFEST);
        flow.update();
        assertThat(host.calls).containsExactly("save", "manifest");   // still running

        host.finishTask(0);
        flow.update();
        assertThat(host.calls).containsExactly("save", "manifest", "game");
        assertThat(flow.isPlaying()).isTrue();
    }

    @Test
    void aFailedManifestTaskOrSaveDoesNotStartTheGame() {
        host.saveStartsManifestTask = true;
        flow.play("my-game", true, false);
        host.finishTask(2);
        flow.update();
        assertThat(host.calls).doesNotContain("game");
        assertThat(flow.problem()).contains("exit code 2");
        assertThat(flow.state()).isEqualTo(PlayFlow.State.IDLE);

        host.saveStartsManifestTask = false;
        host.saveProblem = "disk full";
        flow.play("my-game", true, false);
        assertThat(host.calls).doesNotContain("game");
        assertThat(flow.problem()).contains("could not save").contains("disk full");
    }

    @Test
    void stopEndsOnlyThePlayTaskAndTheStatusShowsTheExit() {
        flow.play("my-game", false, false);
        flow.stop();
        flow.update();

        assertThat(flow.isPlaying()).isFalse();
        assertThat(flow.status()).isEqualTo("Stopped (exit code 1)");

        host.startTask("other");   // another task (e.g. Create Game) is not stopped by Stop
        flow.stop();
        assertThat(host.calls).containsExactly("game", "cancel", "other");
        assertThat(flow.canPlay()).isFalse();
    }

    @Test
    void theGameClosingByItselfIsNoticedAndAStartFailureIsReported() {
        flow.play("my-game", false, false);
        host.running = false;   // the process ended, the exit code is not recorded yet
        flow.update();
        assertThat(flow.state()).isEqualTo(PlayFlow.State.PLAYING);
        assertThat(flow.isPlaying()).isFalse();
        host.finishTask(0);
        flow.update();
        assertThat(flow.status()).isEqualTo("Stopped (exit code 0)");

        host.startFails = new IllegalStateException("no desktop module");
        flow.play("my-game", false, false);
        assertThat(flow.problem()).contains("no desktop module");
        assertThat(flow.isPlaying()).isFalse();
    }
}
