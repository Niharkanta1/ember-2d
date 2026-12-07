package dev.ember2d.editor.animation;

import dev.ember2d.animation.AnimationException;
import dev.ember2d.animation.AnimationLibrary;
import dev.ember2d.animation.AsmLibrary;
import dev.ember2d.animation.ClipSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Checks animation files with the runtime's own parsers (F-058): a fresh {@link AnimationLibrary} and {@link AsmLibrary}
 * over {@link AnimationAssets}, so the problems are exactly the messages the game would log for the same JSON. Each
 * problem is paired with the field path it names ({@code clips.run.frames}, {@code transitions[1].when}), so the tab
 * can show it beside that field.
 */
public final class AnimationValidator {

    /** One runtime message and the field path it names (empty for the whole file). */
    public record Problem(String path, String message) {
    }

    private final AnimationAssets assets;

    public AnimationValidator(AnimationAssets assets) {
        this.assets = Objects.requireNonNull(assets, "assets");
    }

    /** The clip set's problems; empty when the game accepts it. */
    public List<Problem> clips(String clipSetId) {
        try {
            new AnimationLibrary(assets).clipSet(clipSetId);
            return List.of();
        } catch (AnimationException e) {
            return problems(clipSetId, e.problems());
        } catch (RuntimeException e) {
            return List.of(new Problem("", String.valueOf(e.getMessage())));
        }
    }

    /** The state machine's problems (its clip set's included); empty when the game accepts it. */
    public List<Problem> asm(String asmId) {
        try {
            new AsmLibrary(assets, new AnimationLibrary(assets)).definition(asmId);
            return List.of();
        } catch (AnimationException e) {
            return problems(asmId, e.problems());
        } catch (RuntimeException e) {
            return List.of(new Problem("", String.valueOf(e.getMessage())));
        }
    }

    /** The clip set as the game builds it (for the preview's frame strip), or null when it is invalid. */
    public ClipSet clipSet(String clipSetId) {
        try {
            return new AnimationLibrary(assets).clipSet(clipSetId);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private List<Problem> problems(String id, List<String> messages) {
        String prefix = assets.path(id) + ": ";
        List<Problem> out = new ArrayList<>();
        for (String m : messages) {
            out.add(new Problem(pathOf(m, prefix), m));
        }
        return out;
    }

    /** {@code "anim/a.clips.json: clips.run.frames: must be..."} → {@code "clips.run.frames"}. */
    static String pathOf(String message, String prefix) {
        if (!message.startsWith(prefix)) {
            return "";
        }
        String rest = message.substring(prefix.length());
        int colon = rest.indexOf(": ");
        if (colon < 0) {
            return "";
        }
        String path = rest.substring(0, colon);
        return path.contains(" ") ? "" : path;
    }

    /** Whether a problem path is about this field or something inside it ({@code clips.run} covers its fields). */
    public static boolean covers(String problemPath, String fieldPath) {
        return problemPath.equals(fieldPath) || problemPath.startsWith(fieldPath + ".")
                || problemPath.startsWith(fieldPath + "[");
    }
}
