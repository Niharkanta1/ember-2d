package dev.ember2d.kit.procgen;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.check.CheckStep;
import dev.ember2d.kit.procgen.check.WalkReachability;
import dev.ember2d.kit.procgen.gen.BasicSteps;
import dev.ember2d.kit.procgen.gen.BspStep;
import dev.ember2d.kit.procgen.gen.CaveStep;
import dev.ember2d.kit.procgen.gen.NoiseStep;
import dev.ember2d.kit.procgen.gen.WalkStep;
import dev.ember2d.kit.procgen.gen.WfcStep;
import dev.ember2d.kit.procgen.graph.internal.MergeNode;
import dev.ember2d.kit.procgen.graph.internal.OutputNode;
import dev.ember2d.kit.procgen.paint.KindTiles;
import dev.ember2d.kit.procgen.paint.PaintSteps;
import dev.ember2d.kit.procgen.place.MarkStep;
import dev.ember2d.kit.procgen.place.PlaceStep;
import dev.ember2d.kit.procgen.rooms.RoomSteps;

/**
 * Registers the built-in pipeline steps, the level graph nodes {@code merge} and {@code output} (F-072) and the
 * {@code walk} reachability (F-040), each step with its {@link StepInfo} for tools (F-075).
 */
@PublicApi
public final class ProcgenKit {

    private ProcgenKit() {
    }

    public static void register(StepRegistry steps) {
        BasicSteps.register(steps);
        steps.step("cave", CaveStep::new);
        steps.step("bsp", BspStep::new);
        steps.step("walk", WalkStep::new);
        steps.step("noise", NoiseStep::new);
        steps.step("wfc", WfcStep::new);
        steps.step("tiles", KindTiles::new);
        PaintSteps.register(steps);
        RoomSteps.register(steps);
        steps.step("connectors", dev.ember2d.kit.procgen.rooms.ConnectorsStep::new);   // room graphs (F-076)
        steps.step("marks", MarkStep::new);
        steps.step("regions", dev.ember2d.kit.procgen.gen.RegionsStep::new);   // tagged regions (F-078)
        steps.step("road", dev.ember2d.kit.procgen.gen.RoadStep::new);   // cheapest roads between marks (F-078)
        steps.step("place", PlaceStep::new);
        steps.step("check", CheckStep::new);
        steps.step(MergeNode.TYPE, MergeNode::new);
        steps.step(dev.ember2d.kit.procgen.graph.internal.SubgraphNode.TYPE,
                dev.ember2d.kit.procgen.graph.internal.SubgraphNode::new);   // regions with their own graphs (F-078)
        steps.step(OutputNode.TYPE, OutputNode::new);
        steps.reach("walk", new WalkReachability("wall"));
        steps.profiles("walk", dev.ember2d.kit.procgen.world.AbilityProfiles.of(steps.reach("walk")));   // F-082
        for (java.util.Map.Entry<String, StepInfo> e : BuiltInStepInfo.all().entrySet()) {
            steps.describe(e.getKey(), e.getValue());
        }
    }
}
