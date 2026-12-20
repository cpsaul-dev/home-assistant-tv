package org.homeruntime.tv;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Companion notification options Hogar understands, read from the notification's {@code data}.
 * Everything is checked here so the Android side only receives safe values (pure, unit tested).
 */
record NoticeExtras(String tag, String group, String channel, String image, String clickUrl,
                    boolean persistent, boolean sticky, long chronometerWhen, int progress, int progressMax,
                    Integer color, String replyTitle, List<Link> links) {

    record Link(String title, String url) {}

    static final String CLEAR = "clear_notification";
    static final String TTS = "TTS";

    private static final String NAME = "[A-Za-z0-9_.-]{1,64}";
    private static final List<String> IMAGE_PATHS = List.of(
            "/api/camera_proxy/", "/api/image_proxy/", "/api/image/serve/", "/media/local/", "/local/");

    static NoticeExtras parse(JSONObject data) {
        if (data == null) data = new JSONObject();
        String tag = name(data.optString("tag", ""));
        String group = name(data.optString("group", ""));
        String channel = data.optString("channel", "").strip();
        if (channel.length() > 40 || channel.equalsIgnoreCase("alarm_stream")) channel = "";
        String image = imagePath(data.optString("image", ""));
        String click = httpsUrl(data.optString("clickAction", data.optString("url", "")));
        boolean persistent = data.optBoolean("persistent", false) && !tag.isEmpty();
        boolean sticky = data.optBoolean("sticky", false);
        long when = data.optBoolean("chronometer", false) ? data.optLong("when", 0) : 0;
        int max = Math.max(0, data.optInt("progress_max", 0));
        int progress = max > 0 ? Math.max(-1, Math.min(max, data.optInt("progress", -1))) : -1;
        Integer color = color(data.optString("color", ""));
        String reply = null;
        var links = new ArrayList<Link>();
        var actions = data.optJSONArray("actions");
        for (int i = 0; actions != null && i < actions.length(); i++) {
            var item = actions.optJSONObject(i);
            if (item == null) continue;
            String title = item.optString("title", "").strip();
            if (title.isEmpty() || title.length() > 100) continue;
            if ("REPLY".equals(item.optString("action")) && reply == null) reply = title;
            else if ("URI".equals(item.optString("action")) || item.has("uri")) {
                String url = httpsUrl(item.optString("uri", ""));
                if (!url.isEmpty() && links.size() < 3) links.add(new Link(title, url));
            }
        }
        return new NoticeExtras(tag, group, channel, image, click, persistent, sticky, when, progress, max,
                color, reply, List.copyOf(links));
    }

    private static String name(String value) {
        return value != null && value.matches(NAME) ? value : "";
    }

    /** Only images served by the same Home Assistant, by a plain path. */
    static String imagePath(String value) {
        if (value == null) return "";
        String path = value.strip();
        if (!path.startsWith("/") || path.startsWith("//") || path.contains("..") || path.contains("\\")
                || path.contains("@") || path.length() > 512) return "";
        for (String allowed : IMAGE_PATHS) if (path.startsWith(allowed)) return path;
        return "";
    }

    /** Only https links open from a notification: no intents, files or other apps' schemes. */
    static String httpsUrl(String value) {
        if (value == null) return "";
        String url = value.strip();
        if (url.length() > 2048 || !url.toLowerCase(Locale.ROOT).startsWith("https://")) return "";
        try {
            var parsed = java.net.URI.create(url);
            return "https".equalsIgnoreCase(parsed.getScheme()) && parsed.getHost() != null
                    && parsed.getUserInfo() == null ? url : "";
        } catch (IllegalArgumentException invalid) {
            return "";
        }
    }

    static Integer color(String value) {
        if (value == null || !value.matches("#[0-9A-Fa-f]{6}")) return null;
        return 0xff000000 | Integer.parseInt(value.substring(1), 16);
    }

    /** Channel ID for a named channel; the default ones keep their old IDs. */
    String channelId(String base) {
        if (channel.isEmpty()) return base;
        return "named_" + Integer.toHexString(channel.toLowerCase(Locale.ROOT).hashCode());
    }
}
