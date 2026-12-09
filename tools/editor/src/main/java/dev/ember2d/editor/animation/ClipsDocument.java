package dev.ember2d.editor.animation;

import dev.ember2d.editor.io.JsonLayout;
import dev.ember2d.editor.io.JsonTree;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * A clip set ({@code *.clips.json}, F-007) for the Animation tab (F-058); see {@link AnimationDocument}. Each edit
 * changes only the fields it is about; whether the result is valid is decided by the runtime's {@code
 * AnimationLibrary} ({@link AnimationValidator}).
 */
public final class ClipsDocument extends AnimationDocument {

    /** Play modes as the file spells them. */
    public static final List<String> MODES = List.of("loop", "once", "pingpong");

    /** One clip's fields; null, -1 or NaN means "not set in the file". */
    public record ClipFields(Source source, String sheet, int frameWidth, int frameHeight, int first, int last,
            String atlas, String regions, String aseprite, String texture, String tag, float frameDuration,
            String mode, SortedMap<Integer, String> events) {

        /** The frame source; exactly one per clip (the runtime refuses none or several). */
        public enum Source { SHEET, ATLAS, ASEPRITE }

        public ClipFields {
            Objects.requireNonNull(source, "source");
            events = events == null ? new TreeMap<>() : new TreeMap<>(events);
        }

        /** A sheet clip with every frame of the sheet. */
        public static ClipFields sheet(String textureId, int frameWidth, int frameHeight) {
            return new ClipFields(Source.SHEET, textureId, frameWidth, frameHeight, -1, -1, null, null, null, null, null,
                    Float.NaN, null, null);
        }

        public ClipFields withSource(Source s) {
            return new ClipFields(s, sheet, frameWidth, frameHeight, first, last, atlas, regions, aseprite, texture, tag,
                    frameDuration, mode, events);
        }

        public ClipFields withSheet(String id, int w, int h) {
            return new ClipFields(source, id, w, h, first, last, atlas, regions, aseprite, texture, tag, frameDuration,
                    mode, events);
        }

        /** The frame range; -1 and -1 removes {@code frames} (every frame of the sheet). */
        public ClipFields withFrames(int from, int to) {
            return new ClipFields(source, sheet, frameWidth, frameHeight, from, to, atlas, regions, aseprite, texture,
                    tag, frameDuration, mode, events);
        }

        public ClipFields withAtlas(String atlasId, String regionName) {
            return new ClipFields(source, sheet, frameWidth, frameHeight, first, last, atlasId, regionName, aseprite,
                    texture, tag, frameDuration, mode, events);
        }

        public ClipFields withAseprite(String json, String textureId, String tagName) {
            return new ClipFields(source, sheet, frameWidth, frameHeight, first, last, atlas, regions, json, textureId,
                    tagName, frameDuration, mode, events);
        }

        /** NaN removes the clip's own duration (the file's default is used). */
        public ClipFields withFrameDuration(float seconds) {
            return new ClipFields(source, sheet, frameWidth, frameHeight, first, last, atlas, regions, aseprite, texture,
                    tag, seconds, mode, events);
        }

        /** Null removes {@code mode} (loop, or what an Aseprite tag says). */
        public ClipFields withMode(String m) {
            return new ClipFields(source, sheet, frameWidth, frameHeight, first, last, atlas, regions, aseprite, texture,
                    tag, frameDuration, m, events);
        }

        public ClipFields withEvents(SortedMap<Integer, String> e) {
            return new ClipFields(source, sheet, frameWidth, frameHeight, first, last, atlas, regions, aseprite, texture,
                    tag, frameDuration, mode, e);
        }
    }

    private ClipsDocument(JsonTree.Node root, JsonLayout layout, String source) {
        super(root, layout, source);
    }

    /**
     * Reads a clip set.
     *
     * @throws IOException when the file cannot be read, is not JSON (the message names the line) or not an object
     */
    public static ClipsDocument load(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
    }

    static ClipsDocument parse(String text, String source) throws IOException {
        JsonTree.Node root = parseRoot(text, source, "a clip set");
        return new ClipsDocument(root, JsonLayout.of(text, root), source);
    }

    private ClipsDocument with(JsonTree.Node newRoot) {
        return new ClipsDocument(newRoot, layout, source);
    }

    // ------------------------------------------------------------------ reading

    private JsonTree.Node clipsNode() {
        JsonTree.Node c = root.get("clips");
        return c != null && c.type == JsonTree.Type.OBJECT ? c : null;
    }

    /** Clip names in file order. */
    public List<String> clipNames() {
        JsonTree.Node c = clipsNode();
        return c == null ? List.of() : List.copyOf(c.fields.keySet());
    }

    /** The file's {@code defaults.frameDuration}, or NaN (the runtime then uses 0.1 s). */
    public float defaultFrameDuration() {
        return number(root.get("defaults"), "frameDuration");
    }

