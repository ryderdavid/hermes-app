## 1. Restyle request cards (bead hermes-app-atr)
- [x] 1.1 Failing Robolectric tests: choice + Send answers, Send disabled until a choice, "Something else" text answers, Suggested tag, header tap opens the chat, approval buttons answer
- [x] 1.2 Pure `clarifyAnswer` with JUnit tests
- [x] 1.3 Restyle `RequestCard`: neutral surface, amber mark header with optional chat context, clarify connected list
- [x] 1.4 Home `NeedsYou` passes chat name and open action into each card
- [x] 1.5 Material Expressive conformance check against openspec/specs/material-expressive-design
- [x] 1.6 `testDebugUnitTest assembleDebug lintDebug` and contract check pass
- [x] 1.7 Device check on the test phone (light and dark, Home and chat): live clarify on RFCX40K712T (build 246bb96), pending, picked and answered states seen; a 4dp text offset found there is fixed with a bounds test
