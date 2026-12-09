package dev.ember2d.editor.audio;

import com.badlogic.gdx.Gdx;
import dev.ember2d.audio.AudioCategory;
import dev.ember2d.editor.assets.AssetIndex;
import dev.ember2d.editor.assets.AssetRef;
import dev.ember2d.editor.assets.AssetReferenceIndex;
import dev.ember2d.editor.ui.Icons;
import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.type.ImBoolean;
import imgui.type.ImFloat;
import imgui.type.ImString;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Audio panel (F-064, decision 1A): the selected game's {@code sound} and {@code music} assets with length,
 * format, size and checks; the selected item's details, player, Used by (asset files and code) and checks; preview
 * volumes per category; and a crossfade test with the runtime's fade. Nothing is written.
 */
public final class AudioPanel {

    /** What the panel needs from the editor. */
    public interface Host {
        /** The selected game's root folder, or null when no game is open. */
        Path gameRoot();

        /** The Assets panel's index, or null. */
        AssetIndex assets();

        /** The Assets panel's reference index, or null. */
        AssetReferenceIndex references();

        /** Draws F-055's Used by list (click opens the user). */
        void drawAssetUses(List<AssetRef> uses);
    }

    private static final String NO_DEVICE = "Audio output is not available";

    private final AudioPlayer player;
    private AudioCatalog catalog = AudioCatalog.empty();
    private AssetIndex builtFrom;
    private AssetReferenceIndex builtRefs;
    private Path builtRoot;
    private String selected;
    private final ImString filter = new ImString(48);
    private final ImBoolean showSounds = new ImBoolean(true);
    private final ImBoolean showMusic = new ImBoolean(true);
    private final ImBoolean loop = new ImBoolean(true);
    private String fadeFrom;
    private String fadeTo;
    private final ImFloat fadeSeconds = new ImFloat(1f);

    public AudioPanel(AudioPlayer player) {
        this.player = player;
    }

    public AudioPlayer player() {
        return player;
    }

    public AudioCatalog catalog() {
        return catalog;
    }

    public String selected() {
        return selected;
    }

    /** Selects an item (Assets › Open in Audio panel, the screenshot run). */
    public void select(String id) {
        if (id != null && !id.equals(selected)) {
            selected = id;
            player.select(id);
        }
    }

