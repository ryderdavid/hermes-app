# Project Instructions for AI Agents

This file provides instructions and context for AI coding agents working on this project.

<!-- BEGIN BEADS INTEGRATION v:1 profile:minimal hash:6cd5cc61 -->
## Beads Issue Tracker

This project uses **bd (beads)** for issue tracking. Run `bd prime` to see full workflow context and commands.

### Quick Reference

```bash
bd ready              # Find available work
bd show <id>          # View issue details
bd update <id> --claim  # Claim work
bd close <id>         # Complete work
```

### Rules

- Use `bd` for ALL task tracking — do NOT use TodoWrite, TaskCreate, or markdown TODO lists
- Run `bd prime` for detailed command reference and session close protocol
- Use `bd remember` for persistent knowledge — do NOT use MEMORY.md files

**Architecture in one line:** issues live in a local Dolt DB; sync uses `refs/dolt/data` on your git remote; `.beads/issues.jsonl` is a passive export. See https://github.com/gastownhall/beads/blob/main/docs/SYNC_CONCEPTS.md for details and anti-patterns.

## Agent Context Profiles

The managed Beads block is task-tracking guidance, not permission to override repository, user, or orchestrator instructions.

- **Minimal**: Keep tool instruction files as pointers to `bd prime`; use the same conservative git policy unless active instructions say otherwise.
- **Team-maintainer**: Only when the repository explicitly opts in, agents may close beads, run quality gates, commit, and push as part of session close. A current "do not commit" or "do not push" instruction still wins.

## Session Completion

This protocol applies when ending a Beads implementation workflow. It is subordinate to explicit user, repository, and orchestrator instructions.

1. **File issues for remaining work** - Create beads for anything that needs follow-up
2. **Run quality gates** (if code changed) - Tests, linters, builds
3. **Update issue status** - Close finished work, update in-progress items
4. **Handle git/sync by active profile**:
   ```bash
   # Conservative/minimal/default: report status and proposed commands; wait for approval.
   git status

   # Team-maintainer opt-in only, unless current instructions forbid it:
   git pull --rebase
   git push
   git status
   ```
5. **Hand off** - Summarize changes, validation, issue status, and any blocked sync/commit/push step

**Critical rules:**
- Explicit user or orchestrator instructions override this Beads block.
- Do not commit or push without clear authority from the active profile or the current user request.
- If a required sync or push is blocked, stop and report the exact command and error.
<!-- END BEADS INTEGRATION -->

## Git authority (owner's standing instruction, 2026-12-09)

This repository is the Hermes Android app (`~/Code/hermes-app`, `origin` the private
`github.com/ryderdavid/hermes-app`). Work on it opts in to the **Team-maintainer**
profile, which overrides the "Conservative (default)" wording in the Beads block.

Once the app's checks pass, agents may do the following without asking:

- commit, and push branches;
- land work on `main`, the default branch, when the work calls for it, through the
  merge queue (see "Landing on main" below). It makes merge commits; do not squash and
  do not rebase away history, so any change can be rolled back;
- tag and publish a release, following the release steps in this file.

Tag every build that goes onto a device or into production, so there is
always a last working release to roll back to.

Still ask first: force-pushing or otherwise rewriting pushed history, and
deleting branches, tags or releases.

Never: push, open pull requests or publish anything to an upstream
repository.

If checks fail, do not commit to a shared branch, merge or release. Report
the failure.

## Build & Test

The native Jetpack Compose client for the Hermes gateway (`~/Code/hermes-agent`). It
started as `compose/` in `ryderdavid/hermes-android` (the Flutter app,
`~/Code/hermes-material`), became `ryderdavid/hermes-compose` on 2026-12-09, moved
into the Hermes repository as `apps/android/` with its history on 2026-12-10, and became
its own repository, `ryderdavid/hermes-app`, with its history (git filter-repo) on
2026-12-13. Commit ids changed at each move; tags kept their names. The monorepo copy
(`~/Code/hermes-agent/apps/android`) stays as an archive and takes no new app work. Older
ids map to monorepo ids in `~/Code/handoffs/hermes-monorepo-commit-map.txt`.

Every path in this file is relative to this repository's root. Run Gradle from it:

```bash
cd ~/Code/hermes-app
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug   # the checks
./gradlew :app:assembleRelease   # release APK; signs itself via `apk-sign` (app-release-unsigned-signed.apk)
```

- `local.properties` (gitignored) holds `sdk.dir`. A fresh worktree has none: write
  `sdk.dir=<home>/Library/Android/sdk` into it, or set `ANDROID_HOME`.
- The app targets the installed, unmodified Hermes gateway (`~/.hermes/hermes-agent`).
  `python3 tools/contract-check/contract_check.py --quiet` must exit 0: every call the app
  makes is one that gateway accepts (see `tools/contract-check/README.md`).
