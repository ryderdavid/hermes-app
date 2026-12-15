## Why

On a Kanban card (`KanbanCardScreen`), focusing the "Steer the worker" / "Comment" field opens the keyboard over it: the card's list has no keyboard padding, so the field stays where it was, under the keyboard, and the owner types blind (hermes-app-ua0, seen on the test phone while checking hermes-app-nx5).

## What Changes

- The card's list ends above the keyboard while it is open (bottom padding = keyboard height minus the navigation-bar padding the screen already has), so its last item, the composer, can scroll above it.
- When the keyboard opens while the composer has focus, the composer is brought into view above the keyboard.

## Capabilities

### New Capabilities
- `kanban-card-screen`: the Kanban card's composer stays above the keyboard.

### Modified Capabilities

## Impact

`ui/boards/KanbanCardScreen.kt`, new `KanbanCardKeyboardTest`. No gateway or wire change.
