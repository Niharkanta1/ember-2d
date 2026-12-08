package dev.ember2d.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import dev.ember2d.core.PublicApi;
import dev.ember2d.i18n.Strings;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * A built UI layout (F-062): add {@link #root()} to {@code ui.root()} ({@code ui.root().add(layout.root()).grow()}) and
 * find its named widgets with {@link #find} to bind data in code. Text with a string key follows the language: the
 * root re-reads keyed text when {@code Strings.language()} changes. Check boxes driven by a {@link UiToggle} follow
 * the setting.
 */
@PublicApi
public final class UiLayout {

    private final String id;
    private final Root root;
    private final Map<String, Actor> named;

    UiLayout(String id, Actor content, Map<String, Actor> named, Strings strings, List<Runnable> keyedText,
            List<ToggleBinding> toggles) {
        this.id = id;
        this.named = Map.copyOf(named);
        this.root = new Root(strings, List.copyOf(keyedText), List.copyOf(toggles));
        root.setActor(content);
    }

    /** The layout's ID, for example {@code "ui.main_menu"}. */
    public String id() {
        return id;
    }

    /** The actor to add to the UI: a container that fills its cell and holds the layout's root widget. */
    public Actor root() {
        return root;
    }

    /**
     * The widget named {@code name}.
     *
     * @throws IllegalArgumentException when the layout has no such name (lists the names) or it is another type
     */
    public <T extends Actor> T find(String name, Class<T> type) {
        Objects.requireNonNull(type, "type");
        Actor actor = named.get(name);
        if (actor == null) {
            throw new IllegalArgumentException("UI layout " + id + " has no widget named \"" + name + "\"; names: "
                    + new TreeSet<>(named.keySet()));
        }
        if (!type.isInstance(actor)) {
            throw new IllegalArgumentException("UI layout " + id + ": widget \"" + name + "\" is a "
                    + actor.getClass().getSimpleName() + ", not a " + type.getSimpleName());
        }
        return type.cast(actor);
    }

    /** Whether a widget is named {@code name}. */
    public boolean has(String name) {
        return named.containsKey(name);
    }

    /** Every widget name, sorted. */
    public List<String> names() {
        return new ArrayList<>(new TreeSet<>(named.keySet()));
    }

    /** A check box that shows and sets a toggle. */
    record ToggleBinding(CheckBox box, UiToggle toggle) {
    }

    /** The layout's root: fills its cell, follows the language and the toggles. */
    private static final class Root extends Container<Actor> {
        private final Strings strings;
        private final List<Runnable> keyedText;
        private final List<ToggleBinding> toggles;
        private String language;

        Root(Strings strings, List<Runnable> keyedText, List<ToggleBinding> toggles) {
            this.strings = strings;
            this.keyedText = keyedText;
            this.toggles = toggles;
            this.language = strings == null ? null : strings.language();
            fill();
        }

        @Override
        public void act(float delta) {
            if (strings != null && !strings.language().equals(language)) {
                language = strings.language();
                for (Runnable r : keyedText) {
                    r.run();
                }
            }
            for (ToggleBinding t : toggles) {
                boolean on = t.toggle().get();
                if (t.box().isChecked() != on) {
                    t.box().setProgrammaticChangeEvents(false);
                    t.box().setChecked(on);
                    t.box().setProgrammaticChangeEvents(true);
                }
            }
            super.act(delta);
        }
    }
}
