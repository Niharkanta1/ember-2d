package dev.ember2d.render.internal;

/** The built-in sprite material shaders (F-035), GLSL ES 1.00. */
public final class MaterialSources {

    private MaterialSources() {
    }

    /** The vertex shader for materials: the batch's attributes plus {@code v_worldPos} (world units). */
    public static final String VERTEX = """
            attribute vec4 a_position;
            attribute vec4 a_color;
            attribute vec2 a_texCoord0;
            uniform mat4 u_projTrans;
            varying vec4 v_color;
            varying vec2 v_texCoords;
            varying vec2 v_worldPos;
            void main() {
                v_color = a_color;
                v_color.a = v_color.a * (255.0 / 254.0);
                v_texCoords = a_texCoord0;
                v_worldPos = a_position.xy;
                gl_Position = u_projTrans * a_position;
            }
            """;

    private static final String HEAD = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying vec4 v_color;
            varying vec2 v_texCoords;
            varying vec2 v_worldPos;
            uniform sampler2D u_texture;
            uniform float u_time;
            uniform vec4 u_flash;
            """;

    /** Noise-masked dissolve with a glowing edge; u_progress 0 = whole, 1 = gone. */
    public static final String DISSOLVE = HEAD + """
            uniform float u_progress;
            uniform vec4 u_edgeColor;
            uniform float u_edgeWidth;
            uniform float u_noiseScale;
            float hash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
            }
            float noise(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                vec2 u = f * f * (3.0 - 2.0 * f);
                return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x),
                        mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
            }
            void main() {
                vec4 c = texture2D(u_texture, v_texCoords) * v_color;
                float n = noise(v_texCoords * u_noiseScale) * 0.65 + noise(v_texCoords * u_noiseScale * 2.7) * 0.35;
                float cut = u_progress * (1.0 + u_edgeWidth);
                if (n < cut - u_edgeWidth || c.a < 0.01) {
                    discard;
                }
                float edge = 1.0 - smoothstep(cut - u_edgeWidth, cut, n);
                c.rgb = mix(c.rgb, u_edgeColor.rgb, edge * u_edgeColor.a * step(0.001, u_progress));
                c.rgb = mix(c.rgb, u_flash.rgb, u_flash.a);
                gl_FragColor = c;
            }
            """;

    /**
     * UV scrolling with a wave (lava, waterfalls). The texture must repeat (its own image with Repeat wrap, not a
     * region of an atlas).
     */
    public static final String SCROLL = HEAD + """
            uniform float u_speedX;
            uniform float u_speedY;
            uniform float u_wave;
            uniform float u_waveFreq;
            void main() {
                vec2 uv = v_texCoords + vec2(u_speedX, u_speedY) * u_time;
                uv.x += sin(v_worldPos.y * u_waveFreq + u_time * 2.0) * u_wave;
                uv.y += cos(v_worldPos.x * u_waveFreq + u_time * 1.7) * u_wave;
                vec4 c = texture2D(u_texture, uv) * v_color;
                c.rgb = mix(c.rgb, u_flash.rgb, u_flash.a);
                gl_FragColor = c;
            }
            """;

    /** Rippling water with a tint and, with a {@code WaterReflection}, the scene above mirrored in it. */
    public static final String WATER = HEAD + """
            uniform vec4 u_tint;
            uniform float u_waveAmp;
            uniform float u_waveFreq;
            uniform float u_reflectivity;
            uniform sampler2D u_reflection;
            uniform vec4 u_screen;
            void main() {
                float ripple = sin(v_worldPos.x * u_waveFreq + u_time * 2.3) * 0.6
                        + sin(v_worldPos.x * u_waveFreq * 2.1 - u_time * 3.1 + v_worldPos.y * 3.0) * 0.4;
                vec2 uv = v_texCoords + vec2(0.0, ripple * u_waveAmp);
                vec4 c = texture2D(u_texture, uv) * v_color;
                c.rgb = mix(c.rgb, u_tint.rgb, u_tint.a);
                if (u_reflectivity > 0.0) {
                    vec2 s = (gl_FragCoord.xy - u_screen.xy) / u_screen.zw + vec2(ripple * u_waveAmp * 0.5, 0.0);
                    vec4 r = texture2D(u_reflection, s);
                    c.rgb = mix(c.rgb, r.rgb, u_reflectivity * r.a);
                }
                c.rgb = mix(c.rgb, u_flash.rgb, u_flash.a);
                gl_FragColor = c;
            }
            """;
}
