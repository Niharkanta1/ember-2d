package dev.ember2d.kit.procgen.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.check.WalkReachability;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The progression check on hand-made fixture worlds (F-080 criterion 1). */
class ProgressionCheckTest {

    static final CellKinds KINDS = new CellKinds(List.of("floor", "wall", "water"));
    static final AbilityProfiles WALK = AbilityProfiles.of(new WalkReachability("wall", "water"));

    /** Rooms of 8 x 6 cells (one unit each), open floor; objects and walls added per test. */
    static final class Fixture implements RoomGrids {
        final MapWorld.Builder builder = MapWorld.builder(1f).source("fixture");
        final Map<String, IntGrid> grids = new HashMap<>();
        final Map<String, List<RoomObject>> objects = new HashMap<>();
        MapWorld world;

        /** A room at a grid place (x right, y down), in room units. */
        Fixture room(String name, int gx, int gy) {
            builder.room(name, "map." + name, gx * 8, gy * 6, 8, 6);
            grids.put(name, new IntGrid(8, 6));
            objects.put(name, new ArrayList<>());
            return this;
        }

        Fixture object(String room, String name, float x, float y, float w, float h, String... props) {
            Map<String, String> p = new HashMap<>();
            for (int i = 0; i < props.length; i += 2) {
                p.put(props[i], props[i + 1]);
            }
            objects.get(room).add(new RoomObject(name, x, y, w, h, p));
            return this;
        }

        Fixture pickup(String room, String grants) {
            return object(room, grants, 4f, 3f, 0f, 0f, "grants", grants);
        }

        /** A gate on the room's right (or left) edge. */
        Fixture gate(String room, boolean right, String requires, String... more) {
            String[] props = new String[2 + more.length];
            props[0] = "requires";
            props[1] = requires;
            System.arraycopy(more, 0, props, 2, more.length);
            return object(room, "gate", right ? 7f : 0f, 1f, 1f, 4f, props);
        }

        Fixture column(String room, int x, int kind) {
            for (int y = 0; y < 6; y++) {
                grids.get(room).set(x, y, kind);
            }
            return this;
        }

        ProgressionCheck.Result check(AbilityProfiles profiles) {
            world = builder.build();
            return ProgressionCheck.run(world, this, profiles, "hall", 1f, 3f);
        }

        ProgressionCheck.Result check() {
            return check(WALK);
        }

        @Override
        public IntGrid grid(WorldRoom room) {
            return grids.get(room.name());
        }

        @Override
        public CellKinds kinds(WorldRoom room) {
            return KINDS;
        }

        @Override
        public List<RoomObject> objects(WorldRoom room) {
            return objects.get(room.name());
        }
    }

    /** cellar | hall | vault in a row. */
    static Fixture row() {
        return new Fixture().room("cellar", 0, 0).room("hall", 1, 0).room("vault", 2, 0);
    }

    @Test
    void aKeyBeforeItsLockIsFinishableInOrder() {
        ProgressionCheck.Result r = row().pickup("cellar", "key:red").gate("hall", true, "key:red").check();
        assertThat(r.finishable()).isTrue();
        assertThat(r.clean()).isTrue();
        assertThat(r.order()).containsExactly("room hall", "room cellar", "take key:red in cellar",
                "open key:red: hall -> vault", "room vault");
        assertThat(r.backtracks()).as("the key is in the cellar, the lock in the hall").isEqualTo(1);
        assertThat(r.granted()).containsExactly("key:red");
        assertThat(r.unreachableRooms()).isEmpty();
    }

    @Test
    void aKeyBehindItsOwnLockIsReported() {
        ProgressionCheck.Result r = row().pickup("vault", "key:red").gate("hall", true, "key:red").check();
        assertThat(r.finishable()).isFalse();
        assertThat(r.unreachableRooms()).containsExactly("vault");
        assertThat(r.problems()).containsExactly(
                "room \"vault\": needs key:red; the only key:red is in \"vault\", not reached");
    }

    @Test
    void anAbilityNeverGrantedIsReported() {
        ProgressionCheck.Result r = row().gate("hall", true, "ability:double_jump").check();
        assertThat(r.problems()).containsExactly("room \"vault\": needs ability:double_jump, never granted");
        assertThat(r.finishable()).isFalse();
    }

    @Test
    void twoLocksForOneKeyAreASoftLock() {
        Fixture f = row().room("attic", 1, -1).pickup("cellar", "key:red").gate("hall", true, "key:red")
                .object("hall", "hatch", 2f, 5f, 4f, 1f, "requires", "key:red");
        ProgressionCheck.Result r = f.check();
        assertThat(r.problems()).hasSize(2);
        assertThat(r.problems().get(0)).startsWith("soft lock: 2 locks need key:red (").endsWith("with 1 held: "
                + "opening the wrong one may leave the world unfinishable");
        assertThat(r.problems().get(1)).isEqualTo("room \"attic\": needs key:red, every one found was used (1)");
        assertThat(r.finishable()).isFalse();
        // a second key makes it clean
        assertThat(row().room("attic", 1, -1).pickup("cellar", "key:red").object("cellar", "second", 2f, 2f, 0f, 0f,
                "grants", "key:red").gate("hall", true, "key:red")
                .object("hall", "hatch", 2f, 5f, 4f, 1f, "requires", "key:red").check().finishable()).isTrue();
    }

