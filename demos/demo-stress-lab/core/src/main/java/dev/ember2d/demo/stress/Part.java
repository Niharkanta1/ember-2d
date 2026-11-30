package dev.ember2d.demo.stress;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.app.EngineContext;
import dev.ember2d.ecs.World;
import dev.ember2d.render.SpriteRenderSystem;

/** One kind of load (F-037): crates, sprites, bullets, particles or plain entities. Scenes combine parts. */
interface Part extends Disposable {

    /** What is counted: "bodies", "sprites", "bullets", ... */
    String unit();

    /** Adds the part's systems and content. {@code view} is the visible world area. */
    void setUp(EngineContext context, World world, SpriteRenderSystem sprites, Rectangle view);

    /** The measured objects right now. */
    int count();

    /** Adds about {@code n} objects (bullets are added through their emitters). */
    void add(int n);

    void remove(int n);

    /** Objects per press of More or Less. */
    int step();

    /** Objects per second while ramping. */
    float rampRate();

    /** Per frame, real time. */
    default void update(float delta) {
    }

    /** Part-specific numbers for the HUD. */
    default void stats(StringBuilder out) {
    }

    /** Option names (toggled with 1 to 5); empty when none. */
    default String[] options() {
        return new String[0];
    }

    default boolean option(int index) {
        return false;
    }

    default void toggle(int index) {
    }

    @Override
    default void dispose() {
    }
}
