package org.homeruntime.tv;

import java.util.List;

/** The device kinds shown when choosing what starts an automation, in the order people look for them. */
final class DeviceTypes {
    private DeviceTypes() {}

    record Kind(String id, int label, int icon, List<String> domains) {
        boolean contains(String entity) {
            int dot = entity.indexOf('.');
            return dot > 0 && domains.contains(entity.substring(0, dot));
        }
    }

    static final String REMOTES = "remotes";

    static final List<Kind> KINDS = List.of(
            new Kind("lights", R.string.device_kind_lights, R.drawable.ic_home_bulb, List.of("light")),
            new Kind(REMOTES, R.string.device_kind_remotes, R.drawable.ic_home_device, List.of("event")),
            new Kind("sensors", R.string.device_kind_sensors, R.drawable.ic_motion, List.of("binary_sensor", "sensor")),
            new Kind("plugs", R.string.device_kind_plugs, R.drawable.ic_home_outlet, List.of("switch", "input_boolean")),
            new Kind("locks", R.string.device_kind_locks, R.drawable.ic_home_lock, List.of("lock")),
            new Kind("alarm", R.string.device_kind_alarm, R.drawable.ic_shield, List.of("alarm_control_panel", "siren")),
            new Kind("climate", R.string.device_kind_climate, R.drawable.ic_unit_fan,
                    List.of("climate", "fan", "humidifier", "water_heater")),
            new Kind("covers", R.string.device_kind_covers, R.drawable.ic_shade, List.of("cover", "valve")),
            new Kind("media", R.string.device_kind_media, R.drawable.ic_robot_speaker, List.of("media_player")),
            new Kind("robots", R.string.device_kind_robots, R.drawable.ic_robot_vacuum_mop, List.of("vacuum", "lawn_mower")),
            new Kind("people", R.string.device_kind_people, R.drawable.ic_home_phone, List.of("person", "device_tracker")));

    static boolean grouped(String domain) {
        for (var kind : KINDS) if (kind.domains().contains(domain)) return true;
        return false;
    }

    /** Text after the device name, so "Mando IKEA Botón de encendido" reads "Botón de encendido". */
    static String shortName(String label, String device) {
        if (device == null || device.isBlank() || label.equalsIgnoreCase(device)) return label;
        if (label.regionMatches(true, 0, device, 0, device.length())) {
            String rest = label.substring(device.length()).replaceFirst("^[\\s·:\\-–]+", "");
            if (!rest.isBlank()) return Character.toUpperCase(rest.charAt(0)) + rest.substring(1);
        }
        return label;
    }

    /** Whether a button probably lowers things, used only to suggest a first action. */
    static boolean lowers(String label) {
        String text = label.toLowerCase(java.util.Locale.ROOT);
        for (String word : List.of("apag", "off", "down", "bajar", "menos", "dim", "−", "minus")) {
            if (text.contains(word)) return true;
        }
        return false;
    }
}
