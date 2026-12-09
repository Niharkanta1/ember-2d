package dev.ember2d.demo.levelsaves;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import dev.ember2d.ui.Ui;

/** Small UI helpers shared by the two scenes. */
final class Buttons {

    private Buttons() {
    }

    static TextButton button(Ui ui, Table table, String text, Runnable action) {
        TextButton b = new TextButton(text, ui.skin());
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        table.add(b).pad(1f).height(16f).minWidth(18f);
        return b;
    }
}
