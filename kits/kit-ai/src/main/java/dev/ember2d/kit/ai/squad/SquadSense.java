package dev.ember2d.kit.ai.squad;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.BlackboardLayout;
import dev.ember2d.kit.ai.Sense;
import dev.ember2d.kit.ai.SightSense;
import java.util.Objects;

/**
 * Shares what a squad sees (F-038); add it after the {@link SightSense}. A member that sees its target right now
 * reports it to the squad; every member then gets the squad's threat in {@code squad_threat} (entity),
 * {@code squad_point} (point) and {@code squad_age} (float seconds since a member saw it), where its layout has them.
 */
@PublicApi
public final class SquadSense implements Sense {

    public static final String THREAT = "squad_threat";
    public static final String POINT = "squad_point";
    public static final String AGE = "squad_age";

    private final Squads squads;
    private final Vector2 point = new Vector2();

    public SquadSense(Squads squads) {
        this.squads = Objects.requireNonNull(squads, "squads");
    }

    @Override
    public void sense(World world, int agent, Blackboard board, float delta) {
        if (!world.has(agent, Squad.class)) {
            return;
        }
        String squad = world.get(agent, Squad.class).id;
        int visible = board.key(SightSense.VISIBLE);
        int target = board.key(SightSense.TARGET);
        int seen = board.key(SightSense.POINT);
        if (visible != BlackboardLayout.NO_KEY && target != BlackboardLayout.NO_KEY && seen != BlackboardLayout.NO_KEY
                && board.getBool(visible)) {
            board.getPoint(seen, point);
            squads.report(squad, board.getEntity(target), point.x, point.y);
        }
        int threat = board.key(THREAT);
        if (threat != BlackboardLayout.NO_KEY) {
            board.setEntity(threat, squads.threat(squad));
        }
        int at = board.key(POINT);
        if (at != BlackboardLayout.NO_KEY) {
            squads.threatPoint(squad, point);
            board.setPoint(at, point.x, point.y);
        }
        int age = board.key(AGE);
        if (age != BlackboardLayout.NO_KEY) {
            board.set(age, squads.threatAge(squad));
        }
    }
}
