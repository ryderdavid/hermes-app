# Spec Delta

## Purpose
How finished app changes reach main and collect into one pending build. The owner approves that
build once, and the phone always gets the sum of everything finished so far.

## ADDED Requirements

### Requirement: Finished app changes merge into main
A dev-loop app card that passes its checks and runs on the test phone SHALL merge its branch into
`main` with a merge commit. Cards SHALL NOT produce owner-facing release builds, version bumps or tags.
Merges into `main` SHALL happen one at a time. The merged result SHALL pass the app checks before `main` moves.

#### Scenario: Card finishes cleanly
- **WHEN** an app card's checks pass and its debug build starts on the test phone
- **THEN** its branch is merged into `main` with a merge commit, and the change is recorded with the card id, bead and summary

#### Scenario: Main moved while the card worked
- **WHEN** `main` has commits the card's branch lacks
- **THEN** `main` is merged into the branch first, the checks run again on the result, and only then is the branch merged into `main`

#### Scenario: Conflict
- **WHEN** merging `main` into the branch conflicts
- **THEN** nothing on `main` changes and the card is told to resolve the conflict in its worktree and try again

#### Scenario: Main checkout not clean
- **WHEN** the main checkout has uncommitted changes
- **THEN** the merge is refused with that reason and `main` does not move

### Requirement: One pending build lists everything since the last approved build
The plugin SHALL report a pending build: the base (version and commit of the newest build the
owner approved), the current `main` commit, and every change on `main` since the base. A change is
listed with its card summary when a card merged it, or with its merge commit's subject otherwise.

#### Scenario: Several cards merged
- **WHEN** three cards merged since the approved build compose.83
- **THEN** `GET /pending` lists the three changes, base `3.0.0-compose.83`, and the `main` commit

#### Scenario: Nothing new
- **WHEN** `main` holds nothing beyond the base
- **THEN** the pending build has no changes and the app shows no approval card

### Requirement: Approving builds main once
`POST /pending/build` SHALL start one build of the current `main` commit in the background. The build
runs the checks, takes the next free version, builds and signs the release, and installs and starts
it on the test phone. Only then does it tag the version and return the version bump to `main`.
On success it SHALL record an offer that is already approved, and list the changes it contains. Only
one build SHALL run at a time.

#### Scenario: Build succeeds
- **WHEN** the owner taps "Build and install" with three pending changes
- **THEN** one version is built from `main`, tagged, and offered as approved, and its offer lists the three changes

#### Scenario: Change merged during the build
- **WHEN** a card merges into `main` while a build runs
- **THEN** that change is not in the build and stays pending for the next one

#### Scenario: Build already running
- **WHEN** `POST /pending/build` is called while a build runs
- **THEN** it answers `409` with the running build's state

#### Scenario: Build fails
- **WHEN** the checks, the release build, signing or the test-phone install fails
- **THEN** no tag is made and no version is used up, the changes stay pending, and the failed step and error are reported on the pending build

### Requirement: The app shows one approval card for the pending build
The app SHALL show one approval card when the pending build has changes. The card lists the changes
since the installed base, with "Not yet" and "Build and install". It SHALL show the build's progress
and failures. When the build's offer is ready, the card SHALL download it, check its sha256 and hand
it to Android's installer without a second approval.

#### Scenario: Not yet
- **WHEN** the owner taps "Not yet"
- **THEN** the card hides until another change is merged, and no change is dropped

#### Scenario: Installed
- **WHEN** Android's installer finishes
- **THEN** the card offers Keep working or Wrap up, and Wrap up covers every card in the build

#### Scenario: Leaving during a build
- **WHEN** the owner leaves the screen during a build
- **THEN** the app notifies when the build is ready to install or has failed
