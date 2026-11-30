package dev.ember2d.demo.stress;

/**
 * The ramp (F-037), a staircase: after a warm-up, it adds a step of objects, holds the count for {@link #HOLD}
 * seconds so the last second of frames all ran at that count, then judges it against the 60 fps budget (average at
 * most 16.7 ms and the 1 % low at most 20 ms). Within budget, that count becomes the boundary and the next step is
 * added; over budget, it holds and judges again, and after {@link #OVER_BUDGET_CHECKS} checks over budget in a row
 * it is done. The boundary is the largest count measured within budget at a steady state.
 *
 * <p>If the start count is already over budget (a slow device), it first steps down by a quarter per check until a
 * count is within budget, then climbs as above.
 */
final class Ramp {

    static final float WARM_UP = 3f;
    static final float HOLD = 1.25f;
    static final int OVER_BUDGET_CHECKS = 3;
    /** Steps grow with the count (5 %), so loads that reach hundreds of thousands finish in minutes. */
    static final float STEP_FRACTION = 0.05f;
    static final float AVERAGE_BUDGET_MS = 1000f / 60f;
    static final float LOW_BUDGET_MS = 20f;

    enum State { OFF, WARMING, RAMPING, DONE }

    /** What the ramp drives. */
    interface Target {
        int count();

        void add(int n);

        void remove(int n);
    }

    private final Target target;
    private final float rate;
    private State state = State.OFF;
    private float timer;
    private int overBudget;
    private int checks;
    private boolean lastWithin;
    private int boundary;
    private int startCount;
    private boolean everWithin;

    /** {@code rate}: objects added per second while ramping. */
    Ramp(Target target, float rate) {
        this.target = target;
        this.rate = rate;
    }

    void start() {
        state = State.WARMING;
        timer = 0f;
        overBudget = 0;
        checks = 0;
        boundary = 0;
        startCount = target.count();
        everWithin = false;
    }

    void stop() {
        state = State.OFF;
    }

    State state() {
        return state;
    }

    int boundary() {
        return boundary;
    }

    /** Called once per frame with the real frame time and the stats so far. */
    void update(float delta, FrameStats stats) {
        switch (state) {
            case WARMING -> {
                timer += delta;
                if (timer >= WARM_UP) {
                    state = State.RAMPING;
                    timer = 0f;
                }
            }
            case RAMPING -> {
                timer += delta;
                if (timer < HOLD) {
                    return;
                }
                timer = 0f;
                checks++;
                lastWithin = within(stats);
                if (lastWithin) {
                    boundary = Math.max(boundary, target.count());
                    everWithin = true;
                    overBudget = 0;
                    target.add(step(target.count()));
                } else if (!everWithin) {
                    if (target.count() <= 1) {
                        state = State.DONE;   // over budget with (almost) nothing: boundary 0
                    } else {
                        target.remove(Math.max(1, target.count() / 4));   // a slow device: step down first
                    }
                } else if (++overBudget >= OVER_BUDGET_CHECKS) {
                    state = State.DONE;   // over budget at this count three times in a row: not a hitch
                }
            }
            default -> {
            }
        }
    }

    /** The next step at {@code count}: the rate's worth for one hold, or 5 % of the count if more. */
    int step(int count) {
        return Math.max(1, Math.max(Math.round(rate * HOLD), Math.round(count * STEP_FRACTION)));
    }

    /** Judgements made so far (one per hold), for logging each one. */
    int checks() {
        return checks;
    }

    boolean lastWithin() {
        return lastWithin;
    }

    /** The last second's frames meet the 60 fps budget. */
    static boolean within(FrameStats stats) {
        return stats.averageMs(1f) <= AVERAGE_BUDGET_MS && stats.percentileMs(1f, 0.99f) <= LOW_BUDGET_MS;
    }

    /** True when the start count was over budget and the ramp stepped down to find the boundary. */
    boolean steppedDown() {
        return boundary < startCount;
    }
}
