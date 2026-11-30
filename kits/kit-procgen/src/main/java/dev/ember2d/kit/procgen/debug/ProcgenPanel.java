package dev.ember2d.kit.procgen.debug;

import dev.ember2d.core.PublicApi;
import dev.ember2d.debug.DebugPanel;
import dev.ember2d.debug.DebugPanelUi;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.build.Checksum;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The dev tools' Level panel (F-040): the shown level's pipeline, seed, attempts, checksum and each step's time,
 * with buttons to generate again with the same seed or a new one (the game decides what that means).
 */
@PublicApi
public final class ProcgenPanel implements DebugPanel {

    private final Supplier<GeneratedLevel> level;
    private final Runnable regenerate;
    private final Runnable newSeed;
    private final StringBuilder line = new StringBuilder();

    public ProcgenPanel(Supplier<GeneratedLevel> level, Runnable regenerate, Runnable newSeed) {
        this.level = Objects.requireNonNull(level, "level");
        this.regenerate = Objects.requireNonNull(regenerate, "regenerate");
        this.newSeed = Objects.requireNonNull(newSeed, "newSeed");
    }

    @Override
    public String title() {
        return "Level";
    }

    @Override
    public void build(DebugPanelUi ui) {
        GeneratedLevel l = level.get();
        if (l == null) {
            ui.text("No level yet");
        } else {
            ui.text(l.pipeline() + "  seed " + seedText(l.seed()));
            ui.text("attempts " + l.attempts() + "  checksum " + Checksum.hex(l.checksum()));
            long total = 0;
            for (int i = 0; i < l.stepCount(); i++) {
                total += l.stepNanos(i);
                line.setLength(0);
                line.append(l.stepName(i)).append(": ").append(Math.round(l.stepNanos(i) / 10_000.0) / 100.0)
                        .append(" ms");
                ui.text(line);
            }
            ui.text("total " + Math.round(total / 10_000.0) / 100.0 + " ms (the successful attempt)");
        }
        if (ui.button("Regenerate")) {
            regenerate.run();
        }
        ui.sameLine();
        if (ui.button("New seed")) {
            newSeed.run();
        }
    }

    /** A seed as players share it: the low 32 bits as XXXX-XXXX. */
    public static String seedText(long seed) {
        String hex = String.format(java.util.Locale.ROOT, "%08X", seed & 0xFFFFFFFFL);
        return hex.substring(0, 4) + "-" + hex.substring(4);
    }
}
