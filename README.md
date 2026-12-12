# Hermes (Compose)

A native Jetpack Compose, Material 3 Expressive client for a
[Hermes Agent](https://github.com/NousResearch/hermes-agent) gateway: chat over the
gateway WebSocket or SSE, projects, threads, cron, skills, memory and settings.

It lives in the Hermes repository as `apps/android/`, beside the gateway it talks to. It
began as `compose/` in `ryderdavid/hermes-android` (the Flutter app), was its own
repository for a day, and moved here with its history on 2026-12-10. It installs beside
the Flutter app as `com.ryderdavid.hermes_you.compose`.

```bash
cd apps/android
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

## Improvements

A card is one self-build run, with its dev build and its steps.
A run has an id like `sb_…` and is one fix. An epic run has an id like `er_…` and holds a whole epic.
An epic run shows "Epic · 3 of 8 done", and its sheet lists each bead under "In this epic".
Promote on an epic releases it as one merge commit. The done beads and the epic are closed then, not before.
A bead that is left out stays open on the board.
The card lists it as left out, and the epic stays open after Promote.
When a bead is stuck, its question waits in the chat the epic was started in.
The owner answers there with `/epic answer <your answer>`.

See `CLAUDE.md` for build, signing and release details, `docs/gateway-protocol.md`
for the protocol, and `openspec/` at the repository root for requirements.