    /** A clip's fields, or null when there is no such clip (or it is not an object). */
    public ClipFields clip(String name) {
        JsonTree.Node c = clipsNode();
        JsonTree.Node n = c == null ? null : c.get(name);
        if (n == null || n.type != JsonTree.Type.OBJECT) {
            return null;
        }
        ClipFields.Source s = n.get("sheet") != null ? ClipFields.Source.SHEET
                : n.get("atlas") != null ? ClipFields.Source.ATLAS
                : n.get("aseprite") != null ? ClipFields.Source.ASEPRITE : ClipFields.Source.SHEET;
        int first = -1;
        int last = -1;
        JsonTree.Node frames = n.get("frames");
        if (frames != null && frames.type == JsonTree.Type.ARRAY && frames.items.size() == 2) {
            try {
                first = (int) Double.parseDouble(frames.items.get(0).text);
                last = (int) Double.parseDouble(frames.items.get(1).text);
            } catch (RuntimeException e) {
                first = -1;
                last = -1;
            }
        }
        SortedMap<Integer, String> events = new TreeMap<>();
        JsonTree.Node ev = n.get("events");
        if (ev != null && ev.type == JsonTree.Type.OBJECT) {
            for (Map.Entry<String, JsonTree.Node> e : ev.fields.entrySet()) {
                try {
                    if (e.getValue().type == JsonTree.Type.STRING) {
                        events.put(Integer.parseInt(e.getKey()), e.getValue().text);
                    }
                } catch (NumberFormatException ignored) {
                    // reported by the runtime
                }
            }
        }
        return new ClipFields(s, string(n, "sheet"), integer(n, "frameWidth"), integer(n, "frameHeight"), first, last,
                string(n, "atlas"), string(n, "regions"), string(n, "aseprite"), string(n, "texture"),
                string(n, "tag"), number(n, "frameDuration"), string(n, "mode"), events);
    }

    // ------------------------------------------------------------------ edits

    private JsonTree.Node copyWithClips() {
        JsonTree.Node copy = root.copy();
        if (copy.get("clips") == null || copy.get("clips").type != JsonTree.Type.OBJECT) {
            copy.put("clips", JsonTree.Node.object());
        }
        return copy;
    }

    /**
     * Sets {@code defaults.frameDuration} (NaN removes it, and an empty {@code defaults} with it); a new
     * {@code defaults} goes before {@code clips}.
     */
    public ClipsDocument withDefaultFrameDuration(float seconds) {
        if (Float.compare(seconds, defaultFrameDuration()) == 0) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        JsonTree.Node d = copy.get("defaults");
        if (d == null || d.type != JsonTree.Type.OBJECT) {
            if (Float.isNaN(seconds)) {
                return this;
            }
            d = JsonTree.Node.object();
            JsonTree.Node ordered = JsonTree.Node.object();
            ordered.inline = copy.inline;
            for (Map.Entry<String, JsonTree.Node> e : copy.fields.entrySet()) {
                if (e.getKey().equals("clips") && ordered.get("defaults") == null) {
                    ordered.put("defaults", d);
                }
                ordered.put(e.getKey(), e.getValue());
            }
            if (ordered.get("defaults") == null) {
                ordered.put("defaults", d);
            }
            copy = ordered;
        }
        putNumber(d, "frameDuration", seconds);
        if (d.fields.isEmpty()) {
            copy.put("defaults", null);
        }
        return with(copy);
    }

    /** Adds a clip at the end. */
    public ClipsDocument withNewClip(String name, ClipFields fields) {
        requireNew(name);
        JsonTree.Node copy = copyWithClips();
        JsonTree.Node clip = JsonTree.Node.object();
        write(clip, null, fields);
        copy.get("clips").put(name, clip);
        return with(copy);
    }

    /** A copy of a clip, right after it. */
    public ClipsDocument withDuplicate(String name, String newName) {
        requireNew(newName);
        JsonTree.Node copy = copyWithClips();
        JsonTree.Node clips = copy.get("clips");
        JsonTree.Node original = clips.get(name);
        if (original == null) {
            throw new IllegalArgumentException("There is no clip \"" + name + "\"");
        }
        copy.put("clips", insertedAfter(clips, name, newName, original.copy()));
        return with(copy);
    }

    /** Renames a clip in place (its position is kept). State machines that use the old name are not changed. */
    public ClipsDocument withRenamed(String name, String newName) {
        if (name.equals(newName)) {
            return this;
        }
        requireNew(newName);
        JsonTree.Node copy = copyWithClips();
        if (copy.get("clips").get(name) == null) {
            throw new IllegalArgumentException("There is no clip \"" + name + "\"");
        }
        copy.put("clips", renamed(copy.get("clips"), name, newName));
        return with(copy);
    }

    public ClipsDocument withoutClip(String name) {
        JsonTree.Node copy = copyWithClips();
        if (copy.get("clips").get(name) == null) {
            return this;
        }
        copy.get("clips").put(name, null);
        return with(copy);
    }

    /** Moves a clip to a position in the list (file order). */
    public ClipsDocument withMoved(String name, int index) {
        if (clipNames().indexOf(name) == index) {
            return this;
        }
        JsonTree.Node copy = copyWithClips();
        copy.put("clips", moved(copy.get("clips"), name, index));
        return with(copy);
    }

