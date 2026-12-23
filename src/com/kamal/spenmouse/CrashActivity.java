package com.kamal.spenmouse;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Runs in its own process so it survives the process that crashed. */
public class CrashActivity extends Activity {

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String text = getIntent() != null ? getIntent().getStringExtra("text") : null;
        if (text == null) text = CrashGuard.readLast(this);
        if (text == null) text = "ما كاين حتى خطأ مسجل.";

        getWindow().setStatusBarColor(0xFF0E1116);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF0E1116);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(20), dp(28), dp(20), dp(28));

        TextView title = new TextView(this);
        title.setText("وقع خطأ");
        title.setTextSize(24);
        title.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        title.setTextColor(0xFFFF6B6B);
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText("صوّر هاد الشاشة ولا اضغط «نسخ» وصيفط ليا النص. هادشي كيبين بالضبط فين طاح التطبيق.");
        hint.setTextSize(13);
        hint.setTextColor(0xFF8A93A6);
        hint.setPadding(0, dp(8), 0, dp(16));
        root.addView(hint);

        final TextView body = new TextView(this);
        body.setText(text);
        body.setTextSize(11);
        body.setTextIsSelectable(true);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextColor(0xFFE8ECF3);
        body.setBackground(round(0xFF161B24));
        body.setPadding(dp(12), dp(12), dp(12), dp(12));
        root.addView(body);

        Button copy = new Button(this);
        copy.setText("نسخ النص");
        copy.setAllCaps(false);
        copy.setTextColor(0xFF0B1220);
        copy.setBackground(round(0xFF5B8CFF));
        copy.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        copy.setLayoutParams(lp);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("crash", body.getText()));
                    Toast.makeText(CrashActivity.this, "تنسخ", Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) { }
            }
        });
        root.addView(copy);

        Button close = new Button(this);
        close.setText("سد التطبيق");
        close.setAllCaps(false);
        close.setTextColor(0xFFE8ECF3);
        close.setBackground(round(0xFF2A303C));
        close.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp2.topMargin = dp(10);
        close.setLayoutParams(lp2);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        root.addView(close);

        scroll.addView(root);
        setContentView(scroll);
    }

    private GradientDrawable round(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(14));
        return d;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
