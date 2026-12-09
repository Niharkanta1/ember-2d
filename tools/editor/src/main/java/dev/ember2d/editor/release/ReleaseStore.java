package dev.ember2d.editor.release;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * A game's kept releases (F-066, decision 2A): {@code <game>/releases/<version>/<target>/}, each with copies of the
 * build's files and a {@code release.json} with their SHA-256. Only for games made with New Game; built-in demos keep
 * nothing (the caller does not record them). The store only adds: an existing release folder is never overwritten (a
 * new one is {@code <target>-2}, {@code -3}, ...) and nothing is deleted.
 */
public final class ReleaseStore {

    public static final String FOLDER = "releases";
    public static final String RECORD = "release.json";

    private ReleaseStore() {
    }

    /** Copies {@code outputs} into a new release folder, hashes them and writes {@code release.json}. */
    public static ReleaseRecord record(Path gameRoot, ReleaseTarget target, List<Path> outputs, String version,
            GitState git, Instant time) throws IOException {
        if (outputs.isEmpty()) {
            throw new IOException("No files to keep.");
        }
        Path base = gameRoot.resolve(FOLDER).resolve(safe(version));
        Path folder = base.resolve(target.folderName());
        for (int n = 2; Files.exists(folder); n++) {
            folder = base.resolve(target.folderName() + "-" + n);
        }
        Files.createDirectories(folder);
        Map<String, String> sums = new LinkedHashMap<>();
        for (Path f : outputs) {
            Path copy = folder.resolve(f.getFileName().toString());
            Files.copy(f, copy, StandardCopyOption.COPY_ATTRIBUTES);
            sums.put(copy.getFileName().toString(), "sha256:" + sha256(copy));
        }
        Map<String, Boolean> checklist = new LinkedHashMap<>();
        for (String c : target.checklist()) {
            checklist.put(c, false);
        }
        ReleaseRecord r = new ReleaseRecord(version, ReleaseChecks.versionCode(version), target.folderName(),
                time.truncatedTo(ChronoUnit.SECONDS), git.commit(), git.dirty(), sums, checklist, folder, null);
        write(r, null);
        return r;
    }

    /** Every release of the game, newest first; unreadable ones are listed with their problem. */
    public static List<ReleaseRecord> list(Path gameRoot) {
        Path dir = gameRoot.resolve(FOLDER);
        List<ReleaseRecord> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (Stream<Path> s = Files.find(dir, 2, (p, a) -> a.isDirectory() && p.getNameCount() == dir.getNameCount() + 2)) {
            for (Path folder : s.sorted().toList()) {
                Path json = folder.resolve(RECORD);
                if (Files.isRegularFile(json)) {
                    out.add(read(folder));
                }
            }
        } catch (IOException e) {
            return out;
        }
        out.sort(Comparator.comparing(ReleaseRecord::time).reversed());
        return out;
    }

