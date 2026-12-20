package org.homeruntime.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Reads Home Assistant's update entities and repair issues into what the updates screen shows. */
final class Updates {
    /** Home Assistant's UpdateEntityFeature.INSTALL. */
    static final int FEATURE_INSTALL = 1;

    record Item(String entityId, String title, String installed, String latest, boolean available,
                boolean installing, int percent, boolean installable, String releaseUrl, boolean core) {}

    /** A newer Casa Server release than the one installed on this device, or null. */
    record CasaRelease(String installed, String latest, String url) {}

    record Summary(boolean admin, String coreVersion, List<Item> items, boolean restartNeeded,
                   CasaRelease casa) {
        static final Summary NONE = new Summary(false, "", List.of(), false, null);

        /** Number shown on the badge: updates waiting, plus a newer Casa Server. */
        int pending() {
            if (!admin) return 0;
            int count = casa == null ? 0 : 1;
            count += items.size();
            return count;
        }

        boolean attention() {
            return pending() > 0 || (admin && restartNeeded);
        }
    }

    private Updates() { }

    static List<Item> items(JSONArray states) {
        return items(states, java.util.Set.of());
    }

    /**
     * Lists only entities that report a newer version (state "on"), as Home Assistant's own Updates
     * page does. Some integrations (Matter among them) keep in_progress true whenever the device's
     * own update client is not idle, even when nothing is being installed through Home Assistant, so
     * "installing" is shown only with a real percentage or for an install Hogar started itself.
     */
    static List<Item> items(JSONArray states, java.util.Set<String> startedHere) {
        var items = new ArrayList<Item>();
        for (int i = 0; i < states.length(); i++) {
            var state = states.optJSONObject(i);
            if (state == null) continue;
            String id = state.optString("entity_id");
            if (!id.startsWith("update.")) continue;
            String value = state.optString("state");
            if ("unavailable".equals(value) || "unknown".equals(value)) continue;
            var attributes = state.optJSONObject("attributes");
            if (attributes == null) attributes = new JSONObject();
            if (!"on".equals(value)) continue;
            // Device firmware (Matter locks, bulbs…) is updated by the maker's app, not from here.
            if (firmware(attributes)) continue;
            Object progress = attributes.opt("in_progress");
            boolean busy = Boolean.TRUE.equals(progress) || progress instanceof Number;
            int percent = -1;
            if (attributes.opt("update_percentage") instanceof Number number) percent = number.intValue();
            else if (progress instanceof Number number) percent = number.intValue();
            boolean installing = busy && (percent >= 0 || startedHere.contains(id));
            if (!installing) percent = -1;
            boolean available = true;
            String title = text(attributes, "title");
            if (title.isEmpty()) title = text(attributes, "friendly_name");
            if (title.isEmpty()) title = id.substring("update.".length()).replace('_', ' ');
            items.add(new Item(id, title, text(attributes, "installed_version"), text(attributes, "latest_version"),
                    available, installing, Math.max(-1, Math.min(100, percent)),
                    (attributes.optInt("supported_features") & FEATURE_INSTALL) != 0,
                    text(attributes, "release_url"), isCore(id, title)));
        }
        items.sort((a, b) -> a.core() != b.core() ? (a.core() ? -1 : 1) : a.title().compareToIgnoreCase(b.title()));
        return items;
    }

    /** Firmware entities, by device class or, for integrations that set none, by their name. */
    static boolean firmware(JSONObject attributes) {
        if ("firmware".equals(attributes.optString("device_class"))) return true;
        String name = text(attributes, "friendly_name").toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(" firmware") || name.equals("firmware");
    }

    private static boolean isCore(String id, String title) {
        return id.equals("update.home_assistant_core_update") || title.equals("Home Assistant Core");
    }

    /** True when an open, not ignored repair issue asks for a restart (for example after HACS updates). */
    static boolean restartNeeded(JSONArray issues) {
        for (int i = 0; i < issues.length(); i++) {
            var issue = issues.optJSONObject(i);
            if (issue == null || issue.optBoolean("ignored") || !issue.isNull("dismissed_version")
                    && !issue.optString("dismissed_version").isEmpty()) continue;
            String key = (issue.optString("issue_id") + " " + issue.optString("translation_key")).toLowerCase(java.util.Locale.ROOT);
            if (key.contains("restart")) return true;
        }
        return false;
    }

    /** The newest Casa Server release from GitHub's release list, or null. */
    static CasaRelease newerCasa(JSONArray releases, String installed) {
        if (installed == null || installed.isEmpty()) return null;
        String best = null;
        String url = "";
        for (int i = 0; i < releases.length(); i++) {
            var release = releases.optJSONObject(i);
            if (release == null || release.optBoolean("draft")) continue;
            String tag = release.optString("tag_name");
            if (!tag.startsWith("casa-server-v")) continue;
            String version = tag.substring("casa-server-v".length());
            if (best == null || compareVersions(version, best) > 0) {
                best = version;
                url = release.optString("html_url");
            }
        }
        return best != null && compareVersions(best, installed) > 0 ? new CasaRelease(installed, best, url) : null;
    }

    /** Compares dotted versions number by number; text after a number (like "b2") is ignored. */
    static int compareVersions(String a, String b) {
        String[] left = a.split("[.]");
        String[] right = b.split("[.]");
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int difference = Long.compare(number(left, i), number(right, i));
            if (difference != 0) return difference;
        }
        return 0;
    }

    private static long number(String[] parts, int index) {
        if (index >= parts.length) return 0;
        var digits = parts[index].replaceFirst("^(\\d*).*$", "$1");
        try {
            return digits.isEmpty() ? 0 : Long.parseLong(digits);
        } catch (NumberFormatException tooLong) {
            return Long.MAX_VALUE;
        }
    }

    private static String text(JSONObject attributes, String key) {
        return attributes.isNull(key) ? "" : attributes.optString(key, "");
    }
}
