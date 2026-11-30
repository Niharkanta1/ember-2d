package dev.ember2d.demo.stress;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Results as CSV lines (saved, logged) and as a Markdown table (copied) (F-037). */
class ResultsTest {

    static Results.Line line(String options, String device) {
        return new Results.Line("2026-11-30 15:00", "swarm", options, 41250, "sprites", 61.2f, 16.31f, 19.5f, 21.04f,
                6, 212.5f, "1.0 dev", device);
    }

    @Test
    void aLineSurvivesCsvWithCommasInQuotedFields() {
        Results.Line l = line("Y-sort+5 textures", "NVIDIA GeForce RTX 4070/PCIe/SSE2; GL 4.6, core; 8 cores");
        Results.Line back = Results.Line.parse(l.csv());
        assertThat(back).isEqualTo(l);
    }

    @Test
    void theCsvHasOneColumnPerHeaderField() {
        String csv = line("-", "gpu").csv();
        assertThat(csv.split(",", -1)).hasSize(Results.CSV_HEADER.split(",").length);
        assertThat(csv).startsWith("2026-11-30 15:00,swarm,\"-\",41250,sprites,61.2,16.31,19.50,21.04,6,212.5,1.0 dev,");
    }

    @Test
    void markdownIsATableWithAHeader() {
        String md = Results.markdown(List.of(line("-", "gpu"), line("raw libGDX", "gpu")));
        String[] rows = md.split("\n");
        assertThat(rows).hasSize(4);
        assertThat(rows[0]).startsWith("| Scene |");
        assertThat(rows[1]).startsWith("|---|");
        assertThat(rows[2]).contains("41,250 sprites").contains("16.31");
        assertThat(rows[3]).contains("raw libGDX");
    }
}
