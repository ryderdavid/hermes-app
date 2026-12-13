# material-expressive-design

## Purpose

New UI in the Hermes Compose client defaults to the Material 3 Expressive spec. Carried over from the Flutter repository's material-expressive-default change on 2026-12-09; where it names Flutter code, the Compose equivalents are `ui/theme` and the Compose Material 3 Expressive components.

How UI in this app follows Material 3 Expressive. It covers building from the spec's components and
tokens, the source of every value, spring motion, accessibility floors, and deliberate deviations.
References:
- M3 Expressive overview: https://m3.material.io/blog/building-with-m3-expressive
- Motion: https://m3.material.io/styles/motion/overview/how-it-works and
  https://m3.material.io/styles/motion/overview/specs
- Colour roles: https://m3.material.io/styles/color/roles
- Type scale: https://m3.material.io/styles/typography/type-scale-tokens
- Shape: https://m3.material.io/styles/shape/corner-radius-scale
- Accessibility: https://m3.material.io/foundations/designing/color-contrast and
  https://m3.material.io/foundations/designing/structure

## Requirements

### Requirement: Expressive components and tokens first
New or changed UI SHALL be built from Material 3 Expressive components (Flutter Material or the
in-repo kit `lib/core/expressive/`) and the repository's tokens in `lib/core/theme/`: colour roles,
the type scale, `HermesRadius` and `HermesSprings`. A custom widget SHALL be used only where no M3
component does the job, and SHALL then be built from the same tokens.

#### Scenario: A new floating action
- **WHEN** a change adds a floating button that returns the chat to its end
- **THEN** it uses the M3 FAB (an extended FAB when it has a label) styled by the app theme, not a hand-built button

#### Scenario: No component fits
- **WHEN** a design needs an element M3 has no component for (for example the thread pill on the composer)
- **THEN** the custom widget takes its colours from colour roles, its text from the type scale, its corners from the radius scale and its motion from `HermesSprings`, and the change records it as a deviation

### Requirement: Values come from the spec or the kit, with a cited source
Sizes, gaps, corner radii, colours, durations and spring values in new or changed UI SHALL come from
the M3 Expressive spec, its reference implementations (Jetpack Compose Material 3, MDC-Android) or the
in-repo kit. The source SHALL be cited next to the value in code, or in the change's design.md where
the value is chosen.

#### Scenario: A component size
- **WHEN** code sets a progress track to 4 dp
- **THEN** a comment or the design names the source, for example MDC-Android `Widget.Material3.LinearProgressIndicator` `trackThickness`

#### Scenario: A value with no source
- **WHEN** a value has no spec, reference or kit source (for example a hand-tuned overlap)
- **THEN** it is recorded as a deviation with its reason

### Requirement: Spring motion
Motion in new or changed UI SHALL use the Expressive springs from `HermesSprings`: spatial springs,
which may overshoot, for position, size, scale and shape; effects springs, which never overshoot, for
opacity and colour. Fixed-duration easing SHALL be used only where the spec itself defines the motion
that way, such as an indeterminate progress loop.

#### Scenario: Element enters
- **WHEN** a floating button appears
- **THEN** its scale follows a spatial spring and its opacity an effects spring, with no fixed duration or cubic easing curve

### Requirement: Motion can be interrupted and reduced
An animation interrupted mid-flight SHALL continue from its current value and velocity, not restart.
Under reduced motion, elements SHALL change at once or only fade.

#### Scenario: Interrupted
- **WHEN** an element starts hiding while it is still appearing
- **THEN** it turns around from where it is, carrying its velocity, instead of jumping to the start of the hide motion

#### Scenario: Reduced motion
- **WHEN** the system asks for reduced motion
- **THEN** the element appears or disappears without a spring

### Requirement: Accessibility floors
New or changed UI SHALL meet these floors in light and dark themes, including the dynamic-colour and
seed schemes the app ships:
- text, including labels on chips and buttons, at least 4.5:1 against its background;
- graphics needed to understand the UI (icons, indicators, progress, state marks) at least 3:1
  against what they sit on;
- touch targets at least 48 × 48 dp;
- reduced motion honoured.

Colours SHALL be colour roles or theme tokens, not blends made at the call site.

#### Scenario: Status chip
- **WHEN** a chip shows warning text on a tinted background
- **THEN** the text measures at least 4.5:1 against that background in light and dark

#### Scenario: Small tap row
- **WHEN** a row inside a card can be tapped
- **THEN** its tappable area is at least 48 dp tall, even if it looks smaller

#### Scenario: Indicator on a container
- **WHEN** a loading indicator sits on a container colour
- **THEN** it uses the spec's indicator-on-container role pair and measures at least 3:1

### Requirement: Deviations are deliberate and recorded
A change MAY deviate from the M3 Expressive spec, but only on purpose. Each deviation SHALL be:
- recorded with its reason in the change's design.md, under "Material Expressive conformance";
- marked with a short code comment where it is implemented;
- listed when the work is reported.

A deviation found in existing UI and not fixed in the same change SHALL get its own bead.

#### Scenario: A slower indicator
- **WHEN** a change runs the indeterminate progress loop at duration scale 2 instead of the spec's 1
- **THEN** design.md and a code comment say so and why, and the report lists it

#### Scenario: Found but not fixed
- **WHEN** an audit finds a fixed-duration animation in a card that the change does not touch
- **THEN** a bead is filed naming the file, the current motion and the spring to use
