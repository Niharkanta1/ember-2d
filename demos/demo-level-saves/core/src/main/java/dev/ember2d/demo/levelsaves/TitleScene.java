package dev.ember2d.demo.levelsaves;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.input.Input;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * The title (F-073): New game, Continue (the saved level, restored), and the two demo switches: the changed room set
 * (a later version of the game's data) and whether saves keep a snapshot.
 */
final class TitleScene extends Scene {

    private final String line;
    private Input input;
    private TextButton rooms;
    private TextButton snapshot;

    TitleScene(String line) {
        this.line = line;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        Table root = ui.root();
        root.center();
        root.add(new Label("Level saves", ui.skin())).padBottom(8f).row();
        boolean saved = context.saves().load(DemoLevelSavesGame.SLOT).ok();
        Label text = new Label("A generated dungeon. Take coins, open chests, dig walls,\nthen Save, Quit and Continue: "
                + "the same level comes back\nwith your changes, from a few hundred bytes.\n\nSeed "
                + Checksum.hex(DemoLevelSavesGame.seed) + (saved ? "   (a save exists)" : "") + "\n" + line,
                ui.skin());
        root.add(text).padBottom(8f).row();
        Table buttons = new Table();
        Buttons.button(ui, buttons, "New game", () -> context.scenes().replace(new PlayScene(false)));
        Buttons.button(ui, buttons, "New seed", () -> {
            DemoLevelSavesGame.seed = Levels.nextSeed(DemoLevelSavesGame.seed);
            context.scenes().replace(new PlayScene(false));
        });
        TextButton cont = Buttons.button(ui, buttons, "Continue", () -> context.scenes().replace(new PlayScene(true)));
        cont.setDisabled(!saved);
        root.add(buttons).row();
        Table switches = new Table();
        rooms = Buttons.button(ui, switches, "", () -> {
            DemoLevelSavesGame.changedRooms = !DemoLevelSavesGame.changedRooms;
            labels();
        });
        snapshot = Buttons.button(ui, switches, "", () -> {
            DemoLevelSavesGame.keepSnapshot = !DemoLevelSavesGame.keepSnapshot;
            labels();
        });
        labels();
        root.add(switches).padTop(6f).row();
    }

    private void labels() {
        rooms.setText(DemoLevelSavesGame.changedRooms ? "Rooms: changed" : "Rooms: original");
        snapshot.setText(DemoLevelSavesGame.keepSnapshot ? "Saves keep a snapshot" : "Saves: recipe only");
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
    }
}
