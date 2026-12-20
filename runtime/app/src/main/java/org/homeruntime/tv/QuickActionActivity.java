package org.homeruntime.tv;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Toast;

/** Runs a favourite from an icon shortcut without opening Hogar. */
public final class QuickActionActivity extends Activity {
    static final String RUN = "org.homeruntime.tv.QUICK_RUN";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String id = RUN.equals(getIntent().getAction()) ? getIntent().getStringExtra(QuickWidget.EXTRA_ID) : null;
        var target = id == null ? null : QuickTargets.cached(this, id);
        if (target == null || !target.actionable()) {
            startActivity(new android.content.Intent(this, HomeActivity.class));
            finish();
            return;
        }
        var app = getApplicationContext();
        Toast.makeText(app, getString(R.string.quick_running, target.label()), Toast.LENGTH_SHORT).show();
        QuickTargets.act(app, id, ok -> {
            if (!ok) new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                    Toast.makeText(app, R.string.quick_failed, Toast.LENGTH_LONG).show());
        });
        finish();
    }
}
