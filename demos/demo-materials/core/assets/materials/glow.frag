#ifdef GL_ES
precision mediump float;
#endif
varying vec4 v_color;
varying vec2 v_texCoords;
varying vec2 v_worldPos;
uniform sampler2D u_texture;
uniform float u_time;
uniform vec4 u_flash;
uniform vec4 u_glowColor;
uniform float u_strength;
uniform float u_speed;
void main() {
    vec4 c = texture2D(u_texture, v_texCoords) * v_color;
    float pulse = 0.5 + 0.5 * sin(u_time * u_speed);
    c.rgb += u_glowColor.rgb * u_glowColor.a * u_strength * pulse * c.a;
    c.rgb = mix(c.rgb, u_flash.rgb, u_flash.a);
    gl_FragColor = c;
}
