package dev.ember2d.demo.levelgraphs;

/**
 * The seed sweep (F-072, I-1401): {@code gradlew :demos:demo-level-graphs:core:seedSweep -Pseeds=1000} generates
 * every graph and demo-procgen's four pipelines over that many consecutive seeds, headless, and prints the timings,
 * node means, attempts and failures; it fails the build when a seed gives no level.
 */
public final class SeedSweep {

    private SeedSweep() {
    }

    public static void main(String[] args) {
        int seeds = args.length > 0 ? Integer.parseInt(args[0]) : 1000;
        String report = Timing.run(Levels.generator(HeadlessAssets.create()), Levels.GRAPHS, seeds)
                + Timing.run(Levels.generator(HeadlessAssets.create()), Levels.PIPELINES, seeds);
        System.out.print(report);
        System.out.print(Timing.overhead(Levels.generator(HeadlessAssets.create()), Levels.OVERHEAD, 500, 10));
        if (report.lines().anyMatch(l -> l.contains(" failed") && !l.endsWith(", 0 failed"))) {
            System.err.println("Some seeds gave no level");
            System.exit(1);
        }
    }
}
