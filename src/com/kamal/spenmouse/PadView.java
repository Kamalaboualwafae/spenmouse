package com.kamal.spenmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

/**
 * The floating trackpad. Everything is drawn by hand so the look is identical on every device.
 * Pen movement on the track area moves the cursor by the same delta (times the sensitivity),
 * with no smoothing and no inertia: it stops when the pen stops.
 */
public class PadView extends View {

    static final int W_DP = 248;
    static final int H_DP = 190;

    private static final int R_NONE = 0, R_TOP = 1, R_TRACK = 2, R_BACK = 3,
            R_CLICK = 4, R_DRAG = 5, R_RECENTS = 6, R_UP = 7, R_DOWN = 8;

    private static final int C_BG = 0xE80E1116;
    private static final int C_BORDER = 0x33FFFFFF;
    private static final int C_TRACK = 0x0FFFFFFF;
    private static final int C_TRACK_BORDER = 0x26FFFFFF;
    private static final int C_TEXT = 0xFFE8ECF3;
    private static final int C_MUTED = 0xFF8A93A6;
    private static final int C_BTN = 0x14FFFFFF;
    private static final int C_BTN_PRESSED = 0x33FFFFFF;
    private static final int C_ACCENT = 0xFF5B8CFF;
    private static final int C_ACCENT2 = 0xFFFFB020;

    private final MouseService svc;
    private final Handler h = new Handler(Looper.getMainLooper());

    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTriangle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tmp = new Path();

    private final RectF rBg = new RectF(), rTop = new RectF(), rClose = new RectF(),
            rTrack = new RectF(), rBack = new RectF(), rClick = new RectF(),
            rDrag = new RectF(), rRecents = new RectF(), rUp = new RectF(), rDown = new RectF();

