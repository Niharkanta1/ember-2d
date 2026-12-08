package dev.ember2d.editor.particles;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The editor's particle presets (F-061, decision 4A): Sparks, Smoke, Dust and Rain, kept as {@code .p} files and tiny
 * CC0 images under {@code dev/ember2d/editor/particles/presets/} (made by
 * {@code assets-src/editor-particles/MakePresets.java}). File › New Particle Effect… copies one into the game's
 * {@code fx/} folder, where the manifest tool names it {@code fx.<name>}.
 */
public final class ParticlePresets {

    static final String RESOURCES = "/dev/ember2d/editor/particles/presets/";
    /** The folder under the game's assets that new effects go to. */
    public static final String FOLDER = "fx";
    private static final List<String> NAMES = List.of("Sparks", "Smoke", "Dust", "Rain");
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_-]*");

    private ParticlePresets() {
    }

    public static List<String> names() {
        return NAMES;
    }

    /** The preset's {@code .p} text. */
    public static String text(String preset) throws IOException {
        return new String(resource(fileOf(preset)), StandardCharsets.UTF_8);
    }

    /** Why {@code name} cannot be a new effect in {@code assetsDir}, or null when it can. */
    public static String nameProblem(String name, Path assetsDir) {
        if (name == null || !NAME.matcher(name).matches()) {
            return "Use lower-case letters, digits, '-' and '_' (for example: embers).";
        }
        if (Files.exists(assetsDir.resolve(FOLDER).resolve(name + ".p"), LinkOption.NOFOLLOW_LINKS)) {
            return FOLDER + "/" + name + ".p already exists.";
        }
        return null;
    }

    /**
     * Copies a preset into {@code <assetsDir>/fx/<name>.p} with its images. An image that is already there with the
     * same bytes is kept; a different file with that name refuses the copy, and nothing is written.
     *
     * @return the new {@code .p} file
     */
    public static Path create(String preset, String name, Path assetsDir) throws IOException {
        String problem = nameProblem(name, assetsDir);
        if (problem != null) {
            throw new IOException(problem);
        }
        String text = text(preset);
        ParticleDocument doc = ParticleDocument.parse(text, fileOf(preset));
        Path folder = assetsDir.resolve(FOLDER);
        List<String> toCopy = new ArrayList<>();
        for (String image : doc.imageNames()) {
            Path target = folder.resolve(image);
            byte[] bytes = resource(image);
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)
                        || !Arrays.equals(Files.readAllBytes(target), bytes)) {
                    throw new IOException(FOLDER + "/" + image + " already exists and is a different image; "
                            + "rename it or pick another preset.");
                }
            } else {
                toCopy.add(image);
            }
        }
        Files.createDirectories(folder);
        for (String image : toCopy) {
            Files.write(folder.resolve(image), resource(image));
        }
        Path effect = folder.resolve(name + ".p");
        doc.save(effect);
        return effect;
    }

    private static String fileOf(String preset) {
        if (!NAMES.contains(preset)) {
            throw new IllegalArgumentException("Not a particle preset: " + preset);
        }
        return preset.toLowerCase(Locale.ROOT) + ".p";
    }

    private static byte[] resource(String file) throws IOException {
        try (InputStream in = ParticlePresets.class.getResourceAsStream(RESOURCES + file)) {
            if (in == null) {
                throw new IOException("The editor's preset file is missing: " + file);
            }
            return in.readAllBytes();
        }
    }
}
