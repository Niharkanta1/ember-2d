package dev.ember2d.editor.particles;

import com.badlogic.gdx.graphics.g2d.ParticleEmitter;
import com.badlogic.gdx.utils.Array;
import java.io.IOException;
import java.io.LineNumberReader;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A libGDX particle effect file ({@code .p}, F-061) as the editor edits it: the effect's emitters, read with libGDX's
 * own {@link ParticleEmitter} parser and written with its own {@code save}, so the text is exactly what the runtime
 * reads. No textures are loaded; the emitters are edited in place and the tab keeps snapshots of {@link #saveText()}.
 */
public final class ParticleDocument {

    private final List<ParticleEmitter> emitters = new ArrayList<>();

    private ParticleDocument() {
    }

    /** Reads a {@code .p} file. */
    public static ParticleDocument load(Path file) throws IOException {
        String text = Files.readString(Objects.requireNonNull(file, "file"), StandardCharsets.UTF_8);
        return parse(text, file.getFileName().toString());
    }

    /**
     * Parses the text of a {@code .p} file as {@code ParticleEffect.loadEmitters} does: emitters separated by one line.
     * A text that libGDX cannot read gives an IOException naming the line.
     */
    public static ParticleDocument parse(String text, String name) throws IOException {
        ParticleDocument doc = new ParticleDocument();
        if (text == null || text.isBlank()) {
            return doc;
        }
        try (LineNumberReader reader = new LineNumberReader(new StringReader(text))) {
            while (true) {
                int start = reader.getLineNumber() + 1;
                try {
                    doc.emitters.add(new ParticleEmitter(reader));
                } catch (IOException | RuntimeException e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    throw new IOException(name + ": cannot read the emitter that starts at line " + start
                            + " (near line " + reader.getLineNumber() + "): " + cause.getMessage(), e);
                }
                if (reader.readLine() == null) {   // the line between emitters, as loadEmitters reads it
                    break;
                }
            }
        }
        return doc;
    }

    /** An effect with no emitters. */
    public static ParticleDocument empty() {
        return new ParticleDocument();
    }

    /** A copy made from this document's text. */
    public ParticleDocument copy() {
        try {
            return parse(saveText(), "copy");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public int size() {
        return emitters.size();
    }

    public List<String> emitterNames() {
        List<String> names = new ArrayList<>();
        for (ParticleEmitter e : emitters) {
            names.add(e.getName());
        }
        return names;
    }

    /** The emitter at {@code index}; edited in place by the tab. */
    public ParticleEmitter emitter(int index) {
        return emitters.get(index);
    }

    public List<ParticleEmitter> emitters() {
        return List.copyOf(emitters);
    }

    /** Adds a new emitter with the libGDX particle editor's defaults (visible, one image) and returns its index. */
    public int addEmitter(String name, String image) {
        emitters.add(newEmitter(uniqueName(name), image));
        return emitters.size() - 1;
    }

    /** Adds a copy of the emitter at {@code index} right after it and returns the copy's index. */
    public int duplicate(int index) {
        ParticleEmitter copy = new ParticleEmitter(emitters.get(index));
        copy.setName(uniqueName(copy.getName()));
        emitters.add(index + 1, copy);
        return index + 1;
    }

    public void remove(int index) {
        emitters.remove(index);
    }

    /** Moves an emitter; emitters draw in list order. */
    public void move(int from, int to) {
        if (from == to || to < 0 || to >= emitters.size()) {
            return;
        }
        emitters.add(to, emitters.remove(from));
    }

    public void rename(int index, String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty() || trimmed.equals(emitters.get(index).getName())) {
            return;
        }
        emitters.get(index).setName(uniqueName(trimmed));
    }

    /** The text libGDX's {@code ParticleEffect.save} writes for these emitters. */
    public String saveText() {
        StringWriter out = new StringWriter();
        try {
            for (int i = 0; i < emitters.size(); i++) {
                if (i > 0) {
                    out.write("\n");
                }
                emitters.get(i).save(out);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toString();
    }

    /** Writes the text to the file through a temporary file, so a failed write leaves the old file. */
    public void save(Path file) throws IOException {
        Path target = file.toAbsolutePath().normalize();
        Path temp = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temp, saveText(), StandardCharsets.UTF_8);
            Files.move(temp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Every image file name the emitters use, in order, without duplicates. */
    public List<String> imageNames() {
        Set<String> seen = new HashSet<>();
        List<String> out = new ArrayList<>();
        for (ParticleEmitter e : emitters) {
            for (String path : e.getImagePaths()) {
                String name = imageName(path);
                if (seen.add(name)) {
                    out.add(name);
                }
            }
        }
        return out;
    }

    /** The file name libGDX loads for an image path: the last path element ({@code loadEmitterImages}). */
    public static String imageName(String imagePath) {
        String p = imagePath.replace('\\', '/');
        return p.substring(p.lastIndexOf('/') + 1);
    }

    private String uniqueName(String base) {
        String name = base == null || base.isBlank() ? "emitter" : base.trim();
        Set<String> names = new HashSet<>(emitterNames());
        if (!names.contains(name)) {
            return name;
        }
        for (int i = 2; ; i++) {
            String candidate = name + " " + i;
            if (!names.contains(candidate)) {
                return candidate;
            }
        }
    }

    /** A new emitter as the libGDX particle editor makes one: a short burst of visible particles. */
    static ParticleEmitter newEmitter(String name, String image) {
        ParticleEmitter e = new ParticleEmitter();
        e.setName(name);
        e.setImagePaths(image == null ? new Array<>() : Array.with(image));
        e.setMinParticleCount(0);
        e.setMaxParticleCount(50);
        e.getDuration().setLow(1000f);
        e.getEmission().setHigh(30f);
        e.getLife().setHigh(500f, 1000f);
        e.getXScale().setHigh(8f);
        e.getVelocity().setActive(true);
        e.getVelocity().setHigh(20f, 40f);
        e.getAngle().setActive(true);
        e.getAngle().setHigh(0f, 360f);
        e.getTint().setColors(new float[] {1f, 1f, 1f});
        e.getTint().setTimeline(new float[] {0f});
        e.getTransparency().setHigh(1f);   // a bare emitter starts at 0, which draws nothing (F-014)
        e.getTransparency().setScaling(new float[] {1f, 0f});
        e.getTransparency().setTimeline(new float[] {0f, 1f});
        e.setContinuous(true);
        return e;
    }
}
