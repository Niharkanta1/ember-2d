package dev.ember2d.editor.audio;

import dev.ember2d.audio.AudioCategory;
import dev.ember2d.editor.assets.AssetRef;
import java.nio.file.Path;
import java.util.List;

/**
 * A {@code sound} or {@code music} manifest entry (F-064).
 *
 * @param id the asset ID
 * @param type "sound" or "music"
 * @param path the file, relative to the assets folder
 * @param file the file on disk
 * @param bytes the file size (0 when missing)
 * @param info the header, or null when it could not be read
 * @param category {@code SFX} for sounds, {@code MUSIC} for music
 * @param maxInstances a sound's concurrency limit from the manifest, 0 for none
 * @param assetUsers references in asset files (F-055)
 * @param sceneMusic "scenes/main.scene.json - music, fade 1.0 s, loop" per scene file that plays it
 * @param codeUsers string literals naming the ID in the game's Java sources
 */
public record AudioItem(String id, String type, String path, Path file, long bytes, AudioInfo info,
        AudioCategory category, int maxInstances, List<AssetRef> assetUsers, List<String> sceneMusic,
        List<CodeUse> codeUsers) {

    /** A line of the game's code that names the ID. */
    public record CodeUse(Path file, int line, String text) {
    }

    public AudioItem {
        assetUsers = List.copyOf(assetUsers);
        sceneMusic = List.copyOf(sceneMusic);
        codeUsers = List.copyOf(codeUsers);
    }

    public boolean music() {
        return "music".equals(type);
    }

    /** The length, or null. */
    public Float seconds() {
        return info == null ? null : info.seconds();
    }
}
