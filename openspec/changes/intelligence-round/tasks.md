## 1. Contract and data (hc-2ri)

- [x] 1.1 `docs/assist-protocol.md`; branch links carry auto, summary, anchor, trigger, merged-back
- [x] 1.2 Assist models, drift policy, phone choices (DataStore), gateway client; `prompt.submit route`, `answered_by` on events and stored rows
- [x] 1.3 Controller: judged send, topic move, branch offer, wiki capture; unit tests for triage parsing, drift rules, answered-by, settings

## 2. Chat UI (hc-2ri)

- [x] 2.1 Route line with "Ask <main model>", branch offer row, capture card, "Choosing a route" status
- [x] 2.2 Auto-route switch at the top of the model sheet; "Auto · <model>" pill
- [x] 2.3 Auto-branch: link recorded, child opened with the message, "Started for you" and Undo
- [ ] 2.4 Branch map sheet and header button; merge back
- [ ] 2.5 "Map this chat"

## 3. Settings (hc-2ri)

- [x] 3.1 Settings > Intelligence: eagerness tuner, auto-route, quick model, branch mode, capture mode; calm state without assist
- [ ] 3.2 Gemini screen: Google AI Ultra group and sign-in

## 4. Mind maps (hc-2ri)

- [ ] 4.1 Data: model, Markdown, tidy layout, edits, store, assist, exports
- [ ] 4.2 Screens: list, canvas, outline; navigation entry

## 5. Gateway (hermes-agent)

- [ ] 5.1 `assist.*` service with rule pre-filter, judge, branch, capture, notes, mind map; eagerness in the guidance text
- [ ] 5.2 Google AI Ultra provider backport, off by default pending the owner's decision on the fork notice

## 6. Verify

- [ ] 6.1 Unit tests, assembleDebug and lint pass on the merged branch
- [ ] 6.2 Emulator pass against the mock dashboard with screenshots
- [ ] 6.3 M3 Expressive conformance check; deviations recorded in the proposal
- [ ] 6.4 On the Fold8 against the live gateway (needs-device-check)
- [ ] 6.5 How-to document
