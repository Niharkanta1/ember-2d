#ifdef GL_ES
precision mediump float;
#endif
varying vec4 v_color;
varying vec2 v_texCoords;
varying vec2 v_worldPos;
uniform sampler2D u_texture;
uniform float u_time;
uniform vec4 u_flash;
uniform vec4 u_tint;
uniform float u_strength;
void main() {
    vec4 c = texture2D(u_texture, v_texCoords) * v_color;
    float pulse = 0.5 + 0.5 * sin(u_time * 3.0);
    c.rgb = mix(c.rgb, u_tint.rgb, u_tint.a * u_strength * (0.6 + 0.4 * pulse));
    c.rgb = mix(c.rgb, u_flash.rgb, u_flash.a);
    gl_FragColor = c;
}
