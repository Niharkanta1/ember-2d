package dev.ember2d.editor.play;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The connected devices and the emulator's AVDs (F-071), refreshed on a daemon thread so the menus never wait for adb.
 */
public final class AndroidDevices {

    /** What the menus show. */
    public record Snapshot(List<AndroidDevice> devices, List<String> avds, String problem, boolean loading) {
        public static final Snapshot EMPTY = new Snapshot(List.of(), List.of(), null, false);

        public List<AndroidDevice> emulators() {
            return devices.stream().filter(AndroidDevice::emulator).toList();
        }

        public List<AndroidDevice> phones() {
            return devices.stream().filter(d -> !d.emulator()).toList();
        }

        /** AVDs with no running emulator. */
        public List<String> stoppedAvds() {
            return avds.stream().filter(a -> emulators().stream().noneMatch(d -> a.equals(d.avd()))).toList();
        }
    }

    private static final Pattern AVD = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]*");
    private static final long TIMEOUT_MS = 15_000;

    private final AndroidTools tools;
    private volatile Snapshot snapshot = Snapshot.EMPTY;
    private volatile boolean running;

    public AndroidDevices(AndroidTools tools) {
        this.tools = tools;
    }

    public Snapshot snapshot() {
        return snapshot;
    }

    /** Lists devices and AVDs again on a daemon thread; does nothing while a refresh runs. */
    public synchronized void refresh(AndroidSdk sdk) {
        if (running) {
            return;
        }
        running = true;
        Snapshot before = snapshot;
        snapshot = new Snapshot(before.devices(), before.avds(), before.problem(), true);
        Thread t = new Thread(() -> {
            try {
                snapshot = load(sdk, tools);
            } finally {
                running = false;
            }
        }, "ember-android-devices");
        t.setDaemon(true);
        t.start();
    }

    /** Runs {@code adb devices -l}, {@code adb emu avd name} per emulator and {@code emulator -list-avds}. */
    static Snapshot load(AndroidSdk sdk, AndroidTools tools) {
        if (sdk == null || sdk.adb() == null) {
            return new Snapshot(List.of(), List.of(), sdk == null ? "No Android SDK." : sdk.problem(), false);
        }
        try {
            AndroidTools.Exec devices = tools.run(List.of(sdk.adb().toString(), "devices", "-l"), TIMEOUT_MS);
            if (!devices.ok()) {
                return new Snapshot(List.of(), List.of(), "adb devices failed: " + firstLine(devices.output()), false);
            }
            List<AndroidDevice> list = new ArrayList<>();
            for (AndroidDevice d : parseDevices(devices.output())) {
                if (d.emulator() && d.usable()) {
                    d = d.withAvd(avdName(tools, sdk, d.serial()));
                }
                list.add(d);
            }
            List<String> avds = List.of();
            if (sdk.emulator() != null) {
                AndroidTools.Exec a = tools.run(List.of(sdk.emulator().toString(), "-list-avds"), TIMEOUT_MS);
                avds = a.ok() ? parseAvds(a.output()) : List.of();
            }
            return new Snapshot(List.copyOf(list), avds, null, false);
        } catch (java.io.IOException e) {
            return new Snapshot(List.of(), List.of(), "adb could not run: " + e.getMessage(), false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Snapshot.EMPTY;
        }
    }

    /** The AVD a running emulator was started from, or null. */
    static String avdName(AndroidTools tools, AndroidSdk sdk, String serial) throws java.io.IOException,
            InterruptedException {
        AndroidTools.Exec e = tools.run(List.of(sdk.adb().toString(), "-s", serial, "emu", "avd", "name"), 5000);
        if (!e.ok()) {
            return null;
        }
        String first = firstLine(e.output()).strip();
        return AVD.matcher(first).matches() && !first.equals("OK") ? first : null;
    }

    /** Parses {@code adb devices -l}: one device per line after the header; daemon messages are skipped. */
    static List<AndroidDevice> parseDevices(String output) {
        List<AndroidDevice> out = new ArrayList<>();
        for (String raw : output.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("*") || line.startsWith("List of devices") || line.startsWith("adb ")) {
                continue;
            }
            String[] parts = line.split("\\s+");
            if (parts.length < 2) {
                continue;
            }
            String serial = parts[0];
            StringBuilder state = new StringBuilder(parts[1]);
            String model = null;
            for (int i = 2; i < parts.length; i++) {
                if (parts[i].startsWith("model:")) {
                    model = parts[i].substring(6).replace('_', ' ');
                } else if (!parts[i].contains(":") && model == null && i == 2 && parts[1].equals("no")) {
                    state.append(' ').append(parts[i]);   // "no permissions"
                }
            }
            out.add(new AndroidDevice(serial, state.toString().toLowerCase(Locale.ROOT), model,
                    serial.startsWith("emulator-"), null));
        }
        return out;
    }

    /** Parses {@code emulator -list-avds}: AVD names, one per line; INFO and warning lines are skipped. */
    static List<String> parseAvds(String output) {
        List<String> out = new ArrayList<>();
        for (String raw : output.split("\\R")) {
            String line = raw.strip();
            if (AVD.matcher(line).matches()) {
                out.add(line);
            }
        }
        return out;
    }

    private static String firstLine(String text) {
        String t = text.strip();
        int n = t.indexOf('\n');
        return n < 0 ? t : t.substring(0, n).strip();
    }
}
