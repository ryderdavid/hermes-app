# Proposal

## Why

Every dev-loop app card builds its own release APK from its own branch the moment it finishes. When
two cards finish before the owner taps Approve, the newer offer supersedes the older one and the
older change never reaches the phone (compose.55, .58, .64 and .66 were lost this way). Every card
also uses up a version number and a tag (84 and 85 were skipped for concurrent offers), and the
phone's build can be missing work that is on main, or contain work that is not. The owner wants
this rule instead: the latest build on the phone is always the sum of everything fixed so far.

## What Changes

- App workers stop making release builds. A finished app card checks its change, installs a debug
  build on the test phone, then merges its branch into `main` (merge commit, history kept).
- The dev-loop plugin keeps a pending build: every change merged into `main` since the build the
  owner last approved, each with the card's summary.
- The approval card in the app shows that pending build ("3 changes ready to install") with
  "Not yet" and "Build and install". Approving starts ONE build from `main`: checks, version bump,
  signed release, test-phone install, tag. It then downloads and installs the same way Approve does
  today.
- **BREAKING** (dev-loop client contract): new routes `GET /pending` and `POST /pending/build`. Offers
  made by a pending build are created already approved. Cards no longer create `offered` offers,
  so new offers are never `superseded`. The old routes still serve past offers.
- Wrap up after install covers every card in the build.

## Capabilities

### New Capabilities
- `app-delivery`: how finished app changes reach main, how they collect into one pending build,
  and how the owner approves, builds and installs that build from the phone.

### Modified Capabilities
- None.

## Impact

- `~/Code/HomeAgentic/hermes-dev-loop`: new merge tool for workers, pending-build store and routes,
  background build runner, the app-worker skill, `docs/CLIENT.md`.
- `~/Code/hermes-app`: `data/devloop` (client, models, install flow), `ui/devloop/OfferCards.kt`
  and the Development and Home screens that show the card; the release rules in `CLAUDE.md`.
- Git: `main` becomes the only branch builds come from. Branches whose builds are on the phone but
  not on `main` must be merged once, before the first pending build (see design, Migration).