- The wire contracts shared with the gateway live in the Hermes repository
  (`~/Code/hermes-agent/docs/self-build-protocol.md`, `push-protocol.md`,
  `assist-protocol.md`). Code comments here that name those files, or `docs/self-build.md`,
  mean that repository's `docs/`. A change to anything both sides exchange needs a commit in
  each repository; land the gateway half first, then run the contract check.
- The app's checks are the three Gradle tasks above, plus the contract check.
- Release signing goes through the standalone `apk-sign` tool, not Gradle and not Hermes
  (since 2026-12-13; it was `hermes apk sign`). Source: `~/Code/HomeAgentic/apk-signer`; config
  and signing ledger: `~/.config/apk-signing`. The key lives outside every repository, its
  passwords in the macOS Keychain. `assembleRelease` signs `app-release-unsigned.apk` itself
  (task `hermesSignRelease`); by hand it is `apk-sign <apk>`. The signed
  file appears next to it as `app-release-unsigned-signed.apk`; its certificate
  SHA-256 must be `e0d6ddb5d4098972dcf88dfd23df5e01552874614762413ee00bb98fa405bb24`.
  Never look for, link, copy or read `key.properties` or a keystore. Gradle still
  honours a `key.properties` or `HERMES_KEY_PROPERTIES` if one exists, and never
  falls back to the debug key.
- Firebase push is an optional module, `:push-fcm`: it is in the build only when
  `app/google-services.json` exists (gitignored; never commit or print it). Without the
  file the APK has no Firebase code. `-PhermesFcm=false` leaves it out, `-PhermesFcm=true`
  fails if the file is missing; its own tests are `:push-fcm:testDebugUnitTest`. See
  `docs/self-build.md` in the Hermes repository, "Notifications". The file lives in the
  main checkout only (`~/Code/hermes-app/app/google-services.json`). In any other worktree,
  name it: `-PhermesFcmConfig=<that path>`. A release must carry the module: check that the APK is
  about 7.3 MB, not 7.0 MB, or that `./gradlew -q projects` lists `:push-fcm`.
- Debug installs as `com.ryderdavid.hermes_you.compose.dev`, release as
  `com.ryderdavid.hermes_you.compose`, beside the Flutter app.

## Landing on main

The merge queue (Hermes plugin `merge-queue`, `~/Code/HomeAgentic/hermes-merge-queue`) is the
only thing that merges into `main`. Every agent, Kanban card or interactive session, lands a
finished branch the same way:

1. Work on a branch in a worktree under `.worktrees/` (`dev/…`, `feat/…`, `fix/…`), commit
   everything, run the checks.
2. Queue it: Kanban app cards call `dev_merge_app_change` (dev-loop); anyone else calls
   `merge_enqueue(branch=…, summary=…)` or runs
   `hermes merge-queue enqueue <branch> --summary "<what changed>"`.
3. Wait for a final state: `merge_status(id)` or `hermes merge-queue status <id>`.
   `hermes merge-queue list` shows the whole line.

One entry at a time, the queue merges the branch onto the current `main` in its own worktree
(`.worktrees/merge-queue`), runs the full checks and the contract check on that exact commit,
fast-forwards `main` to it and pushes `main`. So:

- Never `git merge` into `main` by hand, and never fast-forward `main` to a branch.
- Never merge `main` into your branch to keep up while you wait. Do it only after the queue
  reports `conflict`: then merge `main` once, resolve the files it names, run the checks,
  commit, and queue again.
- A `failed` result with `checks failed` means `main` plus your branch does not pass;
  `~/.hermes/plugin-data/merge-queue/logs/<id>.log` has the full output.

## Releases

To see what is released and what is waiting: the latest tag (`git describe --tags --abbrev=0 main`)
is the last release; `git log --first-parent <that tag>..main` is what landed since; the app's
pending build card shows the app changes the phone does not have yet; `hermes merge-queue list`
shows what is still waiting to land. (`hermes release status` came from the retired Hermes fork
and is not a command on stock Hermes.)

Version N is `versionName = "3.0.0-compose.N"`, `versionCode = N` in `app/build.gradle.kts`.
Run every command from the repository root. The steps, in order:

1. **Is N free?** `tools/release/check-free.sh N` must pass. It refuses when N already has a
   tag here or on `origin`, a release on `ryderdavid/hermes-android`, or an APK in the releases
   folder. Two workers once both built version 20; this is the guard against that.
2. **Bump** `versionName` and `versionCode`; commit as `chore(compose): version 3.0.0-compose.N`.
3. **Checks:** `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`.
4. **Build and sign:** `./gradlew :app:assembleRelease`. The signed APK is
   `app/build/outputs/apk/release/app-release-unsigned-signed.apk` (see Build & Test for signing).
