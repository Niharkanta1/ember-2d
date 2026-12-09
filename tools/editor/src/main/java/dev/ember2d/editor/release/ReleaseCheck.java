package dev.ember2d.editor.release;

/** One pre-flight line (F-066): FAIL keeps the Build button off, WARN does not. */
public record ReleaseCheck(String name, Status status, String message, String fixHint) {

    public enum Status { PASS, WARN, FAIL }

    static ReleaseCheck pass(String name, String message) {
        return new ReleaseCheck(name, Status.PASS, message, null);
    }

    static ReleaseCheck warn(String name, String message, String fixHint) {
        return new ReleaseCheck(name, Status.WARN, message, fixHint);
    }

    static ReleaseCheck fail(String name, String message, String fixHint) {
        return new ReleaseCheck(name, Status.FAIL, message, fixHint);
    }
}
