package org.homeruntime.tv;
import org.casa.diagnostics.TechnicalReports;

import android.app.Application;

public final class HogarApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        TechnicalReports.init(this);
        var p=RingWatch.settings(this);
        if ("fcm".equals(HomePush.mode(p))) {
            try { FirebaseAlerts.initialize(this,p.getString(HomePush.OPTIONS,"")); }
            catch (Exception failure) { Diagnostics.record(this,"fcm_setup_error"); }
        }
    }
}
