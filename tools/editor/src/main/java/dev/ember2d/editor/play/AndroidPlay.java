package dev.ember2d.editor.play;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Play on Emulator and Play on Phone (F-071, decisions 3A-5A), one run at a time on a worker thread: start the AVD if
 * needed, wait for adb and {@code sys.boot_completed}, run {@code :demos:<game>:android:installDebug} in the task slot
 * with {@code ANDROID_SERIAL}, launch the app as the {@code run-demo-android-*.bat} scripts do, then stream its log
 * ({@code logcat --pid}) into Task Output until the app ends or Stop. Stop force-stops the app; an emulator the flow
 * started keeps running (it is the user's).
 */
public final class AndroidPlay {

    public enum Step { IDLE, STARTING_EMULATOR, BOOTING, BUILDING, LAUNCHING, RUNNING, FAILED, STOPPED }

    /** What the flow needs from the editor; a fake in tests. Any thread. */
    public interface Host {
        /** A line in Task Output. */
        void note(String line);

        /** Starts {@code installDebug} for the game in the task slot with {@code ANDROID_SERIAL=serial}. */
        void startInstall(String serial) throws IOException;

        boolean taskRunning();

        Integer exitCode();

        void cancelTask();
    }

    /** Where to play: an AVD to start (or reuse when it runs), or a device serial. */
    public record Target(String avd, String serial) {
        public static Target avd(String name) {
            return new Target(name, null);
        }

        public static Target device(String serial) {
            return new Target(null, serial);
        }

        public String label() {
            return avd != null ? avd : serial;
        }
    }

    static final long BOOT_TIMEOUT_MS = 240_000;
    static final long POLL_MS = 2000;
    static final long PID_TIMEOUT_MS = 10_000;
    private static final Pattern APPLICATION_ID = Pattern.compile(
            "^\\s*applicationId\\s*=?\\s*['\"]([A-Za-z][A-Za-z0-9_.]*)['\"]", Pattern.MULTILINE);

    private final AndroidTools tools;
    private final Host host;
    private volatile Step step = Step.IDLE;
    private volatile String status = "";
    private volatile Thread worker;
    private volatile boolean stopRequested;
    private volatile Process logcat;
    /** The app's process once known; logcat lines wait in {@link #pendingLog} until then. */
    private volatile String logPid;
    private final List<String> pendingLog = new ArrayList<>();
    private volatile String launchedSerial;
    private volatile String launchedId;
    private AndroidSdk sdk;

    public AndroidPlay(AndroidTools tools, Host host) {
        this.tools = tools;
        this.host = host;
    }

    public Step step() {
        return step;
    }

    /** One line for the toolbar: "Booting ember-api23...", "Running on RMX3461", the failure. */
    public String status() {
        return status;
    }

    /** Whether a run is under way (from starting the emulator to the app running). */
    public boolean active() {
        return switch (step) {
            case STARTING_EMULATOR, BOOTING, BUILDING, LAUNCHING, RUNNING -> true;
            default -> false;
        };
    }

    /** Starts a run; ignored while one is active. */
    public synchronized void start(AndroidSdk androidSdk, String game, Path androidBuildGradle, Target target) {
        if (active()) {
            return;
        }
        sdk = androidSdk;
        stopRequested = false;
        launchedSerial = null;
        launchedId = null;
        step = Step.STARTING_EMULATOR;
        status = "Preparing " + target.label() + "...";
        Thread t = new Thread(() -> run(game, androidBuildGradle, target), "ember-android-play");
        t.setDaemon(true);
        worker = t;
        t.start();
    }

    /** Waits for the worker to end (tests). */
    void join(long millis) throws InterruptedException {
        Thread t = worker;
        if (t != null) {
            t.join(millis);
        }
    }

    /** Stop: cancels the step under way, or force-stops the running app; an emulator keeps running. */
    public void stop() {
        stopRequested = true;
        Thread t = worker;
        if (step == Step.BUILDING) {
            host.cancelTask();
        }
        if (t != null) {
            t.interrupt();
        }
    }

    private void run(String game, Path androidBuildGradle, Target target) {
        try {
            String id = applicationId(androidBuildGradle);
            if (id == null) {
                fail("could not read applicationId from " + androidBuildGradle);
                return;
            }
            String serial = target.avd() != null ? emulator(target.avd()) : device(target.serial());
            if (serial == null) {
                return;   // failed with its reason
            }
            enter(Step.BUILDING, "Building and installing " + game + " on " + target.label() + "...");
            while (host.taskRunning()) {   // a scene save may have started the manifest update
                tools.sleep(200);
                checkStop();
            }
            host.startInstall(serial);
            host.note("Android: installing on " + serial + (target.avd() != null ? " (" + target.avd() + ")" : "")
                    + "; the app is " + id + ".");
            while (host.taskRunning()) {
                tools.sleep(200);
                checkStop();
            }
            checkStop();
            Integer exit = host.exitCode();
            for (int i = 0; exit == null && i < 50; i++) {   // the exit code is recorded a moment after the process ends
                tools.sleep(100);
                checkStop();
                exit = host.exitCode();
            }
            if (exit == null || exit != 0) {
                fail("the Android build or installation failed (exit code " + exit + "); see Task Output above");
                return;
            }
            enter(Step.LAUNCHING, "Launching " + id + "...");
            startLogcat(serial);   // before the launch, so the app's first lines are not missed
            AndroidTools.Exec launch = adb(30_000, "-s", serial, "shell", "monkey", "-p", id, "-c",
                    "android.intent.category.LAUNCHER", "1");
            if (!launch.ok() || launch.output().contains("No activities found")
                    || launch.output().contains("monkey aborted")) {
                fail("the APK was installed, but Android could not launch " + id + " ("
                        + launch.output().strip().replace('\n', ' ') + ")");
                return;
            }
            launchedSerial = serial;
            launchedId = id;
            host.note("Launched " + id + " on " + serial + ".");
            enter(Step.RUNNING, "Running on " + target.label());
            streamLog(serial, id);
        } catch (InterruptedException e) {
            stopped();
        } catch (IOException | RuntimeException e) {
            fail(e.getMessage() == null ? e.toString() : e.getMessage());
        } finally {
            Process l = logcat;
            if (l != null) {
                l.destroy();
                logcat = null;
            }
            if (stopRequested && launchedSerial != null) {
                forceStop();
            }
        }
    }

    /** A running emulator from {@code avd}, or one started and booted now; null after a failure. */
    private String emulator(String avd) throws IOException, InterruptedException {
        long start = tools.millis();
        Set<String> before = new HashSet<>();
        for (AndroidDevice d : devices()) {
            if (d.emulator() && d.usable()) {
                if (avd.equals(AndroidDevices.avdName(tools, sdk, d.serial()))) {
                    enter(Step.BOOTING, "Waiting for " + avd + " to finish booting...");
                    return booted(d.serial(), avd, start) ? d.serial() : null;
                }
            }
            before.add(d.serial());
        }
        if (sdk.emulator() == null) {
            fail("the Android Emulator was not found in the SDK; install it, or start " + avd + " yourself");
            return null;
        }
        enter(Step.STARTING_EMULATOR, "Starting " + avd + "...");
        host.note("Starting the emulator " + avd + "...");
        tools.start(List.of(sdk.emulator().toString(), "-avd", avd), false);   // not stopped by the editor: the user's
        String serial = null;
        while (serial == null) {
            if (elapsed(start) > BOOT_TIMEOUT_MS) {
                fail("timed out after " + BOOT_TIMEOUT_MS / 1000 + " s waiting for " + avd + " to connect to adb");
                return null;
            }
            tools.sleep(POLL_MS);
            checkStop();
            for (AndroidDevice d : devices()) {
                if (d.emulator() && !before.contains(d.serial()) && d.usable()) {
                    serial = d.serial();
                }
            }
        }
        enter(Step.BOOTING, "Booting " + avd + " (" + serial + ")...");
        host.note("Booting " + avd + " (" + serial + ")...");
        return booted(serial, avd, start) ? serial : null;
    }

    private boolean booted(String serial, String name, long start) throws IOException, InterruptedException {
        while (true) {
            AndroidTools.Exec e = adb(10_000, "-s", serial, "shell", "getprop", "sys.boot_completed");
            if (e.ok() && e.output().strip().equals("1")) {
                host.note(name + " is ready (" + elapsed(start) / 1000 + " s).");
                return true;
            }
            if (elapsed(start) > BOOT_TIMEOUT_MS) {
                fail("timed out after " + BOOT_TIMEOUT_MS / 1000 + " s waiting for " + name + " to finish booting");
                return false;
            }
            tools.sleep(POLL_MS);
            checkStop();
        }
    }

    /** The serial when that device is connected and usable; null after a failure. */
    private String device(String serial) throws IOException, InterruptedException {
        enter(Step.BOOTING, "Checking " + serial + "...");
        for (AndroidDevice d : devices()) {
            if (d.serial().equals(serial)) {
                if (d.usable()) {
                    return serial;
                }
                fail(d.label());
                return null;
            }
        }
        fail(serial + " is not connected: plug it in with USB debugging on and accept the prompt on the phone");
        return null;
    }

    /**
     * Follows the device's log from now. "logcat --pid" needs Android 7, so lines are matched by the PID in
     * their threadtime header; lines that come before the app's PID is known wait (at most 2000).
     */
    private void startLogcat(String serial) throws IOException {
        logPid = null;
        synchronized (pendingLog) {
            pendingLog.clear();
        }
        Process l = tools.start(List.of(sdk.adb().toString(), "-s", serial, "logcat", "-v", "threadtime", "-T", "1"),
                true);
        logcat = l;
        Thread reader = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(l.getInputStream(),
                    StandardCharsets.UTF_8))) {
                for (String line; (line = in.readLine()) != null; ) {
                    logLine(line);
                }
            } catch (IOException ignored) {
                // logcat was stopped
            }
        }, "ember-android-logcat");
        reader.setDaemon(true);
        reader.start();
    }

    private void logLine(String line) {
        synchronized (pendingLog) {
            String pid = logPid;
            if (pid == null) {
                if (pendingLog.size() < 2000) {
                    pendingLog.add(line);
                }
            } else if (pid.equals(logPid(line))) {
                host.note(line);
            }
        }
    }

    private void showLogOf(String pid) {
        synchronized (pendingLog) {
            logPid = pid;
            for (String line : pendingLog) {
                if (pid.equals(logPid(line))) {
                    host.note(line);
                }
            }
            pendingLog.clear();
        }
    }

    private void streamLog(String serial, String id) throws IOException, InterruptedException {
        String pid = null;
        long start = tools.millis();
        while ((pid = pid(serial, id)) == null && elapsed(start) < PID_TIMEOUT_MS) {
            tools.sleep(500);
            checkStop();
        }
        if (pid == null) {
            host.note("Android: " + id + " is not running on " + serial + " (no process); no log to show.");
            enter(Step.STOPPED, "Stopped: " + id + " is not running");
            return;
        }
        showLogOf(pid);
        while (true) {   // until the app ends or Stop
            tools.sleep(POLL_MS);
            checkStop();
            if (!pid.equals(pid(serial, id))) {
                host.note("Android: " + id + " stopped on " + serial + ".");
                launchedSerial = null;
                enter(Step.STOPPED, "Stopped");
                return;
            }
        }
    }

    /** The app's process ID from {@code ps -A} (Android 8+) or {@code ps} (older), or null. */
    private String pid(String serial, String id) throws IOException, InterruptedException {
        for (String[] ps : new String[][] {{"ps", "-A"}, {"ps"}}) {
            List<String> args = new ArrayList<>(List.of("-s", serial, "shell"));
            args.addAll(List.of(ps));
            AndroidTools.Exec e = adb(5000, args.toArray(String[]::new));
            String pid = psPid(e.output(), id);
            if (pid != null) {
                return pid;
            }
        }
        return null;
    }

    /** The PID column of the {@code ps} line whose last column is {@code id}, or null. */
    static String psPid(String psOutput, String id) {
        for (String line : psOutput.split("\\R")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length >= 3 && parts[parts.length - 1].equals(id) && parts[1].matches("\\d+")) {
                return parts[1];
            }
        }
        return null;
    }

    private void forceStop() {
        String serial = launchedSerial;
        String id = launchedId;
        launchedSerial = null;
        try {
            AndroidTools.Exec e = tools.run(List.of(sdk.adb().toString(), "-s", serial, "shell", "am", "force-stop",
                    id), 10_000);
            host.note(e.ok() ? "Stopped " + id + " on " + serial + "." : "Could not stop " + id + ": " + e.output());
        } catch (IOException e) {
            host.note("Could not stop " + id + ": " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private List<AndroidDevice> devices() throws IOException, InterruptedException {
        AndroidTools.Exec e = adb(15_000, "devices", "-l");
        if (!e.ok()) {
            throw new IOException("adb devices failed: " + e.output().strip());
        }
        return AndroidDevices.parseDevices(e.output());
    }

    private AndroidTools.Exec adb(long timeoutMs, String... args) throws IOException, InterruptedException {
        List<String> command = new java.util.ArrayList<>();
        command.add(sdk.adb().toString());
        command.addAll(List.of(args));
        return tools.run(command, timeoutMs);
    }

    private void checkStop() throws InterruptedException {
        if (stopRequested || Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
    }

    private void enter(Step s, String text) {
        step = s;
        status = text;
    }

    private void fail(String why) {
        if (stopRequested) {
            stopped();
            return;
        }
        step = Step.FAILED;
        status = "Failed: " + why;
        host.note("Android: " + why + ".");
    }

    private void stopped() {
        step = Step.STOPPED;
        status = "Stopped";
        host.note("Android: stopped.");
    }

    private long elapsed(long startMillis) {
        return tools.millis() - startMillis;
    }

    /** The process ID of a {@code logcat -v threadtime} line ("12-09 15:04:05.123  4242  4260 I Tag: text"), or null. */
    static String logPid(String line) {
        String[] parts = line.trim().split("\\s+", 4);
        return parts.length >= 3 && parts[2].matches("\\d+") ? parts[2] : null;
    }

    /** The {@code applicationId} in a game's {@code android/build.gradle}, or null. */
    public static String applicationId(Path androidBuildGradle) {
        try {
            Matcher m = APPLICATION_ID.matcher(Files.readString(androidBuildGradle, StandardCharsets.UTF_8));
            return m.find() ? m.group(1) : null;
        } catch (IOException e) {
            return null;
        }
    }
}