    private int active = R_NONE, pressed = R_NONE;
    private float lastX, lastY, lastRawX, lastRawY, downX, downY;
    private static final boolean HOVER_MOVES_CURSOR = false;
    private boolean moved, hovering;
    private boolean showHint = true;

    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            if (active == R_TRACK && !moved && !svc.isDragActive()) {
                svc.startDrag();
                showHint = false;
                invalidate();
            }
        }
    };

    private final Runnable repeatScroll = new Runnable() {
        @Override public void run() {
            if (active == R_UP) { svc.scroll(-1); h.postDelayed(this, 360); }
            else if (active == R_DOWN) { svc.scroll(1); h.postDelayed(this, 360); }
        }
    };

    public PadView(MouseService service) {
        super(service);
        this.svc = service;
        pStroke.setStyle(Paint.Style.STROKE);
        pText.setColor(C_TEXT);
        pText.setTextAlign(Paint.Align.CENTER);
        pTriangle.setStyle(Paint.Style.FILL);
        pTriangle.setColor(C_TEXT);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        float pad = dp(10);
        rBg.set(0, 0, w, h);
        rTop.set(0, 0, w, dp(28));
        rClose.set(w - dp(38), dp(1), w - dp(6), dp(27));
        float colW = dp(44);
        float trackRight = w - pad - colW - dp(6);
        rTrack.set(pad, dp(30), trackRight, h - dp(46));
        rUp.set(trackRight + dp(6), dp(30), w - pad, dp(30) + (rTrack.height() - dp(6)) / 2);
        rDown.set(rUp.left, rUp.bottom + dp(6), rUp.right, rTrack.bottom);
        float gap = dp(6);
        float bw = (w - 2 * pad - 3 * gap) / 4f;
        float by = h - dp(10) - dp(34);
        rBack.set(pad, by, pad + bw, by + dp(34));
        rClick.set(rBack.right + gap, by, rBack.right + gap + bw, by + dp(34));
        rDrag.set(rClick.right + gap, by, rClick.right + gap + bw, by + dp(34));
        rRecents.set(rDrag.right + gap, by, rDrag.right + gap + bw, by + dp(34));
    }

    // ------------------------------------------------------------------ draw

    @Override protected void onDraw(Canvas c) {
        // panel
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(C_BG);
        c.drawRoundRect(rBg, dp(20), dp(20), pFill);
        pStroke.setColor(C_BORDER);
        pStroke.setStrokeWidth(dp(1));
        c.drawRoundRect(new RectF(dp(0.5f), dp(0.5f), getWidth() - dp(0.5f), getHeight() - dp(0.5f)),
                dp(20), dp(20), pStroke);

        // top bar: grip + title + close
        pFill.setColor(0x59FFFFFF);
        for (int i = 0; i < 3; i++) {
            c.drawCircle(dp(16) + i * dp(6), dp(14), dp(1.7f), pFill);
        }
        pText.setColor(C_MUTED);
        pText.setTextSize(sp(10.5f));
        pText.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        c.drawText("ماوس القلم", getWidth() / 2f, dp(18), pText);
        pStroke.setColor(C_MUTED);
        pStroke.setStrokeWidth(dp(1.6f));
        float cx = rClose.centerX(), cy = rClose.centerY(), r = dp(5.5f);
        c.drawLine(cx - r, cy - r, cx + r, cy + r, pStroke);
        c.drawLine(cx - r, cy + r, cx + r, cy - r, pStroke);

        // track area
        pFill.setColor(C_TRACK);
        c.drawRoundRect(rTrack, dp(14), dp(14), pFill);
        pStroke.setColor(C_TRACK_BORDER);
        pStroke.setStrokeWidth(dp(1));
        c.drawRoundRect(rTrack, dp(14), dp(14), pStroke);
        if (showHint) {
            pText.setColor(0x66FFFFFF);
            pText.setTextSize(sp(11));
            c.drawText("حرّك القلم هنا", rTrack.centerX(), rTrack.centerY() + dp(4), pText);
            pStroke.setColor(0x33FFFFFF);
            pStroke.setStrokeWidth(dp(1));
            c.drawLine(rTrack.centerX() - dp(10), rTrack.centerY() + dp(16),
                    rTrack.centerX() + dp(10), rTrack.centerY() + dp(16), pStroke);
        }

        // scroll buttons
        drawButton(c, rUp, null, pressed == R_UP, false, 0);
        drawButton(c, rDown, null, pressed == R_DOWN, false, 1);

        // bottom buttons
        drawButton(c, rBack, "رجوع", pressed == R_BACK, false, -1);
        drawButton(c, rClick, "ضغط", pressed == R_CLICK, true, -1);
        drawButton(c, rDrag, "سحب", pressed == R_DRAG || svc.isDragActive(), false, -1);
        drawButton(c, rRecents, "تطبيقات", pressed == R_RECENTS, false, -1);
    }

    private void drawButton(Canvas c, RectF r, String label, boolean isPressed,
                            boolean accent, int arrow) {
        pFill.setStyle(Paint.Style.FILL);
        if (accent) pFill.setColor(isPressed ? 0xFF7BA6FF : C_ACCENT);
        else pFill.setColor(isPressed ? C_BTN_PRESSED : C_BTN);
        c.drawRoundRect(r, dp(10), dp(10), pFill);
        if (!accent) {
            pStroke.setColor(isPressed ? 0x4DFFFFFF : 0x1FFFFFFF);
            pStroke.setStrokeWidth(dp(1));
            c.drawRoundRect(r, dp(10), dp(10), pStroke);
        }
        if (arrow == 0 || arrow == 1) {
            // up / down triangle
            float cx = r.centerX(), cy = r.centerY(), s = dp(6.5f);
            tmp.reset();
            if (arrow == 0) {
                tmp.moveTo(cx, cy - s);
                tmp.lineTo(cx - s, cy + s * 0.7f);
                tmp.lineTo(cx + s, cy + s * 0.7f);
            } else {
                tmp.moveTo(cx, cy + s);
                tmp.lineTo(cx - s, cy - s * 0.7f);
                tmp.lineTo(cx + s, cy - s * 0.7f);
            }
            tmp.close();
            pTriangle.setColor(isPressed ? 0xFF0E1116 : C_TEXT);
            c.drawPath(tmp, pTriangle);
            return;
        }
        if (label != null) {
            pText.setColor(accent ? 0xFF0B1220 : C_TEXT);
            pText.setTextSize(sp(11.5f));
            pText.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            c.drawText(label, r.centerX(), r.centerY() + dp(4), pText);
        }
    }

    // ------------------------------------------------------------------ input

    private int regionAt(float x, float y) {
        if (rClose.contains(x, y)) return R_TOP;
        if (rTop.contains(x, y)) return R_TOP;
        if (rTrack.contains(x, y)) return R_TRACK;
        if (rBack.contains(x, y)) return R_BACK;
        if (rClick.contains(x, y)) return R_CLICK;
        if (rDrag.contains(x, y)) return R_DRAG;
        if (rRecents.contains(x, y)) return R_RECENTS;
        if (rUp.contains(x, y)) return R_UP;
        if (rDown.contains(x, y)) return R_DOWN;
        return R_NONE;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        final int action = e.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                active = regionAt(e.getX(), e.getY());
                pressed = active;
                downX = e.getX(); downY = e.getY();
                lastX = downX; lastY = downY;
                lastRawX = e.getRawX(); lastRawY = e.getRawY();
                moved = false;
                if (active == R_TOP) {
                    if (rClose.contains(e.getX(), e.getY())) {
                        svc.hide();
                        return true;
                    }
                } else if (active == R_TRACK) {
                    h.postDelayed(longPress, 430);
                } else if (active == R_CLICK) {
                    svc.click();
                    invalidate();
                } else if (active == R_BACK) {
                    svc.back();
                    invalidate();
                } else if (active == R_RECENTS) {
                    svc.recents();
                    invalidate();
                } else if (active == R_DRAG) {
                    if (svc.isDragActive()) svc.endDrag(); else svc.startDrag();
                    invalidate();
                } else if (active == R_UP) {
                    svc.scroll(-1);
                    h.postDelayed(repeatScroll, 360);
                    invalidate();
                } else if (active == R_DOWN) {
                    svc.scroll(1);
                    h.postDelayed(repeatScroll, 360);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (active == R_TOP) {
                    float rx = e.getRawX(), ry = e.getRawY();
                    svc.movePadBy(rx - lastRawX, ry - lastRawY);
                    lastRawX = rx;
                    lastRawY = ry;
                    return true;
                }
                if (active != R_TRACK) return true;
                float dx = e.getX() - lastX;
                float dy = e.getY() - lastY;
                lastX = e.getX();
                lastY = e.getY();
                if (!moved) {
                    if (Math.abs(e.getX() - downX) + Math.abs(e.getY() - downY) > dp(5)) {
                        moved = true;
                        h.removeCallbacks(longPress);
                    } else {
                        return true; // ignore the first jitter of a tap
                    }
                }
                float s = svc.sens;
                svc.moveCursorBy(dx * s, dy * s);
                if (svc.isDragActive()) svc.dragTo(svc.cursorX, svc.cursorY);
                if (showHint) {
                    showHint = false;
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                h.removeCallbacks(longPress);
                h.removeCallbacks(repeatScroll);
                if (active == R_TRACK) {
                    if (svc.isDragActive()) svc.endDrag();
                    else if (!moved) svc.click();   // tap on the pad = click
                } else if (active == R_TOP) {
                    svc.savePadPosition();
                }
                active = R_NONE;
                pressed = R_NONE;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                h.removeCallbacks(longPress);
                h.removeCallbacks(repeatScroll);
                if (active == R_TRACK && svc.isDragActive()) svc.endDrag();
                if (active == R_TOP) svc.savePadPosition();
                active = R_NONE;
                pressed = R_NONE;
                invalidate();
                return true;
            }
            default:
                return true;
        }
    }

    /** Stylus hover over the track area also moves the cursor, like a real pointer. */
    @Override public boolean onHoverEvent(MotionEvent e) {
        final int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_HOVER_ENTER) {
            hovering = true;
            lastX = e.getX();
            lastY = e.getY();
            return true;
        }
        if (action == MotionEvent.ACTION_HOVER_MOVE) {
            if (HOVER_MOVES_CURSOR && regionAt(e.getX(), e.getY()) == R_TRACK && !svc.isDragActive()) {
                float dx = e.getX() - lastX;
                float dy = e.getY() - lastY;
                lastX = e.getX();
                lastY = e.getY();
                if (Math.abs(dx) < dp(30) && Math.abs(dy) < dp(30)) {
                    float s = svc.sens;
                    svc.moveCursorBy(dx * s, dy * s);
                    if (showHint) { showHint = false; invalidate(); }
                }
            } else {
                lastX = e.getX();
                lastY = e.getY();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_HOVER_EXIT) {
            hovering = false;
            return true;
        }
        return super.onHoverEvent(e);
    }

    void onDragStopped() { invalidate(); }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
    private float sp(float v) { return v * getResources().getDisplayMetrics().scaledDensity; }
}
