# Design: composer-sparkle-ripple

## Folded pill
The `clickable` moves from the middle `Box` to the pill's `Row`, before its padding, so the press
covers the full pill. Nested `IconButton`s (attach, mic, send) consume their own presses and show their
own ripples. `onClickLabel = "Expand composer"` stays.

The row's click has `indication = null` and a hoisted `MutableInteractionSource`; the sparkle is drawn
by `Modifier.indication` on a `Box` wrapping both the folded row and the expanded column inside the
`Surface`. A tap unfolds the composer on release, which removes the row on the next frame: on device
an indication on the row was never seen (screenrecord, 60 fps). On the wrapper, the wave keeps spreading
across the opening composer, clipped by the `Surface` to its current shape.

## Sparkle ripple
`SparkleRippleNode` (a `Modifier.Node` made by an `IndicationNodeFactory`) collects the interaction
source and draws one `RuntimeShader` per press, filling the node's bounds (the parent clip shapes it).
The shader is AOSP `frameworks/base/.../drawable/RippleShader.java` (android14-release) verbatim, with
`in_hasMask = 0`. Uniform set-up mirrors `RippleDrawable.createAnimationProperties`: origin is the
bounds centre, touch is the press point, radius is half the bounds diagonal (the shader scales by 2.3),
resolution is the bounds size, noise phase starts at the frame time.

Timing mirrors `RippleAnimationSession`: on press, progress 0 -> 0.5 over 450 ms
(`FastOutSlowInEasing`, the same cubic 0.4/0/0.2/1); the noise phase runs linearly over 7000 ms
(`MAX_NOISE_PHASE = 7000 / 214`). On release, progress 0.5 -> 1 over 375 ms linear, starting no
earlier than the end of the enter. Several presses can overlap; finished ones are dropped.
Focus and hover draw a plain state layer (0.10 / 0.08).

Layering: the node draws its waves before `drawContent()`, so the ripple sits on the composer's
background, under the text, icons, model pill and buttons (owner review, round 1: "below the controls").
Opaque controls such as the model pill hide the wave where they sit.

Fallback: API < 33 (no `RuntimeShader`) or animator duration scale 0 returns Material 3 `ripple()`.

## Decisions
- Sparkle colour: AOSP's default effect colour is white at 0x8D alpha, which is invisible on the
  light-theme floating chrome (`surfaceContainerLowest`). Dark theme keeps white 0x8D; light theme uses
  `LocalContentColor` at 0x8D alpha so the scatter reads.
- Scope: the composer (press on the folded pill, played across the expanding composer). The shared indication can be applied to other surfaces later;
  M3 components call `ripple()` directly, so an app-wide swap is a separate change.

## Fold motion (hermes-app-su6)
`AnimatedContent(targetState = isFolded, contentAlignment = BottomCenter)` inside the sparkle wrapper:
`fadeIn(effects) togetherWith fadeOut(effects) using SizeTransform(clip = true) { spatial }`, all
from `MaterialTheme.motionScheme` (the theme sets `MotionScheme.expressive()`). The `Surface` shape is
`extraLarge` in both states instead of switching to `CircleShape` when folded: on the 52 dp pill the
28 dp corners clamp to a full stadium, so the folded look is unchanged and no shape jump happens
mid-resize. Bottom alignment keeps the controls row (send at the end) in place while the field grows
above it. The unfold focus request waits one frame so the entering text field is attached.
Reduced motion: `snap()` for both specs.

## Material Expressive conformance
- Components: `Surface`, `IconButton`/`FilledIconButton` unchanged. Shape `CircleShape`; colours
  from `LocalContentColor`; state-layer opacities from Compose Material 3 `StateTokens`.
- Deviation 1, motion: the ripple uses the platform's fixed-duration timing, not `HermesSprings`. The
  touch ripple is defined by the platform (AOSP `RippleAnimationSession`), and matching it is the point
  of the change. Code comment in `SparkleRipple.kt`.
- Deviation 2, custom indication: no M3 component draws the patterned ripple on OEM builds that disable
  it; the custom node takes its colour from `LocalContentColor` and opacities from M3 state tokens.
- Deviation 3, light-theme sparkle colour (see Decisions).
- Deviation 4, layering: M3 state layers and `ripple()` draw over the content; this one draws under
  it, at the owner's request, so the controls stay crisp while the wave passes behind them.
- Reduced motion: falls back to `ripple()`, which Compose shows without animation at scale 0.
- Touch target: the folded pill is 52 dp tall, above the 48 dp floor.
