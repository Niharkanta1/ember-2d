package dev.ember2d.ui;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import dev.ember2d.input.Input;

/**
 * A layout's slider (F-062): the mouse hovering it or a touch gives it the stage's keyboard focus; while it has it,
 * {@code ui_nav} left/right (up/down when vertical) moves it by its step, repeating while held.
 */
final class NavSlider extends Slider {

    private static final float REPEAT_DELAY = 0.35f;
    private static final float REPEAT_INTERVAL = 0.08f;

    private final Input input;
    private final Vector2 nav = new Vector2();
    private int held;
    private float heldTime;
    private float nextRepeat;

    NavSlider(Input input, float min, float max, float step, boolean vertical, Skin skin, String style) {
        super(min, max, step, vertical, skin, style);
        this.input = input;
        addListener(new InputListener() {
            @Override
            public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                if (pointer == -1 && getStage() != null) {
                    getStage().setKeyboardFocus(NavSlider.this);
                }
            }

            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (getStage() != null) {
                    getStage().setKeyboardFocus(NavSlider.this);
                }
                return false;
            }
        });
    }

    @Override
    public void act(float delta) {
        super.act(delta);
        if (getStage() == null || getStage().getKeyboardFocus() != this || isDisabled() || !input.hasAction("ui_nav")) {
            held = 0;
            return;
        }
        input.axis2("ui_nav", nav);
        float axis = isVertical() ? nav.y : nav.x;
        int direction = axis > 0.5f ? 1 : axis < -0.5f ? -1 : 0;
        if (direction != held) {
            held = direction;
            heldTime = 0f;
            nextRepeat = REPEAT_DELAY;
            step(direction);
        } else if (direction != 0) {
            heldTime += delta;
            if (heldTime >= nextRepeat) {
                nextRepeat += REPEAT_INTERVAL;
                step(direction);
            }
        }
    }

    private void step(int direction) {
        if (direction != 0) {
            setValue(getValue() + direction * getStepSize());   // clamped; fires a ChangeEvent
        }
    }
}
