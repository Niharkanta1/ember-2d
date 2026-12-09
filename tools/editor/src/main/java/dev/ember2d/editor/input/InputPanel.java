package dev.ember2d.editor.input;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.Log;
import dev.ember2d.editor.ui.Icons;
import dev.ember2d.editor.ui.Theme;
import dev.ember2d.input.InputBindings;
import dev.ember2d.input.TouchControlsConfig;
import dev.ember2d.input.TouchControlsPlacement;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiFocusedFlags;
import imgui.flag.ImGuiPopupFlags;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/**
 * The Input tab (F-063): one game's {@code input.json}. The left side lists contexts, their actions and axes and each
 * one's bindings, added from a list of every input name or by Listen (press a key or mouse button); the right side
 * edits the touch thresholds and touch controls and previews the controls on a phone or tablet profile, where they can
 * be dragged. Checks: the runtime's own problems (save is blocked while there are any), bindings used twice in one
 * context, and controls that do not fit a profile. Undo, redo and save work as in the other tabs; built-in demos can
 * be edited but never saved. The file is polled every half second and read again when the tab has no edits.
 */
public final class InputPanel implements Disposable {

    /** What the tab needs from the editor. */
    public interface Host {
        /** The file was saved. */
        void saved(Path file);
    }

    private static final Log LOG = Log.get("editor.input");
    static final float POLL_SECONDS = 0.5f;
    private static final String NAME_POPUP = "Name###inputName";
    private static final String PICK_POPUP = "Add binding###inputPick";
    private static final String LISTEN_POPUP = "Listen###inputListen";
    private static final String[] STICKS = {"None", "Joystick", "D-pad"};

    /** What a binding list belongs to: an action ({@code direction} null) or one direction of an axis. */
    record Target(String context, String name, String direction) {

        String label() {
            return direction == null ? name : name + " " + direction;
        }
    }

    /** What the name dialog does. */
    private enum NameMode { ADD_CONTEXT, RENAME_CONTEXT, ADD_ACTION, RENAME_ACTION, ADD_AXIS, RENAME_AXIS }

    /** A check shown in the tab; {@code info} ones are not sent to the Problems panel. */
    record Check(String text, boolean info) {
    }

    private final Path file;
    private final String gameName;
    private final String demoReason;
    private InputHistory history;
    private InputDocument doc;
    private String loadError;
    private String status;
    private boolean focused;
    private float pollTimer;
    private long fileStamp = -1;
    private List<Check> checks = List.of();
    private Set<String> conflicted = Set.of();
    private boolean loadable;   // the runtime accepts the file
    private TouchControlsConfig touchConfig;
    // dialogs
    private NameMode nameMode;
    private boolean nameRequested;
    private String nameContext;
    private String nameOld;
    private final ImString nameBuf = new ImString(64);
    private final ImBoolean axis2D = new ImBoolean(true);
    private Target pickTarget;
    private boolean pickRequested;
    private final ImString filter = new ImString(32);
    private Target listenTarget;
    private boolean listenRequested;
    private int listenFrames;
    // touch preview
    private final ImInt profile = new ImInt(0);
    private int dragControl = -1;   // index in the placed list
    private String dragLabel;

    private InputPanel(Path file, String gameName, String demoReason) {
        this.file = file.toAbsolutePath().normalize();
        this.gameName = gameName;
        this.demoReason = demoReason;
    }

    /**
     * Opens a game's input file. {@code demoReason} (a built-in demo) lets it be edited but never saved; a file that
     * is not a JSON object opens with the parser's message and nothing to edit.
     */
    public static InputPanel open(Path file, String gameName, String demoReason) {
        InputPanel panel = new InputPanel(file, gameName, demoReason);
        panel.load();
        return panel;
    }

    private void load() {
        try {
            doc = InputDocument.load(file);
            String text = doc.toJson();
            if (history == null) {
                history = new InputHistory(text);
            } else {
                history.reset(text);
            }
            loadError = null;
            fileStamp = modified(file);
            refreshChecks();
        } catch (IOException | RuntimeException e) {
            loadError = e.getMessage();
            doc = null;
            history = null;
            checks = List.of();
            LOG.warn("Input bindings " + file + " could not be read: " + loadError);
        }
    }

    // ---- state ----

    public Path file() {
        return file;
    }

    public String title() {
        return gameName;
    }

    public boolean dirty() {
        return demoReason == null && edited();
    }

    public boolean edited() {
        return history != null && history.dirty();
    }

    public String saveBlockedReason() {
        return demoReason;
    }

    public boolean readOnly() {
        return loadError != null;
    }

    public boolean focused() {
        return focused;
    }

    /** Whether Listen is waiting for a key or mouse button; the editor's shortcuts are off meanwhile. */
    public boolean listening() {
        return listenTarget != null;
    }

    /** The document being edited, or null when the file cannot be read. */
    public InputDocument document() {
        return doc;
    }

    /** The touch preview's profile, an index into {@link TouchProfile#ALL}. */
    public void setProfile(int index) {
        profile.set(Math.max(0, Math.min(index, TouchProfile.ALL.size() - 1)));
    }

    public boolean canUndo() {
        return history != null && history.canUndo();
    }

    public boolean canRedo() {
        return history != null && history.canRedo();
    }

