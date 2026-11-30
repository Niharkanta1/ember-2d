package dev.ember2d.demo.stress;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.ui.MenuList;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.List;

/** The saved ramp results (F-037), newest first, with Copy as Markdown and Clear. */
final class ResultsScene extends Scene {

    static final int SHOWN = 10;

    @Override
    protected void enter(EngineContext context) {
        context.input().pushContext("ui");
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        show(context, ui);
    }

    private void show(EngineContext context, Ui ui) {
        List<Results.Line> lines = Results.all(context.saves());
        Table root = ui.root();
        root.clearChildren();
        root.add(new Label("Results (boundary at 60 fps)", ui.skin())).padBottom(6f).row();
        Table table = new Table(ui.skin());
        if (lines.isEmpty()) {
            table.add(new Label("none yet: start Ramp in a scene", ui.skin()));
        }
        for (int i = lines.size() - 1, shown = 0; i >= 0 && shown < SHOWN; i--, shown++) {
            Results.Line l = lines.get(i);
            table.add(new Label(l.date() + "  " + Scenes.title(l.scene()) + "  " + l.options(), ui.skin())).left()
                    .padRight(8f);
            table.add(new Label(l.boundary() + " " + l.unit(), ui.skin())).right().padRight(8f);
            table.add(new Label(l.build(), ui.skin())).left();
            table.row();
        }
        root.add(table).padBottom(8f).row();
        MenuList menu = new MenuList(ui);
        menu.add("Copy as Markdown", () -> Gdx.app.getClipboard().setContents(Results.markdown(lines)));
        menu.add("Clear", () -> {
            Results.clear(context.saves());
            show(context, ui);
        });
        menu.add("Back", this::back);
        menu.onBack(this::back);
        root.add(menu);
    }

    private void back() {
        context().scenes().replace(new MenuScene(), Transition.fade(0.3f));
    }

    @Override
    protected void exit() {
        context().input().popContext();
    }
}
