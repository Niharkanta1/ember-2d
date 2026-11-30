package dev.ember2d.render.post.internal;

/** The built-in post shaders (F-034), GLSL ES 1.00. */
public final class PostShaders {

    private PostShaders() {
    }

    public static final String VERTEX = """
            attribute vec4 a_position;
            attribute vec4 a_color;
            attribute vec2 a_texCoord0;
            uniform mat4 u_projTrans;
            varying vec4 v_color;
            varying vec2 v_texCoords;
            void main() {
                v_color = a_color;
                v_color.a = v_color.a * (255.0 / 254.0);
                v_texCoords = a_texCoord0;
                gl_Position = u_projTrans * a_position;
            }
            """;

    private static final String HEAD = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying vec4 v_color;
            varying vec2 v_texCoords;
            uniform sampler2D u_texture;
            """;

    /** Keeps what is brighter than the threshold, softly. */
    public static final String BRIGHT = HEAD + """
            uniform float u_threshold;
            void main() {
                vec4 c = texture2D(u_texture, v_texCoords);
                float lum = max(c.r, max(c.g, c.b));
                float k = smoothstep(u_threshold, u_threshold + 0.15, lum);
                gl_FragColor = vec4(c.rgb * k, 1.0);
            }
            """;

    /** A 9-tap gaussian along u_dir (one texel step, scaled by the radius), in 5 linear fetches. */
    public static final String BLUR = HEAD + """
            uniform vec2 u_dir;
            void main() {
                vec3 c = texture2D(u_texture, v_texCoords).rgb * 0.2270270270;
                c += texture2D(u_texture, v_texCoords + u_dir * 1.3846153846).rgb * 0.3162162162;
                c += texture2D(u_texture, v_texCoords - u_dir * 1.3846153846).rgb * 0.3162162162;
                c += texture2D(u_texture, v_texCoords + u_dir * 3.2307692308).rgb * 0.0702702703;
                c += texture2D(u_texture, v_texCoords - u_dir * 3.2307692308).rgb * 0.0702702703;
                gl_FragColor = vec4(c, 1.0);
            }
            """;

    /** Radial blur of bright pixels towards the light's position on the image. */
    public static final String GOD_RAYS = HEAD + """
            uniform vec2 u_source;
            uniform float u_density;
            uniform float u_decay;
            uniform float u_weight;
            uniform float u_threshold;
            uniform float u_strength;
            uniform float u_samples;
            void main() {
                vec4 base = texture2D(u_texture, v_texCoords);
                vec2 step = (v_texCoords - u_source) * (u_density / u_samples);
                vec2 uv = v_texCoords;
                float fall = 1.0;
                vec3 rays = vec3(0.0);
                for (int i = 0; i < 48; i++) {
                    if (float(i) >= u_samples) {
                        break;
                    }
                    uv -= step;
                    vec3 s = texture2D(u_texture, uv).rgb;
                    float lum = max(s.r, max(s.g, s.b));
                    rays += s * smoothstep(u_threshold, u_threshold + 0.1, lum) * fall * u_weight;
                    fall *= u_decay;
                }
                gl_FragColor = vec4(base.rgb + rays * u_strength, base.a);
            }
            """;

    /**
     * Chromatic aberration, fog (F-039: towards a colour, with drifting value noise and a height falloff), colour
     * grading (exposure, contrast, saturation, temperature, tint, optional LUT strip
     * of 16 cells of 16x16), vignette and film grain in one pass; neutral uniforms leave the image unchanged.
     */
    public static final String GRADE = HEAD + """
            uniform float u_aberration;
            uniform float u_exposure;
            uniform float u_contrast;
            uniform float u_saturation;
            uniform vec3 u_balance;
            uniform sampler2D u_lut;
            uniform float u_lutMix;
            uniform float u_vignette;
            uniform float u_vignetteRadius;
            uniform float u_vignetteSoftness;
            uniform vec3 u_vignetteColor;
            uniform float u_aspect;
            uniform float u_grain;
            uniform float u_grainSize;
            uniform vec2 u_resolution;
            uniform float u_time;
            uniform float u_fog;
            uniform vec3 u_fogColor;
            uniform float u_fogScale;
            uniform vec2 u_fogDrift;
            uniform float u_fogHeight;
            float hash21(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
            }
            float noise2(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                vec2 u = f * f * (3.0 - 2.0 * f);
                return mix(mix(hash21(i), hash21(i + vec2(1.0, 0.0)), u.x),
                        mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), u.x), u.y);
            }
            vec3 lut(vec3 c) {
                float b = clamp(c.b, 0.0, 1.0) * 15.0;
                float b0 = floor(b);
                float b1 = min(b0 + 1.0, 15.0);
                vec2 cell = vec2(clamp(c.r, 0.0, 1.0) * 15.0 / 256.0 + 0.5 / 256.0,
                        clamp(c.g, 0.0, 1.0) * 15.0 / 16.0 + 0.5 / 16.0);
                vec3 x0 = texture2D(u_lut, cell + vec2(b0 / 16.0, 0.0)).rgb;
                vec3 x1 = texture2D(u_lut, cell + vec2(b1 / 16.0, 0.0)).rgb;
                return mix(x0, x1, b - b0);
            }
            void main() {
                vec2 uv = v_texCoords;
                vec2 off = (uv - 0.5) * u_aberration;
                vec4 base = texture2D(u_texture, uv);
                vec3 c = vec3(texture2D(u_texture, uv + off).r, base.g, texture2D(u_texture, uv - off).b);
                if (u_fog > 0.0) {
                    vec2 p = vec2(uv.x * u_aspect, uv.y) - u_fogDrift * u_time;
                    float n = 0.65 * noise2(p * u_fogScale) + 0.35 * noise2(p * u_fogScale * 2.3 + 7.1);
                    float h = u_fogHeight >= 1.0 ? 1.0 : 1.0 - smoothstep(u_fogHeight * 0.5, u_fogHeight, uv.y);
                    c = mix(c, u_fogColor, clamp(u_fog * h * mix(0.55, 1.0, n), 0.0, 1.0));
                }
                c *= u_exposure;
                c = (c - 0.5) * u_contrast + 0.5;
                float grey = dot(c, vec3(0.299, 0.587, 0.114));
                c = mix(vec3(grey), c, u_saturation);
                c *= u_balance;
                if (u_lutMix > 0.0) {
                    c = mix(c, lut(c), u_lutMix);
                }
                vec2 d = (uv - 0.5) * vec2(u_aspect, 1.0);
                float v = smoothstep(u_vignetteRadius, u_vignetteRadius - u_vignetteSoftness, length(d));
                c = mix(u_vignetteColor, c, mix(1.0, v, u_vignette));
                if (u_grain > 0.0) {
                    vec2 cellUv = floor(uv * u_resolution / u_grainSize);
                    float n = fract(sin(dot(cellUv + fract(u_time * 7.13), vec2(12.9898, 78.233))) * 43758.5453);
                    c += (n - 0.5) * u_grain;
                }
                gl_FragColor = vec4(clamp(c, 0.0, 1.0), base.a);
            }
            """;
}
