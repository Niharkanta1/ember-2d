package dev.ember2d.debug;

import dev.ember2d.core.PublicApi;

/**
 * A dev-tools panel provided by a game or kit (F-038), added with {@link DebugOverlay#addPanel}. The dev tools (F1,
 * desktop dev builds) list it in their Panels menu and call {@link #build} every frame while it is open; it describes
 * itself through the small {@link DebugPanelUi}, so it needs no dependency on the dev tools.
 */
@PublicApi
public interface DebugPanel {

    String title();

    void build(DebugPanelUi ui);
}
