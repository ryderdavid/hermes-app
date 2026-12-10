## ADDED Requirements

### Requirement: One setting chooses how improvement news is delivered
Settings, Notifications SHALL show a group "Deliver updates" below the notification kinds with exactly one selected choice: "Off", "Stay connected", and "Firebase". Each choice SHALL state its cost in one line; "Stay connected" SHALL read "Keeps a small connection open. Shows a quiet ongoing notification." Selecting a choice SHALL apply it with no further step. The default SHALL be "Off". The group SHALL be disabled while the "Improvements" notification kind is off. The choice belongs to this phone and SHALL NOT travel in a config backup.

#### Scenario: Picking Stay connected
- **WHEN** the person selects "Stay connected"
- **THEN** it is selected at once and the ongoing notification "Staying connected" appears

#### Scenario: Improvements notifications are off
- **WHEN** the "Improvements" kind is switched off
- **THEN** the three choices are disabled and no connection is kept

### Requirement: Firebase is offered only where it can work
"Firebase" SHALL be shown only when the build carries a push extension that has a configuration for this app's package AND the current server's `GET /api/push` reports `providers.fcm.available` true. A server without `/api/push` (404) SHALL offer only "Off" and "Stay connected". When "Firebase" is the stored choice but is not offered on the current server, the row SHALL stay visible, disabled, and say "Not available on this server. The 15-minute check is used."

#### Scenario: A build without the extension
- **WHEN** the app was built without `app/google-services.json`
- **THEN** only "Off" and "Stay connected" are shown on every server

#### Scenario: A gateway that cannot send
- **WHEN** the build has the extension and the gateway answers `fcm.available: false`
- **THEN** "Firebase" is not shown

### Requirement: Stay connected delivers within seconds with the app closed
While "Stay connected" is selected the app SHALL run a foreground service that keeps the gateway socket of the last-used server open, using the workspace's own socket and reconnect rules and opening no second connection. A `selfbuild.run` event received this way SHALL produce the same notification as with the app open, once. The service SHALL keep running after the app is swiped away, SHALL return after the phone restarts and after the app is updated without the app being opened, and SHALL reconnect after the network changes. Its ongoing notification SHALL be silent, on its own low-importance channel "Staying connected", and SHALL say whether it is listening or reconnecting and to which server. Selecting another choice SHALL stop the service and remove the notification.

#### Scenario: A build becomes ready while the app is closed
- **WHEN** "Stay connected" is on, the app has been swiped away, and a run reaches `ready`
- **THEN** "Update ready on dev" is posted within seconds

#### Scenario: After a restart of the phone
- **WHEN** the phone restarts with "Stay connected" on and a run became ready meanwhile
- **THEN** the service starts without the app being opened and the run is notified once

#### Scenario: Turning it off
- **WHEN** the person selects "Off"
- **THEN** the service stops and its notification is gone

#### Scenario: A server without a live connection
- **WHEN** the current server has no gateway socket
- **THEN** the row says "This server has no live connection, so the 15-minute check is used."

### Requirement: Choosing Firebase registers this phone with the gateway
Selecting "Firebase" SHALL obtain a registration token and `PUT /api/push/devices/{device_id}` with `provider` "fcm", the token, the app's package name, the phone's model name and the build's Firebase `project_id`. The device id SHALL be random, made once per install, and match `[A-Za-z0-9_-]{8,64}`. The choice SHALL be stored only after the gateway accepts; a refusal SHALL be shown in the gateway's words and SHALL leave the previous choice. The app SHALL register again when Firebase issues a new token and once a day while the choice is "Firebase", and SHALL register with another server when it is opened and offers Firebase. Leaving "Firebase" SHALL `DELETE` the device at every registered server and delete the token on the phone. No token SHALL be created before "Firebase" is chosen.

#### Scenario: Accepted
- **WHEN** the person selects "Firebase" and the gateway answers 200
- **THEN** "Firebase" is selected and the gateway lists the device

#### Scenario: Another Firebase project
- **WHEN** the gateway answers 409 because the app was built for another project
- **THEN** the gateway's sentence is shown and the previous choice stays selected

#### Scenario: Turning it off
- **WHEN** the person selects another choice
- **THEN** the app sends `DELETE /api/push/devices/{device_id}` and the gateway no longer lists the device

### Requirement: A push message only asks the app to check
A data message whose `type` the app knows (`selfbuild.run`) SHALL make the app check `GET /api/selfbuild/runs` now for the servers it registered with and post its own notifications through the same record of what was already told. The message's content SHALL NOT be shown. A message with an unknown or missing `type` SHALL be ignored. The 15-minute check SHALL remain scheduled in every mode.

#### Scenario: A known message
- **WHEN** a message `{"type": "selfbuild.run", "run_id": "sb_1", "state": "ready"}` arrives
- **THEN** the app lists the runs and posts "Update ready on dev" once

#### Scenario: An unknown message
- **WHEN** a message with `type` "something.else" arrives
- **THEN** nothing happens

### Requirement: The Firebase extension is optional at build time
The Firebase code SHALL live in a separate Gradle module that is part of the build only when `app/google-services.json` exists (or a file is named with `-PhermesFcmConfig`). Without it the APK SHALL contain no class under `com.google.firebase` or `com.google.android.gms`, and the app module SHALL NOT import Firebase in either case. `-PhermesFcm=true` SHALL fail the build with a plain message when the file is missing. APK file names, output paths and existing tasks SHALL be the same with and without the module. `google-services.json` SHALL be ignored by git.

#### Scenario: No config file
- **WHEN** the debug APK is built without `app/google-services.json`
- **THEN** a class listing of the APK shows no Firebase and no Play services class

#### Scenario: Insisting without the file
- **WHEN** the build is run with `-PhermesFcm=true` and the file is missing
- **THEN** the build stops and says where to put `google-services.json`
