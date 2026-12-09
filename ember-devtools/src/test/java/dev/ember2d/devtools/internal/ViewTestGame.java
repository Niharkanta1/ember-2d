package dev.ember2d.devtools.internal;

/**
 * A stand-in game for the editor's game view end-to-end test (F-071): no window and no GL, just {@link EditorView} on
 * a {@link FakeGameWindow}, run at about 120 frames a second for the given milliseconds. The editor's
 * {@code GameViewChannelEndToEndTest} starts it in its own JVM with {@code EMBER_EDITOR_VIEW} set.
 */
public final class ViewTestGame {

    private ViewTestGame() {
    }

    public static void main(String[] args) throws InterruptedException {
        long runMillis = args.length > 0 ? Long.parseLong(args[0]) : 10_000;
        FakeGameWindow window = new FakeGameWindow();
        EditorView view = EditorView.startFromEnvironment(window);
        if (view == null) {
            System.out.println("no EMBER_EDITOR_VIEW");
            return;
        }
        long end = System.currentTimeMillis() + runMillis;
        while (System.currentTimeMillis() < end) {
            view.beforeFrame();
            view.afterFrame();
            Thread.sleep(8);
        }
        System.out.println("events " + window.events);
        view.dispose();
    }
}
