## ADDED Requirements

### Requirement: MEDIA HTML artifacts render as inline previews
A finished assistant reply containing a `MEDIA:` `.html` or `.htm` path SHALL auto-download and render the document inline inside a chromeless `24.dp`-rounded sandboxed `WebView` preview with a floating Expand button that opens the full-screen workspace without re-downloading. `ArtifactPage` SHALL mount its `WebView` with `MATCH_PARENT` bounds via `HostedView` and sync the app's light/dark theme for documents declaring `<meta name="hermes-color-scheme" content="adaptive">`.

#### Scenario: Viewing an HTML artifact in chat
- **WHEN** an assistant reply finishes with a `MEDIA:/path/to/mock.html` line
- **THEN** the card downloads the HTML and displays it inline in a bounded rounded preview with an Expand button, falling back to a tap-to-retry card on error

#### Scenario: Expanding an inline HTML preview
- **WHEN** the user taps the floating Expand button on a loaded inline preview
- **THEN** the full-screen workspace opens immediately with pinch-zoom enabled and fills the viewport

### Requirement: Empty-state hero badge preserves square aspect ratio when the keyboard is open
`MessageState` SHALL keep its `Cookie9Sided` icon badge strictly square (`1:1` aspect ratio) and scale or scroll cleanly when vertical height is constrained by the soft keyboard, without flattening the badge or clipping the icon.

#### Scenario: Opening the keyboard on an empty chat
- **WHEN** the user opens a new empty chat and focuses the composer so the soft keyboard shrinks the transcript area
- **THEN** the empty-state badge remains a 1:1 square shape containing the round chat bubble icon without vertical distortion

### Requirement: Top-level screens use Google Photos-style enterAlways headers, a fixed navigation bar, and Fluent icons
Top-level destinations (`Home`, `Chats`, `Projects`, `More`) SHALL use Fluent-style icons (Regular when inactive, Filled when active) with a round chat bubble icon for Chats and chat rows, and an `enterAlways` top app bar that scrolls out of view on scroll down and returns immediately on scroll up. On compact screens, primary navigation SHALL appear in a fixed, edge-to-edge M3 navigation bar (no floating pill). Search SHALL be an icon in the top app bar on Home and Chats. Each screen SHALL show its own contextual Create FAB above the navigation bar: New chat on Home and Chats, New project on Projects, none on More.

#### Scenario: Header hides and returns
- **WHEN** the user scrolls a top-level list down and then briefly up
- **THEN** the top app bar slides out of view and slides back in on the upward scroll while the navigation bar stays fixed

#### Scenario: Search and Create placement
- **WHEN** the user switches between Home, Chats, Projects, and More in the fixed navigation bar
- **THEN** the Search icon sits in the top app bar on Home and Chats, and the Create FAB shows New chat on Home/Chats, New project on Projects, and is absent on More

#### Scenario: Wide screens keep the rail
- **WHEN** the window is medium width or wider
- **THEN** the navigation rail replaces the bottom bar without duplicate navigation or duplicate Create FABs
