package com.kamal.spenmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** Small floating pill: shows the air mode and the live pen report rate, tap to switch mode. */
public class ChipView extends View {

    static final int W_DP = 156, H_DP = 44;

    private static final int C_BG = 0xE80E1116;
    private static final int C_BORDER = 0x33FFFFFF;
    private static final int C_TEXT = 0xFFE8ECF3;
    private static final int C_MUTED = 0xFF8A93A6;
    private static final int C_OK = 0xFF35C07A;
    private static final int C_WARN = 0xFFFFB020;
    private static final int C_BAD = 0xFFFF5B5B;

    private final MouseService svc;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rBg = new RectF();

    private float downRawX, downRawY, lastRawX, lastRawY;
    private boolean moved;

    public ChipView(MouseService service) {
        super(service);
        this.svc = service;
        stroke.setStyle(Paint.Style.STROKE);
        text.setColor(C_TEXT);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rBg.set(0, 0, w, h);
    }

    @Override protected void onDraw(Canvas c) {
        fill.setColor(C_BG);
        c.drawRoundRect(rBg, dp(22), dp(22), fill);
        stroke.setColor(C_BORDER);
        stroke.setStrokeWidth(dp(1));
        c.drawRoundRect(new RectF(dp(0.5f), dp(0.5f), getWidth() - dp(0.5f), getHeight() - dp(0.5f)),
                dp(22), dp(22), stroke);

        String state = svc.getAirState();
        int dot;
        if (AirPen.STATE_CONNECTED.equals(state)) dot = C_OK;
        else if (AirPen.STATE_CONNECTING.equals(state)) dot = C_WARN;
        else if (AirPen.STATE_UNSUPPORTED.equals(state) || AirPen.STATE_FAILED.equals(state)) dot = C_BAD;
        else dot = C_MUTED;

        fill.setColor(dot);
        c.drawCircle(dp(16), getHeight() / 2f, dp(4.5f), fill);

        boolean scroll = svc.getMode() == MouseService.MODE_SCROLL;
        text.setColor(C_TEXT);
        text.setTextSize(sp(12.5f));
        c.drawText(scroll ? "سكرولي" : "مؤشر", dp(16) + dp(56), getHeight() / 2f + dp(4.5f), text);

        text.setColor(C_MUTED);
        text.setTextSize(sp(10f));
        c.drawText(svc.getRate() + "/ث", getWidth() - dp(26), getHeight() / 2f + dp(3.5f), text);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = lastRawX = e.getRawX();
                downRawY = lastRawY = e.getRawY();
                moved = false;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float rx = e.getRawX(), ry = e.getRawY();
                if (Math.abs(rx - downRawX) + Math.abs(ry - downRawY) > dp(6)) moved = true;
                if (moved) svc.moveChipBy(rx - lastRawX, ry - lastRawY);
                lastRawX = rx;
                lastRawY = ry;
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (!moved) {
                    svc.toggleMode();
                    invalidate();
                } else {
                    svc.saveChipPosition();
                }
                return true;
            default:
                return true;
        }
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
    private float sp(float v) { return v * getResources().getDisplayMetrics().scaledDensity; }
}
