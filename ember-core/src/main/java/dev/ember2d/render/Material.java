package dev.ember2d.render;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;

/**
 * A sprite material (F-035): a shader with default uniform values and textures, loaded by {@link MaterialLibrary}
 * from a {@code material} asset or built in ({@code material.wind}, {@code material.dissolve},
 * {@code material.scroll}, {@code material.water}).
 */
@PublicApi
public final class Material {

    final String id;
    ShaderProgram shader;
    final MaterialParams defaults = new MaterialParams();
    final ObjectMap<String, Texture> textures = new ObjectMap<>();
    /** Bends the sprite's top edge on the CPU (wind), so swaying sprites keep batching. */
    boolean sways;
    // Asset materials: what they were built from, for hot reload.
    int generation = -1;
    String vertexSource;
    String fragmentSource;

    Material(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    /** The compiled shader; null for a built-in that draws with the default shader. */
    public ShaderProgram shader() {
        return shader;
    }

    /** The default value of a uniform (its first float), or 0. */
    public float defaultFloat(String uniform) {
        return defaults.get(uniform, 0f);
    }

    /** True when the material bends sprites on the CPU (wind). */
    public boolean sways() {
        return sways;
    }
}