    /** Changes a clip's fields; only the fields that differ from the file are written. */
    public ClipsDocument withClip(String name, ClipFields fields) {
        ClipFields before = clip(name);
        if (before == null) {
            throw new IllegalArgumentException("There is no clip \"" + name + "\"");
        }
        if (before.equals(fields)) {
            return this;
        }
        JsonTree.Node copy = copyWithClips();
        write(copy.get("clips").get(name), before, fields);
        return with(copy);
    }

    private void requireNew(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A clip needs a name");
        }
        if (clipNames().contains(name)) {
            throw new IllegalArgumentException("There is already a clip \"" + name + "\"");
        }
    }

    /** Writes the fields that differ from {@code before} (null: all of them) into the clip's object. */
    private static void write(JsonTree.Node clip, ClipFields before, ClipFields f) {
        boolean sourceChanged = before == null || before.source() != f.source();
        switch (f.source()) {
            case SHEET -> {
                if (sourceChanged) {
                    for (String k : List.of("atlas", "regions", "aseprite", "texture", "tag")) {
                        clip.put(k, null);
                    }
                }
                if (sourceChanged || !Objects.equals(before.sheet(), f.sheet())) {
                    putString(clip, "sheet", f.sheet() == null ? "" : f.sheet());
                }
                if (sourceChanged || before.frameWidth() != f.frameWidth()) {
                    putInt(clip, "frameWidth", f.frameWidth());
                }
                if (sourceChanged || before.frameHeight() != f.frameHeight()) {
                    putInt(clip, "frameHeight", f.frameHeight());
                }
                if (sourceChanged || before.first() != f.first() || before.last() != f.last()) {
                    putFrames(clip, f.first(), f.last());
                }
            }
            case ATLAS -> {
                if (sourceChanged) {
                    for (String k : List.of("sheet", "frameWidth", "frameHeight", "frames", "aseprite", "texture",
                            "tag")) {
                        clip.put(k, null);
                    }
                }
                if (sourceChanged || !Objects.equals(before.atlas(), f.atlas())) {
                    putString(clip, "atlas", f.atlas() == null ? "" : f.atlas());
                }
                if (sourceChanged || !Objects.equals(before.regions(), f.regions())) {
                    putString(clip, "regions", f.regions());
                }
            }
            case ASEPRITE -> {
                if (sourceChanged) {
                    for (String k : List.of("sheet", "frameWidth", "frameHeight", "frames", "atlas", "regions")) {
                        clip.put(k, null);
                    }
                }
                if (sourceChanged || !Objects.equals(before.aseprite(), f.aseprite())) {
                    putString(clip, "aseprite", f.aseprite() == null ? "" : f.aseprite());
                }
                if (sourceChanged || !Objects.equals(before.texture(), f.texture())) {
                    putString(clip, "texture", f.texture());
                }
                if (sourceChanged || !Objects.equals(before.tag(), f.tag())) {
                    putString(clip, "tag", f.tag());
                }
            }
        }
        if (before == null || Float.compare(before.frameDuration(), f.frameDuration()) != 0) {
            putNumber(clip, "frameDuration", f.frameDuration());
        }
        if (before == null || !Objects.equals(before.mode(), f.mode())) {
            putString(clip, "mode", f.mode());
        }
        if (before == null || !before.events().equals(f.events())) {
            putEvents(clip, f.events());
        }
    }

    private static void putFrames(JsonTree.Node clip, int first, int last) {
        if (first < 0 || last < 0) {
            clip.put("frames", null);
            return;
        }
        JsonTree.Node old = clip.get("frames");
        JsonTree.Node frames = JsonTree.Node.array();
        if (old != null && old.type == JsonTree.Type.ARRAY) {
            frames.inline = old.inline;
        }
        frames.items.add(JsonTree.Node.number(first));
        frames.items.add(JsonTree.Node.number(last));
        clip.put("frames", frames);
    }

    private static void putEvents(JsonTree.Node clip, SortedMap<Integer, String> events) {
        if (events.isEmpty()) {
            clip.put("events", null);
            return;
        }
        JsonTree.Node old = clip.get("events");
        JsonTree.Node ev = JsonTree.Node.object();
        if (old != null && old.type == JsonTree.Type.OBJECT) {
            ev.inline = old.inline;
        }
        for (Map.Entry<Integer, String> e : events.entrySet()) {
            ev.put(Integer.toString(e.getKey()), JsonTree.Node.string(e.getValue()));
        }
        clip.put("events", ev);
    }

    /** Every texture, atlas and Aseprite asset ID the clips use (for the preview's asset list). */
    public List<String> assetIds() {
        List<String> out = new ArrayList<>();
        for (String name : clipNames()) {
            ClipFields f = clip(name);
            if (f == null) {
                continue;
            }
            for (String id : new String[] {f.sheet(), f.atlas(), f.aseprite(), f.texture()}) {
                if (id != null && !out.contains(id)) {
                    out.add(id);
                }
            }
        }
        return out;
    }
}
