## ADDED Requirements

### Requirement: Every handed-over card starts in its project

Every card the app creates for a worker (Autopilot, Hand to a worker, New card) SHALL be assigned to
the worker profile, SHALL run in a `dir` workspace at the project's folder when the project has one,
and SHALL carry the any-project worker skill.

#### Scenario: Autopilot card starts

- **WHEN** the owner sends a request with Autopilot on from a project chat
- **THEN** the card is created assigned, with the project's folder as its workspace, and a worker starts it

#### Scenario: Hand to a worker in another project

- **WHEN** the owner hands a bead to a worker on a project other than the Hermes app
- **THEN** the card runs in that project's folder and lands through the merge queue

### Requirement: One open card per bead

Handing over a bead that already has an open (not done) card SHALL NOT create a second card. The
existing card SHALL be reused, and cards for beads that depend on it SHALL wait on it.

#### Scenario: Bead handed over twice

- **WHEN** the owner taps Hand to a worker on a bead whose card is still running
- **THEN** no new card is created and the app says the bead already has a worker card
