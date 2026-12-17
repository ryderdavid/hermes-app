# app-delivery Specification

## Purpose
How a finished dev-loop build reaches the owner's phone: the pending build card's install button, the GitHub-first verified APK download with a Hermes fallback, the hand-off to the system package installer, and keeping the card reachable until the phone runs the offered version.

## Requirements

### Requirement: The owner installs a finished build with one button
When the pending build is done and this phone runs an older version of the offer's package, the
pending build card SHALL show one primary button labelled "Install the new version". The app SHALL
NOT download or install anything until the owner taps it.

#### Scenario: Build done
- **WHEN** `GET /pending` reports a done build whose offer's versionCode is above the installed one
- **THEN** the card shows "Install the new version" and nothing is downloaded

### Requirement: The install comes from GitHub and is checked
One tap SHALL download the APK from the offer's `apk_url` when it is set, and otherwise (or when that
download or its check fails) from the plugin's `GET /offers/{id}/apk`, saying so in one line.
Nothing SHALL reach the installer unless its SHA-256 equals the offer's and it is the offer's
package. The APK SHALL go to the system package installer directly, never to an app chooser.

#### Scenario: GitHub copy unavailable
- **WHEN** the offer has no `apk_url`, or the GitHub download fails its check
- **THEN** the app downloads from the plugin, shows "GitHub copy unavailable, installing from Hermes", and checks that file the same way

#### Scenario: Another app handles APKs
- **WHEN** another app on the phone also opens APK files
- **THEN** Android's system package installer opens directly, with no chooser

### Requirement: The card counts as installed only when the phone runs the version
The card SHALL show the build as installed only when the installed versionCode of the offer's
package is at least the offer's versionCode, checked again whenever the app comes back to the front.
Handing the file to Android's installer SHALL NOT count as installed. The card SHALL be derived from
`GET /pending` and the installed version, so it survives leaving the screen and restarting the app.

#### Scenario: Owner backs out of the installer
- **WHEN** the owner leaves Android's installer without installing
- **THEN** the card still shows "Install the new version"

#### Scenario: Owner installs
- **WHEN** the installer finishes and the owner returns to the app
- **THEN** the card shows the version as installed with Keep working and Wrap up

### Requirement: The release card is never unreachable
Keep working, Dismiss and Not yet SHALL only take the pending build card out of Home's Needs you.
More > Development SHALL always show the release card in its current state (waiting, building,
ready, installed, wrapped up, failed) with the same actions, and it SHALL NOT be dismissible there.

#### Scenario: Keep working
- **WHEN** the owner taps Keep working on Home
- **THEN** the card leaves Needs you and Development still shows it with Wrap up

### Requirement: A dismissed release card comes back when it needs action
The card SHALL come back to Needs you when a new build finishes, when `main` moves, or when the app
is next opened while a done build is still not installed.

#### Scenario: Dismissed before installing
- **WHEN** the owner hides a done, not installed build from Needs you and later reopens the app
- **THEN** Needs you lists it again with "Install the new version"

### Requirement: Wrap up stays offered until the server has it
Wrap up SHALL stay offered until the server records the wrap-up for that offer (`wrapped_at`).

#### Scenario: Data cleared
- **WHEN** the app's data is cleared and the app reopened
- **THEN** whether the build was wrapped up comes back from the server

### Requirement: A failed dev-loop read is shown
When reading the plugin's `/health` or `/pending` fails for a reason other than the plugin being
absent, Home and Development SHALL show why in one line instead of silently showing no card.

#### Scenario: Pending read times out
- **WHEN** `GET /pending` fails with a timeout
- **THEN** Home shows the reason under Needs you and Development shows it on its screen
