# Assist protocol (gateway `assist.*`, `gemini.ultra.*`)

The contract between the Compose client and the gateway for the intelligence round
(openspec `intelligence-round`). All methods are WebSocket JSON-RPC on the desktop gateway
socket. A gateway without a method answers `-32601`; the client then hides that feature and
never retries in a loop. Every method that calls a model is a long handler (off the reader
thread), uses the auxiliary model path (never the session's main model, never the session's
prompt cache) and has a hard deadline; on deadline or a malformed model reply it returns its
documented fallback, never an error.

## Settings

`assist.settings.get {}` → settings; `assist.settings.set {<partial settings>}` → settings.
Stored in the gateway config under `assist:`. Managed installs refuse `set` with 4006.

```json
{
  "route":   {"quick_model": {"provider": "…", "id": "…", "label": "…"} | null,
              "judge_model": {"provider": "…", "id": "…", "label": "…"} | null,
              "candidates": [{"provider": "…", "id": "…", "label": "…",
                              "subscription": true, "speed": "fast|balanced|deep", "available": true}]},
  "enrich":  {"eagerness": 2},
  "capture": {"mode": "off|suggest|auto", "wiki_path": "…", "available": true},
  "drift":   {"available": true},
  "mindmap": {"folder": "…", "available": true}
}
```

- `candidates` lists models the gateway can reach, subscription routes first (Claude
  subscription, ChatGPT/Codex sign-in, Google AI Ultra, Antigravity), then metered ones.
  `quick_model: null` means "the gateway picks": the fastest available subscription model.
- `enrich.eagerness` 0..4 (0 text only, 1 reserved, 2 balanced = today's guidance, 3 eager,
  4 showcase). It changes only the "How far to go" guidance of sessions created afterwards.

## Triage: one judge call per prompt

`assist.triage {session_id, text, want: ["route","drift"], attachments: 0, code_session: false}` →

```json
{
  "route": {"route": "main|quick|delegate", "tier": "trivial|lookup|moderate|deep|agentic",
            "confidence": 0.0, "reason": "≤ 80 chars, plain words",
            "source": "rule|judge|fallback",
            "quick_model": {"provider": "…", "id": "…", "label": "…"} | null},
  "drift": {"label": "continuation|elaboration|tangent|new_topic", "confidence": 0.0,
            "title": "≤ 6 words for the new topic", "short": false,
            "source": "rule|judge|fallback"},
  "elapsed_ms": 0
}
```

- A free rule pass runs first (length, code fences, "think hard"/"quick", attachments, first
  four turns never drift). Only unclear prompts reach the judge. One judge call answers every
  key in `want`.
- Deadline 2500 ms. Fallback: `route: main`, `drift: continuation`, `source: "fallback"`.
- `quick` means: this prompt alone can be answered well by the quick model with the chat's
  history. `delegate` means: the main model should stay in charge but hand the chore to a
  sub-agent (code chats). The gateway leaves the main model only when confidence ≥ 0.7.
- `short: true` marks a one-question aside; the client offers a side answer, not a branch.

## Running a routed turn

`prompt.submit` accepts `route: "quick" | "delegate"` (absent = today's behaviour).

- `quick`: this one turn runs on the quick model with the session's stored history, then the
  session's model is restored. The main model's history gains the exchange like any other.
- `delegate`: the turn runs on the main model with a model-only note asking it to hand the
  chore to `delegate_task` on the quick model and report the result briefly.
- The terminal event (`message.complete`) carries
  `answered_by: {provider, id, label, route}` for a routed turn, and stored assistant rows
  carry the same `answered_by` so history shows it again.

## Branch with context

`assist.branch {session_id, text, title?}` → `{stored_session_id, title, summary}`

Makes a new chat for a topic that left `session_id`. It does not copy the history: the new
chat starts with a model-only context note (a summary of the parent of about 150 to 300
tokens plus the parent's last two turns), never shown as a user row. The client then opens the
chat and sends `text` as its first message. `summary` is one line on the branch for the UI.
The new session records `session_id` as its parent the same way `session.branch_whole` does.

`assist.merge_back {session_id, parent_session_id}` → `{text}`: a summary of what the branch
concluded (≤ 120 words, plain prose) for the client to post into the parent as a quoted note.

## Wiki capture and wiki context

`assist.capture {session_id, since_row_id?}` →
`{items: [{id, title, kind: "fact|decision|howto|reference|idea", body_md, tags: [], confidence}], round_summary}`

At most 5 items, only things worth keeping beyond the chat (never secrets, never chit-chat);
an empty list is the normal answer for a round that taught nothing.

`assist.capture.save {session_id, items: [...]}` → `{saved: [{path, title}]}` writes each item
into the wiki's inbox following the wiki's own conventions (source chat recorded in
frontmatter) so the wiki skills ingest it. `assist.wiki.search {query, limit: 8}` →
`{hits: [{path, title, snippet}]}`. Chat sessions also get read-only model tools to search and
read the wiki, with one line of guidance on when to look there.

## Mind maps

A mind map is a Markdown note: frontmatter `hermes-mindmap: 1` (plus optional `fold` and
`side` maps keyed by node path), an `# H1` root, and a nested `- ` bullet list.

- `assist.notes.list {kind: "mindmap"}` → `{notes: [{name, title, modified_at, hash, nodes}]}`
- `assist.notes.get {kind, name}` → `{name, content, hash}`
- `assist.notes.put {kind, name, content, base_hash?}` → `{name, hash}`; `base_hash` that no
  longer matches answers 4090 with the current `{content, hash}` and writes nothing.
- `assist.notes.delete {kind, name}` → `{}` (moves the file to the vault's trash folder).
- `assist.mindmap.expand {root, path: ["…"], siblings: ["…"], children: ["…"], session_id?}` →
  `{children: [{text, note?}]}` 3 to 6 short phrases, none repeating a sibling or child.
- `assist.mindmap.from_chat {session_id}` → `{title, markdown}` the chat as a map outline
  (≤ 40 nodes, ≤ 4 levels).

## Google AI Ultra plan

`gemini.routes.get` gains

```json
"google_ai_ultra": {
  "labels": ["subscription"], "installed": true, "signed_in": false, "email": null,
  "expires_at": null, "default_model": "gemini-4-hydrogen",
  "models": [{"id": "gemini-4-hydrogen", "label": "Gemini 4 Hydrogen",
              "thinking_levels": ["low","medium","high","xhigh"], "default_level": "high"}],
  "paused_until": null, "pause_reason": null, "pilot_ends": "2027-01-09",
  "unavailable_reason": null
}
```

- `gemini.ultra.signin.start {}` → `{auth_url, port, state}`: the gateway host listens on
  `127.0.0.1:port`. The phone opens `auth_url`; Google redirects the phone's browser to
  `http://127.0.0.1:port/...`, which the app catches on its own loopback listener and forwards.
- `gemini.ultra.signin.complete {callback_url}` → the routes payload.
- `gemini.ultra.signout {revoke: false}` → the routes payload.

No payload ever carries a token, key or DPoP material.
