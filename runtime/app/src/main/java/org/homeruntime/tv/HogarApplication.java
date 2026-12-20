package org.homeruntime.tv;
import org.casa.diagnostics.TechnicalReports;

import android.app.Application;

public final class HogarApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        TechnicalReports.init(this);
        HomeConnection.accessVault = AccessTokens.vault(getSharedPreferences("access_token", MODE_PRIVATE));
        RemoteAccess.init(this);
        PhoneSensorsJob.listen(this);
        var p=RingWatch.settings(this);
        if ("fcm".equals(HomePush.mode(p))) {
            try { FirebaseAlerts.initialize(this,p.getString(HomePush.OPTIONS,"")); }
            catch (Exception failure) { Diagnostics.record(this,"fcm_setup_error"); }
        }
    }
}
