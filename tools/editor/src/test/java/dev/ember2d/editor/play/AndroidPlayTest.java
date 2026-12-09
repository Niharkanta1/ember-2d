package dev.ember2d.editor.play;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Play on Emulator / Phone with fake adb, emulator and Gradle (F-071). */
@Timeout(30)
class AndroidPlayTest {

    @TempDir
    Path temp;

    final AndroidSdk sdk = new AndroidSdk(Path.of("sdk"), Path.of("adb"), Path.of("emulator"), "test");

    /** A fake process: its output, alive until destroyed. */
    static final class FakeProcess extends Process {
        final InputStream out;
        volatile boolean alive = true;

        FakeProcess(String output) {
            out = new ByteArrayInputStream(output.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public OutputStream getOutputStream() {
            return OutputStream.nullOutputStream();
        }

        @Override
        public InputStream getInputStream() {
            return out;
        }

        @Override
        public InputStream getErrorStream() {
            return InputStream.nullInputStream();
        }

        @Override
        public int waitFor() {
            return 0;
        }

        @Override
        public int exitValue() {
            return 0;
        }

        @Override
        public void destroy() {
            alive = false;
        }

        @Override
        public boolean isAlive() {
            return alive;
        }
    }

    /** Fake adb/emulator: answers by the joined command; records every command; time moves only in sleep. */
    static final class FakeTools implements AndroidTools {
        final List<String> commands = new CopyOnWriteArrayList<>();
        final Function<String, Exec> answer;
        volatile long now;
        volatile Runnable onSleep = () -> {
        };

        FakeTools(Function<String, Exec> answer) {
            this.answer = answer;
        }

        @Override
        public Exec run(List<String> command, long timeoutMs) {
            String c = String.join(" ", command);
            commands.add(c);
            return answer.apply(c);
        }

        @Override
        public Process start(List<String> command, boolean pipe) {
            String c = String.join(" ", command);
            commands.add("start " + c);
            return new FakeProcess(c.contains("logcat") ? "--------- beginning of main\n"
                    + "12-09 15:04:05.120   999   999 I ActivityManager: Start proc 4242:dev.ember2d.demo.input\n"
                    + "12-09 15:04:05.123  4242  4260 I Ember   : hello from the game\n" : "");
        }

        @Override
        public void sleep(long millis) throws InterruptedException {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            now += millis;
            onSleep.run();
            Thread.sleep(1);
        }

        @Override
        public long millis() {
            return now;
        }
    }

    static class FakeHost implements AndroidPlay.Host {
        final List<String> notes = new CopyOnWriteArrayList<>();
        volatile String installedOn;
        volatile boolean running;
        volatile Integer exit;
        volatile boolean cancelled;
        int exitAfterInstall = 0;

        @Override
        public void note(String line) {
            notes.add(line);
        }

        @Override
        public void startInstall(String serial) {
            installedOn = serial;
            running = true;
            exit = null;
            new Thread(() -> {
                try {
                    Thread.sleep(30);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                if (!cancelled) {
                    running = false;   // like GradleTaskRunner: the exit code is recorded a moment later
                    try {
                        Thread.sleep(20);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                    exit = exitAfterInstall;
                }
            }).start();
        }

        @Override
        public boolean taskRunning() {
            return running;
        }

        @Override
        public Integer exitCode() {
            return exit;
        }

        @Override
        public void cancelTask() {
            cancelled = true;
            exit = 1;
            running = false;
        }
    }

    Path build() throws IOException {
        Path f = temp.resolve("android/build.gradle");
        Files.createDirectories(f.getParent());
        Files.writeString(f, "android {\n    defaultConfig {\n        applicationId = 'dev.ember2d.demo.input'\n    }\n}\n");
        return f;
    }

    static void waitFor(AndroidPlay play, AndroidPlay.Step step) throws InterruptedException {
        for (int i = 0; i < 2000 && play.step() != step; i++) {
            Thread.sleep(5);
        }
        assertThat(play.step()).as(play.status()).isEqualTo(step);
    }

    @Test
    void startsTheAvdWaitsForBootInstallsLaunchesAndStreamsTheLog() throws Exception {
        int[] devicesCalls = {0};
        int[] bootCalls = {0};
        boolean[] appGone = {false};
        FakeTools tools = new FakeTools(c -> {
            if (c.equals("adb devices -l")) {
                return new AndroidTools.Exec(0, ++devicesCalls[0] < 3 ? "List of devices attached\n"
                        : "List of devices attached\nemulator-5554 device model:sdk_gphone64 transport_id:1\n");
            }
            if (c.endsWith("getprop sys.boot_completed")) {
                return new AndroidTools.Exec(0, ++bootCalls[0] < 3 ? "\n" : "1\n");
            }
            if (c.contains("monkey")) {
                return new AndroidTools.Exec(0, "Events injected: 1\n");
            }
            if (c.endsWith("shell ps -A")) {   // Android 6: ps takes -A as a name filter and lists nothing
                return new AndroidTools.Exec(0, "USER     PID   PPID  VSIZE  RSS     WCHAN    PC        NAME\n");
            }
            if (c.endsWith("shell ps")) {
                return new AndroidTools.Exec(0, "USER     PID   PPID  VSIZE  RSS     WCHAN    PC        NAME\n"
                        + "root      1     0     8784   756   SyS_epoll_ 00000000 S /init\n"
                        + (appGone[0] ? "" : "u0_a57   4242  1400  1046228 60124 SyS_epoll_ 00000000 S "
                        + "dev.ember2d.demo.input\n"));
            }
            return new AndroidTools.Exec(0, "OK\n");
        });
        FakeHost host = new FakeHost();
        AndroidPlay play = new AndroidPlay(tools, host);
        play.start(sdk, "demo-input", build(), AndroidPlay.Target.avd("ember-api23"));
        waitFor(play, AndroidPlay.Step.RUNNING);
        assertThat(host.installedOn).isEqualTo("emulator-5554");
        assertThat(tools.commands).contains("start emulator -avd ember-api23",
                "adb -s emulator-5554 shell monkey -p dev.ember2d.demo.input -c android.intent.category.LAUNCHER 1",
                "start adb -s emulator-5554 logcat -v threadtime -T 1");
        String hello = "12-09 15:04:05.123  4242  4260 I Ember   : hello from the game";
        for (int i = 0; i < 200 && !host.notes.contains(hello); i++) {
            Thread.sleep(5);
        }
        assertThat(host.notes).contains("Starting the emulator ember-api23...", "Launched dev.ember2d.demo.input on "
                + "emulator-5554.", hello);
        assertThat(host.notes).noneMatch(n -> n.contains("ActivityManager") || n.contains("beginning of"));
        appGone[0] = true;
        waitFor(play, AndroidPlay.Step.STOPPED);
        assertThat(host.notes).contains("Android: dev.ember2d.demo.input stopped on emulator-5554.");
        assertThat(tools.commands).noneMatch(c -> c.contains("force-stop"));
    }

    @Test
    void theAppProcessIsFoundInPsOutputOfOldAndNewAndroid() {
        assertThat(AndroidPlay.psPid("USER PID PPID VSIZE RSS WCHAN PC NAME\n"
                + "u0_a57    4242  1400  1046228 60124 SyS_epoll_ 00000000 S dev.ember2d.demo.input\n",
                "dev.ember2d.demo.input")).isEqualTo("4242");
        assertThat(AndroidPlay.psPid("USER PID PPID VSZ RSS WCHAN ADDR S NAME\r\n"
                + "u0_a90  77  610 1234 5678 0 0 S dev.ember2d.demo.input\r\n", "dev.ember2d.demo.input"))
                .isEqualTo("77");
        assertThat(AndroidPlay.psPid("u0_a90  78  610 1 2 0 0 S dev.ember2d.demo.input:remote\n",
                "dev.ember2d.demo.input")).isNull();
        assertThat(AndroidPlay.psPid("", "x")).isNull();
    }

    @Test
    void logLinesAreMatchedByTheirProcessId() {
        assertThat(AndroidPlay.logPid("12-09 15:04:05.123  4242  4260 I Ember   : hi")).isEqualTo("4242");
        assertThat(AndroidPlay.logPid("--------- beginning of main")).isNull();
        assertThat(AndroidPlay.logPid("")).isNull();
    }

    @Test
    void aRunningEmulatorIsReusedAndStopForceStopsTheApp() throws Exception {
        FakeTools tools = new FakeTools(c -> {
            if (c.equals("adb devices -l")) {
                return new AndroidTools.Exec(0, "List of devices attached\nemulator-5556 device transport_id:1\n");
            }
            if (c.endsWith("emu avd name")) {
                return new AndroidTools.Exec(0, "ember-api23\nOK\n");
            }
            if (c.endsWith("getprop sys.boot_completed")) {
                return new AndroidTools.Exec(0, "1\n");
            }
            if (c.endsWith("shell ps -A")) {   // Android 8+
                return new AndroidTools.Exec(0, "USER  PID  PPID  VSZ  RSS WCHAN ADDR S NAME\n"
                        + "u0_a90  77  610 1234 5678 0 0 S dev.ember2d.demo.input\n");
            }
            return new AndroidTools.Exec(0, "Events injected: 1\n");
        });
        FakeHost host = new FakeHost();
        AndroidPlay play = new AndroidPlay(tools, host);
        play.start(sdk, "demo-input", build(), AndroidPlay.Target.avd("ember-api23"));
        waitFor(play, AndroidPlay.Step.RUNNING);
        assertThat(tools.commands).noneMatch(c -> c.startsWith("start emulator"));
        play.stop();
        play.join(5000);
        assertThat(play.step()).isEqualTo(AndroidPlay.Step.STOPPED);
        assertThat(tools.commands).contains("adb -s emulator-5556 shell am force-stop dev.ember2d.demo.input");
        assertThat(host.notes).contains("Stopped dev.ember2d.demo.input on emulator-5556.");
    }

    @Test
    void phoneProblemsBuildFailureAndBootTimeoutStopTheFlowWithTheirReason() throws Exception {
        FakeTools unauthorized = new FakeTools(c -> new AndroidTools.Exec(0,
                "List of devices attached\nR58N12345AB unauthorized usb:1-1\n"));
        FakeHost host = new FakeHost();
        AndroidPlay play = new AndroidPlay(unauthorized, host);
        play.start(sdk, "demo-input", build(), AndroidPlay.Target.device("R58N12345AB"));
        waitFor(play, AndroidPlay.Step.FAILED);
        assertThat(play.status()).contains("unauthorized: accept the USB debugging prompt");

        play.start(sdk, "demo-input", build(), AndroidPlay.Target.device("absent"));
        waitFor(play, AndroidPlay.Step.FAILED);
        assertThat(play.status()).contains("absent is not connected");

        FakeTools phone = new FakeTools(c -> new AndroidTools.Exec(0, "List of devices attached\nf69c3330 device\n"));
        FakeHost failing = new FakeHost();
        failing.exitAfterInstall = 1;
        AndroidPlay build = new AndroidPlay(phone, failing);
        build.start(sdk, "demo-input", build(), AndroidPlay.Target.device("f69c3330"));
        waitFor(build, AndroidPlay.Step.FAILED);
        assertThat(build.status()).contains("build or installation failed (exit code 1)");
        assertThat(phone.commands).noneMatch(c -> c.contains("monkey"));

        FakeTools neverBoots = new FakeTools(c -> new AndroidTools.Exec(0, c.equals("adb devices -l")
                ? "List of devices attached\nemulator-5554 device\n" : "\n"));
        AndroidPlay boot = new AndroidPlay(neverBoots, new FakeHost());
        boot.start(sdk, "demo-input", build(), AndroidPlay.Target.avd("ember-api24"));
        waitFor(boot, AndroidPlay.Step.FAILED);
        assertThat(boot.status()).contains("timed out after 240 s");

        AndroidPlay noId = new AndroidPlay(phone, new FakeHost());
        noId.start(sdk, "demo-input", temp.resolve("missing.gradle"), AndroidPlay.Target.device("f69c3330"));
        waitFor(noId, AndroidPlay.Step.FAILED);
        assertThat(noId.status()).contains("could not read applicationId");
    }

    @Test
    void stopCancelsEachStep() throws Exception {
        // while the emulator boots (it appears after the start, then never finishes booting)
        int[] calls = {0};
        FakeTools booting = new FakeTools(c -> new AndroidTools.Exec(0, c.equals("adb devices -l")
                ? (++calls[0] > 1 ? "List of devices attached\nemulator-5554 device\n" : "List of devices attached\n")
                : "\n"));
        AndroidPlay a = new AndroidPlay(booting, new FakeHost());
        a.start(sdk, "demo-input", build(), AndroidPlay.Target.avd("ember-api24"));
        waitFor(a, AndroidPlay.Step.BOOTING);
        a.stop();
        a.join(5000);
        assertThat(a.step()).isEqualTo(AndroidPlay.Step.STOPPED);

        // while Gradle installs: the task is cancelled
        FakeTools phone = new FakeTools(c -> new AndroidTools.Exec(0, "List of devices attached\nf69c3330 device\n"));
        FakeHost slow = new FakeHost() {
            @Override
            public void startInstall(String serial) {
                installedOn = serial;
                running = true;   // never finishes on its own
            }
        };
        AndroidPlay b = new AndroidPlay(phone, slow);
        b.start(sdk, "demo-input", build(), AndroidPlay.Target.device("f69c3330"));
        waitFor(b, AndroidPlay.Step.BUILDING);
        b.stop();
        b.join(5000);
        assertThat(slow.cancelled).isTrue();
        assertThat(b.step()).isEqualTo(AndroidPlay.Step.STOPPED);
        assertThat(phone.commands).noneMatch(c -> c.contains("monkey") || c.contains("force-stop"));
    }
}
