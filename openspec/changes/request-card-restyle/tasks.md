## 1. Restyle request cards (bead hermes-app-atr)
- [x] 1.1 Failing Robolectric tests: choice + Send answers, Send disabled until a choice, "Something else" text answers, Suggested tag, header tap opens the chat, approval buttons answer
- [x] 1.2 Pure `clarifyAnswer` with JUnit tests
- [x] 1.3 Restyle `RequestCard`: neutral surface, amber mark header with optional chat context, clarify connected list
- [x] 1.4 Home `NeedsYou` passes chat name and open action into each card
- [x] 1.5 Material Expressive conformance check against openspec/specs/material-expressive-design
- [x] 1.6 `testDebugUnitTest assembleDebug lintDebug` and contract check pass
- [ ] 1.7 Device check on the test phone (light and dark, Home and chat) with an evidence board. Build installed and running on RFCX40K712T; a live pending request is not yet seen on a device (none waiting); evidence uses Robolectric renders
