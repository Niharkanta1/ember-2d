package dev.ember2d.editor.play;

/**
 * Play from the editor (F-047) without UI: Play saves a dirty, writable scene first, waits for the first-save manifest
 * task when one was started, then starts the game; Stop ends it. The editor calls {@link #update} once per frame.
 */
public final class PlayFlow {

    /** What the flow needs from the editor; a fake in tests. */
    public interface Host {
        /** Saves the open scene; returns null on success, otherwise why it failed. May start the manifest task. */
        String save();

        boolean taskRunning();

        long taskVersion();

        /** Exit code of the last task, or null while it runs (or when none ran). */
        Integer exitCode();

        /** Starts the game's desktop dev launcher as the runner's task. */
        void startGame() throws Exception;

        void cancelTask();
    }

    public enum State { IDLE, WAITING_FOR_MANIFEST, PLAYING }

    private final Host host;
    private State state = State.IDLE;
    private String game;
    private boolean readOnly;
    private long waitVersion = -1;
    private long playVersion = -1;
    private String problem;
    private Integer lastExit;

    public PlayFlow(Host host) {
        this.host = host;
    }

    /** Scene › Play for {@code game}: {@code dirty} and {@code readOnly} describe the open scene. */
    public void play(String game, boolean dirty, boolean readOnly) {
        if (!canPlay()) {
            return;
        }
        this.game = game;
        this.readOnly = readOnly;
        problem = null;
        lastExit = null;
        if (dirty && !readOnly) {
            long before = host.taskVersion();
            String saveProblem = host.save();
            if (saveProblem != null) {
                problem = "could not save the scene: " + saveProblem;
                return;
            }
            if (host.taskVersion() != before) {   // the first save started the manifest update
                waitVersion = host.taskVersion();
                state = State.WAITING_FOR_MANIFEST;
                return;
            }
        }
        start();
    }

    /** Called every frame: starts the game once the manifest task ends, and notices that the game ended. */
    public void update() {
        if (state == State.WAITING_FOR_MANIFEST && host.taskVersion() == waitVersion && !host.taskRunning()) {
            Integer exit = host.exitCode();
            if (exit == null) {
                return;
            }
            state = State.IDLE;
            if (exit == 0) {
                start();
            } else {
                problem = "asset manifest update failed (exit code " + exit + "); the game was not started";
            }
        } else if (state == State.PLAYING && !(host.taskVersion() == playVersion && host.taskRunning())) {
            boolean ours = host.taskVersion() == playVersion;
            if (ours && host.exitCode() == null) {
                return;   // the process ended; its exit code is recorded a moment later
            }
            state = State.IDLE;
            lastExit = ours ? host.exitCode() : null;
        }
    }

    /** Scene › Stop: ends the game started by Play (not another task). */
    public void stop() {
        if (isPlaying()) {
            host.cancelTask();
        }
    }

    public boolean canPlay() {
        return state == State.IDLE && !host.taskRunning();
    }

    public boolean isPlaying() {
        return state == State.PLAYING && host.taskVersion() == playVersion && host.taskRunning();
    }

    public State state() {
        return state;
    }

    /** Why the last Play did not start, or null. */
    public String problem() {
        return problem;
    }

    /** One line for the Scene panel, or null before the first Play. */
    public String status() {
        return switch (state) {
            case WAITING_FOR_MANIFEST -> "Saved; updating the asset manifest before playing " + game;
            case PLAYING -> "Playing " + game + (readOnly ? "" : " - saving reloads the scene") + " (Shift+F5 stops)";
            case IDLE -> game == null || problem != null ? null
                    : lastExit == null ? "Stopped" : "Stopped (exit code " + lastExit + ")";
        };
    }

    private void start() {
        try {
            host.startGame();
            playVersion = host.taskVersion();
            state = State.PLAYING;
        } catch (Exception e) {
            state = State.IDLE;
            problem = "could not start the game: " + e.getMessage();
        }
    }
}
