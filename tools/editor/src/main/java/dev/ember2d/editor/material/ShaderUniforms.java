package dev.ember2d.editor.material;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The {@code uniform} declarations of a GLSL source (F-059), without the engine's own uniforms. */
public final class ShaderUniforms {

    /** Set by the batch or the material library, never by a material file. */
    public static final Set<String> ENGINE = Set.of("u_texture", "u_projTrans", "u_time", "u_screen", "u_flash",
            "u_phase");
    private static final Pattern UNIFORM = Pattern.compile(
            "\\buniform\\s+(?:(?:lowp|mediump|highp)\\s+)?(\\w+)\\s+([^;]+);");

    private ShaderUniforms() {
    }

    /** Name → GLSL type, in source order. */
    public static Map<String, String> parse(String source) {
        Map<String, String> result = new LinkedHashMap<>();
        if (source == null) {
            return result;
        }
        String code = source.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\\n]*", "");
        Matcher m = UNIFORM.matcher(code);
        while (m.find()) {
            String type = m.group(1);
            for (String part : m.group(2).split(",")) {
                String name = part.strip().replaceAll("\\s*\\[.*$", "").replaceAll("\\s*=.*$", "");
                if (name.matches("\\w+") && !ENGINE.contains(name)) {
                    result.put(name, type);
                }
            }
        }
        return result;
    }
}
