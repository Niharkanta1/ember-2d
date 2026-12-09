package dev.ember2d.editor.play;

/**
 * One line of {@code adb devices -l} (F-071).
 *
 * @param serial the adb serial ({@code emulator-5554}, a USB serial, or {@code host:port} over Wi-Fi)
 * @param state {@code device}, {@code unauthorized}, {@code offline}, ...
 * @param model the model from {@code model:} with underscores as spaces, or null
 * @param emulator whether it is an emulator
 * @param avd the emulator's AVD name ({@code adb emu avd name}), or null
 */
public record AndroidDevice(String serial, String state, String model, boolean emulator, String avd) {

    /** Ready to install on: state {@code device}. */
    public boolean usable() {
        return "device".equals(state);
    }

    /** Why it cannot be used, or null. */
    public String reason() {
        return switch (state) {
            case "device" -> null;
            case "unauthorized" -> "unauthorized: accept the USB debugging prompt on the phone";
            case "offline" -> "offline: reconnect it, or restart adb";
            case "no permissions" -> "no permissions: check the USB rules for adb";
            default -> state;
        };
    }

    /** The menu label: "RMX3461 (f69c3330)", "ember-api23 (emulator-5554)". */
    public String label() {
        String name = avd != null ? avd : model != null ? model : serial;
        String label = name.equals(serial) ? serial : name + " (" + serial + ")";
        return usable() ? label : label + " - " + reason();
    }

    public AndroidDevice withAvd(String name) {
        return new AndroidDevice(serial, state, model, emulator, name);
    }
}
