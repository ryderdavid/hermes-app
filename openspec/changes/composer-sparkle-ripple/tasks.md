## 1. Composer sparkle ripple (bead hermes-app-63c)

- [x] 1.1 Unit tests: ripple timing helpers (enter/exit progress, exit delay, noise phase) and a Robolectric tap test that a tap on the folded pill's edge calls onUnfold while send does not
- [x] 1.2 `SparkleRipple.kt`: AGSL port of AOSP RippleShader + IndicationNodeFactory, ripple() fallback below API 33 / reduced motion
- [x] 1.3 Folded composer: clickable on the whole pill Row; `sparkleRipple()` drawn on a wrapper so it survives the unfold
- [x] 1.4 Material Expressive conformance check against openspec/specs/material-expressive-design
- [x] 1.5 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` and contract check
- [x] 1.6 Device check on RFCX40K712T: frames of the sparkle mid-press, light and dark; evidence board (fallback path below API 33 / reduced motion not seen on device)

## 2. Composer fold motion (bead hermes-app-su6)

- [x] 2.1 Robolectric test: mid-transition the composer's height is between the folded and expanded heights (fails on the one-frame swap)
- [x] 2.2 `AnimatedContent` + `SizeTransform` on motionScheme spatial/effects specs, `extraLarge` shape in both states, snap under reduced motion
- [x] 2.3 Material Expressive conformance check
- [x] 2.4 Device check on RFCX40K712T: unfold and scroll-fold recorded at 60 fps; evidence board round
