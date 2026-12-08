package dev.ember2d.editor.material;

/** One shader compile message (F-059); {@code line} is 0 when the driver gave none. */
public record ShaderError(String file, int line, String message) {

    @Override
    public String toString() {
        return line > 0 ? file + ":" + line + ": " + message : file + ": " + message;
    }
}
