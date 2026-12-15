# m3e-text-fields Specification

## Purpose
Every text input in the app uses one shared tonal, rounded HermesTextField with a focus ring, replacing boxy outlined fields so inputs match Material 3 Expressive across screens.

## Requirements

### Requirement: Tonal rounded text inputs
Every Material text input in the app SHALL be the shared `HermesTextField`: a tonal filled
container (`surfaceContainerHighest`) with no outline or underline at rest, corners from the shape
scale (`extraLarge` stadium for single-line fields and composers, `large` for multi-line form
fields), and no stock `OutlinedTextField`.

#### Scenario: Steer the worker
- **WHEN** the owner opens a Kanban card with a running worker
- **THEN** the "Steer the worker" comment field is a tonal stadium pill beside the round send button, not a thin-outlined rectangle

#### Scenario: A form dialog
- **WHEN** the owner opens a form such as New project or New cron job
- **THEN** its fields are tonal rounded containers with their labels inside the fill

### Requirement: Clear focus and error state
A focused `HermesTextField` SHALL draw a 2 dp ring in its accent colour (primary unless the screen
passes another role) around the container only, and a field in error SHALL draw the ring in the
`error` role; supporting text stays outside the ring.

#### Scenario: Focus
- **WHEN** the owner taps a field
- **THEN** a 2 dp primary ring appears around the field and the label takes the accent colour

#### Scenario: Error
- **WHEN** a field is marked in error (for example an invalid server URL)
- **THEN** the ring and supporting text use the error colour
