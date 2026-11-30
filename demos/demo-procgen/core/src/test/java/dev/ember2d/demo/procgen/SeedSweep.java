package dev.ember2d.demo.procgen;

/**
 * The seed sweep (F-040, I-1270): {@code gradlew :demos:demo-procgen:core:seedSweep -Pseeds=1000} generates every
 * pipeline over that many consecutive seeds, headless, and prints the timings, attempts and failures; it fails the
 * build when a seed gives no level.
 */
public final class SeedSweep {

    private SeedSweep() {
    }

    public static void main(String[] args) {
        int seeds = args.length > 0 ? Integer.parseInt(args[0]) : 1000;
        String report = Timing.run(Levels.generator(HeadlessAssets.create()), seeds);
        System.out.print(report);
        if (!report.contains(", 0 failed") || report.lines().anyMatch(l -> !l.endsWith(", 0 failed"))) {
            System.err.println("Some seeds gave no level");
            System.exit(1);
        }
    }
}
