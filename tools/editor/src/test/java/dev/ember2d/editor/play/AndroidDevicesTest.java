package dev.ember2d.editor.play;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** adb and emulator output, the SDK lookup and every demo's applicationId (F-071). */
class AndroidDevicesTest {

    static final Path REPO = Path.of("../..").toAbsolutePath().normalize();

    @Test
    void devicesOfEveryKind() {
        String out = """
                * daemon not running; starting now at tcp:5037
                * daemon started successfully
                List of devices attached
                emulator-5554          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64xa transport_id:1
                f69c3330               device product:RMX3461 model:RMX3461 device:RE54BFL1 transport_id:2
                R58N12345AB            unauthorized usb:1-1 transport_id:3
                192.168.1.5:5555       offline transport_id:4
                0123456789             no permissions (user in plugdev group; are your udev rules wrong?); see [http://developer.android.com/tools/device.html]

                """;
        List<AndroidDevice> d = AndroidDevices.parseDevices(out);
        assertThat(d).extracting(AndroidDevice::serial).containsExactly("emulator-5554", "f69c3330", "R58N12345AB",
                "192.168.1.5:5555", "0123456789");
        assertThat(d.get(0)).isEqualTo(new AndroidDevice("emulator-5554", "device", "sdk gphone64 x86 64", true, null));
        assertThat(d.get(1).usable()).isTrue();
        assertThat(d.get(1).label()).isEqualTo("RMX3461 (f69c3330)");
        assertThat(d.get(2).label()).isEqualTo("R58N12345AB - unauthorized: accept the USB debugging prompt on the phone");
        assertThat(d.get(3).reason()).startsWith("offline");
        assertThat(d.get(4).state()).isEqualTo("no permissions");
        assertThat(d.get(0).withAvd("ember-api23").label()).isEqualTo("ember-api23 (emulator-5554)");
        assertThat(AndroidDevices.parseDevices("List of devices attached\n\n")).isEmpty();
    }

    @Test
    void avdsSkipTheEmulatorsChatter() {
        String out = "INFO    | Storing crashdata in: C:\\Users\\x\\AppData\\Local\\Temp\\\\AndroidEmulator\\emu-crash.db\n"
                + "ember-api23\r\nember-api24\nPixel_7_API_34\n\n";
        assertThat(AndroidDevices.parseAvds(out)).containsExactly("ember-api23", "ember-api24", "Pixel_7_API_34");
        assertThat(AndroidDevices.parseAvds("")).isEmpty();
    }

    @Test
    void snapshotListsStoppedAvdsOnly() {
        AndroidDevices.Snapshot s = new AndroidDevices.Snapshot(List.of(
                new AndroidDevice("emulator-5554", "device", null, true, "ember-api23"),
                new AndroidDevice("f69c3330", "device", "RMX3461", false, null)), List.of("ember-api23", "ember-api24"),
                null, false);
        assertThat(s.stoppedAvds()).containsExactly("ember-api24");
        assertThat(s.phones()).extracting(AndroidDevice::serial).containsExactly("f69c3330");
        assertThat(s.emulators()).hasSize(1);
    }

    @Test
    void theSdkComesFromLocalPropertiesThenTheEnvironmentThenThePath(@TempDir Path temp) throws IOException {
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        String exe = windows ? ".exe" : "";
        Path sdk = temp.resolve("sdk");
        Files.createDirectories(sdk.resolve("platform-tools"));
        Files.createDirectories(sdk.resolve("emulator"));
        Files.writeString(sdk.resolve("platform-tools/adb" + exe), "");
        Files.writeString(sdk.resolve("emulator/emulator" + exe), "");
        Path repo = Files.createDirectories(temp.resolve("repo"));
        Files.writeString(repo.resolve("local.properties"), "sdk.dir=" + sdk.toString().replace("\\", "\\\\")
                .replace(":", "\\:") + "\n");
        AndroidSdk a = AndroidSdk.find(repo, Map.of());
        assertThat(a.adb()).isEqualTo(sdk.resolve("platform-tools/adb" + exe));
        assertThat(a.emulator()).isEqualTo(sdk.resolve("emulator/emulator" + exe));
        assertThat(a.from()).isEqualTo("local.properties sdk.dir");
        assertThat(a.problem()).isNull();

        Path other = Files.createDirectories(temp.resolve("other"));
        AndroidSdk b = AndroidSdk.find(other, Map.of("ANDROID_HOME", sdk.toString()));
        assertThat(b.from()).isEqualTo("ANDROID_HOME");

        AndroidSdk c = AndroidSdk.find(other, Map.of("PATH", sdk.resolve("platform-tools").toString(),
                "HOME", temp.toString(), "LOCALAPPDATA", temp.toString()));
        assertThat(c.adb()).isEqualTo(sdk.resolve("platform-tools/adb" + exe));
        assertThat(c.from()).isEqualTo("PATH");

        AndroidSdk none = AndroidSdk.find(other, Map.of("HOME", temp.toString(), "LOCALAPPDATA", temp.toString()));
        assertThat(none.adb()).isNull();
        assertThat(none.problem()).contains("No Android SDK");
    }

    @Test
    void everyDemosApplicationIdIsRead() throws IOException {
        try (Stream<Path> s = Files.list(REPO.resolve("demos"))) {
            List<Path> builds = s.map(d -> d.resolve("android/build.gradle")).filter(Files::isRegularFile).toList();
            assertThat(builds).hasSizeGreaterThan(10);
            for (Path b : builds) {
                assertThat(AndroidPlay.applicationId(b)).as(b.toString()).matches("[a-z][a-z0-9_.]*");
            }
        }
        assertThat(AndroidPlay.applicationId(REPO.resolve("demos/demo-input/android/build.gradle")))
                .isEqualTo("dev.ember2d.demo.input");
        assertThat(AndroidPlay.applicationId(REPO.resolve("nope/build.gradle"))).isNull();
    }
}
