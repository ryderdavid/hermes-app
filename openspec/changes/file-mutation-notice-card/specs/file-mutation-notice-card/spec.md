## ADDED Requirements

### Requirement: Render the file-mutation verifier footer as a notice card
The app SHALL detect the stock Hermes file-mutation verifier footer (a `⚠️` header line followed by one or more ``• `path` — [tool] error`` lines) at the end of a finished assistant reply, remove it from the reply's Markdown, and show it as a notice card that states how many file edits failed, explains that the reply may describe changes that are not on disk, and lists each file with its tool and error.

#### Scenario: Reply ends with a verifier footer
- **WHEN** a finished reply ends with the verifier footer for two failed `patch` calls
- **THEN** the reply prose renders without the footer, and a card under it reads "2 file edits didn't apply" with one row per file showing its path, `patch`, and the error

#### Scenario: Footer in another locale
- **WHEN** the footer header is localized (for example Japanese) but keeps the `⚠️` header and bullet shape
- **THEN** the card is still shown

#### Scenario: Streaming reply
- **WHEN** the reply is still streaming
- **THEN** the text renders unchanged and no card is shown until the reply finishes

### Requirement: Show when the agent recovered from a failed edit
The app SHALL mark a failed file as recovered when a later transcript item contains a successful file-editing tool call (`write_file`, `patch`, or an equivalent editor tool) that targets the same path, and SHALL change the card to a recovered state when every listed file is recovered.

#### Scenario: All failed files fixed later
- **WHEN** after the reply, a later `write_file` to each failed path completes successfully
- **THEN** every row shows "Fixed later" and the card header reads that the failed edits were recovered, without error colouring

#### Scenario: Some files fixed later
- **WHEN** only one of two failed paths is later written successfully
- **THEN** that row shows "Fixed later", the other shows "Still failed", and the header shows "1 of 2 fixed later"
