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

See `CLAUDE.md` for build, signing and release details, `docs/gateway-protocol.md`
for the protocol, and `openspec/` at the repository root for requirements.
