package dev.ember2d.editor.prefab;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.SerializationException;
import dev.ember2d.editor.io.XmlTree;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.EcsSceneDocumentStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Where a prefab is used (F-053): scene entities whose {@code "prefab"} is its ID, and Tiled map objects (TMX, TMJ and
 * TX templates) whose class ({@code type} or {@code class}) is its ID. Also renames the ID in scene files; maps are
 * never rewritten.
 */
public final class PrefabReferences {

    /** One use: the file (relative to the assets folder, with '/') and where in it. */
    public record PrefabUse(String file, String where, boolean map) {
    }

    private PrefabReferences() {
    }

    /** Every use of the prefab under the assets folder, sorted by file. A file that cannot be read is a use too. */
    public static List<PrefabUse> find(Path assetsDir, String prefabId) throws IOException {
        Objects.requireNonNull(prefabId, "prefabId");
        List<PrefabUse> uses = new ArrayList<>();
        for (Path file : files(assetsDir)) {
            String name = file.getFileName().toString();
            String rel = assetsDir.relativize(file).toString().replace('\\', '/');
            try {
                if (name.endsWith(".scene.json")) {
                    sceneUses(file, rel, prefabId, uses);
                } else if (name.endsWith(".tmx") || name.endsWith(".tx")) {
                    xmlUses(XmlTree.parse(Files.readString(file, StandardCharsets.UTF_8), rel), rel, prefabId, uses);
                } else if (name.endsWith(".tmj")) {
                    tmjUses(parse(file), rel, prefabId, uses);
                }
            } catch (IOException | SerializationException e) {
                uses.add(new PrefabUse(rel, "could not be read: " + e.getMessage(), !name.endsWith(".scene.json")));
            }
        }
        return uses;
    }

    /**
     * Changes {@code "prefab": from} to {@code to} in every scene file under the assets folder except {@code skip}
     * (the scene open in the editor, changed through its undo history instead). Returns the files changed.
     */
    public static List<Path> renameInScenes(Path assetsDir, String from, String to, Path skip) throws IOException {
        EcsSceneDocumentStore store = new EcsSceneDocumentStore();
        Path skipped = skip == null ? null : skip.toAbsolutePath().normalize();
        List<Path> changed = new ArrayList<>();
        for (Path file : files(assetsDir)) {
            if (!file.getFileName().toString().endsWith(".scene.json")
                    || file.toAbsolutePath().normalize().equals(skipped)) {
                continue;
            }
            EcsSceneDocument scene = store.load(file);
            EcsSceneDocument updated = rename(scene, from, to);
            if (updated != scene) {
                store.save(file, updated);
                changed.add(file);
            }
        }
        return changed;
    }

    /** The scene with every entity of prefab {@code from} using {@code to}; the same instance when none does. */
    public static EcsSceneDocument rename(EcsSceneDocument scene, String from, String to) {
        EcsSceneDocument updated = scene;
        for (EcsSceneDocument.EntityDocument entity : scene.entities()) {
            if (from.equals(entity.prefab())) {
                updated = updated.updatePlacement(entity.id(), to, entity.x(), entity.y());
            }
        }
        return updated;
    }

    private static List<Path> files(Path assetsDir) throws IOException {
        if (!Files.isDirectory(assetsDir)) {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(assetsDir)) {
            return walk.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        }
    }

    private static JsonValue parse(Path file) throws IOException {
        JsonValue root = new JsonReader().parse(Files.readString(file, StandardCharsets.UTF_8));
        if (root == null) {
            throw new IOException("empty file");
        }
        return root;
    }

    private static void sceneUses(Path file, String rel, String prefabId, List<PrefabUse> uses) throws IOException {
        JsonValue entities = parse(file).get("entities");
        if (entities == null || !entities.isArray()) {
            return;
        }
        for (JsonValue e = entities.child; e != null; e = e.next) {
            if (prefabId.equals(e.getString("prefab", null))) {
                String name = e.getString("name", null);
                uses.add(new PrefabUse(rel, "entity " + (name == null ? e.getString("id", "?") : name), false));
            }
        }
    }

    private static void xmlUses(XmlTree.Element element, String rel, String prefabId, List<PrefabUse> uses) {
        if (element.name.equals("object")
                && (prefabId.equals(element.attr("type")) || prefabId.equals(element.attr("class")))) {
            String id = element.attr("id");
            uses.add(new PrefabUse(rel, id == null ? "template object" : "object " + id, true));
        }
        for (XmlTree.Element child : element.elements()) {
            xmlUses(child, rel, prefabId, uses);
        }
    }

    private static void tmjUses(JsonValue value, String rel, String prefabId, List<PrefabUse> uses) {
        for (JsonValue c = value.child; c != null; c = c.next) {
            if ("objects".equals(c.name) && c.isArray()) {
                for (JsonValue o = c.child; o != null; o = o.next) {
                    if (o.isObject() && (prefabId.equals(o.getString("type", null))
                            || prefabId.equals(o.getString("class", null)))) {
                        uses.add(new PrefabUse(rel, "object " + o.getString("id", "?"), true));
                    }
                }
            }
            if (c.isObject() || c.isArray()) {
                tmjUses(c, rel, prefabId, uses);
            }
        }
    }
}
