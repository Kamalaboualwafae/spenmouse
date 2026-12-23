# ماوس القلم — S Pen Air Mouse

تطبيق أندرويد كيخلّي قلم S Pen يتحكم فالهاتف من بعيد: الهاتف كيبقى فالطابلة، وانت كتحرك القلم
فالهوا والمؤشر كيتبعو. زر القلم = ضغطة. وفيه وضع «سكرولي» لتيك توك وإنستغرام.

An Android accessibility app that turns the S Pen into an air mouse for the phone itself:
move the cursor through the air, press the pen button to click, switch to scroll mode for feeds.
A floating trackpad is included as an optional second mode.

## How it works

- `AirPen` — wrapper over Samsung's **S Pen Remote SDK** (`spenremote-v1.0.1`, 2019).
  Two units: `TYPE_AIR_MOTION` gives `AirMotionEvent.getDeltaX()/getDeltaY()` per report,
  `TYPE_BUTTON` gives `ACTION_DOWN`/`ACTION_UP`. No absolute position, no documented report rate.
- `MouseService` — `AccessibilityService` with `canPerformGestures`. Owns three
  `TYPE_ACCESSIBILITY_OVERLAY` windows (cursor, mode chip, optional pad) and injects gestures.
- `ChipView` — the mode chip: shows the mode and the live pen report rate, tap to switch mode.
- `PadView` — optional floating trackpad (pen tip or finger) for when the pen is stowed.
- `MainActivity` — Arabic setup: accessibility service, pen connection, live report rate,
  mode, sensitivity.

## Click latency

The click is dispatched on the pen button's `ACTION_DOWN`, as a 35 ms tap at the cursor. It does
not wait for the button release or for any gesture to finish. (PenMouse S dispatches on release
with the hold duration replayed as the gesture, which is why its click feels late.)

## Build

`./build.sh` with `VC` and `VN` env vars (aapt2 + javac + d8 + zipalign + apksigner).
The Samsung SDK jars are not committed here; `build.sh` fetches the official v1.0.1 binaries from
a public project that vendors them. Get them from Samsung Developer to be strict about licensing.

## Limitations

- Air control needs the S Pen out of its slot, paired, and "Air actions" enabled.
- Works on the phone screen only, not in DeX.
- Apps that block injected gestures (banking, DRM) will ignore the click.
- Drag is available in the pad mode; the air mode clicks, it does not drag.
