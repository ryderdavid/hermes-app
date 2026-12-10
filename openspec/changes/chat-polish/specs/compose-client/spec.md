## ADDED Requirements

### Requirement: Chat transcript scrolling has no spring placement animation
Transcript rows in `ChatScreen` SHALL scroll rigidly without `.animateItem()` placement springs so scrolling upward does not slide or bounce messages into place.

#### Scenario: Scrolling up in a chat
- **WHEN** the user scrolls up through an existing chat transcript
- **THEN** message rows move strictly with the scroll gesture without spring overshoot or flopping animations

### Requirement: App body typography uses Flutter Google Sans Flex spacing
`hermesTypography` SHALL set `bodyLarge` to `16sp / 22sp / +0.25sp`, `bodyMedium` to `14sp / 18sp / +0.125sp`, and `bodySmall` to `12sp / 15sp / +0.20sp` (and their emphasized counterparts), scaling size and line height proportionally with the user's text scale while keeping monospace letter spacing at `0sp`.

#### Scenario: Reading chat messages and composer input
- **WHEN** the user views chat prose, tool rows, and captions at default text scale
- **THEN** body text renders with the tightened Google Sans Flex line heights and letter spacing

### Requirement: Fenced code blocks render in a quiet rounded card with language and Copy
Assistant Markdown fenced code blocks SHALL render inside an `18.dp`-rounded `surfaceContainerLow` surface with a subtle hairline border, a muted language label when present, a Copy button, and `12.5sp / 18sp` syntax-highlighted monospace that fits the chat width with horizontal scroll for long lines.

#### Scenario: Viewing and copying a fenced code block
- **WHEN** an assistant reply includes a fenced code block (e.g. Kotlin or Bash)
- **THEN** it renders inside a rounded card with syntax highlighting, the language label, and a working Copy button

### Requirement: Chat composer folds into a single-row pill on scroll-up or tap-away and preserves drafts
Scrolling up in the transcript or tapping away from the composer SHALL fold the composer into a compact single-row pill showing the beginning of any drafted text with an ellipsis; tapping the pill SHALL unfold it with the full draft intact. Draft text and cursor selection SHALL live in `ChatController` so screen rotation, fold/unfold posture changes, and navigating away and back preserve the draft until sent.

#### Scenario: Folding with a draft and rotating the screen
- **WHEN** the user types a multi-line draft, scrolls up to fold the composer, and rotates or unfolds the device
- **THEN** the folded pill displays the start of the draft with an ellipsis, and tapping it restores the full draft and selection

### Requirement: Fullscreen surface workspace respects Android navigation bar insets
`SurfaceWorkspaceDialog` SHALL reserve bottom navigation-bar and IME insets on its content container so fullscreen HTML previews and workspaces do not draw behind system navigation controls.

#### Scenario: Viewing a fullscreen HTML preview with 3-button navigation
- **WHEN** the user expands an HTML preview in `SurfaceWorkspaceDialog` on a device with 3-button or gesture navigation
- **THEN** the WebView content ends cleanly above the system navigation bar

### Requirement: Headers hide on scroll
Every screen built on `HermesScaffold`, and the chat, SHALL use an `enterAlways` top app bar that scrolls out of view as content moves forward and returns as soon as it moves back. Form screens (`collapsible = false`) SHALL keep a pinned compact bar.

#### Scenario: Scrolling a chat
- **WHEN** the user scrolls toward newer messages in a chat
- **THEN** the header slides away, and scrolling toward older messages brings it back and folds the composer

#### Scenario: Editing a form
- **WHEN** the user edits a server or cron job and the keyboard scrolls a field into view
- **THEN** the compact header stays pinned

### Requirement: The chat composer floats over the transcript
In a chat, the composer SHALL float over the transcript as an elevated bubble (`6.dp` shadow, `3.dp` tonal elevation, hairline `outlineVariant` border). The transcript SHALL scroll under it, padded by its height, and fades SHALL soften content under the header and below the composer.

#### Scenario: Messages passing under the composer
- **WHEN** the user scrolls the transcript
- **THEN** messages pass under the floating composer through a fade, and the latest message rests just above it
