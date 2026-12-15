# Composer: full-pill sparkle ripple

## Why
Tapping the folded composer pill draws a square grey block: only the inner text box is clickable, so
the ripple fills that rectangle instead of the pill. The owner also wants the Pixel touch effect, the
noise "sparkle" ripple that scatters out from the touch point (AOSP `RippleDrawable.STYLE_PATTERNED`).
Compose's `ripple()` draws through the platform `RippleDrawable`, which Samsung One UI renders as a
solid fill, so the owner's phones never show it.

## What changes
- The whole folded pill is the tap target (send and attach buttons keep their own taps), and its
  press indication is clipped to the pill's `CircleShape`.
- A new `sparkleRipple()` indication ports the AOSP `RippleShader` (AGSL, API 33+) with the
  platform's enter/hold/exit timing. Below API 33, and under reduced motion, it falls back to the
  Material 3 `ripple()`.

- The composer animates between folded and expanded (bead hermes-app-su6): `AnimatedContent` with a
  `SizeTransform` on `MotionScheme.expressive()` `defaultSpatialSpec` and a cross-fade on
  `defaultEffectsSpec`, bottom-anchored. Both states use the `extraLarge` shape (28 dp clamps to a
  stadium on the 52 dp pill), so the outline stays continuous.

## M3 Expressive components and tokens
- `Surface` (floating chrome colour/shadow/border as today), shape `CircleShape` (folded pill).
- Ripple colour: `LocalContentColor` at the M3 pressed state-layer opacity 0.10
  (Compose Material 3 `StateTokens.PressedStateLayerOpacity`); focus 0.10, hover 0.08.
- Motion: the platform ripple timing (450 ms FAST_OUT_SLOW_IN enter, 375 ms linear exit, 7 s noise
  loop) from AOSP `RippleAnimationSession` (a deviation from springs, recorded in design.md).

## Impact
- `ui/components/SparkleRipple.kt` (new), `ui/chat/Composer.kt` (folded pill).
- Bead: hermes-app-63c.
