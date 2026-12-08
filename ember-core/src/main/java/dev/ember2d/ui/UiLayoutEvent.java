package dev.ember2d.ui;

import dev.ember2d.core.PublicApi;

/**
 * Published on the event bus when a layout's widget with an {@code event} is used (F-062): a button or menu item is
 * activated, a check box or slider changes, a tab is selected, or a menu's {@code back} runs.
 *
 * @param layout the layout ID, for example {@code "ui.main_menu"}
 * @param event the widget's {@code event} name
 * @param widget the widget's {@code name}, or "" when it has none
 * @param value a slider's value, a check box's 1 or 0, a tab's index; 0 otherwise
 */
@PublicApi
public record UiLayoutEvent(String layout, String event, String widget, float value) {

    /** Whether this event is {@code event} from layout {@code layout}. */
    public boolean is(String layout, String event) {
        return this.layout.equals(layout) && this.event.equals(event);
    }
}
