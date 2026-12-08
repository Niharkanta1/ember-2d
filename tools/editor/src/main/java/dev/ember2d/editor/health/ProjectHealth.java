package dev.ember2d.editor.health;

import dev.ember2d.editor.assets.AssetIndex;
import dev.ember2d.editor.assets.AssetItem;
import dev.ember2d.editor.assets.AssetRef;
import dev.ember2d.editor.assets.AssetReferenceIndex;
import dev.ember2d.editor.assets.AssetStatus;
import dev.ember2d.editor.assets.Opener;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Builds the Project Health rows from the asset and reference indexes (F-055). */
public final class ProjectHealth {

    private ProjectHealth() {
    }

    /**
     * @param schemaProblem the component schema problem (missing, stale, failed), or null
     * @param build         the build checks, or null when not run
     */
    public static List<HealthItem> check(AssetIndex assets, AssetReferenceIndex refs, String schemaProblem,
            BuildChecks.Result build) {
        List<HealthItem> out = new ArrayList<>();
        for (AssetRef r : refs.refs()) {
            switch (r.state()) {
                case MISSING_ID -> out.add(new HealthItem(HealthItem.Group.MISSING_ID,
                        r.location() + " = \"" + r.target() + (r.region() == null ? "" : "/" + r.region())
                                + "\": not in the manifest", r.user(), r.opener()));
                case MISSING_REGION -> out.add(new HealthItem(HealthItem.Group.MISSING_REGION,
                        r.location() + ": atlas " + r.target() + " has no region \"" + r.region() + "\"", r.user(),
                        r.opener()));
                case MISSING_FILE -> out.add(new HealthItem(HealthItem.Group.MISSING_FILE,
                        r.location() + ": " + r.target() + " does not exist", r.user(), r.opener()));
                default -> {
                }
            }
        }
        for (AssetItem item : assets.items()) {
            if (item.status() == AssetStatus.MISSING_FILE) {
                out.add(new HealthItem(HealthItem.Group.MISSING_FILE, "manifest.json: " + item.id() + " points to "
                        + item.path() + ", which does not exist", "manifest.json", Opener.asset("manifest.json")));
            }
        }
        for (String problem : assets.problems()) {
            if (problem.startsWith("manifest.json is") || problem.startsWith("manifest.json has")) {
                out.add(new HealthItem(HealthItem.Group.UNREADABLE, problem, "manifest.json", null));
            }
        }
        for (String u : refs.unreadable()) {
            String file = u.substring(0, Math.max(0, u.indexOf(": ")));
            out.add(new HealthItem(HealthItem.Group.UNREADABLE, u, file, Opener.asset(file)));
        }
        if (schemaProblem != null) {
            out.add(new HealthItem(HealthItem.Group.SCHEMA, schemaProblem, null, null));
        }
        if (build != null) {
            for (String p : build.problems()) {
                out.add(new HealthItem(HealthItem.Group.BUILD, p, null, null));
            }
            for (String n : build.notes()) {
                out.add(new HealthItem(HealthItem.Group.BUILD, n, null, null));
            }
        }
        List<HealthItem> unused = new ArrayList<>();
        for (AssetItem item : assets.items()) {
            if (item.status() == AssetStatus.OK && item.id() != null && !"scene".equals(item.type())
                    && refs.usersOf(item.id()).isEmpty() && refs.usersOfFile(item.path()).isEmpty()) {
                unused.add(new HealthItem(HealthItem.Group.UNUSED, item.id() + " (" + item.type() + ", " + item.path()
                        + ")", item.path(), Opener.asset(item.path())));
            }
        }
        unused.sort(Comparator.comparing(HealthItem::message));
        out.addAll(unused);
        out.sort(Comparator.comparing(HealthItem::group));   // stable: keeps the order inside each group
        return out;
    }

    /** Whether a row is a problem (everything but unused assets and build notes). */
    public static boolean isProblem(HealthItem item, BuildChecks.Result build) {
        return switch (item.group()) {
            case UNUSED -> false;
            case BUILD -> build != null && build.problems().contains(item.message());
            default -> true;
        };
    }
}
