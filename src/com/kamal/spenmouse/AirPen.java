package com.kamal.spenmouse;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.samsung.android.sdk.penremote.AirMotionEvent;
import com.samsung.android.sdk.penremote.ButtonEvent;
import com.samsung.android.sdk.penremote.SpenEvent;
import com.samsung.android.sdk.penremote.SpenEventListener;
import com.samsung.android.sdk.penremote.SpenRemote;
import com.samsung.android.sdk.penremote.SpenUnit;
import com.samsung.android.sdk.penremote.SpenUnitManager;

/**
 * Thin wrapper over Samsung's S Pen Remote SDK (spenremote-v1.0.1, 2019).
 *
 * The SDK gives two things and nothing else:
 *   - AirMotionEvent: deltaX / deltaY per motion report, with a timestamp. No absolute position,
 *     no fixed documented report rate: the rate is whatever the pen firmware and Samsung's
 *     system service deliver.
 *   - ButtonEvent: ACTION_DOWN / ACTION_UP from the pen button, with a timestamp.
 *
 * Everything runs through a binder to Samsung's system service, so callbacks arrive on a binder
 * thread; the owner must hop to the main thread itself.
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

    public AirPen(Callback cb) { this.cb = cb; }

    public String getState() { return state; }
    public boolean isConnected() { return STATE_CONNECTED.equals(state); }

    /** True when this device's S Pen reports both button and air-motion events. */
    public static boolean isSupported() {
        try {
            SpenRemote r = SpenRemote.getInstance();
            return r.isFeatureEnabled(SpenRemote.FEATURE_TYPE_BUTTON)
                    && r.isFeatureEnabled(SpenRemote.FEATURE_TYPE_AIR_MOTION);
        } catch (Throwable t) {
            return false;
        }
    }

    public void connect(final Context ctx) {
        setState(STATE_CONNECTING);
        try {
            remote = SpenRemote.getInstance();
            remote.connect(ctx.getApplicationContext(), new SpenRemote.ConnectionResultCallback() {
                @Override public void onSuccess(SpenUnitManager manager) {
                    units = manager;
                    setState(STATE_CONNECTED);
                    // Samsung's own sample apps wait before registering; the system service is
                    // not ready for listeners the instant the binder returns.
                    h.postDelayed(new Runnable() {
                        @Override public void run() { register(ctx); }
                    }, REGISTER_DELAY_MS);
                }
                @Override public void onFailure(int errorCode) {
                    Log.w(TAG, "connect failed: " + errorCode);
                    setState(errorCode == SpenRemote.Error.UNSUPPORTED_DEVICE
                            ? STATE_UNSUPPORTED : STATE_FAILED);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "connect threw", t);
            setState(STATE_UNSUPPORTED);
        }
    }

    private void register(Context ctx) {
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
            setState(STATE_CONNECTED);
        } catch (Throwable t) {
            Log.w(TAG, "register threw", t);
            setState(STATE_FAILED);
        }
    }

    public void disconnect(Context ctx) {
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
            if (remote != null) remote.disconnect(ctx.getApplicationContext());
        } catch (Throwable ignored) { }
        remote = null;
        setState(STATE_IDLE);
    }

    private void setState(String s) {
        state = s;
        try { cb.onState(s); } catch (Throwable ignored) { }
    }
}
