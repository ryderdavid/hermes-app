# Design

## Context

Today (`hermes-dev-loop/devloop/offers.py`, `Offers.build`) each app card builds a release from its own
worktree branch. It bumps `versionCode` from that branch's `build.gradle.kts`, tags it, and records an
`offered` offer. Any unanswered older offer becomes `superseded`. The app's `OfferApprovalCard` shows one
offer and approves it. Merges into `main` are done by hand. As of 2026-12-15, 8 approved builds come
from commits that are not on `main` (59, 62, 63, 65, 67, 68, 83, 84). Some of those commits are only
version bumps; others carry real changes (for example `feat/unified-work-list` for 83 and `dev/t_ebfb06b8` for 84).

## Goals / Non-Goals

**Goals:**
- `main` is the single source of builds. A build always contains every change finished before it started.
- One approval for any number of finished changes. Version numbers are used only by builds that ship.
- The owner is never offered a build that failed to install or start on the test phone.

**Non-Goals:**
- Choosing a subset of pending changes to build. To leave a change out, revert it on `main`.
- Pushing `main` to `origin` (only tags are pushed, as today).
- Changing how the owner's own phone installs (download, sha256 check, Android installer).

## Decisions

**1. Workers merge. A plugin tool does it, not the worker's own git commands.**
New tool `dev_merge_app_change(app_dir, card, summary, changes, bead?)`. In the card's worktree it
merges `main` into the branch, runs `GRADLE_CHECKS`, then takes a file lock in the plugin data dir.
Under the lock it re-checks that `main` is still an ancestor of the branch (if not, it releases the
lock and repeats, up to 3 times). In the main checkout (which must be clean and on `main`) it runs
`git merge --no-ff dev/<card> -m "Merge dev/<card>: <summary> (<bead>)"`. That merge always
fast-paths without conflicts, because the branch already contains `main`. It records the change
`{card, bead, summary, changes, merge_commit, merged_at}` in the store.
Alternative considered: approval does the merging. Rejected by the owner: conflicts would surface at
approval time on the phone, and `main` would not be "everything finished".
Alternative considered: workers run git themselves. Rejected: no shared lock, and a race on the main checkout.

**2. Pending is computed from git, not from the store alone.**
Base = the newest non-dry-run `approved` offer. Base point = `git merge-base main <base.commit>`.
Changes = first-parent commits in `base point..main`, minus `chore(compose): version` commits. A merge
commit recorded by decision 1 is shown with its card summary. Any other commit (a hand merge, a
direct commit) is shown by its subject. Hand-made changes are therefore never left out.
`GET /pending` → `{base:{version, commit}, main, changes:[{commit, title, card?, bead?, changes?}], build}`.

**3. The build runs in a dedicated detached worktree.**
`~/Code/hermes-app/.worktrees/release` is checked out detached at the `main` commit that was pending when
the owner approved. Next version N = max(highest `v3.0.0-compose.*` tag, `main`'s `versionCode`) + 1,
then `check-free.sh N`. Steps: checks, bump commit, release build, verify package and signer, test-phone
install (`adb -s RFCX40K712T install -r`, `am start`, `pidof`), tag, push the tag, file the APK, record
the offer as `approved` with `changes` and `cards`. Only after success does the bump return to `main`,
under the merge lock in the main checkout (fast-forward, or a merge commit if `main` moved). If the main
checkout is dirty, the tag stands, the failure is reported, and the next build still takes the next N
because N is computed from tags. Any failure before the tag leaves no tag and no bump on `main`.
It runs in a background thread. State `{state: building|failed|done, step, steps, started_at, main,
offer?}` is persisted in the store, so a gateway restart marks a running build `failed`
("interrupted") instead of leaving it stuck.
Alternative considered: build in the main checkout. Rejected: it would block hand work and could build
uncommitted files.

**4. App: the card is driven by `GET /pending`.**
`OfferApprovalCard` becomes `PendingBuildCard`, with states from the mock (board
`batched-app-delivery-one-app-206fb54e9637de88`): waiting → building → ready/installing → installed,
plus failed. "Not yet" is local: the app remembers the dismissed `main` commit and shows the card again
when `main` moves. Once the build's offer exists, the existing download → sha256 → installer flow runs
automatically. Polling: every 5 s while the card is on screen and a build runs. In the background, the
existing notification path fires on build `done` or `failed`. Wrap up sends one prompt that names every
bead in the offer's `cards`.

**5. Compatibility.**
`dev_offer_app_build` stays for hand releases but is removed from the app-worker skill. `GET /offers`
and the `apk` route are unchanged. The app keeps showing any leftover `offered` offer with the old card
until it is answered.

## Risks / Trade-offs

- [A broken change on `main` blocks every build] → Checks run before each merge, and a failed build
  reports its step. The app-worker skill tells the next worker to fix `main` first.
- [Merge lock held during a slow merge] → Checks run outside the lock; only the ancestor re-check and
  the merge are inside it.
- [Test-phone install inside a gateway route thread] → Each command has a timeout; only serial
  `RFCX40K712T` is allowed (hard-coded, same rule as the skill).
- [Hand work in the main checkout makes merges fail] → Fails loudly with "main checkout has
  uncommitted changes"; the worker blocks its card with that reason.

## Migration Plan

1. Audit the 8 approved builds not on `main`. For each, find the commits that are not version bumps
   and are not already on `main` (`git cherry`). Merge those branches into `main` by hand with merge
   commits, then run the checks. Until this is done, the first pending build would drop features that
   are on the phone today.
2. Ship the plugin (merge tool, pending routes, build runner) and the updated app-worker skill.
3. Ship the app's `PendingBuildCard` with one last old-style offer. From then on, the phone
   updates through pending builds.
Rollback: restore the old app-worker skill; offers and routes still work.
