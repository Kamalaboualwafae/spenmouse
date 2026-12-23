package com.kamal.spenmouse;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.samsung.android.sdk.SsdkVendorCheck;
import com.samsung.android.sdk.penremote.AirMotionEvent;
import com.samsung.android.sdk.penremote.ButtonEvent;
import com.samsung.android.sdk.penremote.SpenEvent;
import com.samsung.android.sdk.penremote.SpenEventListener;
import com.samsung.android.sdk.penremote.SpenRemote;
import com.samsung.android.sdk.penremote.SpenUnit;
import com.samsung.android.sdk.penremote.SpenUnitManager;

/**
 * Wrapper over Samsung's S Pen Remote SDK (spenremote-v1.0.1, 2019).
 *
 * Hard requirement read out of the SDK bytecode: connect() throws
 * IllegalArgumentException("Activity context is only allowed.") unless the Context is an Activity.
 * The SDK then checks SsdkVendorCheck.isSamsungDevice(), that com.samsung.android.service.aircommand
 * exists, and the floating feature SEC_FLOATING_FEATURE_COMMON_SUPPORT_BLE_SPEN, and builds its
 * feature table from SEC_FLOATING_FEATURE_COMMON_CONFIG_BLE_SPEN_SPEC. Any of those failing ends in
 * onFailure(-1), which is indistinguishable from "unsupported" unless we record the checks ourselves.
 *
 * So: connect from an Activity, and keep that Activity alive (moveTaskToBack) for the mouse to keep
 * working while another app is in front.
 */
public class AirPen {

    private static final String TAG = "AirPen";
    private static final long REGISTER_DELAY_MS = 800;

    public interface Callback {
        void onMotion(float dx, float dy, long ts);
        void onButton(int action, long ts);
        void onState(String state);
    }

    public static final String STATE_IDLE = "idle";
    public static final String STATE_CONNECTING = "connecting";
    public static final String STATE_CONNECTED = "connected";
    public static final String STATE_UNSUPPORTED = "unsupported";
    public static final String STATE_FAILED = "failed";

    private final Callback cb;
    private final Handler h = new Handler(Looper.getMainLooper());
    private SpenRemote remote;
    private SpenUnitManager units;
    private boolean listenersRegistered;
    private String state = STATE_IDLE;
    private String diag = "";

    public AirPen(Callback cb) { this.cb = cb; }

    public String getState() { return state; }
    public String getDiag() { return diag; }
    public boolean isConnected() { return STATE_CONNECTED.equals(state); }

