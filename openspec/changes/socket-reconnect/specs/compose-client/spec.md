## ADDED Requirements

### Requirement: Server addresses survive a failed name lookup
The client SHALL remember, per host name, the addresses the system last resolved it to, keep them across app restarts, and use them when a later lookup of that name fails. When nothing is remembered for the name, the lookup failure SHALL surface as before. TLS certificate checks SHALL still use the server's host name.

#### Scenario: DNS fails for a server reached before
- **WHEN** the server's name resolved earlier and now the phone's DNS cannot resolve it
- **THEN** the client connects to the address the name last resolved to

#### Scenario: DNS fails after a cold start
- **WHEN** the app starts fresh and the first lookup of a server name reached in an earlier run fails
- **THEN** the client uses the address kept from that earlier run

#### Scenario: Name never resolved
- **WHEN** a lookup fails for a name that never resolved on this phone
- **THEN** the connection fails with the usual "Can't find that host" message

### Requirement: The gateway socket reconnects at once when it can
When the app comes to the foreground, when the phone's default network becomes available or changes, or when the person asks to try now, a gateway socket that is not connected SHALL abandon its backoff wait or its in-flight attempt and start a fresh attempt with its backoff reset. An attempt whose socket closes before the gateway reports ready SHALL end at once.

#### Scenario: Back to the foreground during backoff
- **WHEN** the socket is waiting out a backoff and the app comes to the foreground
- **THEN** it tries to connect straight away instead of finishing the wait

#### Scenario: Back to the foreground with a stale attempt
- **WHEN** the app was paused in the background in the middle of a connect attempt and comes back
- **THEN** that attempt is dropped and a fresh one starts at once

#### Scenario: The network comes back
- **WHEN** the phone's default network becomes available or changes while the socket is not connected
- **THEN** the socket tries to connect straight away with its backoff reset

### Requirement: A connected socket is checked, not torn down
On the same triggers, a connected socket that has received nothing for more than 20 seconds SHALL be pinged and replaced only if nothing arrives within a few seconds. A connected socket that answers SHALL be kept.

#### Scenario: A healthy socket
- **WHEN** the app comes to the foreground and the socket is connected and answers a ping
- **THEN** the socket is kept and open chats are not disturbed

#### Scenario: A silent socket
- **WHEN** the app comes to the foreground, the socket says it is connected, and a ping gets no answer within a few seconds
- **THEN** the socket is replaced by a fresh connection

### Requirement: Screens say when they are waiting for the connection
A screen that needs the gateway socket and has nothing to show yet SHALL, while the socket is not connected, say "Reconnecting to <server name>…" with a "Try now" action that asks the socket to reconnect at once, instead of showing only a spinner. This SHALL apply to the Projects list, the project page's Chats and Board sections, and the full board. When the socket connects again, a load that failed while waiting SHALL reload without the person asking.

#### Scenario: Opening Projects while disconnected
- **WHEN** the person opens Projects and the socket is not connected
- **THEN** the page says it is reconnecting to the server by name, with Try now

#### Scenario: Try now
- **WHEN** the person taps Try now
- **THEN** the socket starts a fresh connect attempt at once

#### Scenario: The connection comes back after a load gave up
- **WHEN** a projects, chats or board load ran out of time waiting for the socket, and the socket then connects
- **THEN** that load runs again and its content appears