5. **Check the APK** with the SDK's build-tools (`apksigner` needs `java` on the `PATH`: add
   `$JAVA_HOME/bin`): `apksigner verify --print-certs <apk>` must show
   signer SHA-256 `e0d6ddb5d4098972dcf88dfd23df5e01552874614762413ee00bb98fa405bb24`, and
   `aapt2 dump badging <apk>` the package `com.ryderdavid.hermes_you.compose` and version N.
6. **Try it on the Fold8:** `adb install -r <apk>`, then
   `adb shell am start -n com.ryderdavid.hermes_you.compose/com.ryderdavid.hermes.MainActivity`
   (never `monkey`). It must open, connect and list chats. Do not publish a build that was not
   launched: compose.19 and compose.20 crashed at launch.
7. **Tag** `v3.0.0-compose.N` (annotated) on the commit the APK was built from, and push the tag.
8. **File the APK:** copy it to `~/Code/hermes-material-releases/hermes-compose-<version>.apk`.
9. **Publish for the in-app update check:** a pre-release named
   `3.0.0-compose.N (Compose rewrite, pre-release)` on `ryderdavid/hermes-android`, with the APK.
   The update check reads GitHub's public API without signing in, so it cannot see this private
   repository; the app keeps only `-compose.` tags from that list.
10. **Archive:** a release with the same APK and notes on this repository (`origin`).

- Release notes: changes since the last published build, source commit, APK SHA-256 and signer
  SHA-256.
- `hermes release app` and self-build's promote (`gateway/selfbuild/release.py` in the Hermes
  repository) do steps 1 to 5 and 7 to 10 themselves, once their settings
  (`selfbuild.repos.app`) name this repository instead of `~/Code/hermes-agent/apps/android`;
  until then, release by hand with the steps above. They use their own form of the guard: they push the branch and the tag and
  publish both pre-releases (`selfbuild.repos.app.publish_repos`). Neither installs on a phone, so
  step 6 is still to do after them.
- The main checkout (`~/Code/hermes-app`) stays on `main` with no changed files;
  the release commands refuse otherwise. Work in a worktree under `.worktrees/` (git-ignored) and land it on `main`
  through the merge queue ("Landing on main" above) once the checks pass. `hermes release land`
  and `hermes selfbuild submit` (which checks a branch, builds it for dev and shows it in
  Improvements; it reaches main on Promote) serve this repository only once the self-build
  settings name it, as above.
- The app's Hermes project was "Hermes Agent" (`hermes-agent-2`), which points at the Hermes
  repository; a project for this repository is still to be made. The old `hermes-compose`
  project is archived; its chats are kept.
- Dev-channel builds (self-build, `docs/self-build-protocol.md`): a debug build made with
  `./gradlew :app:assembleDebug -PhermesDevBuild=<n> -PhermesDevBead=<bead>` has
  `versionName` `<base>-dev.<n>` and the constant `versionCode` 30000000, so any dev
  build installs over any other. `BuildConfig.CHANNEL` is `dev` for debug and lab,
  `main` for release. They are published by the gateway to the dev channel only,
  never as a release.

## Architecture Overview

- `app/src/main/java/com/ryderdavid/hermes/` (package `com.ryderdavid.hermes`):
  - `core/`: models (transcript, requests) shared by data and UI.
  - `data/`: connections, REST clients, chat transports (gateway WebSocket
    JSON-RPC and OpenAI-compatible SSE), workspace, updates, voice.
  - `service/`: notifications, keep-alive foreground service, turn notifier.
  - `ui/`: screens by feature; `ui/theme` is the only place colours, type,
    shapes and motion are decided; `ui/components` holds shared widgets.
- `docs/gateway-protocol.md`: the gateway protocol this client speaks. The wire
  contracts shared with the gateway are in the Hermes repository (see Build & Test).
- `tools/mock`: HTML mocks.

## Conventions & Patterns

- New UI defaults to Material 3 Expressive (`openspec/specs/material-expressive-design`;
  the gateway's specs and this app's archived changes stay in `~/Code/hermes-agent/openspec`):
  Compose Material 3 Expressive components, theme tokens, `MotionScheme.expressive()`;
  record any deviation and its reason.
- Colours come from `MaterialTheme.colorScheme`; never hardcode colours outside `ui/theme`.
- OpenSpec owns requirements; Beads owns coordination. Any change to what a
  person sees or does goes through an OpenSpec change. Close a bead with
  `--reason "... spec: <change or requirement>"`, or `spec: none - <why>`. This repository
  has its own Beads board (prefix `hermes-app`, started 2026-12-13). The app's older beads
  (`hc-` and `hermes-agent-` ids) stay on the board of `~/Code/hermes-agent`; the stock-Hermes
  epic's history is `hermes-agent-i48d` there (`cd ~/Code/hermes-agent && bd show
  hermes-agent-i48d`).
  Label checks that need a phone `needs-device-check`.
- The Fold8 is the test device (adb over Tailscale).
