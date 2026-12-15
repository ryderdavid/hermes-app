# composer-fold-motion Specification

## Purpose
The composer folds into a pill and unfolds into the full editor with Material 3 Expressive spring motion, growing upward from a fixed bottom edge, so the send control never jumps and reversals mid-animation stay smooth.

## Requirements

### Requirement: Composer folds and unfolds with spring motion
When the composer changes between the folded pill and the expanded composer, its height SHALL follow
the Material 3 Expressive default spatial spring and the two layouts SHALL cross-fade on the default
effects spring, anchored to the bottom so the composer grows upward. An interrupted change SHALL turn
around from its current size.

#### Scenario: Tap to unfold
- **WHEN** the person taps the folded pill
- **THEN** the composer grows from the pill's height to the expanded height over several frames, never in one frame, and the text field takes focus

#### Scenario: Scroll folds it back
- **WHEN** the chat scrolls and folds the expanded composer
- **THEN** it shrinks back to the pill with the same motion

#### Scenario: Reduced motion
- **WHEN** the animator duration scale is 0
- **THEN** the composer switches between folded and expanded at once
