package org.homeruntime.tv;

import org.json.JSONException;
import org.json.JSONObject;

/** Home Assistant mobile_app. Never put the webhook ID in a URL, a log or an Intent. */
final class MobileChannel {
    static final String MODE="mobile_app";
    private MobileChannel() {}

    static String key(String scope) { return "mobile_hook_"+scope+"_"; }
    static String name(String device) { return "Hogar "+device.substring(0,8); }

    static JSONObject registration(String device,String version,String os) throws JSONException {
        return new JSONObject().put("app_id","org.homeruntime.tv").put("app_name","Hogar")
                .put("app_version",version).put("device_id",device).put("device_name",name(device))
                .put("manufacturer","Android").put("model","Android").put("os_name","Android")
                .put("os_version",os).put("supports_encryption",false)
                .put("app_data",new JSONObject().put("push_websocket_channel",true));
    }

    static int priority(JSONObject data) {
        String value=data==null ? "" : data.optString("priority","").strip().toLowerCase(java.util.Locale.ROOT);
        return switch (value) {
            case "1","min" -> 1;
            case "2","low" -> 2;
            case "4","high" -> 4;
            case "5","max","urgent" -> 5;
            default -> 3;
        };
    }

    static boolean accepts(String provider,String active) {
        return active.equals(provider) && (MODE.equals(active) || "ntfy".equals(active) || "fcm".equals(active));
    }

    record Choice(String action,String title) {}

    static java.util.List<Choice> choices(JSONObject data) {
        var buttons=new java.util.ArrayList<Choice>();
        var actions=data==null ? null : data.optJSONArray("actions");
        if (actions==null) return buttons;
        for (int i=0;i<actions.length() && buttons.size()<3;i++) {
            var item=actions.optJSONObject(i);
            if (item==null || item.has("uri") || item.has("behavior")) continue;
            String action=item.optString("action","");
            String title=item.optString("title","");
            if (!action.matches("[A-Za-z0-9_-]{1,128}") || action.equals("URI") || action.equals("REPLY")
                    || title.isBlank() || title.length()>100) continue;
            buttons.add(new Choice(action,title));
        }
        return buttons;
    }

    static JSONObject subscribe(String hook) throws JSONException {
        if (hook.isEmpty()) throw new JSONException("Missing registration");
        return new JSONObject().put("id",1).put("type","mobile_app/push_notification_channel")
                .put("webhook_id",hook).put("support_confirm",true);
    }

    static JSONObject confirm(String hook,String confirmation,int id) throws JSONException {
        return new JSONObject().put("id",id).put("type","mobile_app/push_notification_confirm")
                .put("webhook_id",hook).put("confirm_id",confirmation);
    }
}