    /** Reads {@code folder/release.json}. */
    public static ReleaseRecord read(Path folder) {
        try {
            JsonValue j = new JsonReader().parse(Files.readString(folder.resolve(RECORD), StandardCharsets.UTF_8));
            Map<String, String> sums = new LinkedHashMap<>();
            JsonValue files = j.get("files");
            for (JsonValue f = files == null ? null : files.child; f != null; f = f.next) {
                sums.put(f.name, f.asString());
            }
            Map<String, Boolean> checklist = new LinkedHashMap<>();
            JsonValue list = j.get("checklist");
            for (JsonValue c = list == null ? null : list.child; c != null; c = c.next) {
                checklist.put(c.name, c.asBoolean());
            }
            JsonValue code = j.get("versionCode");
            return new ReleaseRecord(j.getString("version"), code == null || code.isNull() ? null : code.asInt(),
                    j.getString("target"), Instant.parse(j.getString("time")),
                    j.has("commit") && !j.get("commit").isNull() ? j.getString("commit") : null,
                    j.getBoolean("dirty", false), sums, checklist, folder, null);
        } catch (IOException | RuntimeException e) {
            return ReleaseRecord.unreadable(folder, e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    /** Recomputes every checksum: "android-release.aab: checksum differs", "mapping.txt: missing"; empty when OK. */
    public static List<String> verify(ReleaseRecord r) throws IOException {
        List<String> out = new ArrayList<>();
        if (r.problem() != null) {
            out.add(RECORD + ": " + r.problem());
            return out;
        }
        for (Map.Entry<String, String> e : r.sha256().entrySet()) {
            Path f = r.folder().resolve(e.getKey());
            if (!Files.isRegularFile(f)) {
                out.add(e.getKey() + ": missing");
            } else if (!e.getValue().equals("sha256:" + sha256(f))) {
                out.add(e.getKey() + ": checksum differs");
            }
        }
        return out;
    }

    /** Saves ticked checks into the release's {@code release.json}, keeping fields this editor does not know. */
    public static ReleaseRecord saveChecklist(ReleaseRecord r, Map<String, Boolean> checklist) throws IOException {
        JsonValue old = new JsonReader().parse(Files.readString(r.folder().resolve(RECORD), StandardCharsets.UTF_8));
        ReleaseRecord updated = r.withChecklist(checklist);
        write(updated, old);
        return updated;
    }

    /** The lowercase hex SHA-256 of a file. */
    public static String sha256(Path file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        byte[] buffer = new byte[1 << 16];
        try (InputStream in = Files.newInputStream(file)) {
            for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                digest.update(buffer, 0, n);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static final List<String> KNOWN = List.of("version", "versionCode", "target", "time", "commit", "dirty",
            "files", "checklist");

    private static void write(ReleaseRecord r, JsonValue old) throws IOException {
        StringBuilder sb = new StringBuilder("{\n");
        field(sb, "version", quote(r.version()));
        field(sb, "versionCode", r.versionCode() == null ? "null" : r.versionCode().toString());
        field(sb, "target", quote(r.target()));
        field(sb, "time", quote(r.time().toString()));
        field(sb, "commit", r.commit() == null ? "null" : quote(r.commit()));
        field(sb, "dirty", Boolean.toString(r.dirty()));
        field(sb, "files", object(r.sha256(), true));
        field(sb, "checklist", object(r.checklist(), false));
        for (JsonValue v = old == null ? null : old.child; v != null; v = v.next) {
            if (!KNOWN.contains(v.name)) {
                field(sb, v.name, json(v));
            }
        }
        sb.setLength(sb.length() - 2);
        sb.append("\n}\n");
        Path json = r.folder().resolve(RECORD);
        Path tmp = r.folder().resolve(RECORD + ".tmp");
        Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8);
        Files.move(tmp, json, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static void field(StringBuilder sb, String name, String json) {
        sb.append("  ").append(quote(name)).append(": ").append(json).append(",\n");
    }

    private static String object(Map<String, ?> map, boolean strings) {
        if (map.isEmpty()) {
            return "{}";
        }
        StringBuilder sb = new StringBuilder("{\n");
        for (Map.Entry<String, ?> e : map.entrySet()) {
            sb.append("    ").append(quote(e.getKey())).append(": ")
                    .append(strings ? quote(String.valueOf(e.getValue())) : String.valueOf(e.getValue())).append(",\n");
        }
        sb.setLength(sb.length() - 2);
        return sb.append("\n  }").toString();
    }

    /** A kept JSON value written back as JSON. */
    static String json(JsonValue v) {
        if (v.isString()) {
            return quote(v.asString());
        }
        if (v.isNull()) {
            return "null";
        }
        if (v.isObject() || v.isArray()) {
            StringBuilder sb = new StringBuilder(v.isObject() ? "{" : "[");
            for (JsonValue c = v.child; c != null; c = c.next) {
                if (v.isObject()) {
                    sb.append(quote(c.name)).append(": ");
                }
                sb.append(json(c)).append(c.next == null ? "" : ", ");
            }
            return sb.append(v.isObject() ? "}" : "]").toString();
        }
        if (v.isLong()) {
            return Long.toString(v.asLong());
        }
        return v.isDouble() ? Double.toString(v.asDouble()) : Boolean.toString(v.asBoolean());
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }

    /** A version as a folder name: letters, digits, '.', '-' and '_' kept, others replaced by '_'. */
    static String safe(String version) {
        String s = version.replaceAll("[^A-Za-z0-9._-]", "_");
        return s.isEmpty() || s.equals(".") || s.equals("..") ? "_" : s;
    }
}