    public String undoLabel() {
        return history == null ? null : history.undoLabel();
    }

    public String redoLabel() {
        return history == null ? null : history.redoLabel();
    }

    public void undo() {
        if (history != null) {
            history.undo();
            restore();
        }
    }

    public void redo() {
        if (history != null) {
            history.redo();
            restore();
        }
    }

    private void restore() {
        try {
            doc = InputDocument.parse(history.current(), file.getFileName().toString());
            refreshChecks();
        } catch (IOException e) {
            LOG.warn("Undo could not read the input text: " + e.getMessage(), e);
        }
    }

    /** An edit that is one undo step at once. */
    private void record(InputDocument next, String label) {
        doc = next;
        history.record(doc.toJson(), label);
        refreshChecks();
    }

    /** An edit shown now; {@link #commit} makes it one undo step (drags and number fields). */
    private void change(InputDocument next) {
        doc = next;
        history.change(doc.toJson());
        refreshChecks();
    }

    private void commit(String label) {
        history.commit(label);
    }

    // ---- checks ----

    /** The checks for a document: runtime problems, conflicts, touch fit per profile, then empty actions (info). */
    static List<Check> checks(InputDocument d) {
        List<Check> out = new ArrayList<>();
        for (String p : d.runtimeProblems()) {
            out.add(new Check(p, false));
        }
        for (InputDocument.Conflict c : d.conflicts()) {
            out.add(new Check(c.message(), false));
        }
        if (out.isEmpty()) {
            for (String p : TouchFit.problems(d.touchConfig())) {
                out.add(new Check(p, false));
            }
        }
        for (String c : d.contexts()) {
            for (String a : d.actions(c)) {
                if (d.bindings(c, a).isEmpty()) {
                    out.add(new Check("Action " + a + " in " + c + " has no bindings yet", true));
                }
            }
        }
        return out;
    }

    private void refreshChecks() {
        checks = checks(doc);
        loadable = doc.runtimeProblems().isEmpty();
        touchConfig = loadable ? doc.touchConfig() : null;
        Set<String> marks = new java.util.HashSet<>();
        for (InputDocument.Conflict c : doc.conflicts()) {
            marks.add(c.context() + "\n" + c.binding());
        }
        conflicted = marks;
    }

