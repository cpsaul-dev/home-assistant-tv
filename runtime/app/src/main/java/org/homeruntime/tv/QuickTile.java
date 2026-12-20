package org.homeruntime.tv;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Quick settings tiles. Tile N shows favourite N in the dashboard order, so the person only has
 * to add the tiles: there is nothing to set up in Hogar.
 */
public abstract class QuickTile extends TileService {
    static final Class<?>[] TILES = {Slot0.class, Slot1.class, Slot2.class, Slot3.class};

    abstract int slot();

    public static final class Slot0 extends QuickTile { @Override int slot() { return 0; } }
    public static final class Slot1 extends QuickTile { @Override int slot() { return 1; } }
    public static final class Slot2 extends QuickTile { @Override int slot() { return 2; } }
    public static final class Slot3 extends QuickTile { @Override int slot() { return 3; } }

    static void requestAll(Context context) {
        for (var tile : TILES) {
            try {
                TileService.requestListeningState(context, new ComponentName(context, tile));
            } catch (RuntimeException notAdded) {
                // Android refuses when the tile is not in the panel; nothing to redraw.
            }
        }
    }

    private QuickTargets.Target target() {
        var targets = QuickTargets.cached(this);
        return slot() < targets.size() ? targets.get(slot()) : null;
    }

    @Override public void onStartListening() {
        draw();
        QuickTargets.refresh(this);
    }

    private void draw() {
        var tile = getQsTile();
        if (tile == null) return;
        var target = target();
        if (target == null) {
            tile.setLabel(getString(R.string.app_name));
            tile.setIcon(Icon.createWithResource(this, R.drawable.ic_room_home));
            tile.setState(Tile.STATE_INACTIVE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.setSubtitle(getString(R.string.quick_tile_open));
        } else {
            tile.setLabel(target.label());
            tile.setIcon(Icon.createWithResource(this, target.icon()));
            tile.setState(!target.available() ? Tile.STATE_UNAVAILABLE
                    : target.active() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.setSubtitle(QuickWidget.stateText(this, target));
            tile.setContentDescription(target.label() + " · " + QuickWidget.stateText(this, target));
        }
        tile.updateTile();
    }

    @Override public void onClick() {
        var target = target();
        if (target == null || !target.actionable()) {
            openHogar(target == null ? "" : target.id());
            return;
        }
        if (isLocked()) {
            unlockAndRun(() -> run(target));
            return;
        }
        run(target);
    }

    private void run(QuickTargets.Target target) {
        var tile = getQsTile();
        if (tile != null && !target.stateless()) {
            // Show the change at once; the refresh after the action corrects it if it failed.
            tile.setState(target.active() ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE);
            tile.updateTile();
        }
        QuickTargets.act(this, target.id(), null);
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation")
    private void openHogar(String id) {
        var pending = QuickWidget.open(this, id);
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(pending);
        else {
            var intent = new android.content.Intent(this, HomeActivity.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivityAndCollapse(intent);
        }
    }
}
