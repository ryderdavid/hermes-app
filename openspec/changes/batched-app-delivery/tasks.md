# Tasks

Implementation plan for `batched-app-delivery`. Read proposal.md, design.md and
specs/app-delivery/spec.md first. Plugin repo: `~/Code/HomeAgentic/hermes-dev-loop` (tests:
`python3 -m unittest discover -s tests`, fake runner as in `tests/helpers.py` / `tests/test_offers.py`).
App repo: `~/Code/hermes-app` (checks: `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`
with the JAVA_HOME/ANDROID_HOME from CLAUDE.md). TDD for every behavioural task; one commit per task.

Review focus (each pinned by a test in its task):
- Two merges at the same time: second waits on the lock and still lands; `main` gets both (2.3).
- Main moves between check and merge: re-check repeats, never merges a branch missing `main` (2.3).
- Gateway restart mid-build: build shows `failed` "interrupted", next POST works (4.4).
- Base offer commit not on `main` (old feature-branch builds): pending uses the merge-base, lists nothing twice (3.2).
- Dirty main checkout at bump-return time: tag stays, error reported, next N still free (4.3).

## 1. Migration: everything on the phone is on main

- [x] 1.1 For each approved offer not on `main` (59, 62, 63, 65, 67, 68, 83, 84), list non-version-bump commits missing from `main` with `git cherry main <commit>`; record the list in a bead comment
- [x] 1.2 Merge each branch carrying real changes into `main` with `--no-ff` merge commits (resolve conflicts in a worktree), run the app checks, commit
- [x] 1.3 Verify: for every approved offer, `git cherry main <commit>` prints only version-bump commits

## 1b. Plugin follow-up: pending lists only what the phone lacks

- [x] 1b.1 Test + fix `Pending.view()`: skip a first-parent merge whose second parent is an ancestor of the base offer's commit (already on the phone)
- [x] 1b.2 Test + fix `Pending.view()`: skip commits that change nothing under `app/`, `push-fcm/`, `gradle/`, `*.gradle.kts`, `gradle.properties` (spec/beads-only commits are not app changes and must not raise a card)

## 2. Plugin: merge tool (`devloop/merges.py`)

- [x] 2.1 Test + implement `Merges.merge(app_dir: str, card: str, summary: str, changes: list[str] = [], bead: str | None = None) -> dict` returning `{ok, merge_commit, steps}` or `{ok: False, error, steps}`; refuses non-`.worktrees/<name>` dirs, dirty worktree, branch not `dev/*`
- [x] 2.2 Test: `main` merged into branch first; conflict -> `git merge --abort`, `{ok: False, error: "conflict: <files>"}`, `main` untouched; checks (`GRADLE_CHECKS`) run after that merge and their failure stops it
- [x] 2.3 Test + implement the lock (`fcntl` on `<data_dir>/main.lock`): ancestor re-check under the lock, up to 3 retries; dirty main checkout -> `{ok: False, error: "main checkout has uncommitted changes"}`; two concurrent merges both land
- [x] 2.4 Record `{card, bead, summary, changes, merge_commit, merged_at}` under `store["merges"]`; register tool `dev_merge_app_change` in `__init__.py`; commit

## 3. Plugin: pending build (`devloop/pending.py`)

- [x] 3.1 Test + implement `Pending.view() -> dict` = `{base: {version, commit} | None, main, changes: [{commit, title, card?, bead?, changes?}], build}` per design decision 2 (first-parent, version-bump commits skipped, card summary for recorded merges)
- [x] 3.2 Test: base commit not on `main` uses merge-base; no approved offer -> base `None` and changes since the latest `v3.0.0-compose.*` tag
- [x] 3.3 Route `GET /pending` in `dashboard/plugin_api.py` (`pending_view(lp=None)`); commit

## 4. Plugin: build on approval

- [x] 4.1 Test + implement `Pending.start_build(by: str) -> dict`: `409` while a build runs; `400` when there are no changes; otherwise persists `build={state: "building", main, started_at, steps: []}` and starts a daemon thread
- [x] 4.2 Refactor `Offers.build` steps into a function taking `(worktree, n)` reused by the pending build; detached worktree `.worktrees/release` reset to the pending `main` commit; N = max(tag N, main versionCode) + 1, then `check-free.sh`
- [x] 4.3 Test: steps order checks -> bump -> release -> verify -> test-phone install/start/pidof (serial `RFCX40K712T` only) -> tag -> push tag -> file APK -> offer `approved` with `changes` and `cards` -> bump back to `main` under the lock; failure before tag leaves no tag; dirty main at the last step keeps tag and reports
- [x] 4.4 Test: a store with `build.state == "building"` at plugin load becomes `failed` "interrupted"; route `POST /pending/build` (`build_view(payload, client, lp=None)`); commit

## 5. Plugin: skill and docs

- [x] 5.1 app-worker skill: replace steps 4-5 with debug install on `RFCX40K712T` (`.dev` package), then `dev_merge_app_change`; finish summary "merged into main; pending build has N changes"; on merge conflict resolve in the worktree and call again; never call `dev_offer_app_build`
- [x] 5.2 `docs/CLIENT.md`: `GET /pending`, `POST /pending/build`, offer fields `changes`/`cards`, the "What the app implements" section rewritten for the pending card; bump plugin version to 0.3.0; commit

## 6. App: client and card

- [x] 6.1 `data/devloop`: `PendingBuild` model + `DevLoopClient.pending()` / `startBuild()` with unit tests against JSON fixtures copied from CLIENT.md
- [x] 6.2 `DevLoop`: poll `/pending` (5 s while a build runs and the card is visible), "Not yet" stores the dismissed `main` commit, auto download -> sha256 -> installer when `build.offer` appears; unit-test the state machine (waiting, building, ready, installed, failed, dismissed until `main` moves)
- [x] 6.3 `ui/devloop/OfferCards.kt`: `PendingBuildCard` matching the approved mock round; old `OfferApprovalCard` kept only for leftover `offered` offers; Wrap up prompt names every bead in the build
- [x] 6.4 Notification on build `done` / `failed` via the existing offer notification path
- [ ] 6.5 Checks pass; device check on `RFCX40K712T`: merge two trial changes, one card shows both, build installs; commit
  - Done (t_1cfbfdf5): checks pass; debug build installs and starts on `RFCX40K712T`; with the live
    gateway still on dev-loop 0.2.0 (`/pending` 404) the app shows no pending card and no error, and the
    leftover `offered` offer keeps the old card.
  - Open: restart the gateway (routes of dev-loop 0.3.x), finish group 1, then see the pending card list
    the merged changes on the Development screen and run one real Build and install.

Notes (t_1cfbfdf5):
- The card also shows on Home under "Needs you" (where the old approval card was), not only on Development.
- A finished build counts as installed once Android's installer has it or the phone runs its
  versionCode or newer (`PackageManager`, `<queries>` for the release package); Keep working / Wrap up
  remember the offer locally so the card does not return.
- Off-screen notices go to `ServerNoticeNotifier` (channel `hermes_updates`, which carried self-build
  news); a running build is re-read every 5 s with a card on screen, every 15 s without.
- No auto-install while no card is on screen (Android blocks background installer launches); the
  notification sends the owner to the card, which then installs without a second tap.

## Workflow follow-up

- Update `~/Code/hermes-app/CLAUDE.md` Releases: owner builds come from `main` through the pending card.
- Archive this change after the owner installs the first pending build.