    /** Problems for the Problems panel while the tab is open (info checks are left out). */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        if (loadError != null) {
            out.add("Input bindings (" + gameName + "): " + loadError);
            return out;
        }
        for (Check c : checks) {
            if (!c.info()) {
                out.add("Input bindings (" + gameName + "): " + c.text());
            }
        }
        return out;
    }

    // ---- saving ----

    /** Saves the file; returns null on success, otherwise the problem. Blocked while the runtime rejects the file. */
    public String save(Host host) {
        if (readOnly()) {
            return "The input file could not be read; it is not saved";
        }
        if (demoReason != null) {
            return demoReason;
        }
        List<String> problems = doc.runtimeProblems();
        if (!problems.isEmpty()) {
            status = "Not saved: the game would not load this file (" + problems.get(0) + ")";
            return status;
        }
        try {
            history.commit(null);
            doc.save(file);
            history.markSaved();
            fileStamp = modified(file);
            status = "Saved " + file.getFileName();
            LOG.info("Saved input bindings " + file);
            if (host != null) {
                host.saved(file);
            }
            return null;
        } catch (IOException | RuntimeException e) {
            status = "Not saved: " + e.getMessage();
            LOG.warn("Input bindings " + file + ": " + status, e);
            return status;
        }
    }

    public void requestSave(Host host) {
        if (dirty()) {
            save(host);
        }
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException | RuntimeException e) {
            return -1L;
        }
    }

    private void poll(float delta) {
        pollTimer += delta;
        if (pollTimer < POLL_SECONDS) {
            return;
        }
        pollTimer = 0f;
        long stamp = modified(file);
        if (stamp != fileStamp && (history == null || !history.dirty())) {
            LOG.info("Input bindings changed on disk, reading them again: " + file);
            load();
        }
    }

    @Override
    public void dispose() {
        listenTarget = null;
    }

    // ---- drawing ----

    public void draw(Host host) {
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        poll(Gdx.graphics == null ? 0f : Gdx.graphics.getDeltaTime());
        if (loadError != null) {
            Theme.error("This input file could not be read: " + loadError);
            ImGui.textDisabled("Fix the file (or open it in a text editor) and it is read again.");
            return;
        }
        drawToolbar(host);
        if (ImGui.beginTable("##input", 2, ImGuiTableFlags.Resizable | ImGuiTableFlags.BordersInnerV)) {
            ImGui.tableSetupColumn("Bindings", ImGuiTableColumnFlags.WidthStretch, 1f);
            ImGui.tableSetupColumn("Touch", ImGuiTableColumnFlags.WidthStretch, 1f);
            ImGui.tableNextColumn();
            if (ImGui.beginChild("##inputBindings", 0f, 0f, false)) {
                drawContexts();
                ImGui.separator();
                drawChecks();
            }
            ImGui.endChild();
            ImGui.tableNextColumn();
            drawPreview();
            ImGui.separator();
            if (ImGui.beginChild("##inputTouch", 0f, 0f, false)) {
                drawTouchControls();
                ImGui.separator();
                drawTouchThresholds();
            }
            ImGui.endChild();
            ImGui.endTable();
        }
        drawNameDialog();
        drawPickPopup();
        drawListenPopup();
    }

    private void drawToolbar(Host host) {
        ImGui.textDisabled(file.getFileName() + "   " + doc.contexts().size() + " contexts, "
                + doc.allActions().size() + " actions, " + doc.allAxes(false).size() + " axes");
        ImGui.sameLine();
        if (demoReason != null) {
            Theme.warning(demoReason);
        } else {
            boolean blocked = !loadable;
            ImGui.beginDisabled(!dirty() || blocked);
            if (ImGui.smallButton(Icons.label(Icons.SAVE, "Save"))) {
                save(host);
            }
            ImGui.endDisabled();
            if (blocked) {
                ImGui.setItemTooltip("The game would not load this file; fix the problems listed under Checks");
            }
            if (status != null) {
                ImGui.sameLine();
                ImGui.textDisabled(status);
            }
        }
    }

    // ---- contexts, actions, axes ----

    private void drawContexts() {
        if (ImGui.smallButton(Icons.label(Icons.ADD, "Context"))) {
            openName(NameMode.ADD_CONTEXT, null, null);
        }
        ImGui.setItemTooltip("A set of actions and axes that a scene turns on and off (for example ui, vehicle)");
        for (String context : doc.contexts()) {
            ImGui.pushID("ctx:" + context);
            boolean open = ImGui.collapsingHeader(context, ImGuiTreeNodeFlags.DefaultOpen);
            if (ImGui.beginPopupContextItem("##ctxMenu")) {
                boolean fixed = "gameplay".equals(context);
                if (ImGui.menuItem("Rename...", "", false, !fixed)) {
                    openName(NameMode.RENAME_CONTEXT, context, context);
                }
                if (ImGui.menuItem("Remove", "", false, !fixed)) {
                    record(doc.withoutContext(context), "Remove context " + context);
                }
                if (fixed) {
                    ImGui.textDisabled("gameplay is always there");
                }
                ImGui.endPopup();
            }
            if (open) {
                drawActions(context);
                drawAxes(context);
            }
            ImGui.popID();
        }
    }

    private void drawActions(String context) {
        ImGui.textDisabled("Actions");
        ImGui.sameLine();
        if (ImGui.smallButton(Icons.ADD + "##addAction")) {
            openName(NameMode.ADD_ACTION, context, null);
        }
        ImGui.setItemTooltip("Add an action (a button press: jump, fire, pause)");
        if (!ImGui.beginTable("##actions", 2, ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingFixedFit)) {
            return;
        }
        ImGui.tableSetupColumn("name", ImGuiTableColumnFlags.WidthFixed, ImGui.getFontSize() * 8f);
        ImGui.tableSetupColumn("bindings", ImGuiTableColumnFlags.WidthStretch);
        for (String action : doc.actions(context)) {
            ImGui.pushID("a:" + action);
            ImGui.tableNextRow();
            ImGui.tableNextColumn();
            ImGui.alignTextToFramePadding();
            ImGui.selectable(action, false);
            if (ImGui.beginPopupContextItem("##actionMenu")) {
                if (ImGui.menuItem("Rename...")) {
                    openName(NameMode.RENAME_ACTION, context, action);
                }
                if (ImGui.beginMenu("Move to context", doc.contexts().size() > 1)) {
                    for (String other : doc.contexts()) {
                        if (!other.equals(context) && ImGui.menuItem(other)) {
                            record(doc.withActionMoved(context, action, other), "Move " + action + " to " + other);
                        }
                    }
                    ImGui.endMenu();
                }
                if (ImGui.menuItem("Remove")) {
                    record(doc.withoutAction(context, action), "Remove action " + action);
                }
                ImGui.endPopup();
            }
            ImGui.tableNextColumn();
            drawBindings(new Target(context, action, null));
            ImGui.popID();
        }
        ImGui.endTable();
    }

    private void drawAxes(String context) {
        ImGui.textDisabled("Axes");
        ImGui.sameLine();
        if (ImGui.smallButton(Icons.ADD + "##addAxis")) {
            openName(NameMode.ADD_AXIS, context, null);
        }
        ImGui.setItemTooltip("Add an axis (1D: negative/positive; 2D: left/right/up/down, for moving and aiming)");
        for (String axis : doc.axes(context)) {
            ImGui.pushID("x:" + axis);
            boolean twoD = doc.axis2D(context, axis);
            boolean open = ImGui.treeNodeEx(axis + (twoD ? "  (2D)" : "  (1D)"), ImGuiTreeNodeFlags.DefaultOpen
                    | ImGuiTreeNodeFlags.SpanAvailWidth);
            if (ImGui.beginPopupContextItem("##axisMenu")) {
                if (ImGui.menuItem("Rename...")) {
                    openName(NameMode.RENAME_AXIS, context, axis);
                }
                if (ImGui.menuItem("Remove")) {
                    record(doc.withoutAxis(context, axis), "Remove axis " + axis);
                }
                ImGui.endPopup();
            }
            if (open) {
                if (twoD) {
                    Boolean normalize = doc.normalize(context, axis);
                    ImBoolean on = new ImBoolean(normalize == null || normalize);
                    if (ImGui.checkbox("Normalize diagonals", on)) {
                        record(doc.withNormalize(context, axis, on.get() ? null : Boolean.FALSE),
                                "Normalize " + axis);
                    }
                    ImGui.setItemTooltip("On (the default): moving diagonally is as fast as moving straight");
                }
                if (ImGui.beginTable("##dirs", 2, ImGuiTableFlags.SizingFixedFit)) {
                    ImGui.tableSetupColumn("dir", ImGuiTableColumnFlags.WidthFixed, ImGui.getFontSize() * 5f);
                    ImGui.tableSetupColumn("bindings", ImGuiTableColumnFlags.WidthStretch);
                    for (String d : doc.directions(context, axis)) {
                        ImGui.pushID(d);
                        ImGui.tableNextRow();
                        ImGui.tableNextColumn();
                        ImGui.alignTextToFramePadding();
                        ImGui.textDisabled(d);
                        ImGui.tableNextColumn();
                        drawBindings(new Target(context, axis, d));
                        ImGui.popID();
                    }
                    ImGui.endTable();
                }
                ImGui.treePop();
            }
            ImGui.popID();
        }
    }

    private List<String> bindingsOf(Target t) {
        return t.direction() == null ? doc.bindings(t.context(), t.name())
                : doc.axisBindings(t.context(), t.name(), t.direction());
    }

    private InputDocument withBindings(Target t, List<String> bindings) {
        return t.direction() == null ? doc.withBindings(t.context(), t.name(), bindings)
                : doc.withAxisBindings(t.context(), t.name(), t.direction(), bindings);
    }

    /** One small button per binding (click for move and remove), then + to add one. */
    private void drawBindings(Target t) {
        List<String> bindings = bindingsOf(t);
        for (int i = 0; i < bindings.size(); i++) {
            String b = bindings.get(i);
            boolean conflict = conflicted.contains(t.context() + "\n" + b);
            if (conflict) {
                Theme.pushText(Theme.palette().warning());
            }
            ImGui.smallButton(b + "##b" + i);
            if (conflict) {
                ImGui.popStyleColor();
                ImGui.setItemTooltip(b + " is also bound to something else in " + t.context());
            }
            if (ImGui.beginPopupContextItem("##bMenu" + i, ImGuiPopupFlags.MouseButtonLeft)) {
                if (ImGui.menuItem("Move left", "", false, i > 0)) {
                    record(withBindings(t, swapped(bindings, i, i - 1)), "Move " + b);
                }
                if (ImGui.menuItem("Move right", "", false, i < bindings.size() - 1)) {
                    record(withBindings(t, swapped(bindings, i, i + 1)), "Move " + b);
                }
                if (ImGui.menuItem("Remove")) {
                    List<String> rest = new ArrayList<>(bindings);
                    rest.remove(i);
                    record(withBindings(t, rest), "Remove " + b + " from " + t.label());
                }
                ImGui.endPopup();
            }
            ImGui.sameLine();
        }
        if (ImGui.smallButton(Icons.ADD + "##addBinding")) {
            pickTarget = t;
            pickRequested = true;
            filter.set("");
        }
        ImGui.setItemTooltip("Add a binding: pick a key, mouse, pad or touch input, or press one with Listen");
    }

    static List<String> swapped(List<String> list, int a, int b) {
        List<String> out = new ArrayList<>(list);
        String t = out.get(a);
        out.set(a, out.get(b));
        out.set(b, t);
        return out;
    }

    private void addBinding(Target t, String binding) {
        List<String> bindings = new ArrayList<>(bindingsOf(t));
        if (!bindings.contains(binding)) {
            bindings.add(binding);
            record(withBindings(t, bindings), "Add " + binding + " to " + t.label());
        }
    }

    private void drawPickPopup() {
        if (pickRequested) {
            ImGui.openPopup(PICK_POPUP);
            pickRequested = false;
        }
        if (!ImGui.beginPopup(PICK_POPUP)) {
            return;
        }
        Target t = pickTarget;
        if (t == null) {
            ImGui.closeCurrentPopup();
            ImGui.endPopup();
            return;
        }
        ImGui.text("Add a binding to " + t.label());
        if (ImGui.button("Listen...")) {
            listenTarget = t;
            listenRequested = true;
            listenFrames = 0;
            ImGui.closeCurrentPopup();
        }
        ImGui.setItemTooltip("Press a key or mouse button to add it (pad and touch inputs are picked from the list)");
        ImGui.setNextItemWidth(ImGui.getFontSize() * 14f);
        if (ImGui.isWindowAppearing()) {
            ImGui.setKeyboardFocusHere();
        }
        ImGui.inputTextWithHint("##filter", "Search (SPACE, PAD_A, TAP...)", filter);
        String f = filter.get().trim().toUpperCase(Locale.ROOT);
        List<String> used = bindingsOf(t);
        if (ImGui.beginChild("##names", ImGui.getFontSize() * 14f, ImGui.getFontSize() * 16f, true)) {
            for (String name : InputBindings.inputNames()) {
                if (!f.isEmpty() && !name.contains(f)) {
                    continue;
                }
                boolean already = used.contains(name);
                ImGui.beginDisabled(already);
                if (ImGui.selectable(name)) {
                    addBinding(t, name);
                    ImGui.closeCurrentPopup();
                }
                ImGui.endDisabled();
            }
        }
        ImGui.endChild();
        ImGui.endPopup();
    }

    /** Listen: the next key or mouse button pressed (read from libGDX) becomes a binding; Esc cancels. */
    private void drawListenPopup() {
        if (listenRequested) {
            ImGui.openPopup(LISTEN_POPUP);
            listenRequested = false;
        }
        if (!ImGui.beginPopupModal(LISTEN_POPUP, ImGuiWindowFlags.AlwaysAutoResize)) {
            if (listenTarget != null && !ImGui.isPopupOpen(LISTEN_POPUP)) {
                listenTarget = null;
            }
            return;
        }
        Target t = listenTarget;
        ImGui.text("Press a key or mouse button for " + (t == null ? "?" : t.label()) + "...");
        ImGui.textDisabled("(Esc cancels; pad and touch inputs are picked from the list)");
        String heard = listenFrames++ < 2 ? null : heard();
        if (t == null || "ESCAPE".equals(heard)) {
            listenTarget = null;
            ImGui.closeCurrentPopup();
        } else if (heard != null) {
            listenTarget = null;
            addBinding(t, heard);
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    /** The name of the key or mouse button pressed this frame, or null. */
    static String heard() {
        if (Gdx.input == null) {
            return null;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.ANY_KEY)) {
            for (int k = 0; k <= Input.Keys.MAX_KEYCODE; k++) {
                if (k != Input.Keys.ANY_KEY && Gdx.input.isKeyJustPressed(k)) {
                    String name = InputBindings.keyName(k);
                    if (name != null) {
                        return name;
                    }
                }
            }
        }
        String[] mouse = {"MOUSE_LEFT", "MOUSE_RIGHT", "MOUSE_MIDDLE", "MOUSE_BACK", "MOUSE_FORWARD"};
        for (int b = 0; b < mouse.length; b++) {
            if (Gdx.input.isButtonJustPressed(b)) {
                return mouse[b];
            }
        }
        return null;
    }

    private void openName(NameMode mode, String context, String old) {
        nameMode = mode;
        nameContext = context;
        nameOld = old;
        nameBuf.set(old == null ? "" : old);
        nameRequested = true;
    }

    /** Why a name cannot be used, or null. Names are letters, digits and _; actions and axes are unique per file. */
    String nameProblem(NameMode mode, String name) {
        if (name.isEmpty()) {
            return "";
        }
        if (!name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            return "Use letters, digits and _ (not first)";
        }
        if (name.equals(nameOld)) {
            return null;
        }
        boolean context = mode == NameMode.ADD_CONTEXT || mode == NameMode.RENAME_CONTEXT;
        if (context ? doc.contexts().contains(name) : doc.nameUsed(name)) {
            return name + " is already used";
        }
        return null;
    }

    private void drawNameDialog() {
        if (nameRequested) {
            ImGui.openPopup(NAME_POPUP);
            nameRequested = false;
        }
        if (!ImGui.beginPopupModal(NAME_POPUP, ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        NameMode mode = nameMode;
        String what = switch (mode) {
            case ADD_CONTEXT -> "New context";
            case RENAME_CONTEXT -> "Rename context " + nameOld;
            case ADD_ACTION -> "New action in " + nameContext;
            case RENAME_ACTION -> "Rename action " + nameOld + " (touch buttons follow)";
            case ADD_AXIS -> "New axis in " + nameContext;
            case RENAME_AXIS -> "Rename axis " + nameOld + " (touch sticks follow)";
        };
        ImGui.text(what);
        ImGui.setNextItemWidth(ImGui.getFontSize() * 14f);
        if (ImGui.isWindowAppearing()) {
            ImGui.setKeyboardFocusHere();
        }
        boolean enter = ImGui.inputText("##name", nameBuf, imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue);
        if (mode == NameMode.ADD_AXIS) {
            ImGui.checkbox("2D (left/right/up/down)", axis2D);
        }
        String name = nameBuf.get().trim();
        String problem = nameProblem(mode, name);
        if (problem != null && !problem.isEmpty()) {
            Theme.warning(problem);
        }
        ImGui.beginDisabled(problem != null);
        if (ImGui.button("OK") || enter && problem == null) {
            apply(mode, name);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    private void apply(NameMode mode, String name) {
        switch (mode) {
            case ADD_CONTEXT -> record(doc.withContext(name), "Add context " + name);
            case RENAME_CONTEXT -> record(doc.withContextRenamed(nameOld, name), "Rename context " + nameOld);
            case ADD_ACTION -> record(doc.withAction(nameContext, name), "Add action " + name);
            case RENAME_ACTION -> record(doc.withActionRenamed(nameContext, nameOld, name), "Rename " + nameOld);
            case ADD_AXIS -> record(doc.withAxis(nameContext, name, axis2D.get()), "Add axis " + name);
            case RENAME_AXIS -> record(doc.withAxisRenamed(nameContext, nameOld, name), "Rename " + nameOld);
        }
    }

    private void drawChecks() {
        ImGui.text("Checks");
        if (checks.isEmpty()) {
            Theme.success(Icons.OK + " The game loads this file; no conflicts; touch controls fit every profile");
            return;
        }
        for (Check c : checks) {
            if (c.info()) {
                ImGui.textDisabled(Icons.INFO + " " + c.text());
            } else {
                Theme.warningWrapped(Icons.WARNING + " " + c.text());
            }
        }
    }

    // ---- touch ----

    private void drawTouchThresholds() {
        if (!ImGui.collapsingHeader("Touch gestures")) {
            return;
        }
        ImGui.textDisabled("Grey values are the defaults; set one to change it.");
        for (var e : InputDocument.TOUCH_DEFAULTS.entrySet()) {
            String field = e.getKey();
            Float value = doc.touch(field);
            boolean time = field.endsWith("Time");
            numberField(field, value, e.getValue(), 0f, time ? 5f : 500f, time ? 0.01f : 1f,
                    time ? "%.2f s" : "%.0f dp", v -> doc.withTouch(field, v), "Touch " + field);
        }
    }

    private void drawTouchControls() {
        ImBoolean on = new ImBoolean(doc.hasTouchControls());
        if (ImGui.checkbox("On-screen touch controls", on)) {
            record(doc.withTouchControls(on.get()), on.get() ? "Add touch controls" : "Remove touch controls");
        }
        ImGui.setItemTooltip("A joystick or D-pad, an aim stick and buttons drawn over the game on phones and tablets");
        if (!doc.hasTouchControls()) {
            return;
        }
        ImGui.indent();
        touchField("opacity", 0.35f, 0f, 1f, 0.01f, "%.2f", "opacity");
        String stickKind = doc.hasControl("joystick") ? "joystick" : doc.hasControl("dpad") ? "dpad" : null;
        ImInt stick = new ImInt(stickKind == null ? 0 : "joystick".equals(stickKind) ? 1 : 2);
        ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
        if (ImGui.combo("Stick", stick, STICKS)) {
            String kind = stick.get() == 0 ? null : stick.get() == 1 ? "joystick" : "dpad";
            record(doc.withStick(kind), "Stick " + STICKS[stick.get()]);
        }
        if (stickKind != null) {
            ImGui.pushID(stickKind);
            ImGui.indent();
            axisCombo(stickKind);
            if ("joystick".equals(stickKind)) {
                String mode = (String) doc.touchValue(stickKind, "mode");
                ImInt m = new ImInt("fixed".equals(mode) ? 1 : 0);
                ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
                if (ImGui.combo("mode", m, new String[] {"floating", "fixed"})) {
                    record(doc.withTouchValue(m.get() == 0 ? "floating" : "fixed", stickKind, "mode"),
                            "Joystick mode");
                }
                ImGui.setItemTooltip("floating: appears where the thumb lands in the left half; fixed: stays put");
            }
            touchField("x", 96f, 0f, 2000f, 1f, "%.0f dp", stickKind, "x");
            touchField("y", 96f, 0f, 2000f, 1f, "%.0f dp", stickKind, "y");
            touchField("radius", 56f, 1f, 400f, 1f, "%.0f dp", stickKind, "radius");
            if ("joystick".equals(stickKind)) {
                touchField("deadZone", 0.2f, 0f, 0.95f, 0.01f, "%.2f", stickKind, "deadZone");
            } else {
                Object diag = doc.touchValue("dpad", "diagonals");
                ImBoolean d = new ImBoolean(diag == null || Boolean.TRUE.equals(diag));
                if (ImGui.checkbox("diagonals", d)) {
                    record(doc.withTouchValue(d.get() ? null : Boolean.FALSE, "dpad", "diagonals"), "D-pad diagonals");
                }
            }
            ImGui.unindent();
            ImGui.popID();
        }
        ImBoolean aim = new ImBoolean(doc.hasControl("aimStick"));
        if (ImGui.checkbox("Aim stick", aim)) {
            record(doc.withAimStick(aim.get()), aim.get() ? "Add aim stick" : "Remove aim stick");
        }
        ImGui.setItemTooltip("A second stick on the right for aiming, which can fire an action when pushed far");
        if (aim.get()) {
            ImGui.pushID("aim");
            ImGui.indent();
            axisCombo("aimStick");
            touchField("x from right", 120f, 0f, 2000f, 1f, "%.0f dp", "aimStick", "x");
            touchField("y", 120f, 0f, 2000f, 1f, "%.0f dp", "aimStick", "y");
            touchField("radius", 56f, 1f, 400f, 1f, "%.0f dp", "aimStick", "radius");
            touchField("deadZone", 0.2f, 0f, 0.95f, 0.01f, "%.2f", "aimStick", "deadZone");
            actionCombo("fire", true, "aimStick", "fire");
            touchField("fireAt", 0.5f, 0f, 1f, 0.01f, "%.2f", "aimStick", "fireAt");
            ImGui.unindent();
            ImGui.popID();
        }
        ImGui.text("Buttons (" + doc.buttonCount() + " of " + TouchControlsConfig.MAX_BUTTONS + ")");
        ImGui.sameLine();
        ImGui.beginDisabled(doc.buttonCount() >= TouchControlsConfig.MAX_BUTTONS || doc.allActions().isEmpty());
        if (ImGui.smallButton(Icons.ADD + "##addButton")) {
            record(doc.withButtonAdded(), "Add touch button");
        }
        ImGui.endDisabled();
        for (int i = 0; i < doc.buttonCount(); i++) {
            ImGui.pushID("button" + i);
            ImGui.indent();
            boolean open = ImGui.treeNodeEx("Button " + (i + 1) + "  " + doc.touchValue("buttons", i, "action"),
                    ImGuiTreeNodeFlags.SpanAvailWidth);
            ImGui.sameLine();
            if (ImGui.smallButton(Icons.DELETE + "##remove")) {
                record(doc.withButtonRemoved(i), "Remove touch button");
                if (open) {
                    ImGui.treePop();
                }
                ImGui.unindent();
                ImGui.popID();
                break;
            }
            if (open) {
                actionCombo("action", false, "buttons", i, "action");
                Object label = doc.touchValue("buttons", i, "label");
                ImString text = new ImString(label instanceof String s ? s : "", 16);
                ImGui.setNextItemWidth(ImGui.getFontSize() * 6f);
                if (ImGui.inputText("label", text)) {
                    change(doc.withTouchValue(text.get(), "buttons", i, "label"));
                }
                if (ImGui.isItemDeactivatedAfterEdit()) {
                    commit("Button label");
                }
                touchField("x from right", 0f, 0f, 2000f, 1f, "%.0f dp", "buttons", i, "x");
                touchField("y (<0: from top)", 0f, -2000f, 2000f, 1f, "%.0f dp", "buttons", i, "y");
                touchField("radius", 40f, 1f, 400f, 1f, "%.0f dp", "buttons", i, "radius");
                ImGui.treePop();
            }
            ImGui.unindent();
            ImGui.popID();
        }
        ImGui.unindent();
    }

    private void axisCombo(String control) {
        String current = (String) doc.touchValue(control, "axis");
        ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
        if (ImGui.beginCombo("axis", current == null ? "" : current)) {
            for (String a : doc.allAxes(true)) {
                if (ImGui.selectable(a, a.equals(current))) {
                    record(doc.withTouchValue(a, control, "axis"), control + " axis");
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("A 2D axis (left/right/up/down) the stick drives");
    }

    private void actionCombo(String label, boolean optional, Object... path) {
        String current = (String) doc.touchValue(path);
        ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
        if (ImGui.beginCombo(label, current == null ? "(none)" : current)) {
            if (optional && ImGui.selectable("(none)", current == null)) {
                record(doc.withTouchValue(null, path), "Touch " + label);
            }
            for (String a : doc.allActions()) {
                if (ImGui.selectable(a, a.equals(current))) {
                    record(doc.withTouchValue(a, path), "Touch " + label);
                }
            }
            ImGui.endCombo();
        }
    }

    private void touchField(String label, float def, float min, float max, float speed, String format,
            Object... path) {
        Object v = doc.touchValue(path);
        numberField(label, v instanceof Float f ? f : null, def, min, max, speed, format,
                value -> doc.withTouchValue(value, path), "Touch " + label);
    }

    /** A drag field; a value the file does not set shows the default greyed, and the x button removes it. */
    private void numberField(String label, Float value, float def, float min, float max, float speed, String format,
            Function<Float, InputDocument> set, String undo) {
        ImGui.pushID(label);
        float[] v = {value == null ? def : value};
        if (value == null) {
            ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getStyle().getColor(ImGuiCol.TextDisabled));
        }
        ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
        if (ImGui.dragFloat(label, v, speed, min, max, format)) {
            change(set.apply(Math.max(min, Math.min(max, v[0]))));
        }
        boolean done = ImGui.isItemDeactivatedAfterEdit();
        if (value == null) {
            ImGui.popStyleColor();
            ImGui.setItemTooltip("Default " + def + " (not in the file)");
        }
        if (done) {
            commit(undo);
        }
        if (value != null) {
            ImGui.sameLine();
            if (ImGui.smallButton("x##reset")) {
                record(set.apply(null), undo + " default");
            }
            ImGui.setItemTooltip("Remove from the file (use the default)");
        }
        ImGui.popID();
    }

    // ---- preview ----

    private void drawPreview() {
        ImGui.text("Preview");
        ImGui.sameLine();
        ImGui.setNextItemWidth(ImGui.getFontSize() * 10f);
        String[] names = TouchProfile.ALL.stream().map(TouchProfile::name).toArray(String[]::new);
        ImGui.combo("##profile", profile, names);
        TouchProfile p = TouchProfile.ALL.get(profile.get());
        ImGui.sameLine();
        ImGui.textDisabled(p.width() + "x" + p.height() + ", " + p.density() + " px per dp");
        TouchControlsConfig config = touchConfig;
        if (!doc.hasTouchControls()) {
            ImGui.textDisabled("No touch controls.");
            return;
        }
        if (config == null) {
            ImGui.textDisabled("Fix the problems under Checks to see the controls.");
            return;
        }
        float availW = Math.max(50f, ImGui.getContentRegionAvailX());
        float availH = Math.max(80f, Math.min(ImGui.getFontSize() * 18f, ImGui.getContentRegionAvailY() * 0.5f));
        float s = Math.min(availW / p.width(), availH / p.height());
        float w = p.width() * s;
        float h = p.height() * s;
        ImVec2 o = ImGui.getCursorScreenPos();
        ImGui.invisibleButton("##touchCanvas", w, h);
        boolean hovered = ImGui.isItemHovered();
        boolean activated = ImGui.isItemActivated();
        boolean active = ImGui.isItemActive();
        boolean deactivated = ImGui.isItemDeactivated();
        List<TouchControlsPlacement.Placed> placed = TouchFit.place(config, p);
        ImDrawList draw = ImGui.getWindowDrawList();
        Theme.Palette pal = Theme.palette();
        draw.addRectFilled(o.x, o.y, o.x + w, o.y + h, Theme.u32(0x202830, 1f));
        // the safe area: the insets are shaded
        float l = p.insetLeft() * s;
        float r = p.insetRight() * s;
        float t = p.insetTop() * s;
        float b = p.insetBottom() * s;
        int shade = Theme.u32(0x000000, 0.45f);
        draw.addRectFilled(o.x, o.y, o.x + l, o.y + h, shade);
        draw.addRectFilled(o.x + w - r, o.y, o.x + w, o.y + h, shade);
        draw.addRectFilled(o.x, o.y, o.x + w, o.y + t, shade);
        draw.addRectFilled(o.x, o.y + h - b, o.x + w, o.y + h, shade);
        if (config.joystick() != null && config.joystick().floating()) {
            draw.addRectFilled(o.x + l, o.y + t, o.x + w / 2f, o.y + h - b, Theme.u32(pal.accent(), 0.08f));
        }
        if (config.aimStick() != null) {
            draw.addRectFilled(o.x + w / 2f, o.y + t, o.x + w - r, o.y + h - b, Theme.u32(pal.success(), 0.08f));
        }
        draw.addRect(o.x, o.y, o.x + w, o.y + h, Theme.u32(pal.border(), 1f));
        float alpha = Math.max(0.25f, config.opacity());
        for (int i = 0; i < placed.size(); i++) {
            TouchControlsPlacement.Placed c = placed.get(i);
            float cx = o.x + c.x() * s;
            float cy = o.y + (p.height() - c.y()) * s;
            float cr = c.radius() * s;
            boolean dragged = i == dragControl;
            int color = dragged ? pal.accent() : 0xFFFFFF;
            draw.addCircleFilled(cx, cy, cr, Theme.u32(color, alpha * 0.5f), 32);
            draw.addCircle(cx, cy, cr, Theme.u32(color, Math.min(1f, alpha + 0.3f)), 32, 1.5f);
            String text = c.button() >= 0 ? (c.label().isEmpty() ? c.name() : c.label())
                    : TouchFit.label(c);
            ImVec2 size = ImGui.calcTextSize(text);
            draw.addText(cx - size.x / 2f, cy - size.y / 2f, Theme.u32(0xFFFFFF, 0.9f), text);
        }
        // drag a control to move it (x/y in dp, rounded)
        ImVec2 m = ImGui.getMousePos();
        float px = (m.x - o.x) / s;
        float py = p.height() - (m.y - o.y) / s;
        if (activated) {
            dragControl = -1;
            for (int i = placed.size() - 1; i >= 0; i--) {
                TouchControlsPlacement.Placed c = placed.get(i);
                float dx = px - c.x();
                float dy = py - c.y();
                if (dx * dx + dy * dy <= c.radius() * c.radius()) {
                    dragControl = i;
                    dragLabel = TouchFit.label(c);
                    break;
                }
            }
        }
        if (active && dragControl >= 0 && dragControl < placed.size() && ImGui.isMouseDragging(0, 1f)) {
            moveControl(placed.get(dragControl), p, px, py);
        }
        if (deactivated && dragControl >= 0) {
            commit("Move " + dragLabel);
            dragControl = -1;
        }
        if (hovered && !active) {
            ImGui.setItemTooltip("Drag a control to move it; positions are in dp from the safe area's edges");
        }
    }

    /** Moves a control so its centre is at the pixel ({@code px}, {@code py}) of the profile's screen. */
    private void moveControl(TouchControlsPlacement.Placed c, TouchProfile p, float px, float py) {
        float d = p.density();
        float y = Math.round(Math.max(0f, (py - p.insetBottom()) / d));
        InputDocument next;
        if (c.button() >= 0) {
            float x = Math.round(Math.max(0f, (p.width() - p.insetRight() - px) / d));
            Object oldY = doc.touchValue("buttons", c.button(), "y");
            boolean fromTop = oldY instanceof Float f && f < 0;
            float by = fromTop ? Math.round(Math.min(-1f, (py - (p.height() - p.insetTop())) / d)) : y;
            next = doc.withTouchValue(x, "buttons", c.button(), "x").withTouchValue(by, "buttons", c.button(), "y");
        } else if (TouchControlsPlacement.AIM_STICK.equals(c.name())) {
            float x = Math.round(Math.max(0f, (p.width() - p.insetRight() - px) / d));
            next = doc.withTouchValue(x, "aimStick", "x").withTouchValue(y, "aimStick", "y");
        } else {
            float x = Math.round(Math.max(0f, (px - p.insetLeft()) / d));
            next = doc.withTouchValue(x, c.name(), "x").withTouchValue(y, c.name(), "y");
        }
        if (!next.toJson().equals(doc.toJson())) {
            change(next);
        }
    }
}
