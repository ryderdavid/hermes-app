# Design

## Rules for this work

1. **Hermes is never patched.** Allowed: `~/.hermes/config.yaml`, `~/.hermes/.env`, plugins, hooks,
   skills, and things that run outside Hermes. `~/.hermes/hermes-agent` stays a clean checkout of
   upstream's stable channel.
2. **The app follows stock's contract.** Stock rejects a request with an unknown field (code 4001,
   `invalid_params`, with the field names). Treat each one as an app bug.
3. **Hide before port.** A feature with no stock backend is hidden behind a capability check first.
   Porting it to a plugin is a separate task, done only if Ryder wants the feature.
4. **Prefer a community plugin to our own code**, when it loads on the installed Hermes and does the
   job. Record the commit it is pinned to. Our own plugin is the fallback.
5. **Verify on the Mac before the phone.** Use the contract check and direct socket calls first;
   a device build is the last step of a fix, not the way to find the next bug.

## How the app reaches stock

| Need | Stock surface |
|---|---|
| Chat, sessions, approvals, subagents | socket `/api/ws` (JSON-RPC), ticket from `POST /api/auth/ws-ticket` |
| Models, cron, config | dashboard REST under `/api/` |
| Board, tasks, runs, steering | `/api/plugins/kanban/` and its `/events` socket |
| Bead for each card | our bridge plugin, `/api/plugins/<bridge>/` |
| Push, device tools | `hermes-mobile-app-connector` (`openapi.yaml` in the plugin) |
| Cards in the transcript | `hermes-rich-ui` directive format |

Sign-in: password login needs every cookie the login sets sent back (session plus binding).
The session token (`X-Hermes-Session-Token`, or `Authorization: Bearer`) is simpler and is what
stock intends for apps; the app gains a field for it.

## The contract check

Stock declares its socket contract in `tui_gateway/contracts/` (pydantic models, unknown keys
forbidden). The check:

1. lists every method name and parameter key the app sends (from the Kotlin sources);
2. loads stock's parameter model for each method;
3. reports methods stock lacks, and keys stock would reject.

It runs on the Mac against `~/.hermes/hermes-agent` and fails when a call that is not behind a
capability gate would be rejected. Its report is the work list for the chat and hide-features tasks.

## Capability gate

On connect the app asks `client.capabilities` and reads the plugin list. Each optional feature
(assist, self-build, scope cards, bead links, push) is shown only when its backend answered.
An unknown method error during a session also turns the feature off for that server.

## Bridge plugin (Beads to Kanban)

Follows Part 5 of the guide Ryder shared, kept to the minimum:

- ingress: `bd ready` → a Kanban card per ready bead, bead id in card metadata;
- worker start (`on_session_start`, only when `HERMES_SESSION_SOURCE=kanban`): claim the bead;
- write-back (`kanban_task_completed`, `kanban_task_blocked`): close or comment on the bead;
- a REST route the app reads for "which bead is this card".

Beads stays the source of truth for tasks, OpenSpec for requirements, Kanban for runs. The
completion gate (`openspec validate --strict` before a card may close) is a later step.
All `bd` and `openspec` calls go through one fixed-argument helper.

## Push relay

The stock connector posts `{title, body, kind, ...}` to `HERMES_MOBILE_PUSH_RELAY_URL` (https, or
http on localhost). Our relay accepts that and sends through the app's Firebase project. The
sending code comes from the fork's `gateway/push/`. It runs as its own small service.

## Device builds

Every build installed on a device is tagged (`device/fold-...`). Until the next real release the
version stays 47; the next release is 48, made with the repository's release steps and `apk-sign`.

## Risks

- **Community plugins are young.** `hermes-beads` has no stars and is days old; `openspec` was last
  pushed in August. Either may not load. Fallback: our bridge calls `bd` and `openspec` directly.
- **Message shapes may differ where names match.** The contract check covers requests; replies and
  events are checked by using each screen.
- **Stock updates itself.** A stock update can change the contract. The contract check is rerun
  after each update.
