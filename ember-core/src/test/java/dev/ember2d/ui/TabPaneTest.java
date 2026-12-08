package dev.ember2d.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import dev.ember2d.HeadlessGdx;
import dev.ember2d.input.Input;
import dev.ember2d.render.RenderTestKit;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@link TabPane} used from code (F-062): placement of the bar, selection by code, click and the tab actions. */
class TabPaneTest {

    final Set<String> pressed = new HashSet<>();
    boolean bound = true;
    final Input input = (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "hasAction" -> bound;
                case "justPressed" -> pressed.contains((String) args[0]);
                case "axis2" -> args[1];
                default -> method.getReturnType() == boolean.class ? false
                        : method.getReturnType() == float.class ? 0f : null;
            });
    BitmapFont font;
    Ui ui;

    @BeforeEach
    void setUp() {
        HeadlessGdx.install();
        font = new BitmapFont();
        ui = new Ui(new RenderTestKit().batch, input);
        ui.setSkin(UiSkins.pixel(font), true);
        ui.layout(320f, 180f, 0, 0, 320, 180);
    }

    @AfterEach
    void tearDown() {
        ui.dispose();
        font.dispose();
        HeadlessGdx.clear();
    }

    TabPane shown(TabPane.Orientation orientation) {
        TabPane tabs = new TabPane(ui, orientation);
        tabs.addTab("One", new Label("1", ui.skin()));
        tabs.addTab("Two", new Label("2", ui.skin()));
        tabs.addTab("Three", new Label("3", ui.skin()));
        ui.root().add(tabs).grow();
        ui.root().validate();
        frame();
        return tabs;
    }

    void frame() {
        ui.act(1f / 60f);
        pressed.clear();
    }

    @Test
    void theBarIsARowOrAColumnOnEitherSide() {
        TabPane horizontal = shown(TabPane.Orientation.HORIZONTAL);
        TextButton one = horizontal.button(0);
        TextButton two = horizontal.button(1);
        assertThat(two.getX()).isGreaterThan(one.getX());
        assertThat(two.getY()).isEqualTo(one.getY());
        assertThat(one.localToStageCoordinates(new Vector2()).y).as("above the page")
                .isGreaterThan(horizontal.page(0).localToStageCoordinates(new Vector2()).y);
        ui.root().clearChildren();

        TabPane left = shown(TabPane.Orientation.VERTICAL_LEFT);
        assertThat(left.button(1).getY()).isLessThan(left.button(0).getY());
        assertThat(left.button(0).getX()).isEqualTo(left.button(1).getX());
        float leftBar = left.button(0).localToStageCoordinates(new Vector2()).x;
        float leftPage = left.page(0).localToStageCoordinates(new Vector2()).x;
        assertThat(leftBar).isLessThan(leftPage);
        ui.root().clearChildren();

        TabPane right = shown(TabPane.Orientation.VERTICAL_RIGHT);
        float rightBar = right.button(0).localToStageCoordinates(new Vector2()).x;
        float rightPage = right.page(0).localToStageCoordinates(new Vector2()).x;
        assertThat(rightBar).isGreaterThan(rightPage);
        assertThat(right.orientation()).isEqualTo(TabPane.Orientation.VERTICAL_RIGHT);
    }

    @Test
    void selectionByCodeClickAndActions() {
        TabPane tabs = shown(TabPane.Orientation.HORIZONTAL);
        List<Integer> changes = new ArrayList<>();
        tabs.onChange(changes::add);
        assertThat(tabs.selected()).isZero();
        assertThat(tabs.size()).isEqualTo(3);
        assertThat(tabs.button(0).isChecked()).isTrue();
        assertThat(tabs.page(1).getStage()).isNull();

        tabs.select(1);
        assertThat(tabs.button(1).isChecked()).isTrue();
        assertThat(tabs.button(0).isChecked()).isFalse();
        assertThat(tabs.page(1).getStage()).isNotNull();
        tabs.select(1);   // no change, no call
        tabs.button(2).setChecked(true);
        tabs.button(2).setChecked(false);   // the group keeps one tab checked
        assertThat(tabs.button(2).isChecked()).isTrue();
        pressed.add(TabPane.PREVIOUS);
        frame();
        assertThat(changes).containsExactly(1, 2, 1);

        bound = false;
        pressed.add(TabPane.NEXT);
        frame();
        assertThat(tabs.selected()).as("unbound actions do nothing").isEqualTo(1);
        assertThatThrownBy(() -> tabs.select(3)).isInstanceOf(IndexOutOfBoundsException.class);
    }
}