    @Test
    void aGateInEitherRoomGatesTheEdgeBothWays() {
        // the gate is in the vault, on its left edge: the hall cannot get in
        ProgressionCheck.Result r = row().gate("vault", false, "flag:lever").check();
        assertThat(r.unreachableRooms()).containsExactly("vault");
        assertThat(r.problems()).containsExactly("room \"vault\": needs flag:lever, never granted");
        // pulled in the cellar: open, and kept (flags are not used up)
        ProgressionCheck.Result open = row().gate("vault", false, "flag:lever").pickup("cellar", "flag:lever")
                .check();
        assertThat(open.clean()).isTrue();
        assertThat(open.order()).contains("open flag:lever: hall -> vault");
        // started in the vault, the hall is behind the same gate
        Fixture f = row().gate("vault", false, "flag:lever");
        MapWorld w = f.builder.build();
        ProgressionCheck.Result fromVault = ProgressionCheck.run(w, f, WALK, "vault", 4f, 3f);
        assertThat(fromVault.unreachableRooms()).containsExactly("cellar", "hall");
    }

    @Test
    void keysThatAreNotUsedUpOpenEveryLockOfTheirColour() {
        Fixture f = row().room("attic", 1, -1).pickup("cellar", "key:red")
                .gate("hall", true, "key:red", "consumes", "false")
                .object("hall", "hatch", 2f, 5f, 4f, 1f, "requires", "key:red", "consumes", "false");
        assertThat(f.check().clean()).isTrue();
    }

    @Test
    void doorsLeadOneWayAndArriveAtTheirTarget() {
        Fixture f = new Fixture().room("hall", 0, 0).room("crypt", 5, 5)
                .object("hall", "down", 6f, 1f, 1f, 2f, "exit", "crypt", "to", "stairs", "requires", "ability:swim")
                .object("crypt", "stairs", 2f, 2f, 0f, 0f)
                .pickup("hall", "ability:swim");
        ProgressionCheck.Result r = f.check();
        assertThat(r.clean()).isTrue();
        assertThat(r.order()).containsExactly("room hall", "take ability:swim in hall",
                "open ability:swim: door \"down\" hall -> crypt", "room crypt");
        assertThat(r.backtracks()).isZero();
        ProgressionCheck.Result bad = new Fixture().room("hall", 0, 0)
                .object("hall", "nowhere", 6f, 1f, 1f, 2f, "exit", "tower").check();
        assertThat(bad.problems()).containsExactly(
                "door \"nowhere\" in \"hall\" leads to \"tower\", which is not in the world");
    }

    @Test
    void abilityProfilesChangeWhatIsReachedInsideARoom() {
        // water across the hall's middle: the far half and the vault need swim, found in the cellar
        AbilityProfiles profiles = new AbilityProfiles().add("", new WalkReachability("wall", "water"))
                .add("swim", new WalkReachability("wall"));
        Fixture f = row().column("hall", 4, 2).pickup("cellar", "ability:swim");
        ProgressionCheck.Result r = f.check(profiles);
        assertThat(r.clean()).isTrue();
        assertThat(r.order()).containsExactly("room hall", "room cellar", "take ability:swim in cellar",
                "room vault");
        ProgressionCheck.Result without = row().column("hall", 4, 2).check(profiles);
        assertThat(without.unreachableRooms()).containsExactly("vault");
        assertThat(without.problems()).containsExactly("room \"vault\": no way in from the reached rooms");
        // a pickup the player cannot reach in a reached room
        ProgressionCheck.Result island = row().column("hall", 4, 2).object("hall", "gem", 6f, 3f, 0f, 0f,
                "grants", "flag:gem").check(profiles);
        assertThat(island.problems()).contains("pickup flag:gem in \"hall\" \"gem\": not reached");
    }

    @Test
    void aGoalRoomIsEnoughToFinish() {
        Fixture f = row().gate("hall", false, "ability:fly");
        MapWorld w = f.builder.build();
        ProgressionCheck.Result r = ProgressionCheck.run(w, f, WALK, "hall", 1f, 3f, "vault");
        assertThat(r.finishable()).isTrue();
        assertThat(r.unreachableRooms()).containsExactly("cellar");
        assertThat(r.clean()).isFalse();
    }

    @Test
    void malformedNamesAndUnknownRoomsAreDataErrors() {
        assertThatThrownBy(() -> row().gate("hall", true, "key:").check()).isInstanceOf(ProcgenDataException.class)
                .hasMessageContaining("room \"hall\" object \"gate\": \"key:\" is not key:<name>");
        assertThatThrownBy(() -> row().pickup("hall", "red key").check()).isInstanceOf(ProcgenDataException.class);
        Fixture f = row();
        MapWorld w = f.builder.build();
        assertThatThrownBy(() -> ProgressionCheck.run(w, f, WALK, "lobby", 0f, 0f))
                .isInstanceOf(ProcgenDataException.class).hasMessageContaining("no start room \"lobby\"");
    }

    @Test
    void profilesPickTheLargestHeldSet() {
        WalkReachability none = new WalkReachability();
        WalkReachability dash = new WalkReachability();
        WalkReachability both = new WalkReachability();
        AbilityProfiles p = new AbilityProfiles().add("", none).add("dash", dash).add("double_jump+dash", both);
        assertThat(p.forAbilities(java.util.Set.of())).isSameAs(none);
        assertThat(p.forAbilities(java.util.Set.of("ability:dash", "swim"))).isSameAs(dash);
        assertThat(p.forAbilities(java.util.Set.of("dash", "double_jump"))).isSameAs(both);
        assertThat(p.keys()).containsExactly("", "dash", "dash+double_jump");
        assertThat(p.abilities()).containsExactly("dash", "double_jump");
        assertThatThrownBy(() -> new AbilityProfiles().add("dash", dash).forAbilities(java.util.Set.of()))
                .isInstanceOf(IllegalStateException.class);
    }
}
