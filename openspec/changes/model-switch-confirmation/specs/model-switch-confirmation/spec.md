## ADDED Requirements

### Requirement: Confirm guarded model switches
The app SHALL ask the owner when the gateway answers a model switch with `confirmation_required`, and SHALL re-send the switch with the gateway's confirm token only after the owner agrees.

#### Scenario: Owner confirms
- **WHEN** the owner picks a model and the gateway asks for confirmation
- **THEN** the app shows the gateway's message, and on "Switch anyway" re-sends the switch with `payload.confirm` and shows the new model once it is accepted

#### Scenario: Owner declines or the switch fails
- **WHEN** the owner keeps the current model, or the switch fails
- **THEN** the model pill shows the model the chat still runs, not the pick
