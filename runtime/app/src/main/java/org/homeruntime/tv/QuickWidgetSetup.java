package org.homeruntime.tv;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;

/** Picks the favourite that a one-item widget controls. */
public final class QuickWidgetSetup extends Activity {
    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        var extras = getIntent().getExtras();
        if (extras != null) widgetId = extras.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish();
            return;
        }
        render();
        var app = getApplicationContext();
        new Thread(() -> {
            try {
                QuickTargets.load(app);
            } catch (Exception offline) {
                // The cached favourites are enough to choose.
            }
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) render();
            });
        }, "hogar-widget-setup").start();
    }

    private void render() {
        var panel = new NordicPanel(this, R.string.quick_widget_choose, true);
        var targets = QuickTargets.cached(this);
        if (targets.isEmpty()) panel.status().setText(R.string.quick_widget_empty);
        for (var target : targets) {
            var button = panel.action(R.string.quick_widget_choose, view -> {
                QuickItemWidget.choose(this, widgetId, target.id());
                QuickItemWidget.draw(this, AppWidgetManager.getInstance(this), widgetId);
                setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
                finish();
            });
            button.setText(target.label());
        }
        panel.action(R.string.close, view -> finish());
        panel.show();
    }
}
