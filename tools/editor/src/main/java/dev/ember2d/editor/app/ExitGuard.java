package dev.ember2d.editor.app;

/**
 * Decides whether the editor may close. Holds no UI state beyond whether a save/discard/cancel
 * confirmation is in progress (F-044).
 */
final class ExitGuard {

    enum Decision {
        ALLOW,
        CONFIRM
    }

    private boolean confirming;
    private boolean exitApproved;

    Decision requestExit(boolean sceneDirty) {
        if (exitApproved) {
            return Decision.ALLOW;
        }
        if (confirming) {
            return Decision.CONFIRM;
        }
        if (!sceneDirty) {
            exitApproved = true;
            return Decision.ALLOW;
        }
        confirming = true;
        return Decision.CONFIRM;
    }

    boolean isConfirming() {
        return confirming;
    }

    void cancel() {
        confirming = false;
    }

    void discardConfirmed() {
        requireConfirming();
        confirming = false;
        exitApproved = true;
    }

    void saveSucceeded() {
        requireConfirming();
        confirming = false;
        exitApproved = true;
    }

    void saveFailed() {
        confirming = false;
        exitApproved = false;
    }

    boolean exitApproved() {
        return exitApproved;
    }

    private void requireConfirming() {
        if (!confirming) {
            throw new IllegalStateException("No exit confirmation is in progress.");
        }
    }
}
