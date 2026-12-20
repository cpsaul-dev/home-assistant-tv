package org.homeruntime.tv;

import java.util.*;
import org.json.JSONObject;

/** Presentation and explicit service allowlist for Home Assistant domains. */
final class Appliance {
    record Action(String service,int label,String key,Double value) {
        Action(String service,int label) { this(service,label,null,null); }
    }

    static boolean shade(JSONObject attrs) {
        return Set.of("blind","shade","curtain","shutter","awning").contains(attrs.optString("device_class"));
    }
    static String domain(String id) { return id.substring(0,Math.max(0,id.indexOf('.'))); }

    static int icon(HomeAssistant.Device d) {
        return switch (domain(d.id())) {
            case "scene", "automation" -> R.drawable.ic_robot_play;
            case "climate", "water_heater" -> R.drawable.ic_sensor_temperature;
            case "cover" -> R.drawable.ic_shade;
            case "humidifier", "valve" -> R.drawable.ic_sensor_humidity;
            case "fan" -> R.drawable.ic_unit_fan;
            case "media_player" -> R.drawable.ic_robot_speaker;
            case "alarm_control_panel" -> R.drawable.ic_shield;
            case "lawn_mower" -> R.drawable.ic_home_robot;
            case "binary_sensor" -> switch (d.deviceClass()) {
                case "moisture" -> R.drawable.ic_sensor_humidity;
                case "door","window","opening","garage_door" -> R.drawable.ic_shade;
                case "motion","occupancy","presence" -> R.drawable.ic_motion;
                default -> R.drawable.ic_shield;
            };
            default -> R.drawable.ic_home_device;
        };
    }

    static int state(HomeAssistant.Device d) {
        if (d.unavailable()) return R.string.home_tile_unavailable;
        if (d.id().startsWith("scene.") || d.id().startsWith("automation.")) return R.string.tv_execute;
        if (d.id().startsWith("binary_sensor.")) {
            boolean on = "on".equals(d.state());
            return switch (d.deviceClass()) {
                case "door","opening","window","garage_door" -> on ? R.string.unit_open : R.string.unit_closed;
                case "moisture" -> on ? R.string.unit_wet : R.string.unit_dry;
                case "motion" -> on ? R.string.unit_motion : R.string.unit_still;
                case "occupancy","presence" -> on ? R.string.unit_presence : R.string.unit_empty;
                default -> on ? R.string.unit_detected : R.string.unit_clear;
            };
        }
        return switch (d.state()) {
            case "open" -> R.string.unit_open;
            case "closed" -> R.string.unit_closed;
            case "opening" -> R.string.unit_opening;
            case "closing" -> R.string.unit_closing;
            case "playing" -> R.string.unit_playing;
            case "paused" -> R.string.unit_paused;
            case "heat" -> R.string.unit_heat;
            case "cool" -> R.string.unit_cool;
            case "auto","heat_cool" -> R.string.unit_auto;
            case "fan_only" -> R.string.unit_air;
            case "dry" -> R.string.unit_dehumidify;
            case "eco" -> R.string.unit_eco;
            case "disarmed" -> R.string.unit_disarmed;
            case "armed_home","armed_away","armed_night","armed_vacation","armed_custom_bypass" -> R.string.unit_armed;
            case "triggered" -> R.string.unit_alarm;
            case "docked" -> R.string.unit_docked;
            case "mowing" -> R.string.unit_mowing;
            case "returning" -> R.string.unit_returning;
            default -> HomeActivity.deviceState(d.state());
        };
    }

    static List<Action> actions(String id,JSONObject entity) {
        if (!id.matches("[a-z_]+\\.[a-z0-9_]+") || !id.equals(entity.optString("entity_id"))) return List.of();
        String state = entity.optString("state");
        var a = entity.optJSONObject("attributes");
        if (a == null || state.isBlank() || "unavailable".equals(state) || "unknown".equals(state)) return List.of();
        int flags = a.optInt("supported_features");
        var result = new ArrayList<Action>();
        switch (domain(id)) {
            case "cover" -> {
                if (!shade(a)) break;
                if ((flags & 1)!=0 && (!state.equals("open") || a.optInt("current_position",100)<100)) result.add(new Action("open_cover",R.string.unit_raise));
                if ((flags & 8)!=0) result.add(new Action("stop_cover",R.string.unit_stop));
                if ((flags & 2)!=0 && !state.equals("closed")) result.add(new Action("close_cover",R.string.unit_lower));
            }
            case "media_player" -> {
                boolean active = state.equals("playing") || state.equals("paused");
                if (active && (flags & 16)!=0) result.add(new Action("media_previous_track",R.string.unit_previous));
                if (state.equals("playing") && (flags & 1)!=0) result.add(new Action("media_pause",R.string.unit_pause));
                if ((state.equals("paused") || state.equals("idle")) && (flags & 16384)!=0)
                    result.add(new Action("media_play",R.string.unit_play));
                if (active && (flags & 32)!=0) result.add(new Action("media_next_track",R.string.unit_next));
                if (state.equals("off") && (flags & 128)!=0) result.add(new Action("turn_on",R.string.power_on));
            }
            case "fan","humidifier" -> {
                boolean fan = domain(id).equals("fan");
                if (state.equals("off") && (!fan || (flags & 32)!=0)) result.add(new Action("turn_on",R.string.power_on));
                if (state.equals("on") && (!fan || (flags & 16)!=0)) result.add(new Action("turn_off",R.string.power_off));
            }
        }
        return result;
    }
}
