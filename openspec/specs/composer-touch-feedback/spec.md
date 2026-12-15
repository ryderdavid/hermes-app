# composer-touch-feedback Specification

## Purpose
Touches on the composer pill draw a full-pill M3E sparkle ripple beneath the controls, so the composer gives clear, on-brand press feedback across every screen that hosts it.

## Requirements

### Requirement: Whole folded composer responds to touch
Tapping anywhere on the folded composer pill outside its attach, mic and send buttons SHALL expand
the composer, and the press indication SHALL cover the whole pill, clipped to the pill's shape.

#### Scenario: Tap the pill's edge
- **WHEN** the person taps the folded pill near its top edge, beside the placeholder text
- **THEN** the composer expands and the ripple is drawn across the pill inside its rounded ends, never as a square

#### Scenario: Tap send on the folded pill
- **WHEN** the person taps send on the folded pill
- **THEN** only send fires and the composer does not expand

### Requirement: Sparkle ripple on the composer pill
On API 33 and later, with animations on, the folded pill's press SHALL draw the patterned ripple:
a wave growing from the touch point with a noise sparkle ring, using the AOSP `RippleShader` and
`RippleAnimationSession` timing, whatever the OEM's own ripple style. Otherwise it SHALL draw the
Material 3 ripple.

#### Scenario: Press on a Samsung phone
- **WHEN** the person presses the folded pill on a One UI phone running Android 14
- **THEN** the sparkle wave expands from the touch point and fades after release

#### Scenario: Ripple sits under the controls
- **WHEN** the wave spreads across the opening composer
- **THEN** it is drawn on the composer's background, beneath the placeholder text, icons, model pill and buttons, never over them

#### Scenario: Reduced motion
- **WHEN** the animator duration scale is 0
- **THEN** the pill shows the standard Material 3 ripple instead
