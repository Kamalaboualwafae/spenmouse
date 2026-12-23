package com.kamal.spenmouse;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
    private static final int C_BAD = 0xFFFF5B5B;

    private TextView svcPill, penPill, mousePill, sensValue, rateText, modeText, diagText;
    private AirPen airPen;
    private Button mainBtn, airBtn, padBtn, modeBtn;
    private SeekBar sensBar;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            ui.postDelayed(this, 700);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            buildUi();
        } catch (Throwable t) {
            crashScreen(t);
        }
    }

    private void crashScreen(Throwable t) {
        String text = CrashGuard.describe(Thread.currentThread(), t);
        try { CrashGuard.save(this, text); } catch (Throwable ignored) { }
        try {
            Intent i = new Intent(this, CrashActivity.class);
            i.putExtra("text", text);
            startActivity(i);
        } catch (Throwable ignored) { }
        finish();
    }

    private void buildUi() {
        getWindow().setStatusBarColor(C_BG);
        getWindow().setNavigationBarColor(C_BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(C_BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final String lastCrash = CrashGuard.readLast(this);
        if (lastCrash != null) {
            LinearLayout box = card();
            TextView h = text("آخر خطأ مسجل", 15, 0xFFFF6B6B, Typeface.BOLD);
            box.addView(h);
            TextView body = text(lastCrash, 10, 0xFFE8ECF3, Typeface.NORMAL);
            body.setTextIsSelectable(true);
            body.setTypeface(Typeface.MONOSPACE);
            LinearLayout.LayoutParams blp = wrap(); blp.topMargin = dp(8);
            box.addView(body, blp);
            Button clear = button("مسح الخطأ", false);
            clear.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    CrashGuard.clear(MainActivity.this);
                    recreate();
                }
            });
            box.addView(clear);
            root.addView(box);
        }

        root.addView(text("ماوس القلم", 27, C_TEXT, Typeface.BOLD));
        TextView sub = text("خلّي الهاتف فالطابلة وتحكّم فيه بالقلم من بعيد.", 13.5f, C_MUTED, Typeface.NORMAL);
        LinearLayout.LayoutParams lp = wrap(); lp.topMargin = dp(6); lp.bottomMargin = dp(20);
        root.addView(sub, lp);

        // ---------------- card 1: accessibility
        LinearLayout c1 = card();
        c1.addView(rowWithPill("١ · خدمة الوصول", svcPill = pill()));
        c1.addView(body("أندرويد ما كيسمحش لأي تطبيق يشغّل خدمة الوصول بوحدو. خاصك تفعّلها بيدك مرة وحدة."));
        Button b1 = button("فتح إعدادات الوصول", false);
        b1.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAccessibilitySettings(); }
        });
        c1.addView(b1);
        root.addView(c1);

        // ---------------- card 2: air control
        LinearLayout c2 = card();
        c2.addView(rowWithPill("٢ · القلم فالسماء", penPill = pill()));
        c2.addView(body("خرّج القلم من الفتحة. كيخدم غير ملي يكون خارج الهاتف ومقرون بالبلوتوث، ولازم «Air actions» تكون مفتوحة: الإعدادات ← الميزات المتقدمة ← S Pen ← Air actions."));

        airBtn = button("تشغيل التحكم بالقلم", true);
        airBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MouseService s = requireService();
                if (s == null) return;
                boolean on = s.isAirEnabled() && s.isShown() && airPen != null;
                if (on) {
                    stopPen();
                    s.setAirEnabled(false);
                } else {
                    s.setAirEnabled(true);
                    startPen();
                    toast("الماوس خدام. التيليفون فطبلة دابا.");
                    ui.postDelayed(new Runnable() {
                        @Override public void run() { moveTaskToBack(true); }
                    }, 1200);
                }
                refresh();
            }
        });
        c2.addView(airBtn);

        rateText = text("— /ث", 30, C_ACCENT, Typeface.BOLD);
        LinearLayout.LayoutParams rlp = wrap(); rlp.topMargin = dp(14);
        rateText.setGravity(Gravity.CENTER);
        c2.addView(rateText, rlp);
        TextView rateHint = text("حرّك القلم فالهوا دابا: هاد الرقم خاصو يطلع فوق الصفر. إلا بقى صفر، القلم ما كيبعتش إشارات.", 11.5f, C_MUTED, Typeface.NORMAL);
        rateHint.setGravity(Gravity.CENTER);
        c2.addView(rateHint);

        diagText = text("", 10, 0x8A8A93A6, Typeface.NORMAL);
        diagText.setTextIsSelectable(true);
        LinearLayout.LayoutParams dlp = wrap(); dlp.topMargin = dp(10);
        c2.addView(diagText, dlp);

        modeBtn = button("الوضع: مؤشر", false);
        LinearLayout.LayoutParams mlp = wrap(); mlp.topMargin = dp(14);
        modeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MouseService s = requireService();
                if (s == null) return;
                s.toggleMode();
                refresh();
            }
        });
        c2.addView(modeBtn, mlp);
        modeText = text("«سكرولي»: حرّك القلم فوق/تحت باش تسكرولي فـتيك توك وإنستغرام.", 11.5f, 0x8A8A93A6, Typeface.NORMAL);
        LinearLayout.LayoutParams mtlp = wrap(); mtlp.topMargin = dp(8);
        c2.addView(modeText, mtlp);
        root.addView(c2);

        // ---------------- card 3: optional pad
        LinearLayout c3 = card();
        c3.addView(rowWithPill("٣ · لوحة اللمس (اختياري)", mousePill = pill()));
        c3.addView(body("لوحة صغيرة كتستعملها بالقلم على الشاشة ولا بالصبع، ملي يكون القلم مسدود ولا ما بغيتيش تحرك يدك فالهوا."));
        padBtn = button("تشغيل اللوحة", false);
        padBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MouseService s = requireService();
                if (s == null) return;
                s.setPadVisible(!s.isPadVisible());
                refresh();
            }
        });
        c3.addView(padBtn);
        root.addView(c3);

        // ---------------- card 4: sensitivity
        LinearLayout c4 = card();
        c4.addView(text("سرعة المؤشر", 16.5f, C_TEXT, Typeface.BOLD));
        c4.addView(body("كتأثر على حركة المؤشر فالهوا وعلى اللوحة بجوج. جرّب حتى تلقالك واحدة مريحة."));
        LinearLayout sensRow = new LinearLayout(this);
        sensRow.setOrientation(LinearLayout.HORIZONTAL);
        sensRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sensRow.setGravity(Gravity.CENTER_VERTICAL);
        sensRow.addView(text("السرعة", 13.5f, C_MUTED, Typeface.NORMAL),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sensValue = text("2.2×", 13.5f, C_ACCENT, Typeface.BOLD);
        sensRow.addView(sensValue);
        c4.addView(sensRow);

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
        c4.addView(sensBar);
        root.addView(c4);

        // ---------------- card 5: how to use
        LinearLayout c5 = card();
        c5.addView(text("كيفاش تستعملو", 16.5f, C_TEXT, Typeface.BOLD));
        String[] steps = new String[]{
                "خرّج القلم من الفتحة، وخليه فالمدى (حوالي 10 متر).",
                "حرّك القلم فالهوا ← المؤشر كيتبعو.",
                "زر القلم = ضغطة فبلاصة المؤشر. كتحل التطبيقات، وكتضغط فـتيك توك.",
                "بدّل لـ«سكرولي» من الشريط الفوق ولا من هنا، وحرّك القلم فوق/تحت باش تسكرولي.",
                "فـ«سكرولي» زر القلم كيرجعك للمؤشر.",
                "الشريط الفوق كيبين الوضع وعدد إشارات القلم فالثانية، ودوزو فين بغيت.",
                "«✕» فلوحة اللمس كتسد الماوس كامل؛ رجع من هنا."
        };
        for (String s : steps) c5.addView(bullet(s));
        root.addView(c5);

        TextView foot = text("بلا أنترنت · بلا إعلانات · بلا حساب · ما كيقراش محتوى الشاشة", 11.5f, 0x66FFFFFF, Typeface.NORMAL);
        LinearLayout.LayoutParams flp = wrap(); flp.topMargin = dp(18);
        foot.setGravity(Gravity.CENTER);
        root.addView(foot, flp);

        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        ui.removeCallbacks(tick);
        ui.postDelayed(tick, 700);
    }

    @Override public void onBackPressed() {
        // keep this Activity (and the pen connection) alive instead of finishing
        moveTaskToBack(true);
    }

    private void startPen() {
        try {
            MouseService s = MouseService.get();
            if (s == null) return;
            if (airPen == null) airPen = new AirPen(s.getAirCallback());
            s.attachAir(airPen);
            airPen.connect(this);
        } catch (Throwable t) {
            try { CrashGuard.save(this, CrashGuard.describe(Thread.currentThread(), t)); }
            catch (Throwable ignored) { }
            toast("ما قدرتش نتصل بالقلم: " + t.getClass().getSimpleName());
        }
    }

    private void stopPen() {
        if (airPen != null) {
            try { airPen.disconnect(this); } catch (Throwable ignored) { }
            airPen = null;
        }
        MouseService s = MouseService.get();
        if (s != null) s.detachAir();
    }

    @Override protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tick);
    }

    private MouseService requireService() {
        MouseService s = MouseService.get();
        if (s == null) {
            if (!serviceEnabled()) {
                toast("فعّل خدمة الوصول أولاً");
                openAccessibilitySettings();
            } else {
                toast("الخدمة مازال ما واجداش، عاود من بعد ثانية");
            }
            return null;
        }
        return s;
    }

    private void refresh() {
        try {
            refreshInner();
        } catch (Throwable t) {
            try { CrashGuard.save(this, CrashGuard.describe(Thread.currentThread(), t)); }
            catch (Throwable ignored) { }
        }
    }

    private void refreshInner() {
        boolean enabled = serviceEnabled();
        setPill(svcPill, enabled ? "مفعّلة" : "ماشي مفعّلة", enabled ? C_OK : C_WARN);

        MouseService s = MouseService.get();
        boolean running = s != null && s.isShown();
        boolean air = s != null && s.isAirEnabled() && s.isShown();

        String state = s != null ? s.getAirState() : AirPen.STATE_IDLE;
        if (AirPen.STATE_CONNECTED.equals(state)) setPill(penPill, "متصل", C_OK);
        else if (AirPen.STATE_CONNECTING.equals(state)) setPill(penPill, "كيتوصل", C_WARN);
        else if (AirPen.STATE_UNSUPPORTED.equals(state)) setPill(penPill, "غير مدعوم", C_BAD);
        else if (AirPen.STATE_FAILED.equals(state)) setPill(penPill, "فشل", C_BAD);
        else setPill(penPill, "واقف", C_MUTED);

        airBtn.setText(air ? "إيقاف التحكم بالقلم" : "تشغيل التحكم بالقلم");
        airBtn.setBackground(roundRect(air ? 0xFF2A303C : C_ACCENT, dp(13)));
        airBtn.setTextColor(air ? C_TEXT : 0xFF0B1220);
        airBtn.setPadding(dp(16), dp(12), dp(16), dp(12));

        if (air && s != null) {
            rateText.setText(s.getRate() + " /ث");
            rateText.setTextColor(s.getRate() > 0 ? C_OK : C_WARN);
        } else {
            rateText.setText("— /ث");
            rateText.setTextColor(C_MUTED);
        }
        if (diagText != null) {
            String d = s != null ? s.getAirDiag() : "";
            diagText.setText(d == null || d.length() == 0 ? "" : "تشخيص: " + d);
        }

        int mode = s != null ? s.getMode() : MouseService.MODE_CURSOR;
        modeBtn.setText(mode == MouseService.MODE_SCROLL ? "الوضع: سكرولي" : "الوضع: مؤشر");
        modeBtn.setBackground(roundRectStroke(0x1FFFFFFF, dp(13), C_STROKE, dp(1)));

        boolean pad = s != null && s.isPadVisible();
        setPill(mousePill, pad ? "خدّامة" : "واقفة", pad ? C_OK : C_MUTED);
        padBtn.setText(pad ? "إيقاف اللوحة" : "تشغيل اللوحة");

        if (!enabled) {
            airBtn.setEnabled(true);
        }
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

    private LinearLayout rowWithPill(String title, TextView pill) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(text(title, 16.5f, C_TEXT, Typeface.BOLD),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(pill);
        return row;
    }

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
        GradientDrawable d = roundRect((color & 0x00FFFFFF) | 0x26000000, dp(20));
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
