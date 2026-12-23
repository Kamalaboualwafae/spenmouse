package com.kamal.spenmouse;

import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Nothing in this app is allowed to close silently. Any uncaught throwable is written to
 * files/crash.txt and shown in a separate process, so the screen survives the dying process.
 * MainActivity also shows the last saved crash on its next start.
 */
public class CrashGuard {

    static final String FILE = "crash.txt";

    private static volatile boolean installed;

    public static void install(final Context context) {
        if (installed) return;
        installed = true;
        final Context app = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                String text = describe(t, e);
                try { save(app, text); } catch (Throwable ignored) { }
                try { show(app, text); } catch (Throwable ignored) { }
                if (previous != null) {
                    previous.uncaughtException(t, e);
                }
            }
        });
    }

    static String describe(Thread t, Throwable e) {
        StringBuilder sb = new StringBuilder();
        sb.append("ماوس القلم — خطأ\n");
        sb.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()))
          .append("  thread=").append(t != null ? t.getName() : "?")
          .append("  android=").append(Build.VERSION.RELEASE).append("\n\n");
        sb.append(e.getClass().getName());
        if (e.getMessage() != null) sb.append(": ").append(e.getMessage());
        sb.append("\n\n");
        try {
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            String st = sw.toString();
            if (st.length() > 6000) st = st.substring(0, 6000) + "\n…";
            sb.append(st);
        } catch (Throwable ignored) { }
        return sb.toString();
    }

    static void save(Context app, String text) throws Exception {
        File f = new File(app.getFilesDir(), FILE);
        FileOutputStream out = new FileOutputStream(f, false);
        try {
            out.write(text.getBytes("UTF-8"));
        } finally {
            out.close();
        }
    }

    static String readLast(Context ctx) {
        try {
            File f = new File(ctx.getFilesDir(), FILE);
            if (!f.exists()) return null;
            byte[] buf = new byte[(int) Math.min(f.length(), 20000)];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                int n = in.read(buf);
                if (n <= 0) return null;
                return new String(buf, 0, n, "UTF-8");
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    static void clear(Context ctx) {
        try {
            File f = new File(ctx.getFilesDir(), FILE);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) { }
    }

    private static void show(Context app, String text) {
        Intent i = new Intent(app, CrashActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TASK
                | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        i.putExtra("text", text);
        app.startActivity(i);
    }
}
