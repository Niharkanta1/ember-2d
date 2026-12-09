package dev.ember2d.editor.release;

import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One kept release (F-066): {@code releases/<version>/<target>/release.json} and the files beside it.
 *
 * @param version the project version
 * @param versionCode the Android version code, or null
 * @param target the target's folder name ({@code win-x64}, {@code android-bundle}, ...)
 * @param time when it was recorded
 * @param commit the short git commit, or null when unknown
 * @param dirty tracked files had uncommitted changes
 * @param sha256 file name to {@code sha256:<hex>}, in copy order
 * @param checklist the manual checks and whether each is ticked
 * @param folder the release folder; null before it is written
 * @param problem why {@code release.json} could not be read, or null
 */
public record ReleaseRecord(String version, Integer versionCode, String target, Instant time, String commit,
        boolean dirty, Map<String, String> sha256, Map<String, Boolean> checklist, Path folder, String problem) {

    public ReleaseRecord {
        sha256 = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(sha256));
        checklist = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(checklist));
    }

    /** An entry for a {@code release.json} that could not be read. */
    static ReleaseRecord unreadable(Path folder, String problem) {
        return new ReleaseRecord("?", null, folder.getFileName().toString(), Instant.EPOCH, null, false, Map.of(),
                Map.of(), folder, problem);
    }

    public ReleaseRecord withChecklist(Map<String, Boolean> list) {
        return new ReleaseRecord(version, versionCode, target, time, commit, dirty, sha256, list, folder, problem);
    }

    /** Ticked checks / all checks. */
    public String checklistSummary() {
        long ticked = checklist.values().stream().filter(Boolean::booleanValue).count();
        return ticked + "/" + checklist.size();
    }
}
