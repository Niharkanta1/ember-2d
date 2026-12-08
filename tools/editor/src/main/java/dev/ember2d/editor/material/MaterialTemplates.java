package dev.ember2d.editor.material;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.tools.assets.ManifestTool;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The shaders a new material starts from (F-059): three templates and copies of the built-in dissolve, scroll and
 * water shaders (decision 2A), shipped as resources in {@code dev/ember2d/editor/material/templates/}.
 */
public final class MaterialTemplates {

    /** A template: its fragment source resource and the uniforms a new material gets. */
    public record Template(String key, String label, String resource, Map<String, Uniform> uniforms) {
        public Template {
            uniforms = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(uniforms));
        }

        /** The fragment shader source. */
        public String source() {
            return MaterialTemplates.read(resource);
        }
    }

    /** What {@link #create} wrote. */
    public record Created(Path material, Path fragment, String materialId, String fragmentId) {
    }

    public static final Template BLANK = new Template("blank", "Blank sprite shader", "blank.frag",
            ordered("u_tint", hex("#ffffffff")));
    public static final Template TINT_FLASH = new Template("tint-flash", "Tint and flash", "tint-flash.frag",
            ordered("u_tint", hex("#ffd27aff"), "u_strength", Uniform.of(0.6f)));
    public static final Template OUTLINE = new Template("outline", "Outline", "outline.frag",
            ordered("u_outlineColor", hex("#ffffffff"), "u_thickness", Uniform.of(1f),
                    "u_texelSize", Uniform.of(1f / 128f, 1f / 128f)));
    // The built-ins' defaults, as MaterialLibrary sets them.
    public static final Template DISSOLVE = new Template("dissolve", "Copy of material.dissolve", "dissolve.frag",
            ordered("u_progress", Uniform.of(0f), "u_edgeColor", Uniform.of(1f, 0.55f, 0.1f, 1f),
                    "u_edgeWidth", Uniform.of(0.08f), "u_noiseScale", Uniform.of(24f)));
    public static final Template SCROLL = new Template("scroll", "Copy of material.scroll", "scroll.frag",
            ordered("u_speedX", Uniform.of(0.1f), "u_speedY", Uniform.of(0f), "u_wave", Uniform.of(0.01f),
                    "u_waveFreq", Uniform.of(2f)));
    public static final Template WATER = new Template("water", "Copy of material.water", "water.frag",
            ordered("u_tint", Uniform.of(0.2f, 0.45f, 0.7f, 0.35f), "u_waveAmp", Uniform.of(0.004f),
                    "u_waveFreq", Uniform.of(3f), "u_reflectivity", Uniform.of(0.45f)));

    private static final String RESOURCES = "/dev/ember2d/editor/material/templates/";

    private MaterialTemplates() {
    }

    /** All templates, in menu order. */
    public static List<Template> all() {
        return List.of(BLANK, TINT_FLASH, OUTLINE, DISSOLVE, SCROLL, WATER);
    }

    /** The template copying a built-in material, or null ({@code material.wind} has no shader). */
    public static Template forBuiltIn(String materialId) {
        return switch (materialId) {
            case MaterialLibrary.DISSOLVE -> DISSOLVE;
            case MaterialLibrary.SCROLL -> SCROLL;
            case MaterialLibrary.WATER -> WATER;
            default -> null;
        };
    }

    /** Whether the ID is a material built into the runtime. */
    public static boolean isBuiltIn(String materialId) {
        return MaterialLibrary.WIND.equals(materialId) || forBuiltIn(materialId) != null;
    }

    /** The built-in material's uniforms and defaults (wind: its CPU sway values). */
    public static Map<String, Uniform> builtInUniforms(String materialId) {
        if (MaterialLibrary.WIND.equals(materialId)) {
            return ordered("u_strength", Uniform.of(0.08f), "u_speed", Uniform.of(1.5f));
        }
        Template t = forBuiltIn(materialId);
        return t == null ? Map.of() : t.uniforms();
    }

    /** Whether {@code name} can be a material file name: letters, digits, '_' and '-'. */
    public static boolean validName(String name) {
        return name != null && name.matches("[A-Za-z0-9_][A-Za-z0-9_-]*");
    }

    /**
     * Writes {@code <folder>/<name>.material.json} and {@code <folder>/<name>.frag} under {@code assetsDir}; the
     * material names the shader by the ID the manifest tool will give it. Refuses to overwrite. The caller runs
     * Update Manifest afterwards.
     */
    public static Created create(Path assetsDir, Template template, String folder, String name) throws IOException {
        if (!validName(name)) {
            throw new IOException("A material name uses letters, digits, '_' and '-': " + name);
        }
        String dir = folder == null ? "" : folder.replace('\\', '/').replaceAll("^/+|/+$", "");
        if (dir.contains("..")) {
            throw new IOException("The folder must be inside the assets folder: " + folder);
        }
        String prefix = dir.isEmpty() ? "" : dir + "/";
        Path material = assetsDir.resolve(prefix + name + ".material.json");
        Path fragment = assetsDir.resolve(prefix + name + ".frag");
        for (Path p : List.of(material, fragment)) {
            if (Files.exists(p)) {
                throw new FileAlreadyExistsException(assetsDir.relativize(p).toString().replace('\\', '/'));
            }
        }
        Set<String> taken = manifestIds(assetsDir);
        String fragmentId = ManifestTool.idFor(assetsDir, prefix + name + ".frag", taken);
        taken.add(fragmentId);
        String materialId = ManifestTool.idFor(assetsDir, prefix + name + ".material.json", taken);
        MaterialDocument doc = MaterialDocument.create(fragmentId);
        for (Map.Entry<String, Uniform> e : template.uniforms().entrySet()) {
            doc = doc.withUniform(e.getKey(), e.getValue());
        }
        Files.createDirectories(fragment.getParent());
        Files.writeString(fragment, template.source(), StandardCharsets.UTF_8);
        doc.save(material);
        return new Created(material, fragment, materialId, fragmentId);
    }

    /** The IDs already in {@code manifest.json} (none when there is no manifest). */
    static Set<String> manifestIds(Path assetsDir) throws IOException {
        Set<String> ids = new HashSet<>();
        Path manifest = assetsDir.resolve("manifest.json");
        if (!Files.isRegularFile(manifest)) {
            return ids;
        }
        JsonValue root = new JsonReader().parse(Files.readString(manifest, StandardCharsets.UTF_8));
        JsonValue assets = root == null ? null : root.get("assets");
        for (JsonValue e = assets == null ? null : assets.child; e != null; e = e.next) {
            String id = e.getString("id", null);
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }

    static String read(String resource) {
        try (InputStream in = MaterialTemplates.class.getResourceAsStream(RESOURCES + resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing editor resource " + RESOURCES + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A colour written as {@code #rrggbbaa}, with values that survive the 8-bit round trip. */
    private static Uniform hex(String hex) {
        com.badlogic.gdx.graphics.Color c = com.badlogic.gdx.graphics.Color.valueOf(hex);
        return Uniform.color(c.r, c.g, c.b, c.a);
    }

    private static Map<String, Uniform> ordered(Object... pairs) {
        Map<String, Uniform> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], (Uniform) pairs[i + 1]);
        }
        return map;
    }
}
