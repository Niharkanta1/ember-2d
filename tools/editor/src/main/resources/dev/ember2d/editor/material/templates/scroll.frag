#ifdef GL_ES
precision mediump float;
#endif
varying vec4 v_color;
varying vec2 v_texCoords;
varying vec2 v_worldPos;
uniform sampler2D u_texture;
uniform float u_time;
uniform vec4 u_flash;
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
