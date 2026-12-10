# Deliver improvement news at once: stay connected, or Firebase (hc-ul2)

## Why

With the app closed, news of an improvement (a dev build is ready, Hermes has a question, a
build failed or reached main) arrives through a background check that Android runs about
every 15 minutes, and often later. The owner wants it within seconds, and wants two ways to
get that: one that needs nothing from Google, and Firebase for those who prefer it. "Build
both as extensions. I would personally use Firebase, but this way, I can offer a version
that does not depend on it."

The contract is `docs/push-protocol.md` (the same file lives in `hermes-agent`).

## What changes

- **One setting.** Settings, Notifications gains "Deliver updates" with one choice: Off (the
  15-minute check only), Stay connected, or Firebase. Each says its cost in one line.
  Firebase is shown only in a build that carries the Firebase extension, on a server that
  says it can send.
- **Stay connected** is in every build and uses no Google code. A foreground service keeps
  the app's process, and so the gateway socket the app already holds, alive while the app is
  closed. A `selfbuild.run` event then reaches the same code that notifies while the app is
  open. It shows a quiet ongoing notification, comes back after a restart of the phone or an
  update of the app, and stops when the setting is turned off.
- **Firebase** is an optional Gradle module, `:push-fcm`. It joins the build only when
  `app/google-services.json` exists. Without the file the APK holds no Firebase or Google
  Play services class. With it, choosing Firebase registers this phone with the gateway;
  a message from Google carries no text and only tells the app to check now.
- **The 15-minute check stays** as the fallback for both.
- **Nothing is told twice.** All three paths use the same record of what was already told.

## Impact

- New modules `:push-api` (the contract between the app and an extension; plain Android) and
  `:push-fcm` (Firebase; optional). APK names, output paths and existing Gradle tasks are
  unchanged.
- New permissions: `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`.
- `tools/mock` serves `/api/push`.
- Not in scope: push for turns, approvals or other notification kinds; iOS; UnifiedPush.
