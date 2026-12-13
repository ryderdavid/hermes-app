# Contract check: Android app vs the installed Hermes gateway

Checks that every call the app makes is one the **installed, unmodified** Hermes gateway accepts.

## Run

```sh
python3 apps/android/tools/contract-check/contract_check.py
```

Any `python3` works: the script re-runs itself under the interpreter the stock `hermes` launcher
uses (`~/.hermes/hermes-agent/.hermes/bin/hermes`), so it can import the gateway's own modules.
Nothing under `~/.hermes/hermes-agent` is written (bytecode writing is off).

Options:

- `--offline`: no live checks (only the static analysis).
- `--no-probe`: skip the live socket probes; the REST checks still run.
- `--quiet`: print only the summary.

Output: a readable table on stdout, plus `report.md` and `report.json` beside the script.

Exit status:

- `0`: every call is accepted.
- `1`: at least one call would be refused and its method is not in `gated.txt`.
- `2`: no refusals, but a call site could not be analysed. Usually a new wrapper: add a `ROUTES`
  or `KNOWN_FORWARDERS` entry in the script.

## What it checks

1. **Socket (JSON-RPC over `/api/ws`).** The script reads the Kotlin sources and finds every method
   the app sends, with the keys each call site puts on it. It includes keys added on the way:
   `session_id` from `SocketChatTransport.rpc`, and `profile`, which `GatewaySocket.call` adds when a
   profile is selected. It then imports the gateway's own modules and works out, per call site:
   - which part of the gateway answers it: the `/api/ws` read loop, the session authority
     (`gateway/session_controls.py`), or the legacy sidecar fallback (`tui_gateway/ws.py`,
     `ws_legacy_fallback.py`). If none does, the method is unknown (`-32601`);
   - keys the dispatcher refuses (canonical contract: `4001`; legacy: `4000`) and keys the handler
     refuses itself (read from its `set(params) …` checks);
   - required keys the app leaves out;
   - known refusals of a particular value (`VALUE_RULES`, for example `config.set key=model`).

   In the tables, `k?` means the key is sent only under a condition. Where keys cannot be read
   from the source, the row says `UNDETERMINED` instead of guessing.
2. **Live socket probes.** Every method found "unknown" whose name marks it as a read
   (`.list`, `.get`, `.status`, …) is sent once with `{}` to confirm the `-32601`.
3. **REST.** The app's dashboard calls (`:9120`) are matched against the gateway's live
   `/openapi.json` route table, and GET calls are also fetched. API-server calls (`:8642`) are
   checked with a GET only; `405` means the path exists. No call other than GET is ever sent.

Credentials come from `~/.hermes/.env` (`HERMES_DASHBOARD_SESSION_TOKEN`, `API_SERVER_KEY`) and
are never printed.

## `gated.txt`

`gated.txt` lists methods the app sends only after a capability check passes, one per line
(`#` starts a comment). A gated method is still reported, but it does not fail the check.

## After a Hermes update

Rerun the script after every `hermes update`, and after any change to the app's network code.
The gateway contract is imported live from the install, so nothing in this folder needs editing
for a new Hermes version. The exceptions:

- exit `2`: the app gained a new call wrapper. Add it to `ROUTES` or `KNOWN_FORWARDERS`;
- a value rule whose source pattern has gone: it switches off by itself.
