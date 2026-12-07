package dev.ember2d.editor.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ExitGuardTest {

    @Test
    void cleanSceneExitsWithoutConfirmation() {
        ExitGuard guard = new ExitGuard();

        assertThat(guard.requestExit(false)).isEqualTo(ExitGuard.Decision.ALLOW);
        assertThat(guard.exitApproved()).isTrue();
        assertThat(guard.isConfirming()).isFalse();
    }

    @Test
    void dirtySceneRequiresConfirmation() {
        ExitGuard guard = new ExitGuard();

        assertThat(guard.requestExit(true)).isEqualTo(ExitGuard.Decision.CONFIRM);
        assertThat(guard.isConfirming()).isTrue();
        assertThat(guard.exitApproved()).isFalse();
    }

    @Test
    void cancelKeepsEditorOpenAndAsksAgainNextTime() {
        ExitGuard guard = new ExitGuard();
        guard.requestExit(true);

        guard.cancel();

        assertThat(guard.isConfirming()).isFalse();
        assertThat(guard.exitApproved()).isFalse();
        assertThat(guard.requestExit(true)).isEqualTo(ExitGuard.Decision.CONFIRM);
    }

    @Test
    void discardApprovesExit() {
        ExitGuard guard = new ExitGuard();
        guard.requestExit(true);

        guard.discardConfirmed();

        assertThat(guard.exitApproved()).isTrue();
        assertThat(guard.requestExit(true)).isEqualTo(ExitGuard.Decision.ALLOW);
    }

    @Test
    void successfulSaveApprovesExit() {
        ExitGuard guard = new ExitGuard();
        guard.requestExit(true);

        guard.saveSucceeded();

        assertThat(guard.exitApproved()).isTrue();
        assertThat(guard.isConfirming()).isFalse();
    }

    @Test
    void failedSaveKeepsEditorOpen() {
        ExitGuard guard = new ExitGuard();
        guard.requestExit(true);

        guard.saveFailed();

        assertThat(guard.exitApproved()).isFalse();
        assertThat(guard.isConfirming()).isFalse();
        assertThat(guard.requestExit(true)).isEqualTo(ExitGuard.Decision.CONFIRM);
    }

    @Test
    void repeatedCloseRequestsWhileConfirmingDoNotApproveOrStack() {
        ExitGuard guard = new ExitGuard();
        guard.requestExit(true);

        assertThat(guard.requestExit(true)).isEqualTo(ExitGuard.Decision.CONFIRM);
        assertThat(guard.requestExit(false)).isEqualTo(ExitGuard.Decision.CONFIRM);
        guard.cancel();

        assertThat(guard.isConfirming()).isFalse();
        assertThat(guard.exitApproved()).isFalse();
    }

    @Test
    void approvingWithoutConfirmationIsRejected() {
        ExitGuard guard = new ExitGuard();

        assertThatThrownBy(guard::discardConfirmed).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(guard::saveSucceeded).isInstanceOf(IllegalStateException.class);
        assertThat(guard.exitApproved()).isFalse();
    }
}
