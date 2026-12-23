package com.kamal.spenmouse;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * Draws the cursor + the floating pad and injects the gestures.
 *
 * Design note on latency (the whole point of this app):
 * - The pen position comes from the stylus MotionEvents delivered to the pad window, at the
 *   hardware sampling rate. There is no gyro stream, no smoothing filter and no velocity
 *   accumulator, so the cursor stops the instant the pen stops and never drifts.
 * - A click is one dispatchGesture() call fired on ACTION_DOWN of the pad, not at the end of a
 *   gesture, so nothing waits for a gesture to complete.
 */
public class MouseService extends AccessibilityService {

    private static MouseService sInstance;
    static MouseService get() { return sInstance; }
    static boolean isShown() { return sInstance != null && sInstance.shown; }

    static final String PREFS = "spenmouse";
    static final String K_RUNNING = "running";
    static final String K_CX = "cx";
    static final String K_CY = "cy";
    static final String K_PX = "px";
    static final String K_PY = "py";
    static final String K_SENS = "sens";
    static final float SENS_MIN = 0.8f, SENS_MAX = 4.0f, SENS_DEFAULT = 2.2f;

    private static final int DRAG_STEP_MS = 55;      // length of each continued drag segment
    private static final long DRAG_MAX_MS = 30000;    // safety stop so a touch can never stay down

    private WindowManager wm;
    private CursorView cursorView;
    private PadView padView;
    private WindowManager.LayoutParams cursorLp;
    private WindowManager.LayoutParams padLp;
    private final Handler h = new Handler(Looper.getMainLooper());

    // ---- air control (S Pen Remote SDK)
    static final int MODE_CURSOR = 0, MODE_SCROLL = 1;
    static final String K_AIR = "air";
    static final String K_MODE = "mode";
    static final String K_CHIPX = "chipx";
    static final String K_CHIPY = "chipy";
    static final String K_PAD = "pad";
    private static final float AIR_K = 10f;         // px per raw SDK delta unit, before sensitivity
    private static final float AIR_MAX_STEP = 140f; // clamp one report so a spike cannot teleport
    private static final float SCROLL_STEP = 3.0f;
    private static final long SCROLL_COOLDOWN_MS = 210;

    private boolean airEnabled;
    private int mode = MODE_CURSOR;
    private AirPen airPen;
    private String airState = AirPen.STATE_IDLE;
    private ChipView chipView;
    private WindowManager.LayoutParams chipLp;
    private float scrollAccum;
    private long lastScrollAt;
    private int rateCount, rateValue;
    private long rateStart;

    private SharedPreferences prefs;
    int screenW = 1080, screenH = 2340;
    int cursorX = 540, cursorY = 1170;
    float sens = SENS_DEFAULT;
    private boolean shown;

    // gesture bookkeeping
    private boolean gestureBusy;
    private boolean dragActive, dragPending;
    private GestureDescription.StrokeDescription dragStroke;
    private int dragX, dragY;
    private final Runnable dragTimeout = new Runnable() {
        @Override public void run() { endDrag(); }
    };

    // cursor update coalescing: at most one window move per frame
    private boolean applyPending;
    private final Runnable applyRunnable = new Runnable() {
        @Override public void run() {
            applyPending = false;
            applyCursorNow();
        }
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        try {
            initService();
        } catch (Throwable t) {
            try { CrashGuard.save(this, CrashGuard.describe(Thread.currentThread(), t)); }
            catch (Throwable ignored) { }
        }
    }

    private void initService() {
        sInstance = this;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        sens = prefs.getFloat(K_SENS, SENS_DEFAULT);
        airEnabled = prefs.getBoolean(K_AIR, false);
        mode = prefs.getInt(K_MODE, MODE_CURSOR);
        readScreen();
        if (prefs.getBoolean(K_RUNNING, false)) {
            // restore after the service reconnects (reboot / service restart)
            h.postDelayed(new Runnable() {
                @Override public void run() { show(); }
            }, 500);
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override public void onInterrupt() { }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        h.postDelayed(new Runnable() {
            @Override public void run() { readScreen(); clampCursor(); scheduleApply(); }
        }, 300);
    }

    @Override public boolean onUnbind(android.content.Intent intent) {
        removeAll();
        sInstance = null;
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        removeAll();
        sInstance = null;
        super.onDestroy();
    }

    // ---------------------------------------------------------------- windows

    private void readScreen() {
        try {
            DisplayMetrics dm = new DisplayMetrics();
            Display d = wm.getDefaultDisplay();
            d.getRealMetrics(dm);
            if (dm.widthPixels > 0) screenW = dm.widthPixels;
            if (dm.heightPixels > 0) screenH = dm.heightPixels;
        } catch (Throwable ignored) { }
    }

    private WindowManager.LayoutParams baseParams(int w, int h, boolean touchable, String title) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (!touchable) flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        p.setTitle(title);
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return p;
    }