    /** Errors and warnings for the Problems panel while the panel is open (info stays here). */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        for (AudioCheck c : catalog.checks()) {
            if (c.severity() != AudioCheck.Severity.INFO) {
                out.add("Audio " + c.message());
            }
        }
        return out;
    }

    /** Builds the catalog again when the game or its asset index changed. */
    public void refresh(Host host) {
        Path root = host.gameRoot();
        AssetIndex assets = host.assets();
        AssetReferenceIndex refs = host.references();
        if (root == null || assets == null) {
            if (builtRoot != null) {
                player.stop();
            }
            catalog = AudioCatalog.empty();
            builtRoot = null;
            builtFrom = null;
            return;
        }
        if (assets == builtFrom && refs == builtRefs && root.equals(builtRoot)) {
            return;
        }
        if (builtRoot != null && !root.equals(builtRoot)) {
            player.stop();
            selected = null;
            fadeFrom = null;
            fadeTo = null;
        }
        catalog = AudioCatalog.build(root, assets, refs, root.equals(builtRoot) ? catalog : null);
        builtRoot = root;
        builtFrom = assets;
        builtRefs = refs;
        List<String> music = catalog.musicIds();
        if (fadeFrom == null && !music.isEmpty()) {
            fadeFrom = music.get(0);
            fadeTo = music.size() > 1 ? music.get(1) : music.get(0);
        }
    }

    public void draw(Host host) {
        refresh(host);
        if (host.gameRoot() == null) {
            ImGui.textDisabled("Open a game's ECS World to see its sounds and music.");
            return;
        }
        drawVolumes();
        if (!player.available()) {
            Theme.warning(NO_DEVICE + "; lists and checks still work.");
        }
        if (catalog.items().isEmpty()) {
            ImGui.textDisabled("This game has no sound or music assets.");
            return;
        }
        if (ImGui.beginTable("##audio", 2, ImGuiTableFlags.Resizable | ImGuiTableFlags.BordersInnerV)) {
            ImGui.tableSetupColumn("List", ImGuiTableColumnFlags.WidthStretch, 1.1f);
            ImGui.tableSetupColumn("Details", ImGuiTableColumnFlags.WidthStretch, 1f);
            ImGui.tableNextColumn();
            if (ImGui.beginChild("##audioList", 0f, 0f, false)) {
                drawList();
            }
            ImGui.endChild();
            ImGui.tableNextColumn();
            if (ImGui.beginChild("##audioDetails", 0f, 0f, false)) {
                drawDetails(host);
                ImGui.separator();
                drawCrossfade();
            }
            ImGui.endChild();
            ImGui.endTable();
        }
    }

    private void drawVolumes() {
        for (AudioCategory c : AudioCategory.values()) {
            float[] v = {player.volume(c) * 100f};
            ImGui.setNextItemWidth(ImGui.getFontSize() * 6f);
            if (ImGui.sliderFloat(label(c) + "##vol" + c, v, 0f, 100f, "%.0f %%")) {
                player.setVolume(c, v[0] / 100f);
            }
            ImGui.sameLine();
        }
        ImGui.textDisabled("(preview only; the game sets its own)");
        ImGui.setNextItemWidth(ImGui.getFontSize() * 12f);
        ImGui.inputTextWithHint("##audioFilter", "Filter by ID or path", filter);
        ImGui.sameLine();
        ImGui.checkbox("Sound", showSounds);
        ImGui.sameLine();
        ImGui.checkbox("Music", showMusic);
        ImGui.sameLine();
        ImGui.beginDisabled(player.currentMusic() == null);
        if (ImGui.button("Stop all")) {
            player.stop();
        }
        ImGui.endDisabled();
    }

    private static String label(AudioCategory c) {
        return switch (c) {
            case MASTER -> "Master";
            case MUSIC -> "Music";
            case SFX -> "Sfx";
        };
    }

    private void drawList() {
        String f = filter.get().trim().toLowerCase(Locale.ROOT);
        int flags = ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingFixedFit | ImGuiTableFlags.ScrollY;
        if (!ImGui.beginTable("##audioItems", 5, flags)) {
            return;
        }
        ImGui.tableSetupScrollFreeze(0, 1);
        ImGui.tableSetupColumn("ID", ImGuiTableColumnFlags.WidthStretch);
        ImGui.tableSetupColumn("Length");
        ImGui.tableSetupColumn("Format");
        ImGui.tableSetupColumn("Size");
        ImGui.tableSetupColumn("");
        ImGui.tableHeadersRow();
        for (AudioItem item : catalog.items()) {
            if (item.music() ? !showMusic.get() : !showSounds.get()) {
                continue;
            }
            if (!f.isEmpty() && !item.id().toLowerCase(Locale.ROOT).contains(f)
                    && !item.path().toLowerCase(Locale.ROOT).contains(f)) {
                continue;
            }
            ImGui.tableNextRow();
            ImGui.tableNextColumn();
            String icon = item.music() ? Icons.AUDIO : Icons.PLAY;
            if (ImGui.selectable(icon + " " + item.id() + "##" + item.id(), item.id().equals(selected),
                    imgui.flag.ImGuiSelectableFlags.SpanAllColumns)) {
                select(item.id());
            }
            if (ImGui.isItemHovered() && ImGui.isMouseDoubleClicked(0)) {
                play(item);
            }
            ImGui.tableNextColumn();
            ImGui.textDisabled(AudioInfo.seconds(item.seconds()));
            ImGui.tableNextColumn();
            ImGui.textDisabled(item.info() == null ? "?" : item.info().format());
            ImGui.tableNextColumn();
            ImGui.textDisabled(size(item.bytes()));
            ImGui.tableNextColumn();
            AudioCheck.Severity worst = worst(item.id());
            if (worst == AudioCheck.Severity.ERROR) {
                Theme.error(Icons.ERROR);
            } else if (worst == AudioCheck.Severity.WARNING) {
                Theme.warning(Icons.WARNING);
            } else if (worst == AudioCheck.Severity.INFO) {
                ImGui.textDisabled(Icons.INFO);
            }
        }
        ImGui.endTable();
    }

    private AudioCheck.Severity worst(String id) {
        AudioCheck.Severity worst = null;
        for (AudioCheck c : catalog.checks(id)) {
            if (worst == null || c.severity().ordinal() < worst.ordinal()) {
                worst = c.severity();
            }
        }
        return worst;
    }

    private void play(AudioItem item) {
        if (item.music()) {
            player.playMusic(item.id(), item.file(), 0f, loop.get());
        } else {
            player.playSound(item.id(), item.file());
        }
    }

    private void drawDetails(Host host) {
        AudioItem item = selected == null ? null : catalog.item(selected);
        if (item == null) {
            ImGui.textDisabled("Select a sound or music (double-click plays it).");
            return;
        }
        ImGui.text(item.id());
        ImGui.textDisabled(item.path() + "   " + size(item.bytes()) + "   " + (item.music() ? "music" : "sound")
                + ", category " + item.category().name().toLowerCase(Locale.ROOT));
        ImGui.textDisabled(item.info() == null ? "Header not read" : item.info().describe());
        if (item.maxInstances() > 0) {
            ImGui.textDisabled("At most " + item.maxInstances() + " at once (maxInstances)");
        }
        ImGui.beginDisabled(!player.available());
        if (ImGui.button(Icons.label(Icons.PLAY, "Play"))) {
            play(item);
        }
        ImGui.sameLine();
        if (ImGui.button(Icons.label(Icons.STOP, "Stop"))) {
            player.stop();
        }
        ImGui.endDisabled();
        if (!player.available()) {
            ImGui.setItemTooltip(NO_DEVICE);
        }
        if (item.music()) {
            ImGui.sameLine();
            ImGui.checkbox("Loop", loop);
            if (item.id().equals(player.currentMusic())) {
                float pos = player.musicPosition();
                Float len = item.seconds();
                float fraction = len == null || len <= 0f ? 0f : (pos % len) / len;
                ImGui.progressBar(fraction, -1f, 0f, String.format(Locale.ROOT, "%.1f / %s", pos,
                        AudioInfo.seconds(len)));
            }
        }
        if (player.error() != null) {
            Theme.errorWrapped(player.error());
        }
        List<AudioCheck> checks = catalog.checks(item.id());
        if (!checks.isEmpty()) {
            ImGui.spacing();
            for (AudioCheck c : checks) {
                switch (c.severity()) {
                    case ERROR -> Theme.errorWrapped(Icons.ERROR + " " + c.text());
                    case WARNING -> Theme.warningWrapped(Icons.WARNING + " " + c.text());
                    default -> ImGui.textDisabled(Icons.INFO + " " + c.text());
                }
            }
        }
        ImGui.spacing();
        if (ImGui.collapsingHeader("Used by (" + (item.assetUsers().size() + item.codeUsers().size()) + ")",
                ImGuiTreeNodeFlags.DefaultOpen)) {
            for (String s : item.sceneMusic()) {
                ImGui.bulletText(s);
            }
            if (!item.assetUsers().isEmpty()) {
                host.drawAssetUses(item.assetUsers());
            }
            for (AudioItem.CodeUse u : item.codeUsers()) {
                ImGui.bulletText(u.file().getFileName() + ":" + u.line() + "  " + u.text());
                ImGui.setItemTooltip(u.file().toString());
            }
            if (item.assetUsers().isEmpty() && item.codeUsers().isEmpty()) {
                ImGui.textDisabled("Nothing in the assets or the code names it.");
            }
        }
    }

    private void drawCrossfade() {
        if (!ImGui.collapsingHeader("Crossfade test", ImGuiTreeNodeFlags.DefaultOpen)) {
            return;
        }
        List<String> music = catalog.musicIds();
        if (music.isEmpty()) {
            ImGui.textDisabled("The game has no music assets.");
            return;
        }
        fadeFrom = musicCombo("From", fadeFrom, music);
        fadeTo = musicCombo("To", fadeTo, music);
        ImGui.setNextItemWidth(ImGui.getFontSize() * 6f);
        if (ImGui.inputFloat("seconds", fadeSeconds, 0.25f, 1f, "%.2f")) {
            fadeSeconds.set(Math.max(0f, fadeSeconds.get()));
        }
        ImGui.beginDisabled(!player.available());
        if (ImGui.button("Start") && catalog.item(fadeFrom) != null) {
            AudioItem from = catalog.item(fadeFrom);
            player.playMusic(from.id(), from.file(), 0f, true);
        }
        ImGui.setItemTooltip("Plays From at full volume");
        ImGui.sameLine();
        if (ImGui.button("Crossfade") && catalog.item(fadeTo) != null) {
            AudioItem to = catalog.item(fadeTo);
            player.crossfade(to.id(), to.file(), fadeSeconds.get(), true);
        }
        ImGui.setItemTooltip("Fades to To as the game's playMusic(id, seconds) does");
        ImGui.sameLine();
        if (ImGui.button("Stop##fade")) {
            player.stopMusic();
        }
        ImGui.endDisabled();
        float[] levels = player.levels();
        String in = player.currentMusic();
        String out = player.outgoingMusic();
        ImGui.progressBar(levels[0], -1f, 0f, (in == null ? "-" : in) + String.format(Locale.ROOT, "  %.0f %%",
                levels[0] * 100f));
        ImGui.progressBar(levels[1], -1f, 0f, (out == null ? "-" : out) + String.format(Locale.ROOT, "  %.0f %%",
                levels[1] * 100f));
    }

    private static String musicCombo(String label, String current, List<String> ids) {
        String shown = current == null ? ids.get(0) : current;
        ImGui.setNextItemWidth(ImGui.getFontSize() * 10f);
        if (ImGui.beginCombo(label, shown)) {
            for (String id : ids) {
                if (ImGui.selectable(id, id.equals(shown))) {
                    shown = id;
                }
            }
            ImGui.endCombo();
        }
        return shown;
    }

    /** Advances fades; called every frame, whether the panel is shown or not. */
    public void update() {
        player.update(Gdx.graphics == null ? 0f : Gdx.graphics.getDeltaTime());
    }

    static String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
