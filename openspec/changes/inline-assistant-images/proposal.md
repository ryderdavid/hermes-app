## Why
When the agent makes or finds a picture it names it in its reply as `MEDIA:/path/to/file.png` (stock Hermes's attachment tag). Other Hermes platforms send that file as an attachment; the Android chat only turned `MEDIA:` HTML files into cards and left every image as a bare path (bead hermes-app-wud).

## What Changes
- A finished assistant reply shows each `MEDIA:` image (png, jpg/jpeg, gif, webp, bmp, heic/heif) inline under its prose, in place of the path.
- A host file is fetched through stock Hermes's own `GET /api/fs/download` (the dashboard route the HTML artifact cards already use, with the dashboard's auth headers and the active profile), so no plugin and no gateway change is needed. A `MEDIA:https://...` image URL loads directly.
- Tapping an image opens a full-screen viewer with pinch-to-zoom, pan and double-tap zoom; back or the close button leaves it.
- A failed load shows a compact card with the file name; tapping it retries.

## Impact
- App only: `data/surfaces/MediaImages.kt` (parse + prose), `ui/artifacts/MediaImageViews.kt` (inline + viewer), `MessageViews.kt` and `TranscriptSegments.kt` call sites.
- Gateway contract unchanged: `/api/fs/download` is already used by the HTML artifact cards.
