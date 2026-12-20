package org.homeruntime.tv;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.snakeyaml.engine.v2.api.Dump;
import org.snakeyaml.engine.v2.api.DumpSettings;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.common.FlowStyle;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;

/** Converts automation configs between Home Assistant's YAML and the JSON its API stores. */
final class AutomationYaml {
    private AutomationYaml() {}

    /** Reads YAML (or JSON, which is valid YAML) into an object, as pasted from Home Assistant. */
    static JSONObject parse(String text) throws JSONException {
        Object root;
        try {
            root = new Load(LoadSettings.builder().setAllowDuplicateKeys(false).build()).loadFromString(text);
        } catch (YamlEngineException invalid) {
            throw new JSONException(String.valueOf(invalid.getMessage()));
        }
        if (!(toJson(root) instanceof JSONObject object) || object.length() == 0) {
            throw new JSONException("Expected an object");
        }
        return object;
    }

    static String format(JSONObject config) throws JSONException {
        var settings = DumpSettings.builder().setDefaultFlowStyle(FlowStyle.BLOCK).setIndent(2)
                .setIndicatorIndent(2).setIndentWithIndicator(true).setWidth(4096).build();
        return new Dump(settings).dumpToString(fromJson(config)).stripTrailing();
    }

    private static Object toJson(Object value) throws JSONException {
        if (value == null) return JSONObject.NULL;
        if (value instanceof Map<?, ?> map) {
            var object = new JSONObject();
            for (var entry : map.entrySet()) {
                object.put(String.valueOf(entry.getKey()), toJson(entry.getValue()));
            }
            return object;
        }
        if (value instanceof List<?> list) {
            var array = new JSONArray();
            for (Object item : list) array.put(toJson(item));
            return array;
        }
        if (value instanceof String || value instanceof Boolean || value instanceof Integer
                || value instanceof Long || value instanceof Double) return value;
        if (value instanceof Number number) {
            double decimal = number.doubleValue();
            return decimal == Math.rint(decimal) && Math.abs(decimal) < 1e15 ? (Object) number.longValue() : decimal;
        }
        return value.toString();
    }

    private static Object fromJson(Object value) throws JSONException {
        if (value == null || value == JSONObject.NULL) return null;
        if (value instanceof JSONObject object) {
            var map = new LinkedHashMap<String, Object>();
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                map.put(key, fromJson(object.get(key)));
            }
            return map;
        }
        if (value instanceof JSONArray array) {
            var list = new ArrayList<Object>();
            for (int i = 0; i < array.length(); i++) list.add(fromJson(array.get(i)));
            return list;
        }
        return value;
    }
}
