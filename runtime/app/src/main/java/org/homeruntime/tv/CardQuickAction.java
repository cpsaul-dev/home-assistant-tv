package org.homeruntime.tv;

import java.util.ArrayList;
import java.util.List;

enum CardQuickAction {
    MENU(R.string.card_quick_default),
    RING_OPEN(R.string.door_ring_open),
    LOCK(R.string.home_lock_action),
    UNLOCK(R.string.home_unlock_action),
    OPEN(R.string.home_open_door),
    UNLOCK_AND_OPEN(R.string.home_unlock_and_open),
    CLEAN(R.string.robot_clean_entire_home);

    final int label;

    CardQuickAction(int label) {
        this.label = label;
    }

    static List<CardQuickAction> choices(HomeAssistant.Device device, boolean canOpen) {
        var actions = new ArrayList<CardQuickAction>();
        actions.add(MENU);
        if (device.ring() != null && !device.ring().openButton().isBlank()) {
            actions.add(RING_OPEN);
        } else if (HomeAssistant.isLock(device.id())) {
            actions.add(LOCK);
            actions.add(UNLOCK);
            if (canOpen) {
                actions.add(OPEN);
                actions.add(UNLOCK_AND_OPEN);
            }
        } else if (RobotVacuum.supports(device.id())) {
            actions.add(CLEAN);
        }
        return actions;
    }

    static String key(String scope, String id) {
        return "card_quick_action_" + scope + "_" + id;
    }

    static CardQuickAction read(android.content.SharedPreferences prefs, String scope, HomeAssistant.Device device) {
        var fallback = device.ring() != null && device.ring().camera().isEmpty()
                && !device.ring().openButton().isBlank() ? RING_OPEN : HomeAssistant.isLock(device.id()) ? OPEN : MENU;
        return saved(prefs.getString(key(scope,device.id()), fallback.name()));
    }

    CardQuickAction supported(boolean canOpen) {
        if (!canOpen && (this == OPEN || this == UNLOCK_AND_OPEN)) return UNLOCK;
        return this;
    }

    static CardQuickAction saved(String name) {
        try {
            return valueOf(name);
        } catch (IllegalArgumentException unknown) {
            return MENU;
        }
    }
}
