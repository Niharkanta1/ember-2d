# ADR-024: Physics platformers through a motor seam and a Box2D bridge module

- Status: Proposed (2026-11-29), waiting for the developer's approval
- Date: 2026-11-29
- Context:
  - The developer wants a physics 2D platformer with beautiful lighting and environment. The hero should:
    - push crates;
    - stand and run on tumbling planks, seesaws and rope bridges;
    - swing on ropes;
    - float in water;
    - knock things over.
  - Today the platformer kit (F-015) moves the hero with Ember2D's kinematic collision (axis-aligned boxes, ADR-005), and `ember-box2d` (F-006B) simulates props. The two do not interact: ADR-005 keeps them separate, a Box2D crate does not block the hero, and the hero cannot push it.
  - Axis-aligned kinematic collision cannot represent a rotated plank, so "make Box2D bodies solid for the kinematic hero" cannot cover seesaws or tumbling crates.
  - Module rules (ADR-003, ARCHITECTURE rules 6–8):
    - genre kits depend only on `ember-core` and the shared kits;
    - `ember-box2d` is an optional engine module and must not depend on a kit;
    - nothing in the core depends on `ember-box2d`.
- Decision:
  1. **Motor seam in kit-platformer.** `PlatformerSystem` keeps all its feel logic: acceleration, coyote time, jump buffer, variable jumps, wall jumps, dash, ladders. It does movement and contact queries through a `PlatformerMotor` interface:
     - move and slide;
     - touching each side;
     - the ground below and its velocity;
     - dropping through one-way platforms;
     - overlapping entities (ladders).

     `CollisionMotor` wraps today's code, so existing games behave exactly as before.
  2. **A bridge module `kit-platformer-box2d`.** It depends on `kit-platformer` and `ember-box2d`, and holds `Box2dMotor`: the hero becomes a Box2D body with fixed rotation and zero friction, driven by velocity. Grounding, walls and platforms are read from Box2D contacts, so slopes, rotated planks, moving and rotating platforms, seesaws, and pushing crates with real mass come from the physics. ADR-003 allows a module here because it carries an optional native dependency.
  3. **`ember-box2d` grows a small body API**, so the bridge needs no Box2D types (ADR-013):
     - velocity get/set, impulses;
     - contacts per entity (normals, other entity, the other body's velocity at the contact);
     - one-way fixtures;
     - box and ray queries;
     - joints as components (revolute, distance, rope, prismatic, weld, wheel);
     - buoyancy zones;
     - breakable bodies.
  4. **Looks are separate engine features, each with its own spec:**
     - post-processing on the render-pass hook (F-034): bloom, colour grading, vignette, god rays;
     - custom sprite materials (F-035): wind sway, dissolve, emissive, water.
  5. **A new demo pulls all of it (ADR-018):** `demo-physics-platformer` (F-036).
- Alternatives:
  1. **Box2D bodies as kinematic solids for the hero:** rejected. Axis-aligned boxes cannot follow rotated bodies, and the hero would have no mass to push with.
  2. **A kinematic Box2D mirror body for the hero:** it pushes crates with infinite force and still leaves standing on rotated bodies unsolved. Rejected as the main model.
  3. **Putting the Box2D motor in `kit-platformer`:** rejected. It would force Box2D natives on every platformer and break the kit dependency rule.
  4. **Putting it in `ember-box2d`:** rejected. An engine module would then depend on a genre kit.
  5. **A separate physics-platformer kit duplicating `PlatformerSystem`:** rejected. Two copies of the feel logic would drift apart.
- Consequences:
  - **A new module:** `kit-platformer-box2d`, the 12th library module. Add it to ARCHITECTURE and PROJECT_STRUCTURE; its ArchUnit rules allow `kit-platformer` and `ember-box2d`.
  - **`PlatformerSystem` takes a motor;** the old constructor builds a `CollisionMotor`, so the existing demos are unchanged. A regression test replays the platformer demo's movement through both constructors.
  - **The kinematic platformer stays first-class:** precise, deterministic, no natives. Physics platformers opt in.
- Risks:
  - **Feel:** Box2D characters can feel floaty or sticky (wall friction, ground snapping on slopes, bouncing off corners). Mitigation: spike S-06 first, with the demo's levels as the measure; zero-friction hero fixtures; ground snapping and slope handling in the motor.
  - **Determinism:** Box2D is deterministic on one machine and build, not across platforms. Saves store positions, not replays.
  - **Android cost of many bodies:** S-06 measures 200 bodies plus lighting on the API 23 emulator; real-phone numbers come from the developer.
- Impacted specifications: F-015 (motor seam), F-006B (body API, joints, one-way, buoyancy, breakables), new F-032 to F-036.
