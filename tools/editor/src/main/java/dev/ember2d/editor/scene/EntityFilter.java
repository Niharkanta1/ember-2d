package dev.ember2d.editor.scene;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Filters the flat entity list shown in the World panel (F-044). */
public final class EntityFilter {

    private static final String TAG_PREFIX = "tag:";

    private EntityFilter() {
    }

    public static List<EcsSceneDocument.EntityDocument> apply(EcsSceneDocument document, String query) {
        Objects.requireNonNull(document, "document");
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return document.entities();
        }
        if (normalized.startsWith(TAG_PREFIX)) {
            String tagQuery = normalized.substring(TAG_PREFIX.length()).trim();
            return document.entities().stream()
                    .filter(entity -> tagQuery.isEmpty() ? !entity.tags().isEmpty() : anyTagContains(entity, tagQuery))
                    .toList();
        }
        return document.entities().stream()
                .filter(entity -> contains(entity.name(), normalized)
                        || contains(entity.id(), normalized)
                        || anyTagContains(entity, normalized))
                .toList();
    }

    private static boolean anyTagContains(EcsSceneDocument.EntityDocument entity, String query) {
        return entity.tags().stream().anyMatch(tag -> contains(tag, query));
    }

    private static boolean contains(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }
}
