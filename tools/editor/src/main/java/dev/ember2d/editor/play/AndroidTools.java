package dev.ember2d.editor.play;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Runs {@code adb} and {@code emulator} (F-071); a fake in tests. */
public interface AndroidTools {

    /** A finished command: its exit code and output (stdout and stderr together). */
    record Exec(int exit, String output) {
        public boolean ok() {
            return exit == 0;
        }
    }

    /** Runs a command to its end; a command still running after {@code timeoutMs} is killed (exit -1). */
    Exec run(List<String> command, long timeoutMs) throws IOException, InterruptedException;

    /** Starts a long-running command: {@code emulator} (output dropped) or {@code logcat} (output piped). */
    Process start(List<String> command, boolean pipeOutput) throws IOException;

    void sleep(long millis) throws InterruptedException;

    /** A monotonic clock in milliseconds (fakes advance it in {@link #sleep}). */
    default long millis() {
        return System.nanoTime() / 1_000_000;
    }

    /** The real thing, with {@link ProcessBuilder}. */
    AndroidTools SYSTEM = new AndroidTools() {
        @Override
        public Exec run(List<String> command, long timeoutMs) throws IOException, InterruptedException {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thread reader = new Thread(() -> {
                try (InputStream in = p.getInputStream()) {
                    in.transferTo(out);
                } catch (IOException ignored) {
                    // the process ended
                }
            }, "ember-adb-output");
            reader.setDaemon(true);
            reader.start();
            if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                p.destroyForcibly();
                reader.join(1000);
                return new Exec(-1, out.toString(StandardCharsets.UTF_8));
            }
            reader.join(2000);
            return new Exec(p.exitValue(), out.toString(StandardCharsets.UTF_8));
        }

        @Override
        public Process start(List<String> command, boolean pipeOutput) throws IOException {
            ProcessBuilder b = new ProcessBuilder(command).redirectErrorStream(true);
            if (!pipeOutput) {
                b.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            }
            return b.start();
        }

        @Override
        public void sleep(long millis) throws InterruptedException {
            Thread.sleep(millis);
        }
    };
}
