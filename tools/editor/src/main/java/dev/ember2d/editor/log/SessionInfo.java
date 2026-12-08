package dev.ember2d.editor.log;

/** What the log's header says about this session (F-069). */
public record SessionInfo(String editorVersion, String java, String os, String screen, String gl) {

    /** Java and OS from system properties; screen and GL filled in once the window exists. */
    public static SessionInfo fromSystem(String editorVersion) {
        return new SessionInfo(editorVersion,
                System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")",
                System.getProperty("os.name") + " " + System.getProperty("os.version") + " "
                        + System.getProperty("os.arch"), "?", "?");
    }
}
