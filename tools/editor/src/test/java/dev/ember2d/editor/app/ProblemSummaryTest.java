package dev.ember2d.editor.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProblemSummaryTest {

    @Test
    void keepsOrderAndSkipsNullOrBlankMessages() {
        ProblemSummary summary = ProblemSummary.collect(
                Arrays.asList("Workspace error", null, "  ", "Scene error"));

        assertThat(summary.messages()).containsExactly("Workspace error", "Scene error");
        assertThat(summary.count()).isEqualTo(2);
    }

    @Test
    void emptyCandidatesHaveNoProblems() {
        assertThat(ProblemSummary.collect(List.of()).count()).isZero();
    }

    @Test
    void messagesAreImmutable() {
        ProblemSummary summary = ProblemSummary.collect(List.of("One"));

        assertThat(summary.messages()).isUnmodifiable();
    }
}
