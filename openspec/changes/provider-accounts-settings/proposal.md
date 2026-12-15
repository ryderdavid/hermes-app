## Why
The installed Hermes had only Google AI Ultra signed in. Claude (Anthropic) and ChatGPT/Codex looked available in the app but had no working login, and Settings had no place to sign in to a subscription or save an API key.

## What Changes
- Settings → Model and voice gains **Providers and sign-ins**.
- Subscriptions: lists the stock dashboard's sign-in providers (`GET /api/providers/oauth`) with status. Device-code and browser (PKCE) sign-ins run in the app (`POST .../start`, `GET .../poll`, `POST .../submit`); signed-in accounts can be signed out (`DELETE .../{id}`).
- Logins Hermes allows only from a terminal (Anthropic / Claude, Claude Code) show the command to run on the server, with a copy button.
- API keys: model-provider keys from `GET /api/env` (status and redacted preview only); save with `PUT /api/env`, remove with `DELETE /api/env`.
- No Hermes change: every endpoint is served by the installed, stock dashboard.

## Impact
New `data/providers/ProviderAccounts.kt`, `ui/settings/ProvidersScreen.kt`, `ProvidersRoute`.
