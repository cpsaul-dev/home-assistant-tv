package org.homeruntime.tv;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home screen widget for one favourite, chosen in {@link QuickWidgetSetup}. */
public class QuickItemWidget extends AppWidgetProvider {
    private static final String PREFERENCES = "quick_item_widgets";

    static void choose(Context context, int widgetId, String entityId) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
                .putString(String.valueOf(widgetId), entityId).apply();
    }

    static String chosen(Context context, int widgetId) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getString(String.valueOf(widgetId), "");
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        for (int id : widgetIds) draw(context, manager, id);
        QuickTargets.refresh(context);
    }

    @Override public void onDeleted(Context context, int[] widgetIds) {
        var editor = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit();
        for (int id : widgetIds) editor.remove(String.valueOf(id));
        editor.apply();
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (QuickWidget.ACT.equals(intent.getAction())) {
            String id = intent.getStringExtra(QuickWidget.EXTRA_ID);
            if (id == null) return;
            var pending = goAsync();
            QuickTargets.act(context, id, ok -> pending.finish());
            return;
        }
        super.onReceive(context, intent);
    }

    static void drawAll(Context context, AppWidgetManager manager) {
        for (int id : manager.getAppWidgetIds(new ComponentName(context, QuickItemWidget.class))) draw(context, manager, id);
    }

    static void draw(Context context, AppWidgetManager manager, int widgetId) {
        String entity = chosen(context, widgetId);
        var views = new RemoteViews(context.getPackageName(), R.layout.quick_widget_item);
        var target = entity.isEmpty() ? null : QuickTargets.cached(context, entity);
        if (target == null) {
            views.setTextViewText(R.id.quick_item_label, context.getString(R.string.app_name));
            views.setTextViewText(R.id.quick_item_state, context.getString(entity.isEmpty()
                    ? R.string.quick_widget_choose : R.string.quick_widget_not_favourite));
            views.setOnClickPendingIntent(R.id.quick_item, QuickWidget.open(context, ""));
        } else {
            QuickWidget.paintIcon(views, R.id.quick_item_icon, target);
            views.setTextViewText(R.id.quick_item_label, target.label());
            views.setTextViewText(R.id.quick_item_state, QuickWidget.stateText(context, target));
            var intent = new Intent(context, QuickItemWidget.class).setAction(QuickWidget.ACT)
                    .putExtra(QuickWidget.EXTRA_ID, target.id())
                    .setData(android.net.Uri.fromParts("hogar", target.id(), String.valueOf(widgetId)));
            views.setOnClickPendingIntent(R.id.quick_item, target.actionable()
                    ? android.app.PendingIntent.getBroadcast(context, widgetId, intent,
                            android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT)
                    : QuickWidget.open(context, target.id()));
        }
        manager.updateAppWidget(widgetId, views);
    }
}
