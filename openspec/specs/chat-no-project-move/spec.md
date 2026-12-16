# chat-no-project-move Specification

## Purpose
Make a chat's project membership visible and fixable from the chat itself: the title pill states "No project" when the chat is not in one, and the chat menu offers "Move to project…" to file it.

## Requirements

### Requirement: Title pill says when a chat has no project
The title pill's second line SHALL show "No project" with a folder-off icon when the chat has a stored session, its project lookup has finished, and it belongs to no project. It SHALL NOT show it while the lookup runs, when the lookup could not be made, or while a connection word shows. The chat menu's details card SHALL show a "No project" row in place of the folder row.

#### Scenario: Chat outside every project
- **WHEN** a stored chat's project lookup finishes without a project
- **THEN** the pill's second line reads "No project" and the menu's details show "No project"

#### Scenario: Lookup still running
- **WHEN** the chat's project lookup has not finished
- **THEN** the pill shows no "No project" segment

### Requirement: Move a chat to a project from the chat menu
The chat menu SHALL offer "Move to project…" (or "Move to another project…" when the chat has one) after Rename for a stored chat on the desktop gateway, opening a "Move to project" sheet of the active projects and a "No project" row, with the current choice checked.

#### Scenario: Chat outside every project
- **WHEN** the owner opens the chat menu of a stored chat with no project
- **THEN** "Move to project…" follows Rename and opens the sheet with "No project" checked

### Requirement: A pick files the chat with stock's sidebar edit
A pick SHALL send `session.mutate` operation `sidebar` with payload `project_membership` `{state: assigned, project_id}` or `{state: detached}`. On success the pill SHALL show the new project's folder and branch without reopening the chat; a refusal SHALL show as a header toast.

#### Scenario: Move into Hermes Android
- **WHEN** the owner picks Hermes Android in the sheet
- **THEN** the app sends `project_membership {state: assigned, project_id: p_b92482bc}` and the pill shows folder "hermes-app"

#### Scenario: Gateway refuses
- **WHEN** the gateway refuses the move (for example `invalid_project`)
- **THEN** a header toast says the chat could not be moved and the pill is unchanged