    void show() {
        try {
            showInner();
        } catch (Throwable t) {
            shown = false;
            try { CrashGuard.save(this, CrashGuard.describe(Thread.currentThread(), t)); }
            catch (Throwable ignored) { }
        }
    }

    private void showInner() {
        if (shown) return;
        readScreen();
        sens = prefs.getFloat(K_SENS, SENS_DEFAULT);
        cursorX = prefs.getInt(K_CX, screenW / 2);
        cursorY = prefs.getInt(K_CY, screenH / 2);
        clampCursor();

        // pad first, cursor second: the later window is on top, and the arrow must never be
        // hidden by the pad when it moves across it.
        if (prefs.getBoolean(K_PAD, false)) addPad();

        if (airEnabled) {
            chipView = new ChipView(this);
            chipLp = baseParams(dp(ChipView.W_DP), dp(ChipView.H_DP), true, "SpenMouseChip");
            chipLp.x = prefs.getInt(K_CHIPX, (screenW - dp(ChipView.W_DP)) / 2);
            chipLp.y = prefs.getInt(K_CHIPY, dp(40));
            clampChip();
            try {
                wm.addView(chipView, chipLp);
            } catch (Throwable t) {
                chipView = null;
            }
        }

        cursorView = new CursorView(this);
        cursorLp = baseParams(dp(26), dp(34), false, "SpenMouseCursor");
        cursorLp.x = cursorX;
        cursorLp.y = cursorY;
        try {
            wm.addView(cursorView, cursorLp);
        } catch (Throwable t) {
            cursorView = null;
            try { wm.removeView(padView); } catch (Throwable ignored) { }
            padView = null;
            return;
        }
        shown = true;
        prefs.edit().putBoolean(K_RUNNING, true).apply();
        if (mode == MODE_SCROLL && cursorView != null) cursorView.setVisibility(View.INVISIBLE);
        // the SDK connection is owned by MainActivity: it needs an Activity context
    }

    void hide() {
        prefs.edit().putBoolean(K_RUNNING, false).apply();
        removeAll();
    }

    private void removeAll() {
        endDrag();
        stopAir();
        if (chipView != null) {
            try { wm.removeView(chipView); } catch (Throwable ignored) { }
            chipView = null;
        }
        h.removeCallbacks(applyRunnable);
        applyPending = false;
        if (padView != null) {
            try { wm.removeView(padView); } catch (Throwable ignored) { }
            padView = null;
        }
        if (cursorView != null) {
            try { wm.removeView(cursorView); } catch (Throwable ignored) { }
            cursorView = null;
        }
        shown = false;
        if (prefs != null) {
            prefs.edit().putInt(K_CX, cursorX).putInt(K_CY, cursorY).apply();
        }
    }

    // ---------------------------------------------------------------- cursor

    void moveCursorBy(float dx, float dy) {
        cursorX += Math.round(dx);
        cursorY += Math.round(dy);
        clampCursor();
        scheduleApply();
    }

    private void clampCursor() {
        if (cursorX < 0) cursorX = 0;
        if (cursorY < 0) cursorY = 0;
        if (cursorX > screenW - 2) cursorX = screenW - 2;
        if (cursorY > screenH - 2) cursorY = screenH - 2;
    }

    private void scheduleApply() {
        if (applyPending) return;
        applyPending = true;
        h.post(applyRunnable);
    }

