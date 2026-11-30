package dev.ember2d.demo.stress;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.glutils.GLVersion;
import dev.ember2d.core.Log;
import dev.ember2d.save.SaveData;
import dev.ember2d.save.SaveStore;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Measured boundaries (F-037), kept in the global save data (so through the save store, as the engine requires) and
 * logged as CSV lines under the category {@code results}. A Markdown table of them can be copied to the clipboard.
 */
final class Results {

    static final String CSV_HEADER = "date,scene,options,boundary,unit,fps,avg_ms,low1_ms,worst_ms,draw_calls,heap_mb,"
            + "build,device";
    private static final String KEY = "stress.results";
    private static final Log LOG = Log.get("results");

    private Results() {
    }

    /** One measurement. */
    record Line(String date, String scene, String options, int boundary, String unit, float fps, float averageMs,
            float lowMs, float worstMs, int drawCalls, float heapMb, String build, String device) {

        String csv() {
            return String.format(Locale.ROOT, "%s,%s,%s,%d,%s,%.1f,%.2f,%.2f,%.2f,%d,%.1f,%s,%s", date, scene,
                    quote(options), boundary, unit, fps, averageMs, lowMs, worstMs, drawCalls, heapMb, build,
                    quote(device));
        }

        String markdown() {
            return String.format(Locale.ROOT, "| %s | %s | %,d %s | %.0f | %.2f | %.2f | %d | %s | %s |", scene,
                    options.isEmpty() ? "-" : options, boundary, unit, fps, averageMs, lowMs, drawCalls, build, device);
        }

        static Line parse(String csv) {
            List<String> f = split(csv);
            return new Line(f.get(0), f.get(1), f.get(2), Integer.parseInt(f.get(3)), f.get(4),
                    Float.parseFloat(f.get(5)), Float.parseFloat(f.get(6)), Float.parseFloat(f.get(7)),
                    Float.parseFloat(f.get(8)), Integer.parseInt(f.get(9)), Float.parseFloat(f.get(10)), f.get(11),
                    f.get(12));
        }
    }

    static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new Date());
    }

    /** The device, for every result: GPU, GL version, OS, Java, cores, back buffer size. */
    static String device() {
        if (Gdx.graphics == null) {
            return "headless";
        }
        GLVersion gl = Gdx.graphics.getGLVersion();
        String gpu = gl == null ? "?" : gl.getRendererString();
        String glv = gl == null ? "?" : gl.getMajorVersion() + "." + gl.getMinorVersion();
        return gpu + "; GL " + glv + "; " + Gdx.app.getType() + " " + System.getProperty("os.name", "?") + "; Java "
                + System.getProperty("java.version", "?") + "; " + Runtime.getRuntime().availableProcessors()
                + " cores; " + Gdx.graphics.getBackBufferWidth() + "x" + Gdx.graphics.getBackBufferHeight();
    }

    static void add(SaveStore saves, Line line) {
        SaveData global = saves.global();
        String all = global.getString(KEY, "");
        global.set(KEY, all.isEmpty() ? line.csv() : all + "\n" + line.csv());
        saves.flush();
        LOG.info(CSV_HEADER);
        LOG.info(line.csv());
    }

    static List<Line> all(SaveStore saves) {
        List<Line> out = new ArrayList<>();
        String all = saves.global().getString(KEY, "");
        for (String row : all.split("\n")) {
            if (!row.isBlank()) {
                try {
                    out.add(Line.parse(row));
                } catch (RuntimeException e) {
                    LOG.warn("Skipping a damaged result line: " + row);
                }
            }
        }
        return out;
    }

    static void clear(SaveStore saves) {
        saves.global().set(KEY, "");
        saves.flush();
    }

    static String markdown(List<Line> lines) {
        StringBuilder out = new StringBuilder("| Scene | Options | Boundary at 60 fps | FPS | Avg ms | 1% low ms | "
                + "Draw calls | Build | Device |\n|---|---|---|---|---|---|---|---|---|\n");
        for (Line l : lines) {
            out.append(l.markdown()).append('\n');
        }
        return out.toString();
    }

    private static String quote(String s) {
        return "\"" + s.replace("\"", "'") + "\"";
    }

    private static List<String> split(String csv) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < csv.length(); i++) {
            char c = csv.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            } else if (c == ',' && !quoted) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out;
    }
}
