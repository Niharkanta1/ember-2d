#ifdef GL_ES
precision mediump float;
#endif
varying vec4 v_color;
varying vec2 v_texCoords;
varying vec2 v_worldPos;
uniform sampler2D u_texture;
uniform float u_time;
uniform vec4 u_flash;
uniform vec4 u_outlineColor;
uniform float u_thickness;
uniform vec2 u_texelSize;
void main() {
    vec4 c = texture2D(u_texture, v_texCoords) * v_color;
    vec2 d = u_texelSize * u_thickness;
    float around = texture2D(u_texture, v_texCoords + vec2(d.x, 0.0)).a
            + texture2D(u_texture, v_texCoords - vec2(d.x, 0.0)).a
            + texture2D(u_texture, v_texCoords + vec2(0.0, d.y)).a
            + texture2D(u_texture, v_texCoords - vec2(0.0, d.y)).a;
    float edge = step(0.01, around) * (1.0 - step(0.01, c.a));
    c = mix(c, vec4(u_outlineColor.rgb, u_outlineColor.a * v_color.a), edge);
    c.rgb = mix(c.rgb, u_flash.rgb, u_flash.a * c.a);
    gl_FragColor = c;
}
