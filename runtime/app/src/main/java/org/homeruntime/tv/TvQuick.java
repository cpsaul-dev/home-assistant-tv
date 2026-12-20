package org.homeruntime.tv;

import org.json.*;
import java.util.*;

final class TvQuick {
    record Entry(String id, String label) {}
    record Favorites(List<Entry> scenes, List<Entry> automations) {
        boolean isEmpty() { return scenes.isEmpty() && automations.isEmpty(); }
    }
    /** The chosen entries, split into the quick panel's sections and kept in catalogue order. */
    static Favorites favorites(List<Entry> catalogue, Set<String> chosen) {
        var scenes = new ArrayList<Entry>();
        var automations = new ArrayList<Entry>();
        for (var entry : catalogue) {
            if (!chosen.contains(entry.id())) continue;
            if (entry.id().startsWith("scene.")) scenes.add(entry);
            else if (entry.id().startsWith("automation.")) automations.add(entry);
        }
        return new Favorites(List.copyOf(scenes), List.copyOf(automations));
    }
    static List<Entry> list(JSONArray states, Set<String> hidden) {
        var entries = new ArrayList<Entry>();
        for (int i=0;i<states.length();i++) {
            var state=states.optJSONObject(i);
            if (state==null) continue;
            String id=state.optString("entity_id");
            if (!id.matches("(scene|automation)[.][a-z0-9_]+") || hidden.contains(id)
                    || "unavailable".equals(state.optString("state"))
                    || id.startsWith("automation.") && !"on".equals(state.optString("state"))) continue;
            var attr=state.optJSONObject("attributes");
            if (attr!=null && (!id.startsWith("scene.") || safeScene(attr)))
                entries.add(new Entry(id,attr.optString("friendly_name",id)));
        }
        entries.sort(Comparator.comparing(Entry::label,String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(entries);
    }
    static boolean safeScene(JSONObject attr) {
        var ids=attr.optJSONArray("entity_id");
        if (ids==null || ids.length()==0) return false;
        for(int i=0;i<ids.length();i++)
            if (!ids.optString(i).matches("(light|fan|media_player|climate)[.][a-z0-9_]+")) return false;
        return true;
    }
    static boolean safeAutomation(JSONObject config) {
        var actions=config.optJSONArray("actions");
        if (actions==null) actions=config.optJSONArray("action");
        if (actions==null || actions.length()==0) return false;
        for(int i=0;i<actions.length();i++) {
            var step=actions.optJSONObject(i);
            if (step==null || !step.optString("action",step.optString("service"))
                    .matches("(light|fan|media_player|climate)[.][a-z0-9_]+")) return false;
        }
        return true;
    }
}
