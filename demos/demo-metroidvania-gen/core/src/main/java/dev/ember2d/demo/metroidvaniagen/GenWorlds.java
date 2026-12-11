package dev.ember2d.demo.metroidvaniagen;

import dev.ember2d.kit.platformer.JumpReachability;
import dev.ember2d.kit.platformer.PlatformerBody;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.world.AbilityProfiles;
import dev.ember2d.kit.procgen.world.GeneratedWorld;
import dev.ember2d.kit.procgen.world.RoomsWorld;
import java.util.List;
import java.util.Map;

/** The demo's world generator: its parameters, the hero's ability profiles, and the seed sweep. */
final class GenWorlds {

    /** The world a new game starts with. */
    static final long FIRST_SEED = 20261211L;
    static final String DOUBLE_JUMP = "ability:" + JumpReachability.DOUBLE_JUMP;
    static final String DASH = "ability:" + JumpReachability.DASH;
    static final String RED_KEY = "key:red";
    /** Wall and one-way platform tiles in maps/tiles.tsx (global IDs). */
    static final int WALL_TILE = 1;
    static final int PLATFORM_TILE = 2;

    private static AbilityProfiles profiles;

    private GenWorlds() {
    }

    /** 10 main path rooms, 4 side rooms, one loop; the double jump, the red key and the dash, in that order. */
    static RoomsWorld.Params params() {
        RoomsWorld.Params p = new RoomsWorld.Params();
        p.width = 8;
        p.height = 6;
        p.length = 10;
        p.branches = 4;
        p.loops = 1;
        p.locks = List.of(DOUBLE_JUMP, RED_KEY, DASH);
        p.pickups.putAll(Map.of(DOUBLE_JUMP, "boots", RED_KEY, "key", DASH, "orb"));
        p.goalType = "goal";
        return p;
    }

    /** The profiles of the hero's body (the prefab's PlatformerBody keeps the defaults). */
    static synchronized AbilityProfiles profiles() {
        if (profiles == null) {
            profiles = JumpReachability.profiles(new PlatformerBody(), 1f, "wall");
        }
        return profiles;
    }

    static GeneratedWorld generate(long seed) {
        return RoomsWorld.generate(params(), seed, profiles());
    }

    /** What a sweep over seeds found. */
    record Sweep(int seeds, int finishable, int lockOrder, int minRooms, int maxRooms, int maxAttempts, long checksum,
            double millis, double slowestMillis) {

        String line() {
            return String.format(java.util.Locale.ROOT, "%d of %d finishable, %d of %d locks after their items,"
                    + " rooms %d-%d, attempts up to %d, checksum %016x, %.0f ms (%.2f ms each, slowest %.1f ms)",
                    finishable, seeds, lockOrder, seeds, minRooms, maxRooms, maxAttempts, checksum, millis,
                    millis / seeds, slowestMillis);
        }
    }

    /** Generates seeds {@code first .. first + count - 1}; every world is checked; the checksums are combined. */
    static Sweep sweep(long first, int count) {
        long start = System.nanoTime();
        int finishable = 0;
        int ordered = 0;
        int minRooms = Integer.MAX_VALUE;
        int maxRooms = 0;
        int maxAttempts = 0;
        long sum = Checksum.START;
        double slowest = 0;
        for (long seed = first; seed < first + count; seed++) {
            long t = System.nanoTime();
            GeneratedWorld w = generate(seed);
            slowest = Math.max(slowest, (System.nanoTime() - t) / 1e6);
            if (w.progression().finishable()) {
                finishable++;
            }
            if (locksAfterItems(w.progression().order())) {
                ordered++;
            }
            minRooms = Math.min(minRooms, w.rooms().size());
            maxRooms = Math.max(maxRooms, w.rooms().size());
            maxAttempts = Math.max(maxAttempts, w.attempts());
            long c = w.checksum();
            sum = Checksum.add(Checksum.add(sum, (int) (c >>> 32)), (int) c);
        }
        return new Sweep(count, finishable, ordered, minRooms, maxRooms, maxAttempts, sum,
                (System.nanoTime() - start) / 1e6, slowest);
    }

    /** Each lock is opened after its item was taken, in the check's order of discovery. */
    static boolean locksAfterItems(List<String> order) {
        for (String lock : params().locks) {
            int take = -1;
            int open = -1;
            for (int i = 0; i < order.size(); i++) {
                String o = order.get(i);
                if (take < 0 && o.startsWith("take " + lock + " ")) {
                    take = i;
                }
                if (open < 0 && o.startsWith("open " + lock)) {
                    open = i;
                }
            }
            if (take < 0 || open < take) {
                return false;
            }
        }
        return true;
    }

    /** "double jump", "red key", "dash" for gating names. */
    static String describe(String name) {
        int colon = name.indexOf(':');
        String bare = (colon < 0 ? name : name.substring(colon + 1)).replace('_', ' ');
        return name.startsWith("key:") ? bare + " key" : bare;
    }
}