    public static boolean isSupported() {
        try {
            SpenRemote r = SpenRemote.getInstance();
            return r.isFeatureEnabled(SpenRemote.FEATURE_TYPE_BUTTON)
                    && r.isFeatureEnabled(SpenRemote.FEATURE_TYPE_AIR_MOTION);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Everything the SDK checks, recorded as text so a failure names itself. */
    private String preflight(Context ctx) {
        StringBuilder sb = new StringBuilder();
        try {
            sb.append("samsung=").append(SsdkVendorCheck.isSamsungDevice());
        } catch (Throwable t) {
            sb.append("samsung=EX(").append(t.getClass().getSimpleName()).append(")");
        }
        sb.append(" aircmd=").append(hasPackage(ctx, "com.samsung.android.service.aircommand"));
        sb.append(" bleSpen=").append(floatingBool("SEC_FLOATING_FEATURE_COMMON_SUPPORT_BLE_SPEN"));
        sb.append(" spec=").append(floatingString("SEC_FLOATING_FEATURE_COMMON_CONFIG_BLE_SPEN_SPEC"));
        try {
            SpenRemote r = SpenRemote.getInstance();
            sb.append(" btn=").append(r.isFeatureEnabled(SpenRemote.FEATURE_TYPE_BUTTON));
            sb.append(" air=").append(r.isFeatureEnabled(SpenRemote.FEATURE_TYPE_AIR_MOTION));
        } catch (Throwable t) {
            sb.append(" feat=EX(").append(t.getClass().getSimpleName()).append(")");
        }
        return sb.toString();
    }

    private static String hasPackage(Context ctx, String pkg) {
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return "yes";
        } catch (Throwable t) {
            return "no";
        }
    }

    private static String floatingBool(String key) {
        try {
            Class<?> c = Class.forName("com.samsung.android.feature.SemFloatingFeature");
            Object inst = c.getMethod("getInstance").invoke(null);
            Object v = c.getMethod("getBoolean", String.class).invoke(inst, key);
            return String.valueOf(v);
        } catch (Throwable t) {
            return "EX(" + t.getClass().getSimpleName() + ")";
        }
    }

    private static String floatingString(String key) {
        try {
            Class<?> c = Class.forName("com.samsung.android.feature.SemFloatingFeature");
            Object inst = c.getMethod("getInstance").invoke(null);
            Object v = c.getMethod("getString", String.class, String.class).invoke(inst, key, "");
            String s = String.valueOf(v);
            return s.isEmpty() ? "(empty)" : s;
        } catch (Throwable t) {
            return "EX(" + t.getClass().getSimpleName() + ")";
        }
    }

    public void connect(final Activity activity) {
        setState(STATE_CONNECTING);
        String pre = activity == null ? "no-activity" : preflight(activity);
        if (activity == null) {
            diag = pre;
            setState(STATE_FAILED);
            return;
        }
        try {
            remote = SpenRemote.getInstance();
            remote.connect(activity, new SpenRemote.ConnectionResultCallback() {
                @Override public void onSuccess(SpenUnitManager manager) {
                    units = manager;
                    diag = pre + " | connect=ok";
                    setState(STATE_CONNECTED);
                    h.postDelayed(new Runnable() {
                        @Override public void run() { register(); }
                    }, REGISTER_DELAY_MS);
                }
                @Override public void onFailure(int errorCode) {
                    diag = pre + " | connect=FAIL(" + errorCode + ")";
                    Log.w(TAG, "connect failed: " + errorCode);
                    setState(STATE_FAILED);
                }
            });
        } catch (Throwable t) {
            diag = pre + " | connect=EX " + t.getClass().getSimpleName() + ": " + t.getMessage();
            Log.w(TAG, "connect threw", t);
            setState(STATE_FAILED);
        }
    }

    private void register() {
        if (units == null || listenersRegistered) return;
        try {
            SpenUnit buttonUnit = units.getUnit(SpenUnit.TYPE_BUTTON);
            SpenUnit motionUnit = units.getUnit(SpenUnit.TYPE_AIR_MOTION);
            units.registerSpenEventListener(new SpenEventListener() {
                @Override public void onEvent(SpenEvent event) {
                    try {
                        ButtonEvent b = new ButtonEvent(event);
                        cb.onButton(b.getAction(), b.getTimeStamp());
                    } catch (Throwable ignored) { }
                }
            }, buttonUnit);
            units.registerSpenEventListener(new SpenEventListener() {
                @Override public void onEvent(SpenEvent event) {
                    try {
                        AirMotionEvent m = new AirMotionEvent(event);
                        cb.onMotion(m.getDeltaX(), m.getDeltaY(), m.getTimeStamp());
                    } catch (Throwable ignored) { }
                }
            }, motionUnit);
            listenersRegistered = true;
            diag = diag + " | reg=ok";
        } catch (Throwable t) {
            diag = diag + " | reg=EX " + t.getClass().getSimpleName() + ": " + t.getMessage();
            setState(STATE_FAILED);
        }
    }

    public void disconnect(Activity activity) {
        try {
            if (units != null && listenersRegistered) {
                try { units.unregisterSpenEventListener(units.getUnit(SpenUnit.TYPE_BUTTON)); }
                catch (Throwable ignored) { }
                try { units.unregisterSpenEventListener(units.getUnit(SpenUnit.TYPE_AIR_MOTION)); }
                catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        listenersRegistered = false;
        units = null;
        try {
            if (remote != null && activity != null) remote.disconnect(activity);
        } catch (Throwable ignored) { }
        remote = null;
        setState(STATE_IDLE);
    }

    private void setState(String s) {
        state = s;
        try { cb.onState(s); } catch (Throwable ignored) { }
    }
}
