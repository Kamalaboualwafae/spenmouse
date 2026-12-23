package com.kamal.spenmouse;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    static final String PREFS = "spenmouse";
    static final String K_RUNNING = "running";
    static final String K_CX = "cx";
    static final String K_CY = "cy";
    static final String K_PX = "px";
    static final String K_PY = "py";
    static final String K_SENS = "sens";

    private static final int C_BG = 0xFF0E1116;
    private static final int C_CARD = 0xFF161B24;
    private static final int C_STROKE = 0x1FFFFFFF;
    private static final int C_TEXT = 0xFFE8ECF3;
    private static final int C_MUTED = 0xFF8A93A6;
    private static final int C_ACCENT = 0xFF5B8CFF;
    private static final int C_OK = 0xFF35C07A;
    private static final int C_WARN = 0xFFFFB020;

    private TextView svcPill, mousePill, sensValue;
    private Button mainBtn;
    private SeekBar sensBar;
    private LinearLayout root;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(C_BG);
        getWindow().setNavigationBarColor(C_BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(C_BG);
        scroll.setFillViewport(true);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text("ماوس القلم", 27, C_TEXT, Typeface.BOLD);
        root.addView(title);
        TextView sub = text("حوّل قلم S Pen لماوس كيتحكم فالهاتف كامل.", 13.5f, C_MUTED, Typeface.NORMAL);
        LinearLayout.LayoutParams lp = wrap(); lp.topMargin = dp(6); lp.bottomMargin = dp(20);
        root.addView(sub, lp);

        // -------- card 1: accessibility service
        LinearLayout c1 = card();
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        TextView t1 = text("١ · خدمة الوصول", 16.5f, C_TEXT, Typeface.BOLD);
        row1.addView(t1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        svcPill = pill();
        row1.addView(svcPill);
        c1.addView(row1);
        c1.addView(body("أندرويد ما كيسمحش لأي تطبيق يشغّل خدمة الوصول بوحدو. خاصك تفعّلها بيدك مرة وحدة، ومن بعد كتخدم بوحدها."));
        Button b1 = button("فتح إعدادات الوصول", false);
        b1.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAccessibilitySettings(); }
        });
        c1.addView(b1);
        c1.addView(hint("فالإعدادات: إمكانية الوصول ← التطبيقات المثبتة ← ماوس القلم ← تشغيل."));
        root.addView(c1);

        // -------- card 2: run
        LinearLayout c2 = card();
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        row2.addView(text("٢ · الماوس", 16.5f, C_TEXT, Typeface.BOLD),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mousePill = pill();
        row2.addView(mousePill);
        c2.addView(row2);
        mainBtn = button("تشغيل الماوس", true);
        mainBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!serviceEnabled()) {
                    toast("فعّل خدمة الوصول أولاً");
                    openAccessibilitySettings();
                    return;
                }
                MouseService s = MouseService.get();
                if (s == null) {
                    toast("الخدمة مازال ما واجداش، عاود من بعد ثانية");
                    return;
                }
                if (s.isShown()) { s.hide(); }
                else { s.show(); toast("الماوس تدار. حرّك القلم فوق اللوحة."); }
                refresh();
            }
        });
        c2.addView(mainBtn);

        LinearLayout sensRow = new LinearLayout(this);
        sensRow.setOrientation(LinearLayout.HORIZONTAL);
        sensRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sensRow.setGravity(Gravity.CENTER_VERTICAL);
        sensRow.addView(text("سرعة المؤشر", 13.5f, C_MUTED, Typeface.NORMAL),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sensValue = text("2.2×", 13.5f, C_ACCENT, Typeface.BOLD);
        sensRow.addView(sensValue);
        LinearLayout.LayoutParams slp = wrap(); slp.topMargin = dp(14);
        c2.addView(sensRow, slp);

        sensBar = new SeekBar(this);
        sensBar.setMax(100);
        float saved = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getFloat(K_SENS, MouseService.SENS_DEFAULT);
        sensBar.setProgress(sensToProgress(saved));
        sensValue.setText(String.format(java.util.Locale.US, "%.1f×", saved));
        sensBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                float s = progressToSens(p);
                sensValue.setText(String.format(java.util.Locale.US, "%.1f×", s));
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putFloat(K_SENS, s).apply();
                MouseService ms = MouseService.get();
                if (ms != null) ms.sens = s;
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });
        c2.addView(sensBar);
        c2.addView(hint("كل ما زادت، كل ما تحرك المؤشر أكثر بنفس حركة القلم."));
        root.addView(c2);

        // -------- card 3: how to use
        LinearLayout c3 = card();
        c3.addView(text("كيفاش تستعملو", 16.5f, C_TEXT, Typeface.BOLD));
        String[] steps = new String[]{
                "حرّك القلم فوق لوحة اللمس ← المؤشر كيتحرك فنفس اللحظة.",
                "ضربة خفيفة على اللوحة = ضغطة فبلاصة المؤشر (كتحل التطبيقات).",
                "ضغطة طويلة بلا حركة = سحب: حرّك القلم وانت ضاغط، ومنين ترفع كتحل.",
                "▲ ▼ = سكرولي فوق / تحت فأي تطبيق (تيك توك، إنستغرام، فيسبوك...). بقّي ضاغط باش يتكرر.",
                "رجوع / تطبيقات = التنقل بين التطبيقات.",
                "المقبض الفوق فلوحة اللمس = تحريك اللوحة فين بغيت. ✕ = تسد الماوس.",
                "إلا وصلت لآخر الشاشة، رفع القلم وعاود اسحب من جديد."
        };
        for (String s : steps) c3.addView(bullet(s));
        root.addView(c3);

        TextView foot = text("بلا أنترنت · بلا إعلانات · بلا حساب · ما كيقراش محتوى الشاشة", 11.5f, 0x66FFFFFF, Typeface.NORMAL);
        LinearLayout.LayoutParams flp = wrap(); flp.topMargin = dp(18);
        foot.setGravity(Gravity.CENTER);
        root.addView(foot, flp);

        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        boolean enabled = serviceEnabled();
        setPill(svcPill, enabled ? "مفعّلة" : "ماشي مفعّلة", enabled ? C_OK : C_WARN);
        boolean running = MouseService.isShown();
        setPill(mousePill, running ? "خدّام" : "واقف", running ? C_OK : C_MUTED);
        mainBtn.setText(running ? "إيقاف الماوس" : "تشغيل الماوس");
        mainBtn.setBackground(roundRect(running ? 0xFF2A303C : C_ACCENT, dp(13)));
        mainBtn.setTextColor(running ? C_TEXT : 0xFF0B1220);
        mainBtn.setPadding(dp(16), dp(12), dp(16), dp(12));
    }

    private boolean serviceEnabled() {
        try {
            String s = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (TextUtils.isEmpty(s)) return false;
            String full = getPackageName() + "/" + MouseService.class.getName();
            String shortForm = getPackageName() + "/." + MouseService.class.getSimpleName();
            String lower = s.toLowerCase();
            return lower.contains(full.toLowerCase()) || lower.contains(shortForm.toLowerCase());
        } catch (Throwable t) {
            return false;
        }
    }

    private void openAccessibilitySettings() {
        try {
            Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            toast("ما قدرتش نفتح الإعدادات. دوّر على «إمكانية الوصول» بيدك.");
        }
    }

    // ------------------------------------------------------------- ui helpers

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        l.setPadding(dp(16), dp(16), dp(16), dp(16));
        l.setBackground(roundRectStroke(C_CARD, dp(18), C_STROKE, dp(1)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        l.setLayoutParams(lp);
        return l;
    }

    private TextView text(String s, float size, int color, int style) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(Typeface.SANS_SERIF, style));
        t.setLineSpacing(dp(3), 1f);
        return t;
    }

    private TextView body(String s) {
        TextView t = text(s, 13, C_MUTED, Typeface.NORMAL);
        LinearLayout.LayoutParams lp = wrap(); lp.topMargin = dp(10); lp.bottomMargin = dp(14);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView hint(String s) {
        TextView t = text(s, 11.5f, 0x8A8A93A6, Typeface.NORMAL);
        LinearLayout.LayoutParams lp = wrap(); lp.topMargin = dp(10);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView bullet(String s) {
        TextView t = text("•  " + s, 12.5f, 0xB3E8ECF3, Typeface.NORMAL);
        LinearLayout.LayoutParams lp = wrap(); lp.topMargin = dp(7);
        t.setLayoutParams(lp);
        return t;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        b.setTextColor(primary ? 0xFF0B1220 : C_TEXT);
        b.setBackground(roundRectStroke(primary ? C_ACCENT : 0x1FFFFFFF, dp(13),
                primary ? 0 : C_STROKE, dp(1)));
        b.setMinHeight(dp(48));
        b.setStateListAnimator(null);
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        return b;
    }

    private TextView pill() {
        TextView t = new TextView(this);
        t.setTextSize(11);
        t.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        return t;
    }

    private void setPill(TextView t, String label, int color) {
        t.setText(label);
        t.setTextColor(color);
        GradientDrawable d = roundRectStroke((color & 0x00FFFFFF) | 0x26000000, dp(20), 0, 0);
        d.setStroke(dp(1), (color & 0x00FFFFFF) | 0x55000000);
        t.setBackground(d);
    }

    private GradientDrawable roundRect(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private GradientDrawable roundRectStroke(int color, int radius, int stroke, int w) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        if (w > 0) d.setStroke(w, stroke);
        return d;
    }

    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int sensToProgress(float s) {
        float t = (s - MouseService.SENS_MIN) / (MouseService.SENS_MAX - MouseService.SENS_MIN);
        return Math.round(Math.max(0f, Math.min(1f, t)) * 100f);
    }

    private float progressToSens(int p) {
        return MouseService.SENS_MIN
                + (MouseService.SENS_MAX - MouseService.SENS_MIN) * (p / 100f);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
