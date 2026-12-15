## 1. Join

- [x] 1.1 Read `Bead: <id>` from any body line, ignoring trailing text (WorkerCards.beadCandidates)
- [x] 1.2 Project target carries the project folder and the shared default board
- [x] 1.3 Controller adds the shared board's folder+bead cards and workers, tagged with their board
- [x] 1.4 Controller listens to the shared board's events
- [x] 1.5 Open card / Watch live use the card's own board

## 2. Verify

- [x] 2.1 Unit tests: WorkListTest, ProjectKanbanBoardTest, KanbanBoardControllerTest
- [x] 2.2 Test phone: debug build installs and runs; Work list loads and joins running cards (no open default-board card existed to show live; covered by controller tests)
