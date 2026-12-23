# ماوس القلم — S Pen Mouse

تطبيق أندرويد كيخلّي قلم S Pen يولي ماوس على شاشة الهاتف: مؤشر كيبان فوق كل التطبيقات،
تحركو بالقلم، تضغط، تسكرولي، وتسحب — فأي تطبيق، بلا أنترنت وبلا حساب.

An Android accessibility app that turns the S Pen into an on-screen mouse pointer for the
phone itself: move, click, scroll and drag in any app.

## كيفاش كيخدم / How it works

- `MouseService` — `AccessibilityService` with `canPerformGestures`. It adds two overlay
  windows through `TYPE_ACCESSIBILITY_OVERLAY`: the pad (touchable) and the cursor
  (`FLAG_NOT_TOUCHABLE`). Gestures are injected with `dispatchGesture()`.
- `PadView` — the floating trackpad, drawn entirely on a Canvas. The pen's `MotionEvent`
  deltas move the cursor 1:1 × sensitivity. No smoothing filter, no velocity accumulator:
  the cursor stops the moment the pen stops.
- `CursorView` — the arrow.
- `MainActivity` — Arabic setup flow (enable the accessibility service, start the mouse,
  sensitivity).

## Latency notes

- The click is a single `dispatchGesture()` tap fired on the pad's `ACTION_DOWN`/`ACTION_UP`
  of a tap. Nothing waits for a gesture to complete.
- Cursor window moves are coalesced to one `updateViewLayout()` per frame, so a 360 Hz pen
  stream cannot flood the window manager.
- Drag uses one continued `StrokeDescription` (`willContinue = true`) chained as the pen
  moves, with a 30 s safety stop.

## Build

`./build.sh` with `VC` and `VN` env vars (aapt2 + javac + d8 + zipalign + apksigner).

## Limitations

- Works on the phone screen only, not in DeX.
- Apps that block injected gestures (some banking / DRM apps) will ignore the click.
- Requires the accessibility service to be enabled by hand (Android does not allow an app to
  enable it for itself).
