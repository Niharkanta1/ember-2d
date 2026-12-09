package dev.ember2d.editor.audio;

/** One finding about a sound or music asset (F-064); info findings stay in the panel. */
public record AudioCheck(Severity severity, String id, String text) {

    public enum Severity { ERROR, WARNING, INFO }

    /** "sfx.boom: Large sound effect ...". */
    public String message() {
        return id + ": " + text;
    }
}
