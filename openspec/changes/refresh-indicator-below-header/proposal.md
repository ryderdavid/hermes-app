## Why

The pull-to-refresh spinner is pinned to the top of a content box that runs under the floating header, so at full pull and while refreshing it rests between the header pills, half inside the top-edge fade. The owner: "They should fully clear the fade."

## What Changes

- A shared `HeaderRefreshIndicator` in `ui/components` places the expressive pull-to-refresh loading indicator below the floating header (`LocalHeaderInset`, the same inset lists use for their top content padding), so it slides out from under the header and rests fully below the top fade.
- `HeaderScrim`'s fade height becomes a shared `headerFadeBottom()` so the indicator and its test measure against the real fade.
- `LoadContent` (shared by Chats, Projects list, Home, Settings, Workspace, Cron, Search), the project page, and Artifacts use it. The full project board keeps its own indicator: its box already starts below the header.

## Capabilities

### New Capabilities

### Modified Capabilities
- `material-expressive-design`: pull-to-refresh indicator placement under the floating header.

## Impact

`ui/components/Scaffolds.kt`, `ui/components/Loadable.kt`, `ui/projects/ProjectsScreen.kt`, `ui/artifacts/ArtifactsScreen.kt`; a Robolectric Compose test. No gateway or wire change.
