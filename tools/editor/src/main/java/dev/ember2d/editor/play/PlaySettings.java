package dev.ember2d.editor.play;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The play targets' remembered choices (F-071), in {@code play.json} beside the editor's workspace file: Docked or
 * Window, and the last emulator (AVD name) and phone (serial) per game folder. Not saved when {@code file} is null
 * (screenshot runs).
 */
public final class PlaySettings {

    private final Path file;
    private boolean docked = true;
    private final Map<String, String> emulators = new LinkedHashMap<>();
    private final Map<String, String> phones = new LinkedHashMap<>();

    private PlaySettings(Path file) {
        this.file = file;
    }

    /** Reads {@code file}; a missing or unreadable file gives the defaults (docked, nothing remembered). */
    public static PlaySettings load(Path file) {
        PlaySettings s = new PlaySettings(file);
        if (file == null || !Files.isRegularFile(file)) {
            return s;
        }
        try {
            JsonValue root = new JsonReader().parse(Files.readString(file, StandardCharsets.UTF_8));
            s.docked = root.getBoolean("docked", true);
            read(root.get("emulators"), s.emulators);
            read(root.get("phones"), s.phones);
        } catch (IOException | RuntimeException ignored) {
            // the defaults
        }
        return s;
    }

    private static void read(JsonValue map, Map<String, String> into) {
        for (JsonValue v = map == null ? null : map.child; v != null; v = v.next) {
            if (v.isString()) {
                into.put(v.name, v.asString());
            }
        }
    }

    public boolean docked() {
        return docked;
    }

    public void setDocked(boolean value) {
        if (docked != value) {
            docked = value;
            save();
        }
    }

    public String emulator(Path game) {
        return emulators.get(key(game));
    }

    public String phone(Path game) {
        return phones.get(key(game));
    }

    public void rememberEmulator(Path game, String avd) {
        if (avd != null && !avd.equals(emulators.put(key(game), avd))) {
            save();
        }
    }

    public void rememberPhone(Path game, String serial) {
        if (serial != null && !serial.equals(phones.put(key(game), serial))) {
            save();
        }
    }

    private static String key(Path game) {
        return game.toAbsolutePath().normalize().toString().replace('\\', '/');
    }

    private void save() {
        if (file == null) {
            return;
        }
        StringBuilder sb = new StringBuilder("{\n  \"docked\": ").append(docked).append(",\n  \"emulators\": ");
        object(sb, emulators);
        sb.append(",\n  \"phones\": ");
        object(sb, phones);
        sb.append("\n}\n");
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ignored) {
            // kept for this session
        }
    }

    private static void object(StringBuilder sb, Map<String, String> map) {
        sb.append('{');
        boolean first = true;
        for (Map.Entry<String, String> e : map.entrySet()) {
            sb.append(first ? "\n    " : ",\n    ").append(quote(e.getKey())).append(": ").append(quote(e.getValue()));
            first = false;
        }
        sb.append(first ? "}" : "\n  }");
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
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
}
