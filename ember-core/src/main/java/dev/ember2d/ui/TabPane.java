package dev.ember2d.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.Array;
import dev.ember2d.core.PublicApi;
import dev.ember2d.input.Input;
import java.util.Objects;
import java.util.function.IntConsumer;

/**
 * Tabs (F-062): a bar of tab buttons and one page shown at a time. The bar is a row above the pages
 * ({@link Orientation#HORIZONTAL}) or a column beside them ({@link Orientation#VERTICAL_LEFT},
 * {@link Orientation#VERTICAL_RIGHT}). A click or tap selects a tab; so do the input actions {@code ui_tab_prev} and
 * {@code ui_tab_next} when the game's bindings define them (for example Q/E and the shoulder buttons), wrapping around.
 * Pages that are not selected are off the stage, so a menu on a hidden page does not read input.
 */
@PublicApi
public final class TabPane extends Table {

    /** Where the tab buttons are. */
    public enum Orientation {
        /** A row above the pages. */
        HORIZONTAL,
        /** A column left of the pages. */
        VERTICAL_LEFT,
        /** A column right of the pages. */
        VERTICAL_RIGHT
    }

    /** The input actions that switch tabs, when bound. */
    public static final String PREVIOUS = "ui_tab_prev";
    public static final String NEXT = "ui_tab_next";

    private final Input input;
    private final Orientation orientation;
    private final String buttonStyle;
    private final Table bar = new Table();
    private final Container<Actor> content = new Container<>();
    private final ButtonGroup<TextButton> group = new ButtonGroup<>();
    private final Array<TextButton> buttons = new Array<>();
    private final Array<Actor> pages = new Array<>();
    private int selected = -1;
    private IntConsumer listener;

    /** Tabs with the UI's skin and its {@code tab} button style. */
    public TabPane(Ui ui, Orientation orientation) {
        this(ui, ui.skin(), orientation, "tab");
    }

    /** Tabs with a skin and a {@code TextButton} style for the tab buttons (a checked look marks the selected tab). */
    public TabPane(Ui ui, Skin skin, Orientation orientation, String buttonStyle) {
        super(Objects.requireNonNull(skin, "skin"));
        this.input = ui.input();
        this.orientation = Objects.requireNonNull(orientation, "orientation");
        this.buttonStyle = Objects.requireNonNull(buttonStyle, "buttonStyle");
        group.setMinCheckCount(1);
        group.setMaxCheckCount(1);
        group.setUncheckLast(true);
        content.fill();
        switch (orientation) {
            case HORIZONTAL -> {
                bar.left();
                add(bar).growX().row();
                add(content).grow();
            }
            case VERTICAL_LEFT -> {
                bar.top();
                add(bar).growY().top();
                add(content).grow();
            }
            case VERTICAL_RIGHT -> {
                bar.top();
                add(content).grow();
                add(bar).growY().top();
            }
        }
    }

    /** Adds a tab; the first tab added is selected. Returns its button. */
    public TextButton addTab(String title, Actor page) {
        Objects.requireNonNull(page, "page");
        TextButton button = new TextButton(Objects.requireNonNull(title, "title"), getSkin(), buttonStyle);
        int index = buttons.size;
        button.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                if (button.isChecked()) {
                    select(index);
                }
            }
        });
        buttons.add(button);
        pages.add(page);
        group.add(button);
        if (orientation == Orientation.HORIZONTAL) {
            bar.add(button).padRight(2f);
        } else {
            bar.add(button).growX().padBottom(2f).row();
        }
        if (selected < 0) {
            select(0);
        } else {
            button.setChecked(false);
        }
        return button;
    }

    /** Shows tab {@code index}; tells the listener when the selection changed. */
    public void select(int index) {
        if (index < 0 || index >= pages.size) {
            throw new IndexOutOfBoundsException("Tab " + index + " of " + pages.size);
        }
        TextButton button = buttons.get(index);
        if (!button.isChecked()) {
            button.setProgrammaticChangeEvents(false);
            button.setChecked(true);   // the group unchecks the others
            button.setProgrammaticChangeEvents(true);
        }
        if (index == selected) {
            return;
        }
        selected = index;
        content.setActor(pages.get(index));
        if (listener != null) {
            listener.accept(index);
        }
    }

    /** The selected tab, -1 before the first tab is added. */
    public int selected() {
        return selected;
    }

    public int size() {
        return pages.size;
    }

    public TextButton button(int index) {
        return buttons.get(index);
    }

    public Actor page(int index) {
        return pages.get(index);
    }

    public Orientation orientation() {
        return orientation;
    }

    /** Called with the new index when the selection changes (by click, tap, action or {@link #select}). */
    public void onChange(IntConsumer listener) {
        this.listener = listener;
    }

    @Override
    public void act(float delta) {
        super.act(delta);
        if (getStage() == null || pages.size < 2 || !isVisible()) {
            return;
        }
        if (input.hasAction(NEXT) && input.justPressed(NEXT)) {
            select((selected + 1) % pages.size);
        } else if (input.hasAction(PREVIOUS) && input.justPressed(PREVIOUS)) {
            select((selected - 1 + pages.size) % pages.size);
        }
    }
}
