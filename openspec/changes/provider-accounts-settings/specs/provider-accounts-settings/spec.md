## ADDED Requirements

### Requirement: Provider sign-ins and keys in Settings
The app SHALL offer a Providers and sign-ins screen that shows each sign-in provider and each model-provider API key the connected Hermes server knows, with whether it is set.

#### Scenario: Device-code subscription sign-in
- **WHEN** the user taps a provider whose flow is `device_code` and is not signed in
- **THEN** the app starts the sign-in on the server, shows the code and a button that copies it and opens the provider's page, and reports success once the server's poll says `approved`

#### Scenario: Terminal-only login
- **WHEN** the user taps a provider whose flow is `external`
- **THEN** the app shows the command to run on the server and does not attempt to sign in itself

#### Scenario: Saving an API key
- **WHEN** the user pastes a key and saves it
- **THEN** the app sends it once to `PUT /api/env` and never stores or displays the full value
