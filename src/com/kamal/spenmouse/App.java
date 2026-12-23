package com.kamal.spenmouse;

import android.app.Application;
import android.content.Context;

/** Installs the crash guard before anything else in the app runs. */
public class App extends Application {

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        try {
            CrashGuard.install(base);
        } catch (Throwable ignored) { }
    }

    @Override public void onCreate() {
        super.onCreate();
        try {
            CrashGuard.install(this);
        } catch (Throwable ignored) { }
    }
}
