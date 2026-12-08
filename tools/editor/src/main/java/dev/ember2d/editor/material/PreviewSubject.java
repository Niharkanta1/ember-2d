package dev.ember2d.editor.material;

/** What the material preview draws with the material (F-059). */
public sealed interface PreviewSubject {

    /** The built-in 128 × 128 test card: a checker, a gradient and a circle. */
    record TestCard() implements PreviewSubject {
    }

    /** A texture or atlas region of the game, by ID ({@code texture.x} or {@code atlas.y/name}). */
    record Region(String id) implements PreviewSubject {
    }

    /** One layer of one of the game's maps. */
    record TileLayer(String mapId, String layer) implements PreviewSubject {
    }
}
