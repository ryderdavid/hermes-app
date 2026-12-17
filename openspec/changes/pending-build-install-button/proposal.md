## Why

On 3.0.0-compose.96 the pending build card handed the APK to a bare `ACTION_VIEW`. The Fold also has
Termux for that type, so Android showed an app chooser, which closed itself when Hermes came back to
the front. The card had already counted the hand-off as "installed", so it showed Installed, never
retried, and one tap on Keep working hid the build everywhere for good. A failed dev-loop read hid
the card with no message. The owner asked for (hermes-app-mmb, request req_26db9e8262):

- "keep the install button fresh there until the version is detected", installing from the GitHub
  release asset the build now publishes;
- "an affirmative button that I can press that says, 'Install the new version.'", nothing automatic;
- "the needs you piece [should not be] fully dismissible unless it also exists in some other place".

## What Changes

- The pending build card's Ready state has one primary button, "Install the new version". Nothing
  downloads or installs until it is tapped (auto-install is removed). One tap downloads the APK from
  the offer's `apk_url` (GitHub) and falls back to dev-loop's `GET /offers/{id}/apk`, checks SHA-256
  and package, and opens Android's system package installer directly (never a chooser).
- The card counts as installed only when the phone runs the offer's versionCode or newer, re-checked
  whenever the app comes back to the front. Backing out of Android's installer leaves the button.
- Keep working, Dismiss and Not yet only take the card out of Home's Needs you. More > Development
  always shows the release card in every state with the same actions. Wrap up stays offered until
  the server records it (`POST /offers/{id}/wrapped`, `wrapped_at`).
- A small "Release notes" link opens the offer's `release_url`.
- A failed `/health` or `/pending` read shows an error line on Home and Development.

## Impact

- `app/src/main/java/com/ryderdavid/hermes/data/devloop/*`, `ui/devloop/OfferCards.kt`,
  `ui/devloop/DevelopmentScreen.kt`, `ui/home/HomeScreen.kt`, `data/workspace/Workspace.kt`.
- Reads the dev-loop 0.7.0 offer fields `apk_url`, `release_url`, `wrapped_at`; calls
  `POST /offers/{id}/wrapped` and `/installed` (older plugins answer 404; the app carries on).
