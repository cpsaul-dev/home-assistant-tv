package org.homeruntime.tv;

import java.util.ArrayList;
import java.util.EnumMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class DashboardCache {
    private DashboardCache() {}

    static String encode(HomeAssistant.HomeSnapshot snapshot) {
        try {
            var devices = new JSONArray();
            for (var device : snapshot.devices()) {
                var item = new JSONObject().put("id", device.id()).put("label", device.label())
                        .put("state", device.state()).put("outlet", device.outlet())
                        .put("device_class", device.deviceClass());
                if (device.ring() != null) {
                    var ring = device.ring();
                    item.put("ring", new JSONObject().put("camera", ring.camera())
                            .put("camera_available", ring.cameraAvailable()).put("doorbell", ring.doorbellAt())
                            .put("motion", ring.motionAt()).put("battery", ring.battery()).put("open_button", ring.openButton()));
                }
                if (device.kettle() != null) {
                    var controls = new JSONObject();
                    for (var entry : device.kettle().entities().entrySet()) {
                        controls.put(entry.getKey().name(), entry.getValue());
                    }
                    item.put("kettle", controls).put("device", device.kettle().deviceId());
                }
                devices.put(item);
            }
            var sensors = new JSONArray();
            for (var sensor : snapshot.sensors()) {
                sensors.put(new JSONObject().put("id", sensor.id()).put("label", sensor.label())
                        .put("value", Double.isFinite(sensor.value()) ? sensor.value() : JSONObject.NULL)
                        .put("unit", sensor.unit()).put("environmental", sensor.environmental())
                        .put("device_class", sensor.deviceClass()));
            }
            var cameras = new JSONArray();
            for (var camera : snapshot.cameras()) {
                cameras.put(new JSONObject().put("id", camera.id()).put("label", camera.label()).put("available", camera.available()));
            }
            var data = new JSONObject().put("devices", devices).put("sensors", sensors).put("cameras", cameras);
            if (snapshot.weather() != null) {
                var weather = snapshot.weather();
                data.put("weather", new JSONObject().put("value", weather.temperature())
                        .put("unit", weather.unit()).put("condition", weather.condition()));
            }
            return data.toString();
        } catch (JSONException invalid) {
            return "";
        }
    }

    static HomeAssistant.HomeSnapshot decode(String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            var data = new JSONObject(text);
            var devices = new ArrayList<HomeAssistant.Device>();
            var sensors = new ArrayList<HomeAssistant.Sensor>();
            var cameras = new ArrayList<HomeAssistant.Camera>();
            var items = data.getJSONArray("devices");
            for (int i = 0; i < items.length(); i++) {
                var item = items.getJSONObject(i);
                Kettle kettle = null;
                var stored = item.optJSONObject("kettle");
                if (stored != null) {
                    var controls = new EnumMap<Kettle.Control, JSONObject>(Kettle.Control.class);
                    for (var control : Kettle.Control.values()) {
                        var value = stored.optJSONObject(control.name());
                        if (value != null) controls.put(control, value);
                    }
                    if (controls.containsKey(Kettle.Control.CURRENT_TEMPERATURE)) {
                        kettle = new Kettle(item.getString("device"), java.util.Map.copyOf(controls));
                    }
                }
                var ring = item.optJSONObject("ring");
                devices.add(new HomeAssistant.Device(item.getString("id"), item.getString("label"),
                        item.getString("state"), kettle, item.optBoolean("outlet"), item.optString("device_class"),
                        ring == null ? null : new RingDevice(ring.optString("camera"), ring.optBoolean("camera_available"),
                                ring.optString("doorbell"), ring.optString("motion"), ring.optString("battery"),
                                ring.optString("open_button"))));
            }
            items = data.getJSONArray("sensors");
            for (int i = 0; i < items.length(); i++) {
                var item = items.getJSONObject(i);
                sensors.add(new HomeAssistant.Sensor(item.getString("id"), item.getString("label"),
                        item.optDouble("value"), item.getString("unit"), item.optBoolean("environmental"),
                        item.optString("device_class")));
            }
            items = data.getJSONArray("cameras");
            for (int i = 0; i < items.length(); i++) {
                var item = items.getJSONObject(i);
                cameras.add(new HomeAssistant.Camera(item.getString("id"), item.getString("label"), item.getBoolean("available")));
            }
            var weather = data.optJSONObject("weather");
            return new HomeAssistant.HomeSnapshot(devices, sensors, cameras, weather == null ? null
                    : new HomeAssistant.Weather(weather.getDouble("value"), weather.getString("unit"), weather.getString("condition")));
        } catch (JSONException invalid) {
            return null;
        }
    }
}
