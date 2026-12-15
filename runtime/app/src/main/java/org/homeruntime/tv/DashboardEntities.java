package org.homeruntime.tv;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Presentation rules for Home Assistant entities shown on the Hogar dashboard. */
final class DashboardEntities {
    private static final Set<String> AUXILIARY_CATEGORIES = Set.of("config", "diagnostic");
    private static final Set<String> BATTERY_CLASSES = Set.of("battery", "battery_charging");
    private static final Pattern INDICATOR = Pattern.compile(
            "(?:^| )(?:indicator light|status light|status led|led indicator|led status|switch led|switch status|luz indicadora|led de estado)$");

    private DashboardEntities() {}

    static boolean smoke(String id, String deviceClass) {
        return id.startsWith("binary_sensor.") && "smoke".equals(deviceClass);
    }

    static boolean auxiliary(String id, String category, String deviceClass, String... names) {
        if (smoke(id, deviceClass)) return false;
        if (AUXILIARY_CATEGORIES.contains(category)) return true;
        if (id.startsWith("binary_sensor.") && BATTERY_CLASSES.contains(deviceClass)) return true;
        if (!id.startsWith("light.") && !id.startsWith("switch.")) return false;
        if (indicator(id)) return true;
        for (String name : names) {
            if (indicator(name)) return true;
        }
        return false;
    }

    static boolean auxiliary(String id, String category, String deviceClass,
                             String label, String originalName, String translationKey) {
        if (id.startsWith("light.") && (!originalName.isBlank() || !translationKey.isBlank())) {
            // Registered light metadata describes the function. The user's name and the
            // entity ID may refer to a room, a product, or an earlier alias.
            if (AUXILIARY_CATEGORIES.contains(category)) return true;
            return indicator(originalName) || indicator(translationKey);
        }
        return auxiliary(id, category, deviceClass, new String[]{label, originalName, translationKey});
    }

    private static boolean indicator(String name) {
        return INDICATOR.matcher(name.toLowerCase(Locale.ROOT).replaceAll("[_.\\s-]+", " ").strip()).find();
    }

    static String label(String id, String friendlyName, String deviceName, String customName) {
        if (!customName.isBlank() && !customName.equalsIgnoreCase(friendlyName)) return customName;
        String suffix = id.startsWith("light.") ? "light" : id.startsWith("switch.") ? "switch" : "";
        if (!deviceName.isBlank() && !suffix.isEmpty()
                && (friendlyName.equalsIgnoreCase(deviceName + " " + suffix)
                        || friendlyName.equalsIgnoreCase(suffix) || friendlyName.equals(id))) {
            return deviceName;
        }
        // Some installations provide only the generated entity label and no device registry entry.
        if ("light".equals(suffix) && friendlyName.length() > 6
                && friendlyName.regionMatches(true, friendlyName.length() - 6, " light", 0, 6)) {
            return friendlyName.substring(0, friendlyName.length() - 6).stripTrailing();
        }
        return friendlyName;
    }
}
