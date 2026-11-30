package dev.ember2d.render.post;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The renderer's post-processing chain (F-034), as {@code context.renderer().post()}. Effects run in the order added:
 * the {@link PostStage#WORLD} ones on the world image at the virtual resolution, then the {@link PostStage#SCREEN} ones
 * on the image scaled to the window. The UI is drawn after, untouched. An empty chain, or one with no active effect,
 * costs nothing: no buffer and no extra pass.
 *
 * <p>Clear it in the scene's {@code exit()}; {@link #clear()} also disposes the effects.
 */
@PublicApi
public final class PostProcessing {

    private static final Log LOG = Log.get("render");

    /** Set by the engine: shader errors throw in dev runs. */
    public static boolean devMode;

    /** Turns the whole chain off without removing effects. */
    public boolean enabled = true;

    private final List<PostEffect> effects = new ArrayList<>();
    private final List<PostEffect> view = Collections.unmodifiableList(effects);

    /** Adds an effect at the end; returns it. Adding one already in the chain does nothing. */
    public <T extends PostEffect> T add(T effect) {
        Objects.requireNonNull(effect, "effect");
        if (!effects.contains(effect)) {
            effects.add(effect);
        }
        return effect;
    }

    /** Removes an effect (not disposed). */
    public void remove(PostEffect effect) {
        effects.remove(effect);
    }

    /** Removes and disposes every effect. */
    public void clear() {
        for (PostEffect e : effects) {
            e.dispose();
        }
        effects.clear();
    }

    /** The effects in order (read-only). */
    public List<PostEffect> effects() {
        return view;
    }

    public boolean isEmpty() {
        return effects.isEmpty();
    }

    /** True if the chain is enabled and an effect of this stage is active this frame. */
    public boolean hasActive(PostStage stage) {
        if (!enabled) {
            return false;
        }
        for (int i = 0; i < effects.size(); i++) {
            PostEffect e = effects.get(i);
            if (e.stage() == stage && e.active()) {
                return true;
            }
        }
        return false;
    }

    /** The first effect of a type, or null. */
    public <T extends PostEffect> T find(Class<T> type) {
        for (PostEffect e : effects) {
            if (type.isInstance(e)) {
                return type.cast(e);
            }
        }
        return null;
    }

    /**
     * Adds the built-in effects described by a JSON array, as in a scene sidecar's {@code "post"} section:
     * {@code [{"type": "Bloom", "threshold": 0.8}, {"type": "Vignette", "intensity": 0.3}]}. Unknown types and fields
     * are warned about and skipped.
     */
    public void addFromJson(JsonValue array) {
        if (array == null) {
            return;
        }
        for (JsonValue item = array.child; item != null; item = item.next) {
            String type = item.getString("type", "");
            PostEffect effect = switch (type) {
                case "Bloom" -> new Bloom();
                case "ColorGrade" -> new ColorGrade();
                case "Vignette" -> new Vignette();
                case "Fog" -> new Fog();
                case "GodRays" -> new GodRays();
                case "ChromaticAberration" -> new ChromaticAberration();
                case "FilmGrain" -> new FilmGrain();
                default -> null;
            };
            if (effect == null) {
                LOG.warn("post: unknown effect type \"" + type + "\"");
                continue;
            }
            for (JsonValue field = item.child; field != null; field = field.next) {
                if (!field.name.equals("type") && !((JsonFields) effect).read(field)) {
                    LOG.warn("post: " + type + " has no field \"" + field.name + "\"");
                }
            }
            add(effect);
        }
    }
}
