## 1. Spec (hermes-app-9mg, hermes-app-128)

- [x] 1.1 OpenSpec change `toast-in-title-pill` (proposal, design, spec, tasks); `openspec validate --strict`

## 2. Header toast (hermes-app-9mg, hermes-app-128; close citing spec: toast-in-title-pill)

- [x] 2.1 Tests: `snackbarTone` Warning, `toastDurationMillis`, `toastWidens`; Compose tests that a snackbar renders inside the header pill bounds, X and swipe up dismiss, an action widens to full width, Short expires, repeated copy notices show once
- [x] 2.2 `ToastPalette` in `ui/theme`; `SnackbarTone.Warning`
- [x] 2.3 `HeaderToast` state + `HeaderToastOverlay` (badge with pie, message, action pill, X, swipe up), timeout clock
- [x] 2.4 Mount in `FloatingHeaderRow`/`HermesScaffold`, `SymmetricalChatTopBar`/`ChatScreen`, `WorkerThreadTopBar`; remove the bottom `HermesSnackbarHost`
- [x] 2.5 `ServerMenuButton` and `ReadAloudButton` post through `LocalHeaderToastHost`; no `Toast.makeText` left; code-block and reply Copy post "Copied to clipboard"
- [x] 2.6 Material Expressive conformance check against `openspec/specs/material-expressive-design` (floating chrome tokens, stadium shape, expressive spatial spring, 48dp X target; tone hues recorded as a deviation)

## 3. Verify

- [x] 3.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` pass (894 tests)
- [x] 3.2 Debug build installed and launched on test phone RFCX40K712T: code-block Copy shows the blue pill toast with pie and X in the chat header, X restores the title; Settings > Notifications "Send test notification" shows the toast in the header and it expires. The red full-width Retry toast is covered by `HeaderToastTest` (not forced on the device)
