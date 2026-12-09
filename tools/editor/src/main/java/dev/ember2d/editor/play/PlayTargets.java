package dev.ember2d.editor.play;

import dev.ember2d.editor.project.ProjectInspector;
import imgui.ImGui;
import imgui.flag.ImGuiDir;
import imgui.flag.ImGuiHoveredFlags;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The play target controls (F-071, decisions 2A and 3A): the Docked / Window toggle beside Play, and Play on Emulator
 * and Play on Phone, each a button (the last choice for the game) with an arrow for the device menu. The device lists
 * are read on a daemon thread when a menu opens.
 */
public final class PlayTargets {

    /** What the controls need from the editor. */
    public interface Host {
        /** The selected game, or null. */
        ProjectInspector.GameProject game();

        /** The repository root, or null. */
        Path repoRoot();

        /** Why nothing can start now (a task or a game runs), or null. */
        String busyReason();

        /** Starts Play on a device. */
        void playOn(AndroidPlay.Target target);
    }

    private static final long SDK_RECHECK_NANOS = 10_000_000_000L;
    private static final long REFRESH_NANOS = 3_000_000_000L;

    private final PlaySettings settings;
    private final AndroidDevices devices;
    private AndroidSdk sdk;
    private Path sdkFor;
    private long sdkCheckedAt;
    private long refreshedAt;

    public PlayTargets(PlaySettings settings, AndroidTools tools) {
        this.settings = settings;
        this.devices = new AndroidDevices(tools);
    }

    public PlaySettings settings() {
        return settings;
    }

    /** The SDK for the open repository, looked up again every 10 s. */
    public AndroidSdk sdk(Path repoRoot) {
        long now = System.nanoTime();
        if (sdk == null || !java.util.Objects.equals(repoRoot, sdkFor) || now - sdkCheckedAt > SDK_RECHECK_NANOS) {
            sdk = AndroidSdk.find(repoRoot, System.getenv());
            sdkFor = repoRoot;
            sdkCheckedAt = now;
        }
        return sdk;
    }

    /** Why the Android buttons are off for this game, or null. */
    public String androidReason(Host host) {
        ProjectInspector.GameProject game = host.game();
        if (game == null) {
            return "Open a game first.";
        }
        if (!Files.isRegularFile(game.root().resolve("android/build.gradle"))) {
            return "This game has no Android launcher (android/build.gradle).";
        }
        String sdkProblem = sdk(host.repoRoot()).problem();
        if (sdkProblem != null) {
            return sdkProblem;
        }
        return host.busyReason();
    }

    /** Draws the toggle and the two Android buttons after the toolbar's Play button. */
    public void drawToolbar(Host host) {
        ImGui.sameLine();
        boolean docked = settings.docked();
        if (ImGui.smallButton((docked ? "Docked" : "Window") + "##playMode")) {
            settings.setDocked(!docked);
        }
        tooltip(docked ? "Play shows the game in the Game panel. Click: play in its own window."
                : "Play opens the game in its own window. Click: play in the Game panel.");
        String reason = androidReason(host);
        ImGui.sameLine(0f, 16f);
        deviceButton(host, true, reason);
        ImGui.sameLine();
        deviceButton(host, false, reason);
    }

    private void deviceButton(Host host, boolean emulator, String reason) {
        String id = emulator ? "Emulator" : "Phone";
        ProjectInspector.GameProject game = host.game();
        String last = game == null ? null : emulator ? settings.emulator(game.root()) : settings.phone(game.root());
        ImGui.beginDisabled(reason != null);
        if (ImGui.smallButton(id + "##play" + id)) {
            if (last != null) {
                playOn(host, emulator ? AndroidPlay.Target.avd(last) : AndroidPlay.Target.device(last));
            } else {
                openMenu(host, id);
            }
        }
        tooltip(reason != null ? reason : last != null ? "Play on " + last + " (the arrow picks another)"
                : emulator ? "Play on an emulator: pick one" : "Play on a phone over USB or Wi-Fi: pick one");
        ImGui.sameLine(0f, 0f);
        if (ImGui.arrowButton("##play" + id + "Menu", ImGuiDir.Down)) {
            openMenu(host, id);
        }
        ImGui.endDisabled();
        if (ImGui.beginPopup("##play" + id + "Popup")) {
            if (System.nanoTime() - refreshedAt > REFRESH_NANOS) {
                refresh(host);
            }
            drawDeviceList(host, emulator);
            ImGui.endPopup();
        }
    }

    private void openMenu(Host host, String id) {
        refresh(host);
        ImGui.openPopup("##play" + id + "Popup");
    }

    private void refresh(Host host) {
        refreshedAt = System.nanoTime();
        devices.refresh(sdk(host.repoRoot()));
    }

    /** The emulator or phone entries; also the Scene menu's submenus. */
    public void drawDeviceList(Host host, boolean emulator) {
        AndroidDevices.Snapshot s = devices.snapshot();
        if (s.problem() != null) {
            ImGui.textDisabled(s.problem());
        }
        boolean any = false;
        List<AndroidDevice> list = emulator ? s.emulators() : s.phones();
        for (AndroidDevice d : list) {
            any = true;
            if (ImGui.menuItem(d.label() + (emulator ? "  (running)" : ""), "", false, d.usable())) {
                playOn(host, emulator && d.avd() != null ? AndroidPlay.Target.avd(d.avd())
                        : AndroidPlay.Target.device(d.serial()));
            }
        }
        if (emulator) {
            for (String avd : s.stoppedAvds()) {
                any = true;
                if (ImGui.menuItem(avd)) {
                    playOn(host, AndroidPlay.Target.avd(avd));
                }
            }
        }
        if (s.loading()) {
            ImGui.textDisabled("Looking for devices...");
        } else if (!any) {
            ImGui.textDisabled(emulator ? "No emulator: create one in Android Studio's Device Manager."
                    : "No phone connected: turn on USB debugging and accept the prompt on the phone.");
        }
    }

    /** Scene menu: Play on Emulator and Play on Phone submenus. */
    public void drawMenu(Host host) {
        String reason = androidReason(host);
        for (boolean emulator : new boolean[] {true, false}) {
            boolean open = ImGui.beginMenu(emulator ? "Play on Emulator" : "Play on Phone", reason == null);
            tooltip(reason);
            if (open) {
                if (System.nanoTime() - refreshedAt > REFRESH_NANOS) {
                    refresh(host);
                }
                drawDeviceList(host, emulator);
                ImGui.endMenu();
            }
        }
    }

    private void playOn(Host host, AndroidPlay.Target target) {
        ProjectInspector.GameProject game = host.game();
        if (game == null || androidReason(host) != null) {
            return;
        }
        if (target.avd() != null) {
            settings.rememberEmulator(game.root(), target.avd());
        } else if (!target.serial().startsWith("emulator-")) {
            settings.rememberPhone(game.root(), target.serial());
        }
        host.playOn(target);
    }

    private static void tooltip(String text) {
        if (text != null && ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled)) {
            ImGui.setTooltip(text);
        }
    }
}
