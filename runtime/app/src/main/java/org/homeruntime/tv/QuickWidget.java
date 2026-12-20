package org.homeruntime.tv;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import java.util.List;

/** Home screen widget with up to four favourites in a row. A tap runs the favourite's action. */
public class QuickWidget extends AppWidgetProvider {
    static final String ACT = "org.homeruntime.tv.QUICK_WIDGET_ACT";
    static final String EXTRA_ID = "entity_id";
    private static final int[] CELLS = {R.id.quick_cell_0, R.id.quick_cell_1, R.id.quick_cell_2, R.id.quick_cell_3};
    private static final int[] ICONS = {R.id.quick_icon_0, R.id.quick_icon_1, R.id.quick_icon_2, R.id.quick_icon_3};
    private static final int[] LABELS = {R.id.quick_label_0, R.id.quick_label_1, R.id.quick_label_2, R.id.quick_label_3};

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        draw(context, manager, widgetIds);
        QuickTargets.refresh(context);
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (ACT.equals(intent.getAction())) {
            String id = intent.getStringExtra(EXTRA_ID);
            if (id == null) return;
            var pending = goAsync();
            QuickTargets.act(context, id, ok -> pending.finish());
            return;
        }
        super.onReceive(context, intent);
    }

    static void updateAll(Context context) {
        var manager = AppWidgetManager.getInstance(context);
        if (manager == null) return;
        draw(context, manager, manager.getAppWidgetIds(new ComponentName(context, QuickWidget.class)));
        QuickItemWidget.drawAll(context, manager);
    }

    private static void draw(Context context, AppWidgetManager manager, int[] widgetIds) {
        if (widgetIds.length == 0) return;
        List<QuickTargets.Target> targets = QuickTargets.cached(context);
        var views = new RemoteViews(context.getPackageName(), R.layout.quick_widget_row);
        boolean empty = targets.isEmpty();
        views.setViewVisibility(R.id.quick_empty, empty ? android.view.View.VISIBLE : android.view.View.GONE);
        views.setViewVisibility(R.id.quick_cells, empty ? android.view.View.GONE : android.view.View.VISIBLE);
        views.setOnClickPendingIntent(R.id.quick_row, open(context, ""));
        for (int i = 0; i < CELLS.length; i++) {
            if (i >= targets.size()) {
                views.setViewVisibility(CELLS[i], android.view.View.INVISIBLE);
                continue;
            }
            var target = targets.get(i);
            views.setViewVisibility(CELLS[i], android.view.View.VISIBLE);
            paintIcon(views, ICONS[i], target);
            views.setTextViewText(LABELS[i], target.label());
            views.setContentDescription(CELLS[i], target.label() + " · " + stateText(context, target));
            views.setOnClickPendingIntent(CELLS[i], tap(context, target, i));
        }
        manager.updateAppWidget(widgetIds, views);
    }

    static void paintIcon(RemoteViews views, int icon, QuickTargets.Target target) {
        views.setImageViewResource(icon, target.icon());
        int background = target.stateless() ? R.drawable.quick_circle_action
                : target.active() ? R.drawable.quick_circle_on : R.drawable.quick_circle_off;
        views.setInt(icon, "setBackgroundResource", background);
        views.setInt(icon, "setColorFilter", target.stateless() ? 0xffffffff : HomeVisual.INK);
        views.setInt(icon, "setImageAlpha", target.available() ? 255 : 110);
    }

    static String stateText(Context context, QuickTargets.Target target) {
        if (target.stateless()) return context.getString(R.string.quick_state_action);
        if (!target.available()) return context.getString(R.string.home_tile_unavailable);
        if (target.active() && target.brightness() > 0) return context.getString(R.string.quick_state_brightness, target.brightness());
        return context.getString(target.active() ? R.string.quick_state_on : R.string.quick_state_off);
    }

    /** Runs the action in place, or opens Hogar for what needs a confirmation (locks, alarms…). */
    static PendingIntent tap(Context context, QuickTargets.Target target, int request) {
        if (!target.actionable()) return open(context, target.id());
        var intent = new Intent(context, QuickWidget.class).setAction(ACT).putExtra(EXTRA_ID, target.id())
                .setData(android.net.Uri.fromParts("hogar", target.id(), null));
        return PendingIntent.getBroadcast(context, request, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static PendingIntent open(Context context, String id) {
        var intent = new Intent(context, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .setData(android.net.Uri.fromParts("hogar-open", id.isEmpty() ? "home" : id, null));
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
