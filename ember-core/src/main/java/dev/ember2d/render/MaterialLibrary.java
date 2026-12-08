package dev.ember2d.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.render.internal.MaterialSources;
import java.util.Objects;

/**
 * The sprite materials of a renderer (F-035), as {@code renderer.materials()}'s companion
 * {@code renderer.materialLibrary()}. A {@code Sprite} with a {@code materialId}, and a Tiled layer with a
 * {@code material} property, are drawn with the material's shader. Built in:
 * <ul>
 *   <li>{@code material.wind}: the top of the sprite sways ({@code u_strength}, {@code u_speed}, per-sprite
 *       {@code u_phase}); done on the CPU, so swaying sprites still batch;</li>
 *   <li>{@code material.dissolve}: {@code u_progress} 0 to 1 with a glowing edge ({@code u_edgeColor},
 *       {@code u_edgeWidth}, {@code u_noiseScale});</li>
 *   <li>{@code material.scroll}: UV scrolling with a wave ({@code u_speedX}, {@code u_speedY}, {@code u_wave},
 *       {@code u_waveFreq}); the texture must repeat;</li>
 *   <li>{@code material.water}: ripples, a tint and the reflection of a {@link WaterReflection} ({@code u_tint},
 *       {@code u_waveAmp}, {@code u_waveFreq}, {@code u_reflectivity}).</li>
 * </ul>
 * Game materials are {@code material} assets (JSON with shader asset IDs, uniforms and textures); they are rebuilt
 * when the assets hot-reload, and a shader that stops compiling keeps the last good one.
 */
@PublicApi
public final class MaterialLibrary implements Disposable {

    /** What the renderer tells materials each frame. */
    public interface Frame {
        /** Seconds of game time, for {@code u_time}. */
        float time();

        /** The world image's rectangle in window or buffer pixels, for screen-space effects ({@code u_screen}). */
        Rectangle screen(Rectangle out);
    }

    public static final String WIND = "material.wind";
    public static final String DISSOLVE = "material.dissolve";
    public static final String SCROLL = "material.scroll";
    public static final String WATER = "material.water";

    private static final Log LOG = Log.get("render");
    private static final int FIRST_TEXTURE_UNIT = 1;

    private final Frame frame;
    private final ObjectMap<String, Material> materials = new ObjectMap<>();
    private final ObjectSet<String> warned = new ObjectSet<>();
    private final ObjectMap<String, String> compileLogs = new ObjectMap<>();
    private final Rectangle screen = new Rectangle();
    private Assets assets;

    public MaterialLibrary(Frame frame) {
        this.frame = Objects.requireNonNull(frame, "frame");
    }

    /** Where game materials and their shaders and textures come from (set by the sprite system). */
    public void setAssets(Assets assets) {
        this.assets = assets;
    }

    /**
     * The material, built on first use; null (with one warning) when there is no such material or its shader does
     * not compile the first time.
     */
    public Material get(String id) {
        Material m = materials.get(id);
        if (m != null) {
            if (m.generation >= 0 && assets != null && m.generation != assets.generation()) {
                reload(m);
            }
            return m.shader == null && !m.sways ? null : m;
        }
        m = build(id);
        if (m == null) {
            if (warned.add(id)) {
                LOG.warn("No material \"" + id + "\"; drawing with the default shader (logged once)");
            }
            return null;
        }
        materials.put(id, m);
        return m;
    }

    /**
     * The driver log of the material's last failed shader compile, or null when its last compile succeeded or it
     * was never built (F-059: the editor shows it with file and line).
     */
    public String compileLog(String id) {
        return compileLogs.get(id);
    }

    /** Tests: adds a ready material under its ID. */
    void register(Material m) {
        materials.put(m.id, m);
    }

    /** Sets a texture uniform of a material (the reflection of a {@link WaterReflection}, for example). */
    public void setTexture(String id, String uniform, Texture texture) {
        Material m = get(id);
        if (m != null) {
            if (texture == null) {
                m.textures.remove(uniform);
            } else {
                m.textures.put(uniform, texture);
            }
        }
    }

    /**
     * Binds a material on the batch (the batch must be flushed first): its shader, textures, defaults and the
     * engine's uniforms ({@code u_time}, {@code u_screen}).
     */
    public void bind(Batch batch, Material m) {
        if (m.shader == null) {
            batch.setShader(null);
            return;
        }
        batch.setShader(m.shader);
        ShaderProgram s = m.shader;
        int unit = FIRST_TEXTURE_UNIT;
        for (ObjectMap.Entry<String, Texture> e : m.textures) {
            if (s.hasUniform(e.key)) {
                e.value.bind(unit);
                s.setUniformi(e.key, unit);
                unit++;
            }
        }
        if (unit > FIRST_TEXTURE_UNIT) {
            Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        }
        if (s.hasUniform("u_time")) {
            s.setUniformf("u_time", frame.time());
        }
        if (s.hasUniform("u_screen")) {
            frame.screen(screen);
            s.setUniformf("u_screen", screen.x, screen.y, screen.width, screen.height);
        }
        if (s.hasUniform("u_flash")) {
            s.setUniformf("u_flash", 0f, 0f, 0f, 0f);
        }
        m.defaults.apply(s);
        if (WATER.equals(m.id) && !m.textures.containsKey("u_reflection")) {
            s.setUniformf("u_reflectivity", 0f);   // no reflection pass: nothing to mirror
        }
    }

