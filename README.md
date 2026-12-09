# Hermes (Compose)

A native Jetpack Compose, Material 3 Expressive client for a
[Hermes Agent](https://github.com/NousResearch/hermes-agent) gateway: chat over the
gateway WebSocket or SSE, projects, threads, cron, skills, memory and settings.

It began as `compose/` in `ryderdavid/hermes-android` (the Flutter app) and moved
here with its history on 2026-12-09. It installs beside the Flutter app as
`com.ryderdavid.hermes_you.compose`.

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

See `CLAUDE.md` for build, signing and release details, `docs/gateway-protocol.md`
for the protocol, and `openspec/` for requirements.
