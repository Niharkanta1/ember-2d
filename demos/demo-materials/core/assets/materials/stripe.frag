#ifdef GL_ES
precision mediump float;
#endif
varying vec4 v_color;
varying vec2 v_texCoords;
varying vec2 v_worldPos;
uniform sampler2D u_texture;
uniform float u_time;
uniform vec4 u_flash;
uniform float u_speed;
uniform vec4 u_tint;
void main() {
    // fract() repeats the image inside its own sprite, so the texture needs no Repeat wrap
    vec2 uv = fract(v_texCoords + vec2(u_time * u_speed, 0.0));
    vec4 c = texture2D(u_texture, uv) * v_color;
    c.rgb *= u_tint.rgb;
    c.rgb = mix(c.rgb, u_flash.rgb, u_flash.a);
    gl_FragColor = c;
}
