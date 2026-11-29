# Post-Processing

Package `ember.render.post`. Spec F-034. Screen effects over the finished, lit world image, before the UI:
- bloom;
- colour grading;
- vignette;
- light shafts;
- chromatic aberration;
- film grain;
- your own shaders.

![Bloom on the lights, a warm grade and a vignette (lighting bench)](images/post-bloom-grade-vignette.png)

## 1. Add effects
```java
PostProcessing post = context.renderer().post();
Bloom bloom = post.add(new Bloom());
bloom.threshold = 0.72f;                          // brightest channel where glowing starts
post.add(new ColorGrade()).temperature = 0.45f;   // warm
post.add(new Vignette()).intensity = 0.35f;
// exit():
post.clear();                                     // removes and disposes them
```
- **Order:** effects run in the order added.
- **No cost when idle:** an empty chain, or one whose effects are all off, costs nothing (no buffer, no pass).
- **The UI** is drawn afterwards and never affected.
- **Leftovers:** when the last scene on the stack exits, the engine clears effects left in the chain (a warning in dev
  runs).

## 2. Stages
| Stage | Runs on | Use for |
|---|---|---|
| `PostStage.WORLD` (default for most) | the world image at the virtual resolution | pixel art: the effect stays pixelated; cheap |
| `PostStage.SCREEN` (default for aberration and grain) | the image scaled to the window | smooth effects at full resolution |

Set an effect's `stage` field to move it.

## 3. The effects
| Effect | Fields | Notes |
|---|---|---|
| `Bloom` | `threshold`, `intensity`, `radius`, `iterations` (3), `scale` (0.25) | the bright parts blurred at reduced size and added back; 2 + 2 × `iterations` small passes |
| `ColorGrade` | `exposure`, `contrast`, `saturation`, `temperature` (−1 cold to 1 warm), `tint`, `lut`, `lutIntensity` | `lut`: a 256×16 strip texture you load |
| `Vignette` | `intensity`, `radius`, `softness`, `color` | |
| `GodRays` | `sourceX`/`sourceY` or `follow(world, entity)`, `density`, `decay`, `weight`, `samples` (≤ 48), `threshold` | fades as the source leaves the view |
| `ChromaticAberration` | `strength` | red and blue split towards the edges |
| `FilmGrain` | `strength`, `size` | animated |

- **Fading:** every effect has `enabled` and `amount` (a multiplier), so it can be tweened. The physics demo's storm
  sets `ChromaticAberration.amount` to 1 when the hero is hurt and lets it fade out.
- **Merged passes:** grading effects next to each other in the chain run as **one pass**: `ColorGrade`, `Vignette`,
  `ChromaticAberration` and `FilmGrain`, whatever their order between them.

## 4. From data
```java
post.addFromJson(json.get("post"));
```
```json
"post": [ { "type": "Bloom", "threshold": 0.72, "intensity": 1.2 },
          { "type": "ColorGrade", "temperature": 0.45, "saturation": 1.12 },
          { "type": "Vignette", "intensity": 0.35 } ]
```
Unknown types and fields are warned about and skipped. The physics platformer's level sidecars work this way.

## 5. Your own effect
```java
public final class Sepia extends ShaderEffect {
    public float strength = 1f;

    public Sepia() {
        super(PostStage.WORLD, """
                #ifdef GL_ES
                precision mediump float;
                #endif
                varying vec4 v_color;
                varying vec2 v_texCoords;
                uniform sampler2D u_texture;
                uniform float u_strength;
                void main() {
                    vec4 c = texture2D(u_texture, v_texCoords);
                    float g = dot(c.rgb, vec3(0.299, 0.587, 0.114));
                    gl_FragColor = vec4(mix(c.rgb, vec3(g * 1.07, g * 0.74, g * 0.43), u_strength), c.a);
                }
                """);
    }

    @Override
    protected void uniforms(ShaderProgram shader, PostContext context) {
        shader.setUniformf("u_strength", strength * amount);
    }
}
```
- Write GLSL ES 1.00 so it runs on Android.
- A shader that does not compile throws in a dev run; in release it is logged once and the effect turns off.
- **Multi-pass effects** implement `PostEffect` and draw with:
  - `context.begin(output, shader)`;
  - `context.draw(texture)` (or `drawAdditive`);
  - `context.end()`;
  - `context.scratch(index, scale)` for pooled scratch buffers.

## 6. Diagnostics and settings
- **F3** shows `Post: n passes, x ms`.
- **The dev tools' Post panel** (F1) switches every effect on or off and tunes its main fields.
- **On phones**, offer an effects setting. The physics demo has Off, Low (no light shafts or aberration, lighter
  bloom; the Android default) and High.

## 7. Measured
- **API 23 emulator:** the physics demo's levels with bloom, grading and vignette (and light shafts in the mine) run
  in 7 passes, 0.24–0.48 ms per frame, at the emulator's frame cap.
- **Correctness:** with a neutral grade, the image is pixel-identical to no post-processing, in pixel-perfect and
  `SMOOTH` modes and at both stages.

See also: [Lighting and Atmosphere](Lighting-and-Atmosphere), [Sprite Materials](Sprite-Materials),
[Rendering and Camera](Rendering-and-Camera).
