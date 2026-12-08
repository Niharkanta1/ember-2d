#ifdef GL_ES
precision mediump float;
#endif
varying vec4 v_color;
varying vec2 v_texCoords;
varying vec2 v_worldPos;
uniform sampler2D u_texture;
uniform float u_time;
uniform vec4 u_flash;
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
