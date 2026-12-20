package org.homeruntime.tv;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.net.Uri;

import java.util.ArrayList;

/** Long-press on Hogar's icon: the favourite scenes, scripts and automations. */
final class QuickShortcuts {
    private static final int LIMIT = 4;

    private QuickShortcuts() {}

    static void publish(Context context) {
        var manager = context.getSystemService(ShortcutManager.class);
        if (manager == null) return;
        var shortcuts = new ArrayList<ShortcutInfo>();
        int limit = Math.min(LIMIT, manager.getMaxShortcutCountPerActivity());
        for (var target : QuickTargets.cached(context)) {
            if (shortcuts.size() >= limit) break;
            if (!target.stateless() || !target.actionable()) continue;
            var intent = new Intent(QuickActionActivity.RUN, Uri.fromParts("hogar", target.id(), null),
                    context, QuickActionActivity.class).putExtra(QuickWidget.EXTRA_ID, target.id());
            shortcuts.add(new ShortcutInfo.Builder(context, "quick_" + target.id())
                    .setShortLabel(target.label().length() > 24 ? target.label().substring(0, 24) : target.label())
                    .setLongLabel(target.label())
                    .setIcon(Icon.createWithResource(context, R.drawable.shortcut_action))
                    .setIntent(intent)
                    .setRank(shortcuts.size())
                    .build());
        }
        try {
            manager.setDynamicShortcuts(shortcuts);
        } catch (IllegalStateException | IllegalArgumentException limited) {
            // Rate limited in the background; the next refresh tries again.
        }
    }
}
