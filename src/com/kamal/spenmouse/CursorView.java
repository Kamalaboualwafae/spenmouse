package com.kamal.spenmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** The arrow. Drawn at the window origin, so the window position is the click point. */
public class CursorView extends View {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();

    public CursorView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null); // needed for the drop shadow
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFFFFFFFF);
        fill.setShadowLayer(dp(2.5f), dp(0.8f), dp(1.2f), 0x77000000);
        line.setStyle(Paint.Style.STROKE);
        line.setColor(0xCC0B0E13);
        line.setStrokeWidth(dp(1.1f));
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setShadowLayer(dp(2.5f), dp(0.8f), dp(1.2f), 0x77000000);

        arrow.moveTo(2f, 1f);
        arrow.lineTo(2f, 24.2f);
        arrow.lineTo(7.7f, 18.9f);
        arrow.lineTo(10.9f, 26.4f);
        arrow.lineTo(14.7f, 24.6f);
        arrow.lineTo(11.5f, 17.5f);
        arrow.lineTo(18.8f, 16.9f);
        arrow.close();
    }

    @Override protected void onDraw(Canvas c) {
        float sx = getWidth() / 21.5f;
        float sy = getHeight() / 28.0f;
        c.save();
        c.scale(sx, sy);
        c.drawPath(arrow, fill);
        c.drawPath(arrow, line);
        c.restore();
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
