package org.homeruntime.tv;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.regex.Pattern;
import org.json.JSONObject;

final class RobotCleaningHistory {
    // Dreame's Current Map camera supplies a timestamp ("v") and the matching proxy index.
    private static final Pattern PROXY_QUERY = Pattern.compile("token=[^&]+&index=([0-9]{1,2})&v=([0-9]{1,12})");

    record Run(long timestamp, int mapIndex, String area, String duration, Boolean completed) {}

    static List<Run> read(JSONObject camera, JSONObject sensor) {
        var runs = new LinkedHashMap<Long, Run>();
        var pictures = camera == null ? null : Kettle.attributes(camera).optJSONObject("cleaning_history_picture");
        if (pictures != null) {
            var entries = pictures.keys();
            String prefix = "/api/camera_history_map_proxy/" + camera.optString("entity_id") + "?";
            while (entries.hasNext()) {
                String url = pictures.optString(entries.next());
                if (!url.startsWith(prefix)) continue;
                var match = PROXY_QUERY.matcher(url.substring(prefix.length()));
                if (!match.matches()) continue;
                int index = Integer.parseInt(match.group(1));
                long timestamp = Long.parseLong(match.group(2));
                if (index >= 1 && index <= 25 && timestamp > 0) {
                    runs.put(timestamp, new Run(timestamp, index, "", "", null));
                }
            }
        }
        var attrs = sensor == null ? new JSONObject() : Kettle.attributes(sensor);
        var entries = attrs.keys();
        while (entries.hasNext()) {
            var value = attrs.optJSONObject(entries.next());
            if (value == null) continue;
            long timestamp = value.optLong("timestamp");
            if (timestamp <= 0) continue;
            var mapped = runs.get(timestamp);
            Boolean completed = value.opt("completed") instanceof Boolean flag ? flag : null;
            runs.put(timestamp, new Run(timestamp, mapped == null ? 0 : mapped.mapIndex(),
                    value.optString("cleaned_area", ""), value.optString("cleaning_time", ""), completed));
        }
        var sorted = new ArrayList<>(runs.values());
        sorted.sort(Comparator.comparingLong(Run::timestamp).reversed());
        return List.copyOf(sorted.subList(0, Math.min(sorted.size(), 25)));
    }

    private RobotCleaningHistory() {}
}
