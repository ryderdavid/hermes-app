## ADDED Requirements

### Requirement: Inline assistant image attachments
The app SHALL render each image named by a `MEDIA:` tag in a finished assistant reply inline in the transcript, fetching host files through the stock gateway's `/api/fs/download` route, and SHALL NOT show the tag's path as prose.

#### Scenario: Host image path
- **WHEN** a finished reply contains `MEDIA:/tmp/out/chart.png`
- **THEN** the reply shows the image under its prose and the `MEDIA:` line is not shown as text

#### Scenario: Image URL
- **WHEN** a finished reply contains `MEDIA:https://example.com/a.jpg`
- **THEN** the reply shows that image inline

#### Scenario: Load failure
- **WHEN** an image cannot be fetched or decoded
- **THEN** a card with the file name says it could not load, and tapping it retries

### Requirement: Tap to zoom
The app SHALL open a full-screen viewer when the owner taps an inline image, supporting pinch-to-zoom, panning while zoomed, and double-tap to toggle zoom.

#### Scenario: Zoom
- **WHEN** the owner taps an inline image and pinches out
- **THEN** the image scales up and can be panned; back closes the viewer
