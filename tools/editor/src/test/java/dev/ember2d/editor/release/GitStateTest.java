package dev.ember2d.editor.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The commit recorded with a release (F-066). */
class GitStateTest {

    @Test
    void thisRepositoryHasACommitAndAFolderWithoutGitIsUnknown(@TempDir Path temp) {
        GitState here = GitState.read(Path.of("../..").toAbsolutePath().normalize());
        assertThat(here.commit()).matches("[0-9a-f]{7,}");
        assertThat(GitState.read(temp)).isEqualTo(GitState.UNKNOWN);
        assertThat(GitState.UNKNOWN.describe()).isEqualTo("unknown");
        assertThat(new GitState("abc1234", true).describe()).isEqualTo("abc1234 (uncommitted changes)");
    }
}