    private void applyCursorNow() {
        if (!shown || cursorView == null || cursorLp == null) return;
        if (cursorLp.x == cursorX && cursorLp.y == cursorY) return;
        cursorLp.x = cursorX;
        cursorLp.y = cursorY;
        try { wm.updateViewLayout(cursorView, cursorLp); } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- pad

    void movePadBy(float dx, float dy) {
        if (!shown || padView == null || padLp == null) return;
        padLp.x += Math.round(dx);
        padLp.y += Math.round(dy);
        clampPad();
        try { wm.updateViewLayout(padView, padLp); } catch (Throwable ignored) { }
    }

    private void clampPad() {
        int pw = dp(PadView.W_DP), ph = dp(PadView.H_DP);
        int minY = 0;
        if (padLp.y < minY) padLp.y = minY;
        if (padLp.y > screenH - ph) padLp.y = screenH - ph;
        if (padLp.x < 0) padLp.x = 0;
        if (padLp.x > screenW - pw) padLp.x = screenW - pw;
    }

    void savePadPosition() {
        if (padLp != null && prefs != null) {
            prefs.edit().putInt(K_PX, padLp.x).putInt(K_PY, padLp.y).apply();
        }
    }

    // ---------------------------------------------------------------- actions

    void click() {
        if (dragActive || cursorOverPad()) return;
        tap(cursorX, cursorY);
    }

    /** True when the cursor sits on one of our own windows, where an injected touch would hit us. */
    private boolean cursorOverPad() {
        if (padLp != null) {
            int pw = dp(PadView.W_DP), ph = dp(PadView.H_DP);
            if (cursorX >= padLp.x && cursorX <= padLp.x + pw
                    && cursorY >= padLp.y && cursorY <= padLp.y + ph) return true;
        }
        if (chipLp != null) {
            int cw = dp(ChipView.W_DP), ch = dp(ChipView.H_DP);
            if (cursorX >= chipLp.x && cursorX <= chipLp.x + cw
                    && cursorY >= chipLp.y && cursorY <= chipLp.y + ch) return true;
        }
        return false;
    }

    private void tap(int x, int y) {
        Path p = new Path();
        p.moveTo(x, y);
        dispatchGestureSafe(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 35))
                .build());
    }

    void scroll(int dir) {
        if (dragActive || cursorOverPad()) return;
        int span = Math.min(screenH / 3, dp(430));
        int half = span / 2;
        int cx = cursorX;
        int cy = cursorY;
        if (cy < half + dp(30)) cy = half + dp(30);
        if (cy > screenH - half - dp(30)) cy = screenH - half - dp(30);
        int y1, y2;
        if (dir > 0) { y1 = cy + half; y2 = cy - half; }   // finger up -> next content
        else { y1 = cy - half; y2 = cy + half; }           // finger down -> previous content
        Path p = new Path();
        p.moveTo(cx, y1);
        p.lineTo(cx, y2);
        dispatchGestureSafe(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 190))
                .build());
    }

    void back() {
        if (dragActive) return;
        performGlobalAction(GLOBAL_ACTION_BACK);
    }

    void recents() {
        if (dragActive) return;
        performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    boolean isDragActive() { return dragActive; }

    /** Long-press-and-drag: one stroke that stays down and is continued as the pen moves. */
    void startDrag() {
        if (dragActive) return;
        dragActive = true;
        dragPending = false;
        gestureBusy = false;
        dragX = cursorX;
        dragY = cursorY;
        Path p = new Path();
        p.moveTo(dragX, dragY);
        try {
            dragStroke = new GestureDescription.StrokeDescription(p, 0, DRAG_STEP_MS, true);
        } catch (Throwable t) {
            dragStroke = null;
            dragActive = false;
            return;
        }
        h.removeCallbacks(dragTimeout);
        h.postDelayed(dragTimeout, DRAG_MAX_MS);
        dispatchDrag();
    }

    /** Called after the cursor moved while a drag is active. */
    void dragTo(int x, int y) {
        if (!dragActive) return;
        if (gestureBusy) { dragPending = true; return; }
        continueDrag(x, y);
    }

    private void continueDrag(int x, int y) {
        if (!dragActive || dragStroke == null) return;
        Path p = new Path();
        p.moveTo(dragX, dragY);
        p.lineTo(x, y);
        dragX = x;
        dragY = y;
        try {
            dragStroke = dragStroke.continueStroke(p, 0, DRAG_STEP_MS, true);
        } catch (Throwable t) {
            dragStroke = null;
            dragActive = false;
            return;
        }
        dispatchDrag();
    }

    private void dispatchDrag() {
        if (!dragActive || dragStroke == null) return;
        final GestureDescription.StrokeDescription stroke = dragStroke;
        GestureDescription g = new GestureDescription.Builder().addStroke(stroke).build();
        gestureBusy = true;
        boolean ok;
        try {
            ok = dispatchGesture(g, new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) {
                    gestureBusy = false;
                    if (dragActive && dragPending) {
                        dragPending = false;
                        continueDrag(cursorX, cursorY);
                    }
                }
                @Override public void onCancelled(GestureDescription d) {
                    gestureBusy = false;
                    if (dragActive) {
                        dragActive = false;
                        dragStroke = null;
                        if (padView != null) padView.onDragStopped();
                    }
                }
            }, h);
        } catch (Throwable t) {
            ok = false;
        }
        if (!ok) {
            gestureBusy = false;
            dragActive = false;
            dragStroke = null;
        }
    }

    void endDrag() { endDrag(0); }

    private void endDrag(final int attempt) {
        if (attempt == 0) h.removeCallbacks(dragTimeout);
        if (!dragActive && dragStroke == null) return;
        dragActive = false;
        final GestureDescription.StrokeDescription s = dragStroke;
        if (s == null) return;
        if (gestureBusy && attempt < 6) {
            // a continued stroke is still playing: let it finish, then lift
            h.postDelayed(new Runnable() {
                @Override public void run() { endDrag(attempt + 1); }
            }, 70);
            return;
        }
        dragStroke = null;
        try {
            Path p = new Path();
            p.moveTo(dragX, dragY);
            p.lineTo(dragX, dragY);
            GestureDescription.StrokeDescription last = s.continueStroke(p, 0, 30, false);
            dispatchGestureSafe(new GestureDescription.Builder().addStroke(last).build());
        } catch (Throwable ignored) { }
    }

    private void dispatchGestureSafe(GestureDescription g) {
        try { dispatchGesture(g, null, null); } catch (Throwable ignored) { }
    }


    void setPadVisible(boolean on) {
        prefs.edit().putBoolean(K_PAD, on).apply();
        if (on) {
            if (!shown) show();
            if (padView == null && shown) addPad();
        } else if (padView != null) {
            endDrag();
            savePadPosition();
            try { wm.removeView(padView); } catch (Throwable ignored) { }
            padView = null;
            if (!airEnabled) hide();
        }
    }

    boolean isPadVisible() { return padView != null; }

    private void addPad() {
        padView = new PadView(this);
        padLp = baseParams(dp(PadView.W_DP), dp(PadView.H_DP), true, "SpenMousePad");
        padLp.x = prefs.getInt(K_PX, dp(8));
        padLp.y = prefs.getInt(K_PY, screenH - dp(PadView.H_DP) - dp(150));
        clampPad();
        try {
            wm.addView(padView, padLp);
        } catch (Throwable t) {
            padView = null;
        }
    }

    // ---------------------------------------------------------------- air control

    boolean isAirEnabled() { return airEnabled; }
    String getAirState() { return airState; }
    int getMode() { return mode; }
    int getRate() {
        if (rateStart != 0 && android.os.SystemClock.uptimeMillis() - rateStart > 1500) return 0;
        return rateValue;
    }

    void setAirEnabled(boolean on) {
        airEnabled = on;
        prefs.edit().putBoolean(K_AIR, on).apply();
        if (on) {
            if (!shown) show();
            if (chipView == null && shown) addChip();
        } else {
            stopAir();
            setMode(MODE_CURSOR);
            if (chipView != null) {
                try { wm.removeView(chipView); } catch (Throwable ignored) { }
                chipView = null;
            }
            if (!isPadVisible()) hide();
        }
    }

    private void addChip() {
        chipView = new ChipView(this);
        chipLp = baseParams(dp(ChipView.W_DP), dp(ChipView.H_DP), true, "SpenMouseChip");
        chipLp.x = prefs.getInt(K_CHIPX, (screenW - dp(ChipView.W_DP)) / 2);
        chipLp.y = prefs.getInt(K_CHIPY, dp(40));
        clampChip();
        try {
            wm.addView(chipView, chipLp);
        } catch (Throwable t) {
            chipView = null;
        }
    }

    /** The Activity owns the SDK connection (the SDK refuses a non-Activity Context). */
    void attachAir(AirPen pen) {
        airPen = pen;
        airState = pen != null ? pen.getState() : AirPen.STATE_IDLE;
        repaintChip();
    }

    void detachAir() {
        airPen = null;
        airState = AirPen.STATE_IDLE;
        rateValue = 0;
        rateCount = 0;
        repaintChip();
    }

    String getAirDiag() {
        return airPen != null ? airPen.getDiag() : "";
    }

    private void stopAir() {
        airState = AirPen.STATE_IDLE;
        rateValue = 0;
        rateCount = 0;
        repaintChip();
    }

    void setMode(int m) {
        mode = m;
        prefs.edit().putInt(K_MODE, m).apply();
        if (cursorView != null) {
            cursorView.setVisibility(m == MODE_SCROLL ? View.INVISIBLE : View.VISIBLE);
        }
        repaintChip();
    }

    void toggleMode() {
        setMode(mode == MODE_CURSOR ? MODE_SCROLL : MODE_CURSOR);
    }

    private void repaintChip() {
        if (chipView != null) chipView.invalidate();
    }

    AirPen.Callback getAirCallback() { return airCallback; }

    final AirPen.Callback airCallback = new AirPen.Callback() {
        @Override public void onMotion(final float dx, final float dy, long ts) {
            h.post(new Runnable() { @Override public void run() { handleAirMotion(dx, dy); } });
        }
        @Override public void onButton(final int action, long ts) {
            h.post(new Runnable() { @Override public void run() { handlePenButton(action); } });
        }
        @Override public void onState(final String s) {
            h.post(new Runnable() { @Override public void run() {
                airState = s;
                repaintChip();
            } });
        }
    };

    private void handleAirMotion(float dx, float dy) {
        tickRate();
        if (!shown) return;
        if (mode == MODE_CURSOR) {
            float k = sens * AIR_K;
            float mx = dx * k;
            float my = -dy * k;            // pen up = cursor up
            if (mx > AIR_MAX_STEP) mx = AIR_MAX_STEP;
            if (mx < -AIR_MAX_STEP) mx = -AIR_MAX_STEP;
            if (my > AIR_MAX_STEP) my = AIR_MAX_STEP;
            if (my < -AIR_MAX_STEP) my = -AIR_MAX_STEP;
            moveCursorBy(mx, my);
        } else {
            scrollAccum += dy;
            if (Math.abs(scrollAccum) >= SCROLL_STEP) {
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lastScrollAt >= SCROLL_COOLDOWN_MS) {
                    lastScrollAt = now;
                    int dir = scrollAccum > 0 ? -1 : 1;
                    scrollAccum = 0;
                    scrollAtCenter(dir);
                }
            }
        }
    }

    private void handlePenButton(int action) {
        if (!shown) return;
        if (action == com.samsung.android.sdk.penremote.ButtonEvent.ACTION_DOWN) {
            if (mode == MODE_CURSOR) {
                click();                    // fired on the press, not on the release
            } else {
                setMode(MODE_CURSOR);       // way back to the cursor from scroll mode
            }
        }
    }

    private void tickRate() {
        long now = android.os.SystemClock.uptimeMillis();
        if (rateStart == 0) rateStart = now;
        rateCount++;
        if (now - rateStart >= 1000) {
            rateValue = rateCount;
            rateCount = 0;
            rateStart = now;
            repaintChip();
        }
    }

    private void scrollAtCenter(int dir) {
        int span = Math.min(screenH / 3, dp(430));
        int half = span / 2;
        int cx = screenW / 2;
        int cy = screenH / 2;
        int y1 = dir > 0 ? cy + half : cy - half;
        int y2 = dir > 0 ? cy - half : cy + half;
        Path p = new Path();
        p.moveTo(cx, y1);
        p.lineTo(cx, y2);
        dispatchGestureSafe(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 190))
                .build());
    }

    void moveChipBy(float dx, float dy) {
        if (chipLp == null || chipView == null) return;
        chipLp.x += Math.round(dx);
        chipLp.y += Math.round(dy);
        clampChip();
        try { wm.updateViewLayout(chipView, chipLp); } catch (Throwable ignored) { }
    }

    private void clampChip() {
        int w = dp(ChipView.W_DP), h = dp(ChipView.H_DP);
        if (chipLp.x < 0) chipLp.x = 0;
        if (chipLp.y < 0) chipLp.y = 0;
        if (chipLp.x > screenW - w) chipLp.x = screenW - w;
        if (chipLp.y > screenH - h) chipLp.y = screenH - h;
    }

    void saveChipPosition() {
        if (chipLp != null && prefs != null) {
            prefs.edit().putInt(K_CHIPX, chipLp.x).putInt(K_CHIPY, chipLp.y).apply();
        }
    }

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
