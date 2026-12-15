## 1. Spec (hermes-app-9mg, hermes-app-128)

- [x] 1.1 OpenSpec change `toast-in-title-pill` (proposal, design, spec, tasks); `openspec validate --strict`

## 2. Header toast (hermes-app-9mg, hermes-app-128; close citing spec: toast-in-title-pill)

- [ ] 2.1 Failing tests: `snackbarTone` Warning, `toastDurationMillis`, `toastWidens`; Compose test that a snackbar renders inside the header pill bounds, X dismisses, an action widens to full width
- [ ] 2.2 `ToastPalette` in `ui/theme`; `SnackbarTone.Warning`
- [ ] 2.3 `HeaderToast` state + `HeaderToastOverlay` (badge with pie, message, action pill, X, swipe up), timeout clock
- [ ] 2.4 Mount in `FloatingHeaderRow`/`HermesScaffold`, `SymmetricalChatTopBar`/`ChatScreen`, `WorkerThreadTopBar`; remove the bottom `HermesSnackbarHost`
- [ ] 2.5 `ServerMenuButton` and `ReadAloudButton` post through `LocalHeaderToastHost`; no `Toast.makeText` left
- [ ] 2.6 Material Expressive conformance check against `openspec/specs/material-expressive-design`

## 3. Verify

- [ ] 3.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` pass
- [ ] 3.2 Debug build installed and launched on test phone RFCX40K712T; header toast seen on device
