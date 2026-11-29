# S-06 — Physics platformer: Box2D motor feel and cost

- Time box: 2 days (used: about half a day)
- Phase: 6
- Related spec/ADR: F-032, F-033, F-034, ADR-024
- Spike code: the feel measurements are the tests in `kits/kit-platformer-box2d/.../Box2dMotorTest.java`; the cost
  measurement is kept as a scene in the physics demo (2026-11-29, at the developer's request):
  `demos/demo-physics-platformer/core/.../PhysicsBenchScene.java`, started from the main menu (Bench) or with
  `-Dbench.physics=1`.
- Date: 2026-11-29

## Questions
1. Does a velocity-driven Box2D hero match the kinematic motor's feel: jump height, run speed, slopes?
   - Zero friction, chamfered corners, gravity scale 0 (the kit's own gravity), ground snapping.
2. Does the hero catch on tile seams or crate corners?
3. Is the one-tick contact latency felt?
4. What do 200 bodies plus the hero cost?
   - Plus lighting and a low post-processing chain on the API 23 emulator.

## Approach
`Box2dMotor` was written as F-032 describes, then measured headless against the kinematic motor, with the same
`PlatformerBody` settings and the same scripted inputs, stepping both worlds side by side.

## Findings
1. **Feel parity: yes.**
   - Jump apex and the distance run in one second match the kinematic motor within 2 % (the test's tolerance).
   - Box2D integrates the velocity the kit sets exactly as `moveAndSlide` does, because the hero has no Box2D gravity.
   - On a 30° ramp the hero moves at the run speed along the slope, because the motor turns the run velocity along
     the ground's tangent. Standing still on the slope it does not slide.
2. **No catching.** Running across 40 separate 1×1 static boxes never lost speed: the minimum speed after the run-up
   was exactly the run speed.
   - The run included a 2 cm step up and a 15 cm step down.
   - The chamfered corners (15 % of the smaller side by default) ride over seams and small steps.
   - Snapping (0.25 units by default) keeps the hero grounded down the 15 cm step, so there is no fall animation or
     lost coyote time.
   - The engine test `aChamferedBoxSlidesOverASeamWithoutCatching` shows the plain box catching where the chamfered
     one does not.
3. **Latency:** contacts are read after the previous step, so `Landed` and `grounded` arrive one fixed tick (16.7 ms)
   later than with the kinematic motor. Jumps are not affected:
   - coyote time covers the leaving tick;
   - the jump buffer covers the landing tick;
   - the parity test's apex matches.

   The shape-cast fallback is not needed.
4. **Cost on desktop:** 200 dynamic bodies (boxes and circles) in a pile on a tile floor, plus the hero running and
   jumping, cost **0.52 ms per fixed step** (2 runs: 0.530 and 0.517 ms; 65 bodies awake, the rest asleep).
5. **Two motor bugs found and fixed during the spike:**
   - Dropping through a one-way platform: ground snapping raycast back onto the platform being left. While dropping,
     the motor now ignores one-way ground and does not snap.
   - Climbing down a ladder did not report the floor, so climbing never ended.

## Decision
- Keep F-032's design:
  - velocity-driven;
  - contacts one step behind;
  - zero friction, chamfer, snapping;
  - pushing slows by the mass ratio up to `maxPushMass`.
- **Change from F-032 (recorded there):**
  - `PlatformerBody.maxPushForce` becomes `maxPushMass`: the heaviest body the hero can push. A force cap made light
    crates feel sticky.
  - Climbing keeps the body dynamic (the kit sets its velocity, with gravity already off), so floors still stop it.
    A kinematic body would pass through static floors.
- **Emulator measurements** (done in I-870, 2026-11-29; F-036's performance section):
  - every level of the demo holds the API 23 emulator's frame cap (about 56.6 fps) with lighting and post-processing
    low or high, in debug and release builds;
  - the engine's work is 2.8–4.6 ms per frame.