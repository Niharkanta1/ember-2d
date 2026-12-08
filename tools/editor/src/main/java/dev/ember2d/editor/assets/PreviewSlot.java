package dev.ember2d.editor.assets;

import com.badlogic.gdx.utils.Disposable;
import java.util.Objects;
import java.util.function.Supplier;

/** Holds the one open preview (F-054): showing another file disposes the previous preview first. */
final class PreviewSlot implements Disposable {

    private String path;
    private AssetPreview preview;

    /** The preview of {@code key} (a path), opened with {@code opener} unless it is the one already shown. */
    AssetPreview show(String key, Supplier<AssetPreview> opener) {
        Objects.requireNonNull(key, "key");
        if (key.equals(path) && preview != null) {
            return preview;
        }
        dispose();
        preview = opener.get();
        path = key;
        return preview;
    }

    AssetPreview current() {
        return preview;
    }

    String path() {
        return path;
    }

    /** Disposes the preview; the next {@link #show} opens a new one. */
    @Override
    public void dispose() {
        AssetPreview old = preview;
        preview = null;
        path = null;
        if (old != null) {
            old.dispose();
        }
    }
}
