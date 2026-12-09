package dev.ember2d.demo.input;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.Text;
import dev.ember2d.render.TextAlign;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.List;

/**
 * The Input demo (F-063): a dot walks with the {@code move} axis (keys, a pad's left stick or the touch joystick),
 * dashes with {@code dash} (Left Shift, K, pad X or the touch button D) and jumps with {@code jump} (Space, J, pad A or
 * the touch button J). The top left lists each action's bindings as the game has them now, so a change saved in the
 * editor's Input tab shows here in a dev run (hot reload). Escape (Back on Android) quits.
 */
final class MainScene extends Scene {

    static final List<String> ACTIONS = List.of("jump", "dash", "quit");
    static final List<String> DIRECTIONS = List.of("left", "right", "up", "down");
    static final float SPEED = 60f;
    static final float DASH_SPEED = 180f;
    static final float DASH_TIME = 0.25f;
    static final float JUMP_HEIGHT = 14f;

    /** Where the bindings come from: the running game's input or, in tests, the parsed file. */
    interface Bindings {
        List<String> action(String action);

        List<String> axis(String axis, String direction);
    }

    private final Vector2 move = new Vector2();
    private Input input;
    private Transform dot;
    private Text dotText;
    private Text list;
    private float dashLeft;
    private boolean jumping;
    private float refresh;
    private float halfWidth;
    private float halfHeight;
    private float centreX;
    private float centreY;

    @Override
    protected String assetGroup() {
        return null;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        World world = world();
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TextRenderer(world, context.renderer(), context.assets(), context.time()).attachTo(sprites);
        centreX = context.renderer().camera().position.x;
        centreY = context.renderer().camera().position.y;
        halfWidth = context.config().virtualWidth / 2f - 8f;
        halfHeight = context.config().virtualHeight / 2f - 8f;

        int d = world.create();
        dot = world.add(d, new Transform());
        dot.teleport(centreX, centreY);
        dotText = world.add(d, new Text());
        dotText.font = "font.pixel";
        dotText.text = "@";
        dotText.align = TextAlign.CENTER;

        int l = world.create();
        world.add(l, new Transform()).teleport(centreX - halfWidth, centreY + halfHeight);
        list = world.add(l, new Text());
        list.font = "font.pixel";
        list.color.set(0.75f, 0.8f, 0.95f, 1f);
        refreshList();

        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);   // before any widget
        ui.root().bottom();
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = (android ? "Back" : "Esc") + " to quit   v" + DemoInputGame.version();
        ui.root().add(new Label(hint, ui.skin())).padBottom(8f);
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
        if (input.justPressed("dash")) {
            dashLeft = DASH_TIME;
        }
        if (input.justPressed("jump") && !jumping) {
            jump();
        }
        dashLeft = Math.max(0f, dashLeft - delta);
        float speed = dashLeft > 0f ? DASH_SPEED : SPEED;
        input.axis2("move", move);
        float x = MathUtils.clamp(dot.position.x + move.x * speed * delta, centreX - halfWidth, centreX + halfWidth);
        float y = MathUtils.clamp(dot.position.y + move.y * speed * delta, centreY - halfHeight + 8f,
                centreY + halfHeight - 40f);
        dot.position.set(x, y);
        dotText.color.set(dashLeft > 0f ? 1f : 0.95f, dashLeft > 0f ? 0.6f : 0.95f, dashLeft > 0f ? 0.2f : 0.95f, 1f);
        refresh -= delta;
        if (refresh <= 0f) {
            refreshList();
        }
    }

    /** Up and back down with two tweens; one jump at a time. */
    private void jump() {
        jumping = true;
        tweens().to(() -> dotText.offset.y, v -> dotText.offset.y = v, JUMP_HEIGHT, 0.18f, Interpolation.pow2Out)
                .then(() -> tweens().to(() -> dotText.offset.y, v -> dotText.offset.y = v, 0f, 0.18f,
                        Interpolation.pow2In).then(() -> jumping = false));
    }

    /** Twice a second: bindings change when input.json is saved in a dev run. */
    private void refreshList() {
        refresh = 0.5f;
        list.text = describe(new Bindings() {
            @Override
            public List<String> action(String action) {
                return input.actionInputs(action);
            }

            @Override
            public List<String> axis(String axis, String direction) {
                return input.axisInputs(axis, direction);
            }
        });
    }

    /** One line per action ({@code jump  SPACE J PAD_A}), then the move axis's first binding per direction. */
    static String describe(Bindings b) {
        StringBuilder sb = new StringBuilder();
        for (String action : ACTIONS) {
            sb.append(line(action + "  " + String.join(" ", b.action(action)))).append('\n');
        }
        StringBuilder move = new StringBuilder("move ");
        for (String d : DIRECTIONS) {
            List<String> inputs = b.axis("move", d);
            move.append(' ').append(inputs.isEmpty() ? "-" : inputs.get(0));
        }
        return sb.append(line(move.toString())).toString();
    }

    /** At most 38 characters, the width of the screen in the pixel font. */
    static String line(String s) {
        return s.length() <= 38 ? s : s.substring(0, 37) + "~";
    }
}
