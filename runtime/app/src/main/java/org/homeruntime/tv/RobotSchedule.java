package org.homeruntime.tv;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

record RobotSchedule(LocalTime time, List<String> days, boolean enabled) {
    static final List<String> WEEK = List.of("mon", "tue", "wed", "thu", "fri", "sat", "sun");
    private static final String OWNER = "Managed by Casa: robot cleaning schedule";
    private static final DateTimeFormatter HMS = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);

    RobotSchedule {
        if (time == null || days.isEmpty() || !WEEK.containsAll(days)) {
            throw new IllegalArgumentException("Invalid robot schedule");
        }
        var selected = new ArrayList<String>();
        for (String day : WEEK) if (days.contains(day)) selected.add(day);
        days = List.copyOf(selected);
    }

    static String id(String robot) {
        if (!RobotVacuum.supports(robot)) throw new IllegalArgumentException("Invalid vacuum entity");
        return "casa_robot_schedule_" + robot.substring("vacuum.".length());
    }

    JSONObject config(String robot, String alias) throws JSONException {
        return new JSONObject().put("id", id(robot)).put("alias", alias).put("description", OWNER)
                .put("initial_state", enabled).put("mode", "single")
                .put("trigger", new JSONArray().put(new JSONObject()
                        .put("platform", "time").put("at", time.format(HMS))))
                .put("condition", new JSONArray().put(new JSONObject()
                        .put("condition", "time").put("weekday", new JSONArray(days))))
                .put("action", new JSONArray().put(new JSONObject()
                        .put("service", "vacuum.start").put("target", new JSONObject().put("entity_id", robot))));
    }

    void update(JSONObject config) throws JSONException {
        config.getJSONArray("trigger").getJSONObject(0).put("at", time.format(HMS));
        config.getJSONArray("condition").getJSONObject(0).put("weekday", new JSONArray(days));
        config.put("initial_state", enabled);
    }

    static RobotSchedule read(JSONObject config, String robot) throws JSONException {
        if (!OWNER.equals(config.optString("description")) || !id(robot).equals(config.optString("id"))) {
            throw new JSONException("Robot schedule ID is already in use");
        }
        var triggers = config.getJSONArray("trigger");
        var conditions = config.getJSONArray("condition");
        var actions = config.getJSONArray("action");
        if (triggers.length() != 1 || conditions.length() != 1 || actions.length() != 1
                || !"time".equals(triggers.getJSONObject(0).optString("platform"))
                || !"time".equals(conditions.getJSONObject(0).optString("condition"))
                || !"vacuum.start".equals(actions.getJSONObject(0).optString("service"))
                || !robot.equals(actions.getJSONObject(0).getJSONObject("target").optString("entity_id"))) {
            throw new JSONException("Robot schedule has been modified outside Casa");
        }
        var weekdays = conditions.getJSONObject(0).getJSONArray("weekday");
        var days = new ArrayList<String>();
        for (int i = 0; i < weekdays.length(); i++) days.add(weekdays.getString(i));
        try {
            return new RobotSchedule(LocalTime.parse(triggers.getJSONObject(0).getString("at")),
                    days, config.getBoolean("initial_state"));
        } catch (IllegalArgumentException | java.time.DateTimeException invalid) {
            throw new JSONException("Invalid robot schedule");
        }
    }
}
