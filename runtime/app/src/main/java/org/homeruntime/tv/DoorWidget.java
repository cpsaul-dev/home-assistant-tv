package org.homeruntime.tv;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public final class DoorWidget extends AppWidgetProvider {
    private static final String ENTRY = "org.homeruntime.tv.DoorWidgetEntry";
    private static final String OPEN = "org.homeruntime.tv.OPEN_DOOR_WIDGET";

    static boolean isEntry(Intent intent) {
        return OPEN.equals(intent.getAction()) && intent.getComponent() != null
                && ENTRY.equals(intent.getComponent().getClassName());
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        var route = new Intent(OPEN).setComponent(new ComponentName(context.getPackageName(), ENTRY))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        var open = PendingIntent.getActivity(context, 0, route,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        var views = new RemoteViews(context.getPackageName(), R.layout.door_widget);
        views.setOnClickPendingIntent(R.id.door_widget_open, open);
        manager.updateAppWidget(widgetIds, views);
    }
}
