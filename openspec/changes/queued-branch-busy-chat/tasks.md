## 1. Implementation
- [x] 1.1 Pending-branch state machine (`PendingBranch`) with unit tests: idle -> immediate; busy -> pending -> fires on idle with the pinned reply; cancel; refused -> retry once -> error
- [x] 1.2 Pinned cutoff: a queued branch always cuts through the pinned reply's row (never "whole chat")
- [x] 1.3 Chat screen: Branch on the last finished reply while running; pending row with Cancel; fire on idle; Threads sheet entry
- [x] 1.4 Checks: testDebugUnitTest, assembleDebug, lintDebug, contract check
- [x] 1.5 Test phone RFCX40K712T: branch while streaming, see pending, new chat opens after the turn with history through the pinned reply (needs-device-check)
