package org.casa.runtimecore;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Optional local entry point for the diagnostic package. */
public final class LabActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        var panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        panel.setPadding(padding, padding, padding, padding);
        var description = new TextView(this);
        description.setText("Casa Core Lab · isolated Home Assistant on localhost");
        var launch = new Button(this);
        launch.setText("Start local Home Assistant test");
        launch.setOnClickListener(view -> {
            startForegroundService(new Intent(this, CoreLab.class).setAction(CoreLab.RUN_CONTINUOUSLY));
            launch.setEnabled(false);
            description.setText("Home Assistant is preparing or starting on port 39127.");
        });
        panel.addView(description);
        panel.addView(launch);
        setContentView(panel);
        launch.requestFocus();
    }
}
