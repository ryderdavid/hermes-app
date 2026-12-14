# The Android app runs on unmodified Hermes

## Why

The fork (`local/epic-runner`) is about 940 commits and 1,500 files ahead of upstream. Its self-build
system is brittle and hard to use, and much of what it adds now exists upstream or as plugins. Ryder's
decision (2026-12-13): keep the Android app, drop the fork. The app adapts to stock Hermes; anything
stock lacks is added through extensions (plugins, hooks, skills), never by patching Hermes.

Running stock also lets Ryder use the first-party Google sign-in (Google AI Ultra plan) as shipped.

## State on 2026-12-13

Done before this change was written:

- Stock Hermes v1.0.3 is installed at `~/.hermes`. The fork's home is archived at
  `~/.hermes-fork-archive`. The fork's background services are unloaded and disabled.
- The stock gateway runs as a service, reachable at `https://mac-studio.tail1ed0e3.ts.net:9120`
  (Tailscale forward to `127.0.0.1:9120`), with password and session-token sign-in. The API server
  answers on the existing 8443 forward.
- Model: Google AI Ultra sign-in, `gemini-4-hydrogen`, low reasoning, for cheap testing.
- Release signing moved out of Hermes to the standalone `apk-sign` tool.
- Three app fixes are on the Fold (tags `device/fold-compose.47-stock-gateway-1` to `-3`): the
  suffixed session cookie, returning every sign-in cookie, and no `route` on a prompt without triage.

Known broken: sending a chat message still fails with `invalid_params`.

## What Changes

- **Chat works against stock.** The app sends only fields stock's contract accepts. Stock rejects
  unknown fields, so every fork-only field is found and removed or gated.
- **A contract check.** A script compares every request the app can send with stock's published
  contract, so mismatches are found on the Mac, not on the phone.
- **Fork-only features are hidden, not broken.** Self-build, scope decisions, key testing and any
  other screen with no stock backend are hidden when the gateway does not offer them.
- **Board and runs come from stock Kanban.** The project and board screens read
  `/api/plugins/kanban/` (board, tasks, runs, live events) in place of the fork's project-board calls.
- **Beads and OpenSpec through plugins.** Community plugins `hermes-beads`, `kanban-stream` and
  `openspec` are installed and checked. A small bridge plugin of ours links each Kanban card to its
  bead and writes results back to Beads.
- **Push through the stock mobile connector.** The app pairs with `hermes-mobile-app-connector`;
  a small relay of ours forwards its notifications to the app's Firebase project.
- **Rich cards.** The app renders the `hermes-rich-ui` card format natively, replacing the fork's
  surfaces.
- **Session-token sign-in** in the app, the route stock intends for app clients.
- **The app leaves the fork repository** for its own repository once it no longer needs fork code.

## Not in this change

- Project sandboxing and session scope. Tabled by Ryder; revisit as a separate change.
- Self-build. Replaced by the stock Kanban worker; its screens are removed, not ported.
- The Desktop app.
- Any patch to Hermes itself. If something truly needs one, it is written up for Ryder, not done.

## Owner decisions needed

1. Assist features (notes, mind maps, wiki capture, auto-route, auto-branch): keep as a plugin of
   ours, or cut? Until decided they are hidden on stock.
2. Signing approval: the fork asked Ryder before each signing from a chat. `apk-sign` does not.
   Bring the card back as a plugin, or leave it?
3. What to do with the fork repository and `~/.hermes-fork-archive` once the app is stable on stock.

## Capabilities

### New Capabilities
- `stock-gateway-client`: how the app connects to, and what it may ask of, an unmodified Hermes
  gateway and its plugins.

### Modified Capabilities
<!-- None. Fork capabilities (selfbuild-*, session-project-scope, project-access-control) are not
     changed here; they stop applying when the fork is retired. -->

## Impact

- App: this repository (written when it was `apps/android/` in `~/Code/hermes-agent`): network layer, chat, projects and board screens, settings, push.
- New, outside Hermes: bridge plugin under `~/.hermes/plugins/`, push relay, contract check script.
- Hermes: configuration and installed plugins only.
- Rollback: unload the stock service, rename `~/.hermes-fork-archive` back to `~/.hermes`,
  re-enable the old services (copies in `~/.hermes-fork-archive/launchagents-backup-20261213`),
  reinstall release 46 on the phone.
