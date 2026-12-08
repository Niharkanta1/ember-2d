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
