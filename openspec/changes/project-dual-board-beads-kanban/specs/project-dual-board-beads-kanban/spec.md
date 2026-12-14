# Project page dual board: Beads backlog + Kanban queue

## ADDED Requirements

### Requirement: M3E segmented Beads | Kanban switcher with live counts
The Project page Board header SHALL display an M3E segmented switcher toggling between **Beads** (with live open bead count) and **Kanban** (with live open Kanban task count).

#### Scenario: Switching between Beads and Kanban tabs
- **GIVEN** a project with a linked Kanban board
- **WHEN** the user taps the `Beads` or `Kanban` segment in the Board header
- **THEN** the Board section displays the selected view along with live counts for both tabs

### Requirement: Project Beads backlog with Work in chat and Run in Kanban DAG submission
The Beads tab SHALL group project beads into `Ready`, `Blocked`, and `Closed` buckets with priority badges (`P0`–`P4`), optional OpenSpec badges, **Work in chat**, and **Run in Kanban** actions. **Run in Kanban** SHALL submit the target bead and its unfinished dependencies and children in topological order as linked Kanban tasks on the project's Kanban board.

#### Scenario: Submitting a bead DAG to Kanban
- **GIVEN** a bead with unfinished dependencies and/or child beads
- **WHEN** the user triggers **Run in Kanban**
- **THEN** the planner computes a topological order placing all prerequisites before their dependents, creates linked Kanban tasks with `parents` wired to prerequisite task IDs, refreshes the board, and notifies the user

### Requirement: Dedicated Hermes Kanban autonomous worker queue
The Kanban tab SHALL focus on the active autonomous worker queue grouped into `Running`, `Queued`, `Review`, and `Done` columns with live counts.

#### Scenario: Viewing active worker queue
- **GIVEN** Kanban tasks in `running`, `ready`, `todo`, `review`, `blocked`, and `done` states
- **WHEN** the user views the Kanban tab
- **THEN** tasks are grouped into `Running`, `Queued`, `Review`, and `Done` with accurate counts

### Requirement: Tappable Bead Detail Sheet with child/dependency navigation
Tapping any bead SHALL open a Bead Detail Sheet displaying its description, topological build order, clickable dependencies and children, comments, OpenSpec badge (when present), and pinned **Work in chat** + **Run in Kanban** actions. Clicking a child or dependency bead SHALL navigate to that bead within the sheet and show a back arrow to return to the previous bead.

#### Scenario: Navigating into a child or dependency bead
- **GIVEN** the Bead Detail Sheet is open on a bead with dependencies or children
- **WHEN** the user taps a dependency, child, or build-order step
- **THEN** the sheet navigates to that bead and displays a back arrow that returns to the previous bead when tapped
