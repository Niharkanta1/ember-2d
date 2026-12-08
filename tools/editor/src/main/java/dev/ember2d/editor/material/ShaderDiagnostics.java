package dev.ember2d.editor.material;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns libGDX's shader log into file and line messages (F-059). libGDX starts the failed stage's part with
 * {@code Vertex shader} or {@code Fragment shader:}; a link failure has no header (it is put on the fragment
 * file). Driver forms read: NVIDIA {@code 0(12) : error C0000: …}, AMD/Intel/ANGLE {@code ERROR: 0:12: …},
 * Mesa {@code 0:12(5): error: …}.
 */
public final class ShaderDiagnostics {

    private static final Pattern NVIDIA = Pattern.compile("^\\s*\\d+\\((\\d+)\\)\\s*:\\s*(.*)$");
    private static final Pattern KHRONOS = Pattern.compile("^\\s*(ERROR|WARNING):\\s*\\d+:(\\d+):\\s*(.*)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MESA = Pattern.compile("^\\s*\\d+:(\\d+)\\(\\d+\\):\\s*(.*)$");
    private static final Pattern SUMMARY = Pattern.compile("^\\s*(ERROR|WARNING):\\s*\\d+ compilation errors?.*$",
            Pattern.CASE_INSENSITIVE);

    private ShaderDiagnostics() {
    }

    public static List<ShaderError> parse(String log, String vertexFile, String fragmentFile) {
        List<ShaderError> errors = new ArrayList<>();
        if (log == null) {
            return errors;
        }
        String file = fragmentFile;
        for (String raw : log.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty() || line.equals("null")) {
                continue;
            }
            if (line.startsWith("Vertex shader")) {
                file = vertexFile;
                line = line.substring("Vertex shader".length()).replaceFirst("^:?\\s*", "");
            } else if (line.startsWith("Fragment shader")) {
                file = fragmentFile;
                line = line.substring("Fragment shader".length()).replaceFirst("^:?\\s*", "");
            }
            if (line.isEmpty() || SUMMARY.matcher(line).matches()) {
                continue;
            }
            Matcher m;
            if ((m = KHRONOS.matcher(line)).matches()) {
                String prefix = m.group(1).equalsIgnoreCase("WARNING") ? "warning: " : "";
                errors.add(new ShaderError(file, Integer.parseInt(m.group(2)), prefix + m.group(3).strip()));
            } else if ((m = MESA.matcher(line)).matches()) {
                errors.add(new ShaderError(file, Integer.parseInt(m.group(1)), strip(m.group(2))));
            } else if ((m = NVIDIA.matcher(line)).matches()) {
                errors.add(new ShaderError(file, Integer.parseInt(m.group(1)), strip(m.group(2))));
            } else {
                errors.add(new ShaderError(file, 0, line));
            }
        }
        return errors;
    }

    /** {@code error C0000: syntax error} → {@code syntax error}; {@code error: x} → {@code x}. */
    private static String strip(String message) {
        String s = message.strip().replaceFirst("^error\\s+\\w+\\s*:\\s*", "").replaceFirst("^error\\s*:\\s*", "");
        return s.replaceFirst("^warning\\s+\\w*\\s*:\\s*", "warning: ");
    }
}
