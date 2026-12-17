## Context

Card t_72d15f3a (bead hermes-app-mmb), with the owner's three corrections on the card. Mock board:
https://mac-studio.tail1ed0e3.ts.net:8790/r/pending-build-install-t-2b4748eca8e250c4 (round 1).
dev-loop 0.7.0 (parent card t_8e4f2b06) adds `apk_url`, `release_url`, `wrapped_at` to offers and
the routes `POST /offers/{id}/wrapped` and `/installed`.

## Decisions

1. **State is derived, never remembered as progress.** `pendingCardState` decides Ready vs Installed
   from `installedVersionCode(pkg) >= offer.versionCode` only. `OfferProgress.HandedToInstaller` is
   shown as a hint line on Ready, nothing more. The installed version is read through a process-wide
   reader (`InstalledVersions.installed`, set by the app like `PendingBuildMemories`), so Home's Needs
   you count is right before any card is on screen.
2. **Two views of one card.** `DevLoop.pendingCard` is the card for Development (never hidden by local
   dismissals). `DevLoop.pendingNeedsYou` is that card filtered by `listedInNeedsYou(state, local,
   hiddenReady)`, and feeds Home and the badge.
3. **System installer only.** `AndroidOfferDevice.launchInstaller` resolves `ACTION_VIEW` for the APK
   type with `MATCH_SYSTEM_ONLY` and sets that package on the intent. If no system installer resolves,
   it fails with a reason instead of falling back to a chooser. Needs a `<queries>` entry for the
   intent (Android 11+ package visibility).
4. **GitHub first, plugin second.** `OfferInstallFlow` downloads `apk_url` (https only) with the plain
   OkHttp client (redirects to objects.githubusercontent.com are followed); check = SHA-256 equals the
   offer's and the package matches. On any failure the file is deleted and the plugin route is used
   with the existing header + SHA-256 + package check. A cached file that passes the check is reused.
5. **Wrapped is a server fact.** Wrap up posts `/offers/{id}/wrapped` and caches the id locally; the
   card is "wrapped" when `offer.wrappedAt != null` or the cache says so. Detecting installed posts
   `/installed` once per offer per process. Both are best effort (404 on older plugins).
6. **Read errors are state.** `DevLoop.loopError` holds the last `/health` (probe returned unknown) or
   `/pending` failure, cleared on the next success; a failed probe is retried when the app comes to
   the front.

## Calls made on autopilot
- A hidden Ready (done, not installed) card: hidden from Needs you until the app is next opened (kept in memory, not prefs) - "comes back on its own" with the least nagging; asked as the board's one decision.
- Installed but not wrapped, and new changes merged since: Waiting card ("N changes ready") with a quiet "Wrap up <version>" action - keeps both Build and Wrap up one tap away.
- Keep working on Development: same button as Home (only leaves Needs you), disabled once the card is already out of Needs you - "same actions as the Home card", and the board's frame 7.
- Installer route: resolved system `ACTION_VIEW` + `setPackage` rather than the PackageInstaller session API - the body allows either, and it is the smaller change.
- `apk_url` accepted only over https - an offer field must not send the phone to plain http.
