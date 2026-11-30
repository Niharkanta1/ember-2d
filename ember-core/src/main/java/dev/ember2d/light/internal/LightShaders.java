package dev.ember2d.light.internal;

/** The lighting shaders (F-031), GLSL ES 1.00 so they run on OpenGL ES 2.0 and desktop alike. */
public final class LightShaders {

    private LightShaders() {
    }

    public static final String LIGHT_VERTEX = """
            attribute vec2 a_position;
            attribute vec4 a_color;
            attribute vec2 a_local;
            attribute vec4 a_params;
            attribute vec2 a_dir;
            attribute vec2 a_extra;
            uniform mat4 u_proj;
            varying vec4 v_color;
            varying vec2 v_local;
            varying vec4 v_params;
            varying vec2 v_dir;
            varying vec2 v_extra;
            varying vec2 v_screen;
            void main() {
                v_color = a_color;
                v_local = a_local;
                v_params = a_params;
                v_dir = a_dir;
                v_extra = a_extra;
                gl_Position = u_proj * vec4(a_position, 0.0, 1.0);
                v_screen = gl_Position.xy * 0.5 + 0.5;
            }
            """;

    /**
     * Windowed falloff (1 - (d/r)^2)^2, raised to the light's falloff exponent; a smooth cone for spotlights; optional
     * bands; optional normal mapping from the normal buffer (u_normals > 0).
     */
    public static final String LIGHT_FRAGMENT = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying vec4 v_color;
            varying vec2 v_local;
            varying vec4 v_params;
            varying vec2 v_dir;
            varying vec2 v_extra;
            varying vec2 v_screen;
            uniform float u_scale;
            uniform float u_bands;
            uniform float u_normals;
            uniform sampler2D u_normalMap;
            void main() {
                float d2 = dot(v_local, v_local);
                float a = clamp(1.0 - d2, 0.0, 1.0);
                a = pow(a * a, v_params.z);
                if (v_params.w > 0.5) {
                    float len = sqrt(d2);
                    vec2 n = len > 0.0001 ? v_local / len : v_dir;
                    a *= smoothstep(v_params.y, v_params.x, dot(n, v_dir));
                }
                if (u_normals > 0.5) {
                    vec4 nbuf = texture2D(u_normalMap, v_screen);
                    vec2 nxy = nbuf.rg * 2.0 - 1.0;
                    vec3 normal = vec3(nxy, sqrt(max(0.0, 1.0 - dot(nxy, nxy))));
                    vec3 toLight = normalize(vec3(-v_local * v_extra.x, v_extra.y));
                    float lambert = max(dot(normal, toLight), 0.0);
                    a *= mix(1.0, lambert, nbuf.b);
                }
                if (u_bands > 0.0) {
                    a = floor(a * u_bands + 0.5) / u_bands;
                }
                gl_FragColor = vec4(v_color.rgb * a * u_scale, 0.0);
            }
            """;

    public static final String NORMAL_VERTEX = """
            attribute vec4 a_position;
            attribute vec4 a_color;
            attribute vec2 a_texCoord0;
            uniform mat4 u_projTrans;
            varying vec4 v_color;
            varying vec2 v_uv;
            void main() {
                v_color = a_color;
                v_uv = a_texCoord0;
                gl_Position = u_projTrans * a_position;
            }
            """;

    /**
     * The normal buffer (I-730): red/green = the normal's x/y (0.5 = flat), turned by the sprite's rotation and flips;
     * blue = how much of the pixel is normal-mapped (0 = flat, lit as without normal maps); alpha = coverage. The
     * colour from {@link NormalBatch}: red = normal-mapped, green = rotation / 360, blue = flips.
     */
    public static final String NORMAL_FRAGMENT = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying vec4 v_color;
            varying vec2 v_uv;
            uniform sampler2D u_texture;
            void main() {
                vec4 t = texture2D(u_texture, v_uv);
                float w = v_color.r;
                vec2 n = t.rg * 2.0 - 1.0;
                float fx = step(0.4, v_color.b);
                float fy = step(0.2, v_color.b - fx * 0.5);
                n.x *= 1.0 - 2.0 * fx;
                n.y *= 1.0 - 2.0 * fy;
                float angle = v_color.g * 6.2831853;
                float c = cos(angle);
                float s = sin(angle);
                n = vec2(n.x * c - n.y * s, n.x * s + n.y * c);
                gl_FragColor = vec4(mix(vec2(0.5), n * 0.5 + 0.5, w), w, t.a * v_color.a);
            }
            """;

    public static final String SHADOW_VERTEX = """
            attribute vec2 a_position;
            attribute float a_alpha;
            uniform mat4 u_proj;
            varying float v_alpha;
            void main() {
                v_alpha = a_alpha;
                gl_Position = u_proj * vec4(a_position, 0.0, 1.0);
            }
            """;

    /** Shadow geometry writes only alpha: how much of the light is blocked (1 = umbra). */
    public static final String SHADOW_FRAGMENT = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying float v_alpha;
            void main() {
                gl_FragColor = vec4(0.0, 0.0, 0.0, v_alpha);
            }
            """;

    /** A flat colour over a rectangle, added to the lightmap where the alpha mask lets it through (the sun). */
    public static final String FLAT_VERTEX = """
            attribute vec2 a_position;
            attribute float a_alpha;
            uniform mat4 u_proj;
            varying vec2 v_screen;
            varying vec2 v_world;
            void main() {
                gl_Position = u_proj * vec4(a_position, 0.0, 1.0);
                v_screen = gl_Position.xy * 0.5 + 0.5;
                v_world = a_position;
            }
            """;

    public static final String FLAT_FRAGMENT = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying vec2 v_screen;
            varying vec2 v_world;
            uniform vec3 u_color;
            uniform vec3 u_dir;
            uniform float u_normals;
            uniform sampler2D u_normalMap;
            uniform float u_cloud;
            uniform float u_cloudScale;
            uniform vec2 u_cloudOffset;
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
            void main() {
                float a = 1.0;
                if (u_cloud > 0.0) {
                    vec2 p = (v_world + u_cloudOffset) / u_cloudScale;
                    float n = 0.65 * noise2(p) + 0.35 * noise2(p * 2.1 + 3.7);
                    a *= 1.0 - u_cloud * smoothstep(0.45, 0.7, n);
                }
                if (u_normals > 0.5) {
                    vec4 nbuf = texture2D(u_normalMap, v_screen);
                    vec2 nxy = nbuf.rg * 2.0 - 1.0;
                    vec3 normal = vec3(nxy, sqrt(max(0.0, 1.0 - dot(nxy, nxy))));
                    a = mix(1.0, max(dot(normal, normalize(u_dir)), 0.0), nbuf.b);
                }
                gl_FragColor = vec4(u_color * a, 0.0);
            }
            """;
}
