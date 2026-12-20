package org.homeruntime.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Entity states kept up to date by a Home Assistant {@code subscribe_entities} subscription.
 *
 * <p>The first event carries every entity ("a"); later events carry only differences ("c") and
 * removals ("r"). States are rebuilt in the same shape as {@code /api/states}, so the dashboard
 * code reads them without changes. Each changed entity gets a new object (copy on write), so an
 * array handed out by {@link #states()} never changes under the reader.
 */
final class LiveStates {
    private final Map<String, JSONObject> states = new LinkedHashMap<>();
    private JSONArray published;
    private boolean ready;
    private long session;
    private long owner;

    /** Starts a new subscription. Earlier sessions can no longer apply events or detach. */
    synchronized long attach() {
        owner = ++session;
        ready = false;
        return owner;
    }

    /** Ends a subscription. The copy is dropped so readers fall back to a fresh download. */
    synchronized void detach(long id) {
        if (id != owner) return;
        owner = 0;
        ready = false;
        states.clear();
        published = null;
    }

    synchronized boolean ready() {
        return ready;
    }

    /** The current states, or {@code null} until the first full event of a live subscription. */
    synchronized JSONArray states() {
        if (!ready) return null;
        if (published == null) published = new JSONArray(states.values());
        return published;
    }

    /**
     * Applies one subscription event and returns the ids that changed. The first event replaces
     * the whole list, which also drops entities removed while the connection was down.
     */
    synchronized Set<String> apply(long id, JSONObject event) throws JSONException {
        var changed = new LinkedHashSet<String>();
        if (id != owner || event == null) return changed;
        var added = event.optJSONObject("a");
        if (!ready) {
            if (added == null) return changed;
            states.clear();
            ready = true;
        }
        if (added != null) {
            for (var it = added.keys(); it.hasNext(); ) {
                String entity = it.next();
                var compressed = added.optJSONObject(entity);
                if (compressed == null) continue;
                states.put(entity, expand(entity, compressed));
                changed.add(entity);
            }
        }
        var diffs = event.optJSONObject("c");
        if (diffs != null) {
            for (var it = diffs.keys(); it.hasNext(); ) {
                String entity = it.next();
                var current = states.get(entity);
                var diff = diffs.optJSONObject(entity);
                if (current == null || diff == null) continue;
                states.put(entity, patch(current, diff));
                changed.add(entity);
            }
        }
        var removed = event.optJSONArray("r");
        if (removed != null) {
            for (int i = 0; i < removed.length(); i++) {
                String entity = removed.optString(i);
                if (states.remove(entity) != null) changed.add(entity);
            }
        }
        if (!changed.isEmpty()) published = null;
        return changed;
    }

    static JSONObject expand(String entity, JSONObject compressed) throws JSONException {
        var state = new JSONObject().put("entity_id", entity).put("state", compressed.optString("s"));
        var attributes = compressed.optJSONObject("a");
        state.put("attributes", attributes == null ? new JSONObject() : new JSONObject(attributes.toString()));
        String changedAt = time(compressed.opt("lc"));
        String updatedAt = time(compressed.opt("lu"));
        if (changedAt.isEmpty()) changedAt = updatedAt;
        if (updatedAt.isEmpty()) updatedAt = changedAt;
        if (!changedAt.isEmpty()) state.put("last_changed", changedAt).put("last_updated", updatedAt);
        context(state, compressed.opt("c"));
        return state;
    }

    static JSONObject patch(JSONObject current, JSONObject diff) throws JSONException {
        var next = new JSONObject(current.toString());
        var plus = diff.optJSONObject("+");
        if (plus != null) {
            if (plus.has("s")) next.put("state", plus.optString("s"));
            var attributes = plus.optJSONObject("a");
            if (attributes != null) {
                var merged = next.optJSONObject("attributes");
                if (merged == null) next.put("attributes", merged = new JSONObject());
                for (var it = attributes.keys(); it.hasNext(); ) {
                    String key = it.next();
                    merged.put(key, attributes.get(key));
                }
            }
            String changedAt = time(plus.opt("lc"));
            String updatedAt = time(plus.opt("lu"));
            if (!changedAt.isEmpty()) {
                next.put("last_changed", changedAt);
                next.put("last_updated", updatedAt.isEmpty() ? changedAt : updatedAt);
            } else if (!updatedAt.isEmpty()) next.put("last_updated", updatedAt);
            context(next, plus.opt("c"));
        }
        var minus = diff.optJSONObject("-");
        var gone = minus == null ? null : minus.optJSONArray("a");
        var attributes = next.optJSONObject("attributes");
        if (gone != null && attributes != null) {
            for (int i = 0; i < gone.length(); i++) attributes.remove(gone.optString(i));
        }
        return next;
    }

    private static void context(JSONObject state, Object value) throws JSONException {
        if (value instanceof String id) state.put("context", new JSONObject().put("id", id));
        else if (value instanceof JSONObject context) state.put("context", new JSONObject(context.toString()));
    }

    private static String time(Object value) {
        if (!(value instanceof Number seconds)) return "";
        double at = seconds.doubleValue();
        if (!Double.isFinite(at) || at <= 0) return "";
        long whole = (long) Math.floor(at);
        long nanos = Math.round((at - whole) * 1_000_000) * 1_000L;
        if (nanos >= 1_000_000_000L) {
            whole++;
            nanos = 0;
        }
        return Instant.ofEpochSecond(whole, nanos).atOffset(java.time.ZoneOffset.UTC).toString();
    }
}