    /** Uploads one sprite's values over the material's (the batch must be flushed, the material bound). */
    public void applySprite(Material m, MaterialParams params, Sprite sprite) {
        ShaderProgram s = m.shader;
        if (s == null) {
            return;
        }
        String missing = params.apply(s);
        if (missing != null && warned.add(m.id + "/" + missing)) {
            LOG.warn("Material " + m.id + " has no uniform " + missing + " (logged once)");
        }
        if (sprite != null && s.hasUniform("u_flash")) {
            Color f = sprite.flashColor;
            s.setUniformf("u_flash", f.r, f.g, f.b, Math.max(0f, Math.min(1f, sprite.flash)));
        }
    }

    /** Puts the material's own values back after a sprite with its own (the batch must be flushed). */
    public void applyDefaults(Material m) {
        if (m.shader != null) {
            m.defaults.apply(m.shader);
            if (m.shader.hasUniform("u_flash")) {
                m.shader.setUniformf("u_flash", 0f, 0f, 0f, 0f);
            }
        }
    }

    private Material build(String id) {
        return switch (id) {
            case WIND -> {
                Material m = new Material(id);
                m.sways = true;
                m.defaults.set("u_strength", 0.08f).set("u_speed", 1.5f).set("u_phase", 0f);
                yield m;
            }
            case DISSOLVE -> builtIn(id, MaterialSources.DISSOLVE, new MaterialParams().set("u_progress", 0f)
                    .set("u_edgeColor", 1f, 0.55f, 0.1f, 1f).set("u_edgeWidth", 0.08f).set("u_noiseScale", 24f));
            case SCROLL -> builtIn(id, MaterialSources.SCROLL, new MaterialParams().set("u_speedX", 0.1f)
                    .set("u_speedY", 0f).set("u_wave", 0.01f).set("u_waveFreq", 2f));
            case WATER -> builtIn(id, MaterialSources.WATER, new MaterialParams().set("u_tint", 0.2f, 0.45f, 0.7f, 0.35f)
                    .set("u_waveAmp", 0.004f).set("u_waveFreq", 3f).set("u_reflectivity", 0.45f));
            default -> fromAssets(id);
        };
    }

    private Material builtIn(String id, String fragment, MaterialParams defaults) {
        ShaderProgram s = compile(id, MaterialSources.VERTEX, fragment);
        if (s == null) {
            return null;
        }
        Material m = new Material(id);
        m.shader = s;
        m.defaults.setAll(defaults);
        return m;
    }

    private Material fromAssets(String id) {
        if (assets == null || !assets.contains(id)) {
            return null;
        }
        Material m = new Material(id);
        if (!load(m, true)) {
            return null;
        }
        return m;
    }

    private void reload(Material m) {
        load(m, false);
    }

    /** Reads the material JSON and its shaders; compiles only when the sources changed. */
    private boolean load(Material m, boolean first) {
        m.generation = assets.generation();
        JsonValue json;
        try {
            json = assets.get(m.id, JsonValue.class);
        } catch (RuntimeException e) {
            LOG.error("Material " + m.id + " cannot be read: " + e.getMessage());
            return false;
        }
        String fragmentId = json.getString("fragment", null);
        String vertexId = json.getString("vertex", null);
        if (fragmentId == null) {
            LOG.error("Material " + m.id + " has no \"fragment\" shader");
            return false;
        }
        String fragment = assets.get(fragmentId, String.class);
        String vertex = vertexId == null ? MaterialSources.VERTEX : assets.get(vertexId, String.class);
        if (!fragment.equals(m.fragmentSource) || !vertex.equals(m.vertexSource)) {
            ShaderProgram s = compile(m.id, vertex, fragment);
            if (s == null) {
                return !first && m.shader != null;   // keep the last good shader
            }
            if (m.shader != null) {
                m.shader.dispose();
            }
            m.shader = s;
            m.fragmentSource = fragment;
            m.vertexSource = vertex;
        }
        m.defaults.clear();
        JsonValue uniforms = json.get("uniforms");
        for (JsonValue u = uniforms == null ? null : uniforms.child; u != null; u = u.next) {
            if (u.isArray()) {
                float[] f = u.asFloatArray();
                switch (f.length) {
                    case 1 -> m.defaults.set(u.name, f[0]);
                    case 2 -> m.defaults.set(u.name, f[0], f[1]);
                    case 3 -> m.defaults.set(u.name, f[0], f[1], f[2]);
                    default -> m.defaults.set(u.name, f[0], f[1], f[2], f.length > 3 ? f[3] : 1f);
                }
            } else if (u.isString() && u.asString().startsWith("#")) {
                Color c = Color.valueOf(u.asString());
                m.defaults.set(u.name, c);
            } else {
                m.defaults.set(u.name, u.asFloat());
            }
        }
        JsonValue textures = json.get("textures");
        for (JsonValue t = textures == null ? null : textures.child; t != null; t = t.next) {
            m.textures.put(t.name, assets.get(t.asString(), Texture.class));
        }
        return true;
    }

    private ShaderProgram compile(String id, String vertex, String fragment) {
        ShaderProgram.pedantic = false;
        ShaderProgram s = new ShaderProgram(vertex, fragment);
        if (!s.isCompiled()) {
            String log = s.getLog();
            compileLogs.put(id, log);
            s.dispose();
            LOG.error("Material " + id + " shader does not compile; keeping the default or last good shader:\n" + log);
            return null;
        }
        compileLogs.remove(id);
        return s;
    }

    @Override
    public void dispose() {
        for (Material m : materials.values()) {
            if (m.shader != null) {
                m.shader.dispose();
                m.shader = null;
            }
        }
        materials.clear();
    }
}
