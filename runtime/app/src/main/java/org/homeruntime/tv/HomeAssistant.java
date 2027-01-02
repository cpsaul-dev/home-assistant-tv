package org.homeruntime.tv;

import org.json.JSONObject;
import org.json.JSONArray;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

final class HomeAssistant {
    record Device(String id, String label, String state, Kettle kettle, boolean outlet,
                  String deviceClass, RingDevice ring) {
        Device(String id, String label, String state, Kettle kettle, boolean outlet) {
            this(id, label, state, kettle, outlet, "", null);
        }

        boolean smoke() {
            return DashboardEntities.smoke(id, deviceClass);
        }

        boolean unavailable() {
            return "unavailable".equals(state) || "unknown".equals(state);
        }
    }
    record LockDetails(String state, boolean canOpen) {}
    record LockCard(LockDetails details, String battery) {}
    record DeviceBattery(String id, String label, int percent) {}
    record Weather(double temperature, String unit, String condition) {}
    record Sensor(String id, String label, double value, String unit, boolean environmental, String deviceClass) {}
    record Camera(String id, String label, boolean available) {}
    record Integration(String domain, String title, String state, String entryId, String reason) {}
    record RegisteredDevice(String id, String name, String manufacturer, String model, String configEntry) {}
    record HomeSnapshot(java.util.List<Device> devices, java.util.List<Sensor> sensors,
                        java.util.List<Camera> cameras, Weather weather) {}
    static final String DEVICES_PATH = "/config/devices/dashboard";
    private static final java.util.Set<String> ENVIRONMENT_CLASSES = java.util.Set.of(
            "temperature", "humidity", "carbon_dioxide", "carbon_monoxide", "aqi", "pm1", "pm25", "pm10",
            "volatile_organic_compounds", "volatile_organic_compounds_parts", "nitrogen_dioxide", "radon");
    private static final java.util.Set<String> DASHBOARD_DOMAINS = java.util.Set.of(
            "lock", "light", "switch", "fan", "climate", "cover", "media_player", "vacuum",
            "binary_sensor", "valve", "humidifier", "water_heater", "lawn_mower", "person", "alarm_control_panel");
    private final URI server;
    /** Picks the address per request (home or outside); null keeps {@link #server}. */
    private volatile java.util.function.Supplier<String> router;
    boolean matchesAddress(String address) {
        return !TvRuntime.local(address) || server.getPort()==android.net.Uri.parse(address).getPort();
    }
    interface Credential { String access() throws IOException; }
    private final Credential credential;

    /** The full entity list, shared by every connection to the same home in this process. */
    private static final class SharedStates {
        JSONArray states;
        long fetchedAt;
        /** Fed by the dashboard's live subscription; while it is ready no download is needed. */
        final LiveStates live = new LiveStates();
    }
    private static final java.util.concurrent.ConcurrentHashMap<String, SharedStates> SHARED_STATES =
            new java.util.concurrent.ConcurrentHashMap<>();
    private SharedStates ownStates = new SharedStates();
    static java.util.function.LongSupplier statesClock = android.os.SystemClock::elapsedRealtime;

    /** Shares the entity list with other connections opened for the same home (same scope). */
    HomeAssistant shareStates(String scope) {
        if (scope != null && !scope.isEmpty()) {
            // Keep only the current home: a different scope means the user switched server or account.
            SHARED_STATES.keySet().removeIf(key -> !key.equals(scope));
            ownStates = SHARED_STATES.computeIfAbsent(scope, key -> new SharedStates());
        }
        return this;
    }

    static void forgetSharedStates() {
        SHARED_STATES.clear();
    }

    /**
     * Returns the entity list, downloading it only if the copy is older than {@code maxAgeMs}.
     * Callers that ask at the same time share one download. Use it for display only: commands
     * read the single entity again before acting.
     */
    JSONArray states(long maxAgeMs) throws IOException, org.json.JSONException {
        var shared = ownStates;
        var current = shared.live.states();
        if (current != null) return current;
        synchronized (shared) {
            long now = statesClock.getAsLong();
            if (shared.states != null && maxAgeMs > 0 && now - shared.fetchedAt < maxAgeMs) return shared.states;
            var latest = new JSONArray(request("/api/states", null, 4 * 1024 * 1024));
            shared.states = latest;
            shared.fetchedAt = statesClock.getAsLong();
            return latest;
        }
    }

    HomeAssistant(String address, String credential, boolean allowHttp) {
        this(address, fixed(credential), allowHttp);
    }

    HomeAssistant(String address, Credential credential, boolean allowHttp) {
        server = URI.create(address.trim());
        if (!serverTransportAllowed(server, allowHttp)
                || server.getHost() == null || server.getRawUserInfo() != null
                || server.getRawQuery() != null || server.getRawFragment() != null
                || !("".equals(server.getRawPath()) || "/".equals(server.getRawPath()))) {
            throw new IllegalArgumentException("Introduce la URL del servidor sin ruta. Usa HTTPS. HTTP solo está disponible para Casa Server en este dispositivo.");
        }
        this.credential = credential;
    }

    /** Sends every later request to the address {@code route} gives, which must be https or {@link #server}. */
    HomeAssistant routed(java.util.function.Supplier<String> route) {
        router = route;
        return this;
    }

    private URI base() {
        var route = router;
        if (route == null) return server;
        String address = route.get();
        if (address == null || address.isEmpty() || address.equals(server.toString())) return server;
        var uri = URI.create(address);
        return "https".equals(uri.getScheme()) && uri.getHost() != null ? uri : server;
    }

    static boolean serverTransportAllowed(URI uri, boolean allowLocalHttp) {
        return "https".equals(uri.getScheme())
                || (allowLocalHttp && "http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost()));
    }

    private static Credential fixed(String token) {
        if (!validToken(token)) throw new IllegalArgumentException("Invalid access token");
        return () -> token;
    }

    private static boolean validToken(String token) {
        return token != null && !token.isEmpty() && !token.contains("\n") && !token.contains("\r");
    }

    static boolean privateIpv4(String host) {
        if (host == null || !host.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return false;
        String[] parts = host.split("\\.");
        int[] octets = new int[4];
        for (int i = 0; i < parts.length; i++) {
            octets[i] = Integer.parseInt(parts[i]);
            if (octets[i] > 255 || !parts[i].equals(Integer.toString(octets[i]))) return false;
        }
        return octets[0] == 10 || octets[0] == 127
                || (octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31)
                || (octets[0] == 192 && octets[1] == 168);
    }

    static String entity(String input) {
        String id = input.trim();
        if (!id.matches("(light|switch|fan|input_boolean|binary_sensor)\\.[a-z0-9_]+")) {
            throw new IllegalArgumentException("Usa una entidad light, switch, fan, input_boolean o binary_sensor.");
        }
        return id;
    }

    static boolean readOnly(String id) {
        return entity(id).startsWith("binary_sensor.");
    }

    void checkConnection() throws IOException {
        request("/api/", null);
    }

    record HomeZone(double latitude, double longitude, double radius) {}

    HomeZone homeZone() throws IOException, org.json.JSONException {
        JSONObject attributes = new JSONObject(request("/api/states/zone.home", null))
                .getJSONObject("attributes");
        return new HomeZone(attributes.getDouble("latitude"), attributes.getDouble("longitude"),
                attributes.getDouble("radius"));
    }

    String homeName() throws IOException, org.json.JSONException {
        return new JSONObject(request("/api/config", null, 256 * 1024)).optString("location_name", "").trim();
    }

    java.time.ZoneId homeTimeZone() throws IOException, org.json.JSONException {
        String zone = new JSONObject(request("/api/config", null, 256 * 1024)).getString("time_zone");
        return java.time.ZoneId.of(zone);
    }

    void renameHome(String name) throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        HomeSocket.request(base().resolve("/api/websocket").toString(), token,
                new JSONObject().put("type", "config/core/update").put("location_name", name));
    }

    java.util.List<Integration> integrations() throws IOException, org.json.JSONException {
        var installed = new JSONArray(request("/api/config/config_entries/entry", null, 4 * 1024 * 1024));
        var result = new java.util.ArrayList<Integration>();
        for (int i = 0; i < installed.length(); i++) {
            JSONObject item = installed.getJSONObject(i);
            String domain = item.optString("domain");
            if (!domain.isEmpty()) result.add(new Integration(domain, item.optString("title", domain), item.optString("state"), item.optString("entry_id"),
                    item.isNull("reason") ? "" : item.optString("reason")));
        }
        result.sort(java.util.Comparator.comparing(Integration::title, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    void reloadIntegration(Integration integration) throws IOException {
        String id = integration.entryId();
        if (!id.matches("[A-Za-z0-9_-]+")) throw new IOException("Invalid configuration entry");
        request("/api/config/config_entries/entry/" + id + "/reload", "{}", 65536);
    }

    String matterDiagnostics() throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        JSONArray entries = HomeSocket.request(base().resolve("/api/websocket").toString(), token,
                new JSONObject().put("type", "system_log/list")).getJSONArray("result");
        var summary = new StringBuilder();
        for (var entry : integrations()) {
            if (entry.domain().equals("matter")) {
                summary.append("Matter · ").append(entry.state());
                if (!entry.reason().isBlank()) summary.append(": ").append(entry.reason());
            }
        }
        for (int i = 0; i < entries.length() && summary.length() < 1400; i++) {
            JSONObject item = entries.getJSONObject(i);
            String name = item.optString("name");
            var messages = item.optJSONArray("message");
            if (messages == null) continue;
            for (int j = 0; j < messages.length() && summary.length() < 1400; j++) {
                String message = messages.optString(j);
                if (name.startsWith("homeassistant.components.matter") || name.startsWith("matter_server")
                        || message.toLowerCase(java.util.Locale.ROOT).contains("matter")) {
                    if (summary.length() > 0) summary.append('\n');
                    summary.append(message, 0, Math.min(message.length(), 400));
                    String exception = item.optString("exception");
                    if (!exception.isBlank()) {
                        String last = exception.strip().replaceAll("(?s).*\\n", "");
                        summary.append('\n').append(last, 0, Math.min(last.length(), 250));
                    }
                }
            }
        }
        return summary.toString();
    }

    java.util.List<RegisteredDevice> pairingRegistry() throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        return HomeSocket.devices(HomeSocket.request(base().resolve("/api/websocket").toString(), token,
                new JSONObject().put("type", "config/device_registry/list"), 4).getJSONArray("result"));
    }

    java.util.List<RegisteredDevice> registeredDevices() throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        return HomeSocket.list(base().resolve("/api/websocket").toString(), token);
    }

    record StateChange(String state, java.time.Instant at) {}

    java.util.List<StateChange> lockHistory(String entityId) throws IOException, org.json.JSONException {
        if (!isLock(entityId)) throw new IllegalArgumentException("Invalid lock entity");
        var series = new JSONArray(request("/api/history/period?filter_entity_id=" + entityId
                + "&minimal_response&no_attributes&skip_initial_state", null, 1024 * 1024));
        var changes = new java.util.ArrayList<StateChange>();
        JSONArray states = series.optJSONArray(0);
        if (states == null) return changes;
        for (int i = states.length() - 1; i >= 0 && changes.size() < 30; i--) {
            JSONObject item = states.getJSONObject(i);
            String at = item.optString("last_changed", item.optString("last_updated"));
            try {
                changes.add(new StateChange(item.getString("state"), java.time.OffsetDateTime.parse(at).toInstant()));
            } catch (java.time.format.DateTimeParseException ignored) {
                // Leave out rows without a valid date from the recorder.
            }
        }
        return changes;
    }

    record RenameTarget(String entityId, RegisteredDevice device, String name) {}

    RenameTarget renameTarget(String entityId, String label) throws IOException, org.json.JSONException {
        JSONObject entry = registryEntityCommand("get", entityId, new JSONObject()).getJSONObject("result");
        String deviceId = entry.isNull("device_id") ? "" : entry.optString("device_id");
        boolean kettle = "mikettle_ble".equals(entry.optString("platform"));
        boolean namedEntity = !entry.isNull("name") && !entry.optString("name").isBlank();
        if (!deviceId.isEmpty() && !namedEntity && (!entityId.startsWith("sensor.") || kettle)) {
            for (var device : registeredDevices()) {
                if (device.id().equals(deviceId)) return new RenameTarget(entityId, device, device.name());
            }
        }
        return new RenameTarget(entityId, null, label);
    }

    void rename(RenameTarget target, String name) throws IOException, org.json.JSONException {
        if (target.device() != null) renameDevice(target.device(), name);
        else registryEntityCommand("update", target.entityId(), new JSONObject().put("name", name));
    }

    record HiddenTile(String id, String label) {}

    java.util.List<HiddenTile> hiddenDashboardTiles() throws IOException, org.json.JSONException {
        refreshRooms();
        var hidden = new java.util.ArrayList<HiddenTile>();
        var entities = registryEntities;
        for (int i = 0; i < entities.length(); i++) {
            var entry = entities.optJSONObject(i);
            if (entry == null || !"user".equals(entry.optString("hidden_by"))
                    || !entry.isNull("disabled_by")) continue;
            String id = RoomRegistry.value(entry, "entity_id");
            int dot = id.indexOf('.');
            if (dot <= 0 || !id.matches("[a-z0-9_]+\\.[a-z0-9_]+")
                    || (!DASHBOARD_DOMAINS.contains(id.substring(0, dot)) && !id.startsWith("camera.")
                    && !id.startsWith("sensor.") && !id.startsWith("device_tracker.") && !id.startsWith("event."))) continue;
            String label = RoomRegistry.value(entry, "name");
            String original = RoomRegistry.value(entry, "original_name");
            String device = roomRegistry.deviceNames().getOrDefault(RoomRegistry.value(entry, "device_id"), "");
            if (label.isBlank()) label = original.isBlank() ? device : original;
            if (label.isBlank()) label = id;
            hidden.add(new HiddenTile(id, label));
        }
        hidden.sort(java.util.Comparator.comparing(HiddenTile::label, String.CASE_INSENSITIVE_ORDER));
        return java.util.List.copyOf(hidden);
    }

    synchronized void setEntityHidden(String id, boolean hidden) throws IOException, org.json.JSONException {
        if (!id.matches("[a-z0-9_]+\\.[a-z0-9_]+")) throw new IllegalArgumentException("Invalid entity ID");
        var entry = registryEntityCommand("get", id, new JSONObject()).getJSONObject("result");
        String owner = RoomRegistry.value(entry, "hidden_by");
        if (!owner.isEmpty() && !"user".equals(owner)) throw new IOException("Visibility is managed by the integration");
        if (hidden != "user".equals(owner)) {
            registryEntityCommand("update", id, new JSONObject().put("hidden_by", hidden ? "user" : JSONObject.NULL));
        }
        // Reload authoritative visibility before rendering the next snapshot, even if the
        // existing registry cache has not expired.
        registryNextCheck = 0;
        if (hidden) roomRegistry = roomRegistry.withAdditionalHidden(java.util.Set.of(id));
    }

    private JSONObject registryEntityCommand(String action, String entityId, JSONObject command)
            throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        return HomeSocket.request(base().resolve("/api/websocket").toString(), token,
                command.put("type", "config/entity_registry/" + action).put("entity_id", entityId));
    }

    void renameDevice(RegisteredDevice device, String name) throws IOException, org.json.JSONException {
        deviceCommand("update", device, new JSONObject().put("name_by_user", name));
    }

    void removeDevice(RegisteredDevice device) throws IOException, org.json.JSONException {
        if (device.configEntry().isEmpty()) throw new IOException("Device has no single integration");
        deviceCommand("remove_config_entry", device, new JSONObject().put("config_entry_id", device.configEntry()));
    }

    private void deviceCommand(String action, RegisteredDevice device, JSONObject command)
            throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        HomeSocket.request(base().resolve("/api/websocket").toString(), token,
                command.put("type", "config/device_registry/" + action).put("device_id", device.id()));
    }

    java.util.List<String> integrationCatalog() throws IOException, org.json.JSONException {
        var catalog = new JSONArray(request("/api/config/config_entries/flow_handlers?type=integration", null,
                256 * 1024));
        var domains = new java.util.TreeSet<String>();
        for (int i = 0; i < catalog.length(); i++) {
            String domain = catalog.optString(i);
            if (domain.matches("[a-z0-9_]+")) domains.add(domain);
        }
        return new java.util.ArrayList<>(domains);
    }

    JSONObject beginIntegration(String domain) throws IOException, org.json.JSONException {
        if (!domain.matches("[a-z0-9_]+")) throw new IllegalArgumentException("Invalid integration domain");
        return new JSONObject(request("/api/config/config_entries/flow",
                new JSONObject().put("handler", domain).toString()));
    }

    JSONObject continueIntegration(String flow, JSONObject input) throws IOException, org.json.JSONException {
        return new JSONObject(request(integrationFlowPath(flow), input == null ? null : input.toString()));
    }

    void createLightGroup(String name, java.util.List<String> members) throws IOException, org.json.JSONException {
        if (name.isBlank() || new java.util.HashSet<>(members).size() < 2
                || members.stream().anyMatch(id -> !id.matches("light\\.[a-z0-9_]+"))) {
            throw new IllegalArgumentException("Invalid light group");
        }
        JSONObject start = beginIntegration("group");
        String flow = start.optString("flow_id");
        if (!flow.matches("[a-zA-Z0-9_-]+")) throw new IOException("Group setup unavailable");
        boolean created = false;
        try {
            JSONObject form = "menu".equals(start.optString("type"))
                    ? continueIntegration(flow, new JSONObject().put("next_step_id", "light")) : start;
            if (!"form".equals(form.optString("type")) || !"light".equals(form.optString("step_id"))) {
                throw new IOException("Light group setup unavailable");
            }
            var input = new JSONObject().put("name", name).put("entities", new JSONArray(members));
            var schema = form.optJSONArray("data_schema");
            if (schema != null) for (int i = 0; i < schema.length(); i++) {
                var field = schema.optJSONObject(i);
                if (field == null) continue;
                String key = field.optString("name");
                if ("all".equals(key) || "hide_members".equals(key)) input.put(key, false);
            }
            if (!"create_entry".equals(continueIntegration(flow, input).optString("type"))) {
                throw new IOException("Light group was not created");
            }
            created = true;
            synchronized (this) { registryNextCheck = 0; }
        } finally {
            if (!created) try {
                cancelIntegration(flow);
            } catch (IOException ignored) {
                // The server may already have expired this draft.
            }
        }
    }

    record BluetoothDiscovery(String id, String label) {}

    java.util.List<BluetoothDiscovery> bluetoothDiscoveries() throws IOException, org.json.JSONException {
        var flows = registryRequest(new JSONObject().put("type", "config_entries/flow/progress")).getJSONArray("result");
        var devices = new java.util.ArrayList<BluetoothDiscovery>();
        for (int i = 0; i < flows.length(); i++) {
            var flow = flows.optJSONObject(i);
            if (flow == null) continue;
            var context = flow.optJSONObject("context");
            if (context == null || !"bluetooth".equals(context.optString("source"))) continue;
            String id = flow.optString("flow_id");
            if (!id.matches("[a-zA-Z0-9_-]+")) continue;
            var placeholders = context.optJSONObject("title_placeholders");
            String label = placeholders == null ? "" : RoomRegistry.value(placeholders, "name");
            if (label.isBlank()) label = RoomRegistry.value(flow, "title");
            if (label.isBlank()) label = flow.optString("handler").replace('_', ' ');
            if (!label.isBlank()) devices.add(new BluetoothDiscovery(id, label));
        }
        return devices;
    }

    void cancelIntegration(String flow) throws IOException {
        request(integrationFlowPath(flow), null, 65536, "DELETE");
    }

    private static String integrationFlowPath(String flow) {
        if (!flow.matches("[a-zA-Z0-9_-]+")) throw new IllegalArgumentException("Invalid integration flow");
        return "/api/config/config_entries/flow/" + flow;
    }

    record PairingSupport(boolean zha, boolean mqtt, boolean matter) {}

    PairingSupport pairingSupport() throws IOException, org.json.JSONException {
        var domains = new JSONArray(request("/api/services", null, 4 * 1024 * 1024));
        boolean zha = false;
        boolean mqtt = false;
        for (int i = 0; i < domains.length(); i++) {
            var group = domains.getJSONObject(i);
            var services = group.optJSONObject("services");
            if (services == null) continue;
            if ("zha".equals(group.optString("domain"))) zha = services.has("permit");
            if ("mqtt".equals(group.optString("domain"))) mqtt = services.has("publish");
        }
        boolean matter = integrations().stream().anyMatch(entry -> entry.domain().equals("matter")
                && entry.state().equals("loaded"));
        return new PairingSupport(zha, mqtt, matter);
    }

    void startZigbeePairing() throws IOException, org.json.JSONException {
        request("/api/services/zha/permit", new JSONObject().put("duration", 60).toString());
    }

    static boolean validZigbeeTopic(String topic) {
        return topic.matches("[A-Za-z0-9_][A-Za-z0-9_-]*(/[A-Za-z0-9_][A-Za-z0-9_-]*)*") && topic.length() <= 120;
    }

    void startZigbeeMqttPairing(String topic) throws IOException, org.json.JSONException {
        if (!validZigbeeTopic(topic)) throw new IllegalArgumentException("Invalid Zigbee2MQTT base topic");
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        String transaction = java.util.UUID.randomUUID().toString();
        String payload = new JSONObject().put("time", 60).put("transaction", transaction).toString();
        String publish = new JSONObject().put("topic", topic + "/bridge/request/permit_join")
                .put("payload", payload).put("retain", false).toString();
        var reply = HomeSocket.mqttReply(base().resolve("/api/websocket").toString(), token,
                topic + "/bridge/response/permit_join", transaction,
                () -> request("/api/services/mqtt/publish", publish));
        if (!"ok".equals(reply.optString("status"))) throw new IOException("Zigbee2MQTT rejected the request");
    }

    static String matterCode(String input) {
        if (input == null) return "";
        String code = input.strip();
        if (code.matches("[0-9 -]{11,31}")) code = code.replace(" ", "").replace("-", "");
        return code.matches("[0-9]{11}|[0-9]{21}|MT:[0-9A-Z.\\-]{16,250}") ? code : "";
    }

    static JSONObject matterNetworkCommand(long pin, java.net.InetAddress address) throws org.json.JSONException {
        if (pin <= 0 || pin > 99999998 || address == null || address.isAnyLocalAddress()
                || address.isLoopbackAddress() || address.isMulticastAddress()) {
            throw new IllegalArgumentException("Invalid Matter metadata");
        }
        return new JSONObject().put("type", "matter/commission_on_network")
                .put("pin", pin).put("ip_addr", address.getHostAddress().split("%")[0]);
    }

    void commissionMatter(long pin, java.net.InetAddress address) throws IOException, org.json.JSONException {
        if (!"https".equalsIgnoreCase(server.getScheme())) throw new IOException("HTTPS required");
        var command = matterNetworkCommand(pin, address);
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        HomeSocket.request(base().resolve("/api/websocket").toString(), token, command, 120);
    }

    void pairMatterOnNetwork(String code) throws IOException, org.json.JSONException {
        code = matterCode(code);
        if (code.isEmpty()) throw new IllegalArgumentException("Invalid Matter setup code");
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        HomeSocket.request(base().resolve("/api/websocket").toString(), token,
                new JSONObject().put("type", "matter/commission").put("code", code).put("network_only", true), 120);
    }

    String state(String id) throws Exception {
        return new JSONObject(request("/api/states/" + entity(id), null)).getString("state");
    }

    LockDetails lockDetails(String id) throws IOException, org.json.JSONException {
        if (!isLock(id)) throw new IllegalArgumentException("Invalid lock entity");
        var entity = new JSONObject(request("/api/states/" + id, null));
        var attributes = entity.optJSONObject("attributes");
        return new LockDetails(entity.getString("state"),
                hasOpenFeature(attributes));
    }

    LockCard lockCard(String id) throws IOException, org.json.JSONException {
        var details = lockDetails(id);
        String battery = "";
        try {
            Map<String, DeviceBattery> readings = collectBatteries(java.util.Set.of());
            var reading = readings.get(id);
            if (reading != null) battery = reading.percent() + " %";
        } catch (IOException | org.json.JSONException ignored) {
            // Managing the lock remains available when the battery data is missing.
        }
        return new LockCard(details, battery);
    }

    java.util.List<DeviceBattery> deviceBatteries(java.util.Set<String> locallyHidden)
            throws IOException, org.json.JSONException {
        var unique = new java.util.LinkedHashMap<String, DeviceBattery>();
        for (var reading : collectBatteries(locallyHidden).values()) {
            unique.merge(reading.id(), reading, (left, right) -> left.percent() <= right.percent() ? left : right);
        }
        return java.util.List.copyOf(unique.values());
    }

    private Map<String, DeviceBattery> collectBatteries(java.util.Set<String> locallyHidden)
            throws IOException, org.json.JSONException {
        var states = states(60_000);
        // Visibility is authoritative for alerts, so a failed registry read never sends an alert.
        var registry = refreshRooms();
        var hidden = new java.util.HashSet<>(registry.hidden());
        hidden.addAll(locallyHidden);
        var metadata = new java.util.HashMap<String, JSONObject>();
        var entities = registryEntities;
        for (int i = 0; i < entities.length(); i++) {
            var item = entities.optJSONObject(i);
            if (item != null) metadata.put(RoomRegistry.value(item, "entity_id"), item);
        }
        var measured = new java.util.HashMap<String, Integer>();
        var attached = new java.util.HashSet<String>();
        var result = new java.util.LinkedHashMap<String, DeviceBattery>();
        for (int i = 0; i < states.length(); i++) {
            var item = states.getJSONObject(i);
            String id = item.optString("entity_id");
            var entry = metadata.get(id);
            String owner = entry == null ? "" : RoomRegistry.value(entry, "device_id");
            var attributes = Kettle.attributes(item);
            String deviceClass = RoomRegistry.value(attributes, "device_class");
            if (deviceClass.isBlank() && entry != null) {
                deviceClass = RoomRegistry.value(entry, "device_class");
                if (deviceClass.isBlank()) deviceClass = RoomRegistry.value(entry, "original_device_class");
            }
            if (id.startsWith("sensor.") && "battery".equals(deviceClass) && Kettle.available(item)) {
                int level = batteryPercent(item.optDouble("state"));
                if (level >= 0) measured.merge(owner.isBlank() ? id : owner, level, Math::min);
            } else if (!owner.isBlank() && (batteryAccessory(id, deviceClass, entry, attributes)
                    || entry != null && "ring".equals(entry.optString("platform")) && !id.startsWith("sensor."))) {
                attached.add(owner);
            }
        }
        for (int i = 0; i < states.length(); i++) {
            var item = states.getJSONObject(i);
            String id = item.optString("entity_id");
            if (hidden.contains(id)) continue;
            var attributes = Kettle.attributes(item);
            var entry = metadata.get(id);
            String owner = entry == null ? "" : RoomRegistry.value(entry, "device_id");
            String deviceClass = RoomRegistry.value(attributes, "device_class");
            if (deviceClass.isBlank() && entry != null) {
                deviceClass = RoomRegistry.value(entry, "device_class");
                if (deviceClass.isBlank()) deviceClass = RoomRegistry.value(entry, "original_device_class");
            }
            boolean standaloneBattery = id.startsWith("sensor.") && "battery".equals(deviceClass)
                    && (owner.isBlank() || !attached.contains(owner));
            if (!standaloneBattery && !batteryAccessory(id, deviceClass, entry, attributes)) continue;
            int percent = batteryPercent(attributes.optDouble("battery_level"));
            if (percent < 0) percent = measured.getOrDefault(owner.isBlank() ? id : owner, -1);
            if (percent < 0) continue;
            String label = registry.deviceNames().getOrDefault(owner, attributes.optString("friendly_name", id));
            result.put(id, new DeviceBattery(owner.isBlank() ? id : owner, label, percent));
        }
        for (var device : RingDevice.collect(metadata, registry.deviceNames(), hidden, states)) {
            if (device.ring().battery().isBlank()) continue;
            try {
                double reading = Double.parseDouble(device.ring().battery().replace("%", "").strip());
                int percent = batteryPercent(reading);
                var entry = metadata.get(device.id());
                String owner = entry == null ? "" : RoomRegistry.value(entry, "device_id");
                if (percent >= 0) result.put(device.id(), new DeviceBattery(
                        owner.isBlank() ? device.id() : owner, device.label(), percent));
            } catch (NumberFormatException ignored) { }
        }
        return result;
    }

    private static boolean batteryAccessory(String id, String deviceClass, JSONObject entry, JSONObject attrs) {
        int dot = id.indexOf('.');
        if (dot <= 0) return false;
        String domain = id.substring(0, dot);
        if (!DASHBOARD_DOMAINS.contains(domain) && !"camera".equals(domain)
                && !("sensor".equals(domain) && !deviceClass.isBlank() && !"battery".equals(deviceClass))) return false;
        if (entry != null && "ring".equals(entry.optString("platform"))) return false;
        String category = entry == null ? "" : RoomRegistry.value(entry, "entity_category");
        if (category.isBlank()) category = RoomRegistry.value(attrs, "entity_category");
        return !DashboardEntities.auxiliary(id, category, deviceClass, attrs.optString("friendly_name", id),
                entry == null ? "" : RoomRegistry.value(entry, "original_name"),
                entry == null ? "" : RoomRegistry.value(entry, "translation_key"));
    }

    private static int batteryPercent(double reading) {
        return Double.isFinite(reading) && reading >= 0 && reading <= 100 ? (int) Math.round(reading) : -1;
    }

    static boolean hasOpenFeature(JSONObject attributes) {
        return attributes != null && (attributes.optInt("supported_features") & 1) != 0;
    }

    private JSONArray kettleRegistry = new JSONArray();
    private JSONArray registryEntities = new JSONArray();
    private JSONArray registryDevices = new JSONArray();
    private volatile boolean registryComplete;
    boolean registryComplete() { return registryComplete; }
    private long registryNextCheck;
    /** Set by a registry event; the next snapshot reads the registries again. */
    private volatile boolean registryChanged;
    /** With a live subscription registry events tell us about changes; this is only a safety net. */
    static final long REGISTRY_LIVE_CHECK_MS = 24 * 60 * 60 * 1000L;
    static final long REGISTRY_POLL_MS = 15_000;
    private volatile RoomRegistry roomRegistry = RoomRegistry.EMPTY;

    RoomRegistry roomRegistry() {
        return roomRegistry;
    }

    void seedRoomRegistry(RoomRegistry cached) {
        roomRegistry = cached;
    }

    private JSONObject registryRequest(JSONObject command) throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        return HomeSocket.request(base().resolve("/api/websocket").toString(), token, command, 5);
    }

    private JSONArray registryList(String type) throws IOException, org.json.JSONException {
        return registryRequest(new JSONObject().put("type", type)).getJSONArray("result");
    }

    synchronized RoomRegistry refreshRooms() throws IOException, org.json.JSONException {
        registryComplete = false;
        var entities = registryList("config/entity_registry/list");
        registryEntities = entities;
        var entries = new JSONArray();
        for (int i = 0; i < entities.length(); i++) {
            var entry = entities.optJSONObject(i);
            if (Kettle.candidate(entry)) entries.put(entry);
        }
        kettleRegistry = entries;
        try {
            registryDevices = registryList("config/device_registry/list");
            var areas = registryList("config/area_registry/list");
            if (entities.length()==0 && (!roomRegistry.hidden().isEmpty() || !roomRegistry.assignments().isEmpty()))
                throw new IOException("Registry not ready");
            roomRegistry = RoomRegistry.read(entities, registryDevices, areas);
            registryComplete = true;
        } catch (IOException | org.json.JSONException failure) {
            // Preserve the last complete rooms list and apply any new visibility restrictions.
            var partial = RoomRegistry.read(entities, registryDevices, new JSONArray());
            roomRegistry = roomRegistry.withAdditionalHidden(partial.hidden());
            throw failure;
        } finally {
            registryNextCheck = android.os.SystemClock.elapsedRealtime() + (registryComplete ? registryInterval() : REGISTRY_POLL_MS);
        }
        return roomRegistry;
    }

    private synchronized void refreshRegistryIfNeeded() {
        boolean due = android.os.SystemClock.elapsedRealtime() >= registryNextCheck;
        // A registry event only arrives while the live socket is open; without it, keep polling.
        if (due || registryChanged || (!live() && registryNextCheck - android.os.SystemClock.elapsedRealtime() > REGISTRY_POLL_MS)) {
            registryChanged = false;
            registryNextCheck = android.os.SystemClock.elapsedRealtime() + registryInterval();
            try {
                refreshRooms();
            } catch (IOException | org.json.JSONException ignored) {
                registryNextCheck = android.os.SystemClock.elapsedRealtime() + REGISTRY_POLL_MS;
            }
        }
    }

    private long registryInterval() {
        return live() ? REGISTRY_LIVE_CHECK_MS : REGISTRY_POLL_MS;
    }

    private final java.util.Map<String, java.util.List<String>> kettleEntityIds =
            new java.util.concurrent.ConcurrentHashMap<>();

    private synchronized java.util.Map<String, Kettle> kettles(JSONArray states) {
        refreshRegistryIfNeeded();
        var found = Kettle.discover(kettleRegistry, states);
        found.forEach((id, kettle) -> {
            var entities = new java.util.ArrayList<String>();
            for (var entity : kettle.entities().values()) {
                String entityId = entity.optString("entity_id");
                if (entityId.matches("[a-z0-9_]+\\.[a-z0-9_]+")) entities.add(entityId);
            }
            kettleEntityIds.put(id, java.util.List.copyOf(entities));
        });
        return found;
    }

    private volatile Map<String, RobotVacuum.Details> dashboardRobots = Map.of();

    RobotVacuum.Details cachedRobotDetails(String id) {
        return dashboardRobots.get(id);
    }

    RobotVacuum.Details robotDetails(String id) throws IOException, org.json.JSONException {
        if (!RobotVacuum.supports(id)) throw new IllegalArgumentException("Invalid vacuum entity");
        if (registryEntities.length() == 0) refreshRegistryIfNeeded();
        var states = states(10_000);
        var registry = registryEntities;
        return RobotVacuum.details(id, states, RobotVacuum.owners(registry, states, roomRegistry.hidden()), registry);
    }

    JSONObject robotState(String id) throws IOException, org.json.JSONException {
        if (!RobotVacuum.supports(id)) throw new IllegalArgumentException("Invalid vacuum entity");
        return new JSONObject(request("/api/states/" + id, null));
    }

    void controlRobot(String id, RobotVacuum.Command command, String speed)
            throws IOException, org.json.JSONException {
        var state = robotState(id);
        if (!command.supported(state) || !command.available(state)) {
            throw new IOException("Vacuum action unavailable");
        }
        var data = new JSONObject().put("entity_id", id);
        if (command == RobotVacuum.Command.FAN) {
            if (!RobotVacuum.fanSpeeds(state).contains(speed)) throw new IOException("Invalid vacuum fan speed");
            data.put("fan_speed", speed);
        }
        request("/api/services/vacuum/" + command.service, data.toString());
    }

    void setRobotWater(RobotVacuum.Details robot, String value) throws IOException, org.json.JSONException {
        var setting = robot.waterSetting();
        if (setting == null || robot.activeMode() == null || robot.activeMode() == RobotVacuum.CleaningMode.SWEEP) {
            throw new IOException("Vacuum water control unavailable");
        }
        String id = setting.optString("entity_id");
        if (!id.matches("(select|number)\\.[a-z0-9_]+")) throw new IOException("Invalid vacuum water entity");
        var current = new JSONObject(request("/api/states/" + id, null));
        if (!Kettle.available(current) || !RobotVacuum.waterStops(current).contains(value)) {
            throw new IOException("Vacuum water setting unavailable");
        }
        var data = new JSONObject().put("entity_id", id);
        if (id.startsWith("select.")) {
            request("/api/services/select/select_option", data.put("option", value).toString());
        } else {
            request("/api/services/number/set_value", data.put("value", Double.parseDouble(value)).toString());
        }
    }

    void setRobotMode(RobotVacuum.Details robot, RobotVacuum.CleaningMode mode)
            throws IOException, org.json.JSONException {
        var setting = robot.modeSetting();
        String option = robot.modeOption(mode);
        if (option.isEmpty() || !RobotVacuum.Command.LOCATE.available(robot.state())) {
            throw new IOException("Vacuum mode unavailable");
        }
        String id = setting.getString("entity_id");
        if (!id.matches("select\\.[a-z0-9_]+")) throw new IOException("Invalid vacuum mode entity");
        var current = new JSONObject(request("/api/states/" + id, null));
        if (java.util.Set.of("unknown", "unavailable", "").contains(current.optString("state"))
                || !Kettle.validOption(current, option)) {
            throw new IOException("Vacuum mode unavailable");
        }
        var data = new JSONObject().put("entity_id", id).put("option", option);
        request("/api/services/select/select_option", data.toString());
    }

    void cleanRobot(String id, RobotVacuum.Cleaning cleaning) throws IOException, org.json.JSONException {
        if (cleaning.scope() == RobotVacuum.Scope.ALL && cleaning.passes() == 1) {
            controlRobot(id, RobotVacuum.Command.START, null);
            return;
        }
        var robot = robotDetails(id);
        if (!robot.dreame() || !RobotVacuum.Command.START.available(robot.state())
                || !robot.mapKey().equals(cleaning.map()) || cleaning.passes() < 1 || cleaning.passes() > 3
                || (cleaning.passes() > 1 && !robot.repeatSupported(cleaning.scope()))) {
            throw new IOException("Requested vacuum cleaning unavailable");
        }
        var data = new JSONObject().put("entity_id", id).put("repeats", cleaning.passes());
        if (cleaning.scope() == RobotVacuum.Scope.ZONES) {
            var zones = robot.zones();
            var rectangles = new JSONArray();
            for (int target : cleaning.targets()) {
                var zone = zones.get(target);
                if (zone == null) throw new IOException("Vacuum zone unavailable");
                for (var rectangle : zone.rectangles()) rectangles.put(new JSONArray(rectangle));
            }
            if (rectangles.length() == 0) throw new IOException("No vacuum zones selected");
            data.put("zone", rectangles);
            request("/api/services/dreame_vacuum/vacuum_clean_zone", data.toString());
        } else {
            var rooms = robot.rooms();
            var targets = cleaning.scope() == RobotVacuum.Scope.ALL ? rooms.keySet() : cleaning.targets();
            if (targets.isEmpty() || !rooms.keySet().containsAll(targets)) {
                throw new IOException("Vacuum rooms unavailable");
            }
            data.put("segments", new JSONArray(targets));
            request("/api/services/dreame_vacuum/vacuum_clean_segment", data.toString());
        }
    }

    String saveRoom(String id, String name, String icon) throws IOException, org.json.JSONException {
        var command = new JSONObject().put("type", id == null ? "config/area_registry/create" : "config/area_registry/update");
        command.put("name", name);
        if (icon != null) command.put("icon", icon);
        if (id != null) command.put("area_id", id);
        return registryRequest(command).getJSONObject("result").getString("area_id");
    }

    void deleteRoom(String id) throws IOException, org.json.JSONException {
        registryRequest(new JSONObject().put("type", "config/area_registry/delete").put("area_id", id));
    }

    void reorderRooms(java.util.List<String> ids) throws IOException, org.json.JSONException {
        registryRequest(new JSONObject().put("type", "config/area_registry/reorder")
                .put("area_ids", new JSONArray(ids)));
    }

    void assignRoom(RoomRegistry.Assignment assignment, String area) throws IOException, org.json.JSONException {
        var command = new JSONObject().put("area_id", area == null ? JSONObject.NULL : area);
        if (assignment.device()) {
            registryRequest(command.put("type", "config/device_registry/update").put("device_id", assignment.id()));
        } else {
            registryRequest(command.put("type", "config/entity_registry/update").put("entity_id", assignment.id()));
        }
    }

    Kettle readKettle(String id) throws Exception {
        // Poll only this kettle's own entities once they are known, instead of the whole house.
        var known = kettleEntityIds.get(id);
        if (known != null && !known.isEmpty()) {
            try {
                var subset = new JSONArray();
                for (String entity : known) subset.put(new JSONObject(request("/api/states/" + entity, null)));
                Kettle kettle = kettles(subset).get(id);
                if (kettle != null) return kettle;
            } catch (IOException | org.json.JSONException changed) {
                // An entity was renamed or removed: fall back to the full list below.
            }
        }
        var states = states(10_000);
        Kettle kettle = kettles(states).get(id);
        if (kettle == null) throw new IOException("Kettle unavailable");
        return kettle;
    }

    void changeKettle(String kettleId, Kettle.Control control, Object value) throws Exception {
        writeKettle(readKettle(kettleId).entities().get(control), control, value);
    }

    void writeKettle(JSONObject entity, Kettle.Control control, Object value) throws IOException, org.json.JSONException {
        if (entity == null || "unavailable".equals(entity.optString("state"))
                || (!Kettle.available(entity) && !control.domain.equals("button") && !control.domain.equals("select"))) throw new IOException("Kettle control unavailable");
        var data = new JSONObject().put("entity_id", entity.getString("entity_id"));
        String service = switch (control.domain) {
            case "number" -> {
                if (!(value instanceof Double number) || !Kettle.validNumber(entity, number))
                    throw new IllegalArgumentException("Invalid kettle setting");
                data.put("value", number);
                yield "set_value";
            }
            case "select" -> {
                if (!(value instanceof String option) || !Kettle.validOption(entity, option))
                    throw new IllegalArgumentException("Invalid kettle option");
                data.put("option", option);
                yield "select_option";
            }
            case "switch" -> {
                if (!(value instanceof Boolean enabled)) throw new IllegalArgumentException("Invalid kettle switch");
                yield enabled ? "turn_on" : "turn_off";
            }
            case "button" -> "press";
            default -> throw new IllegalArgumentException("Read-only kettle entity");
        };
        // The service returns once the kettle confirmed the change over Bluetooth, which takes seconds.
        new String(requestBytes("/api/services/" + control.domain + "/" + service, data.toString(), 65536,
                "POST", null, 30_000), StandardCharsets.UTF_8);
    }

    private volatile Map<String, JSONObject> dashboardStates = Map.of();

    JSONObject cachedDevice(String id) {
        return dashboardStates.get(id);
    }

    volatile java.util.List<TvQuick.Entry> quick = java.util.List.of();
    void executeQuick(TvQuick.Entry item) throws Exception {
        if (!quick.contains(item)) throw new IOException();
        String id = item.id();
        var attr = new JSONObject(request("/api/states/"+id,null)).getJSONObject("attributes");
        if (isAutomation(id) && TvQuick.safeAutomation(automationConfig(attr.getString("id")))) triggerAutomation(id);
        else if (id.startsWith("scene.") && TvQuick.safeScene(attr))
            request("/api/services/scene/turn_on",new JSONObject().put("entity_id",id).toString());
        else throw new IOException();
    }

    HomeSnapshot snapshot() throws Exception {
        // The dashboard always reads fresh; the result is shared with the other screens.
        JSONArray values = states(0);
        var result = new java.util.ArrayList<Device>();
        var observations = new java.util.HashMap<String, JSONObject>();
        var sensors = new java.util.ArrayList<Sensor>();
        var cameras = new java.util.ArrayList<Camera>();
        var kettleDevices = kettles(values);
        quick = TvQuick.list(values,roomRegistry.hidden());
        var robotOwners = RobotVacuum.owners(registryEntities, values, roomRegistry.hidden());
        var robots = new java.util.HashMap<String, RobotVacuum.Details>();
        var kettleEntities = new java.util.HashSet<String>();
        var kettleDeviceIds = new java.util.HashSet<String>();
        kettleDevices.forEach((id, kettle) -> {
            kettleDeviceIds.add(kettle.deviceId());
            kettle.entities().values().forEach(entity -> kettleEntities.add(entity.optString("entity_id")));
            if (roomRegistry.hidden().contains(id)) return;
            var water = kettle.entities().get(Kettle.Control.CURRENT_TEMPERATURE);
            // The kettle is read only when its card opens, so a failed or missing reading is not "unavailable".
            String reading = water.optString("state");
            if ("unavailable".equals(reading) || "unknown".equals(reading)) reading = KETTLE_NOT_READ;
            result.add(new Device(id, roomRegistry.deviceNames().getOrDefault(kettle.deviceId(), Kettle.attributes(water).optString("friendly_name", id)), reading, kettle, false));
        });
        var kettleSensors = new java.util.HashSet<String>();
        var entities = registryEntities;
        var entries = new java.util.HashMap<String, JSONObject>();
        for (int i = 0; i < entities.length(); i++) {
            var entry = entities.optJSONObject(i);
            if (entry == null) continue;
            String id = RoomRegistry.value(entry, "entity_id");
            entries.put(id, entry);
            if (kettleDeviceIds.contains(entry.optString("device_id"))) kettleSensors.add(id);
        }
        var ring = RingDevice.collect(entries, roomRegistry.deviceNames(), roomRegistry.hidden(), values);
        result.addAll(ring);
        var ringCardIds = ring.stream().map(Device::id).collect(java.util.stream.Collectors.toSet());
        Weather homeWeather = null;
        Weather forecastHome = null;
        Weather firstWeather = null;
        int weatherSources = 0;
        for (int i = 0; i < values.length(); i++) {
            JSONObject item = values.getJSONObject(i);
            String id = item.getString("entity_id");
            if (kettleEntities.contains(id) || robotOwners.containsKey(id) || roomRegistry.hidden().contains(id)
                    || ringCardIds.contains(id)) continue;
            String state = item.optString("state");
            var attributes = item.optJSONObject("attributes");
            var entry = entries.get(id);
            if (entry != null && "ring_intercom_camera".equals(entry.optString("platform"))) continue;
            String label = attributes == null ? id : attributes.optString("friendly_name", id);
            String deviceClass = attributes == null ? "" : RoomRegistry.value(attributes, "device_class");
            if (deviceClass.isBlank() && entry != null) {
                deviceClass = RoomRegistry.value(entry, "device_class");
                if (deviceClass.isBlank()) deviceClass = RoomRegistry.value(entry, "original_device_class");
            }
            String category = entry == null ? "" : RoomRegistry.value(entry, "entity_category");
            if (category.isBlank() && attributes != null) category = RoomRegistry.value(attributes, "entity_category");
            String originalName = entry == null ? "" : RoomRegistry.value(entry, "original_name");
            String translationKey = entry == null ? "" : RoomRegistry.value(entry, "translation_key");
            if (DashboardEntities.auxiliary(id, category, deviceClass, label, originalName, translationKey)) continue;
            if (isCamera(id)) {
                cameras.add(new Camera(id, attributes == null ? id : attributes.optString("friendly_name", id),
                        !"unavailable".equals(state) && !"unknown".equals(state)));
            }
            if (id.startsWith("sensor.") && attributes != null && ENVIRONMENT_CLASSES.contains(deviceClass)) {
                sensors.add(new Sensor(id, attributes.optString("friendly_name", id), item.optDouble("state"),
                        attributes.optString("unit_of_measurement"),
                        !"aqi".equals(deviceClass) && !kettleSensors.contains(id), deviceClass));
            }
            if (id.startsWith("weather.") && attributes != null
                    && !"unknown".equals(state) && !"unavailable".equals(state)) {
                double temperature = attributes.optDouble("temperature");
                String unit = attributes.optString("temperature_unit");
                if (Double.isFinite(temperature) && ("°C".equals(unit) || "°F".equals(unit))) {
                    Weather observation = new Weather(temperature, unit, state);
                    if (id.equals("weather.home")) homeWeather = observation;
                    if (id.equals("weather.forecast_home")) forecastHome = observation;
                    if (weatherSources++ == 0) firstWeather = observation;
                }
            }
            boolean mobile = id.startsWith("device_tracker.") && attributes != null
                    && "gps".equals(attributes.optString("source_type"));
            int dot = id.indexOf('.');
            if (dot <= 0 || (!mobile && !DASHBOARD_DOMAINS.contains(id.substring(0, dot)))) continue;
            if (id.startsWith("light.") || id.startsWith("switch.")) {
                String deviceName = entry == null ? "" : roomRegistry.deviceNames()
                        .getOrDefault(RoomRegistry.value(entry, "device_id"), "");
                String customName = entry == null ? "" : RoomRegistry.value(entry, "name");
                label = DashboardEntities.label(id, label, deviceName, customName);
            }
            if (RobotVacuum.supports(id)) {
                var details = RobotVacuum.details(id, values, robotOwners, entities);
                robots.put(id, details);
                state = RobotVacuum.activityState(item, details.settings().get("self_wash_base_status"));
                var assignment = roomRegistry.assignments().get(id);
                if (assignment != null && !assignment.label().isBlank()
                        && label.trim().replaceAll("\\s+", " ").equals(assignment.label() + " " + assignment.label())) {
                    label = assignment.label();
                }
            }
            observations.put(id, item);
            result.add(new Device(id, label, state, null, id.startsWith("switch.")
                    && "outlet".equals(deviceClass), deviceClass, null));
        }
        dashboardStates = Map.copyOf(observations);
        dashboardRobots = Map.copyOf(robots);
        result.sort(java.util.Comparator.comparing(Device::label, String.CASE_INSENSITIVE_ORDER).thenComparing(Device::id));
        sensors.sort(java.util.Comparator.comparing(Sensor::label, String.CASE_INSENSITIVE_ORDER));
        cameras.sort(java.util.Comparator.comparing(Camera::label, String.CASE_INSENSITIVE_ORDER));
        if (homeWeather == null) homeWeather = forecastHome;
        if (homeWeather == null && weatherSources == 1) homeWeather = firstWeather;
        return new HomeSnapshot(result, sensors, cameras, homeWeather);
    }

    static boolean isCamera(String entityId) {
        return entityId != null && entityId.matches("camera\\.[a-z0-9_]+");
    }

    static String cameraPath(String entityId) {
        if (!isCamera(entityId)) throw new IllegalArgumentException("Invalid camera entity");
        return "/?more-info-entity-id=" + entityId;
    }

    void unlock(String entityId) throws IOException, org.json.JSONException {
        if (!isLock(entityId)) throw new IllegalArgumentException("Invalid lock entity");
        request("/api/services/lock/unlock", new JSONObject().put("entity_id", entityId).toString());
    }

    void lock(String entityId) throws IOException, org.json.JSONException {
        if (!isLock(entityId)) throw new IllegalArgumentException("Invalid lock entity");
        request("/api/services/lock/lock", new JSONObject().put("entity_id", entityId).toString());
    }

    void mobileResponse(String action) throws Exception {
        if (!"https".equals(server.getScheme())) throw new IOException("HTTPS required");
        request("/api/events/mobile_app_notification_action",new JSONObject().put("action",action).toString());
    }

    void mobileReply(String text) throws Exception {
        if (!"https".equals(server.getScheme())) throw new IOException("HTTPS required");
        request("/api/events/mobile_app_notification_action",
                new JSONObject().put("action","REPLY").put("reply_text",text).toString());
    }

    /** A notification picture from this Home Assistant; {@code path} is checked by NoticeExtras. */
    byte[] notificationImage(String path) throws IOException {
        if (NoticeExtras.imagePath(path).isEmpty()) throw new IOException("Invalid image path");
        return requestBytes(path, null, 4 * 1024 * 1024, "GET");
    }

    String registerMobile(JSONObject registration) throws Exception {
        if (!"https".equals(server.getScheme())) throw new IOException("HTTPS required");
        var response = new JSONObject(request("/api/mobile_app/registrations", registration.toString(), 16384));
        String hook = response.getString("webhook_id");
        if (!hook.matches("[A-Za-z0-9_-]{16,256}")) throw new IOException("Invalid registration");
        return hook;
    }

    /** Sends one mobile_app webhook command. The ID is part of the path only, never logged. */
    JSONObject mobileWebhook(String hook, JSONObject command) throws Exception {
        if (!"https".equals(server.getScheme())) throw new IOException("HTTPS required");
        if (!hook.matches("[A-Za-z0-9_-]{16,256}")) throw new IOException("Invalid registration");
        String answer;
        try {
            answer = request("/api/webhook/" + hook, command.toString(), 65536).strip();
        } catch (HttpStatus status) {
            if (status.code == 410) throw new PhoneSensors.Gone();
            throw status;
        }
        return answer.startsWith("{") ? new JSONObject(answer) : new JSONObject();
    }

    record Person(String id, String name, String userId, java.util.List<String> trackers) {}

    /** People stored in Home Assistant (Settings, People). Editing them needs an administrator. */
    java.util.List<Person> people() throws IOException, org.json.JSONException {
        var result = registryRequest(new JSONObject().put("type", "person/list")).getJSONObject("result");
        var stored = result.optJSONArray("storage");
        var people = new java.util.ArrayList<Person>();
        for (int i = 0; stored != null && i < stored.length(); i++) {
            var item = stored.getJSONObject(i);
            var trackers = new java.util.ArrayList<String>();
            var list = item.optJSONArray("device_trackers");
            for (int j = 0; list != null && j < list.length(); j++) trackers.add(list.getString(j));
            people.add(new Person(item.getString("id"), item.optString("name", ""),
                    item.isNull("user_id") ? "" : item.optString("user_id", ""), trackers));
        }
        return people;
    }

    /** The device_tracker that Home Assistant made for this phone's mobile_app registration. */
    String phoneTracker(String deviceId) throws IOException, org.json.JSONException {
        var devices = registryList("config/device_registry/list");
        String owner = "";
        for (int i = 0; i < devices.length() && owner.isEmpty(); i++) {
            var device = devices.getJSONObject(i);
            var identifiers = device.optJSONArray("identifiers");
            for (int j = 0; identifiers != null && j < identifiers.length(); j++) {
                var pair = identifiers.optJSONArray(j);
                if (pair != null && "mobile_app".equals(pair.optString(0)) && deviceId.equals(pair.optString(1))) {
                    owner = device.getString("id");
                    break;
                }
            }
        }
        if (owner.isEmpty()) return "";
        var entities = registryList("config/entity_registry/list");
        for (int i = 0; i < entities.length(); i++) {
            var entity = entities.getJSONObject(i);
            String id = entity.optString("entity_id");
            if (owner.equals(entity.optString("device_id")) && id.startsWith("device_tracker.")) return id;
        }
        return "";
    }

    /** Makes {@code tracker} decide whether {@code person} is home, and removes it from anyone else. */
    void assignTracker(String personId, String tracker) throws IOException, org.json.JSONException {
        if (!tracker.matches("device_tracker\\.[a-z0-9_]+")) throw new IllegalArgumentException("Invalid tracker");
        for (var person : people()) {
            boolean target = person.id().equals(personId);
            var trackers = new java.util.ArrayList<>(person.trackers());
            boolean changed = target ? !trackers.contains(tracker) && trackers.add(tracker) : trackers.remove(tracker);
            if (!changed) continue;
            registryRequest(new JSONObject().put("type", "person/update").put("person_id", person.id())
                    .put("name", person.name()).put("device_trackers", new JSONArray(trackers)));
        }
    }

    JSONObject pushConfig() throws Exception {
        if (!"https".equals(server.getScheme())) throw new IOException("HTTPS required");
        return new JSONObject(request("/api/casa_ntfy",null,4096));
    }

    private JSONObject pushPost(JSONObject body) throws Exception {
        if (!"https".equals(server.getScheme())) throw new IOException("HTTPS required");
        return new JSONObject(request("/api/casa_ntfy/mobile",body.toString(),8192));
    }

    void pushToken(String device,String token) throws Exception {
        if (!pushPost(new JSONObject().put("device",device).put("token",token)).optBoolean("ok"))
            throw new IOException("Registration failed");
    }

    void bindBell(String device,String bell,String mode,String challenge) throws Exception {
        if (!pushPost(new JSONObject().put("device",device).put("bell",bell)
                .put("channel",mode).put("probe",challenge)).optBoolean("ok")) throw new IOException("No relay");
    }

    JSONObject pushMessage(String ref) throws Exception {
        return pushPost(new JSONObject().put("notice",ref));
    }

    okhttp3.WebSocket ringSocket(okhttp3.WebSocketListener listener) throws IOException {
        if (!"https".equals(server.getScheme())) throw new IOException("HTTPS required");
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid session");
        return RingSocket.connect(base().resolve("/api/websocket").toString(), token, listener);
    }

    RingLine ringLine(String source) throws Exception {
        if (!"https".equals(server.getScheme())) throw new IOException("HTTPS required");
        refreshRooms();
        return RingLine.resolve(source, registryEntities, roomRegistry.hidden(),
                new JSONArray(request("/api/states", null, 4 * 1024 * 1024)));
    }

    void openRingDoor(String source, String target) throws IOException, org.json.JSONException {
        refreshRegistryIfNeeded();
        String owner = "";
        JSONObject button = null;
        var entities = registryEntities;
        for (int i = 0; i < entities.length(); i++) {
            var entry = entities.optJSONObject(i);
            if (entry == null || !"ring".equals(entry.optString("platform"))) continue;
            if (source.equals(entry.optString("entity_id"))) owner = RoomRegistry.value(entry, "device_id");
            if (target.equals(entry.optString("entity_id"))) button = entry;
        }
        if (owner.isBlank() || !RingDevice.openButton(button)
                || !owner.equals(RoomRegistry.value(button, "device_id")) || roomRegistry.hidden().contains(target)) {
            throw new IOException("Ring opening control unavailable");
        }
        request("/api/services/button/press", new JSONObject().put("entity_id", target).toString());
    }

    static final class UnsupportedLatch extends IOException {}
    static final class LockOffline extends IOException {}

    static int lockFailure(Exception failure) {
        if (failure instanceof UnsupportedLatch) return R.string.lock_unsupported_latch;
        if (failure instanceof LockOffline) return R.string.lock_offline;
        if (failure instanceof HttpStatus http) return switch(http.code) {
            case 401,403 -> R.string.lock_permission;
            case 404 -> R.string.lock_missing;
            case 400,422 -> R.string.lock_rejected;
            default -> R.string.lock_verify;
        };
        return R.string.lock_verify;
    }

    void openLock(String entityId) throws IOException, org.json.JSONException {
        if (!isLock(entityId)) throw new IllegalArgumentException("Invalid lock entity");
        var details = lockDetails(entityId);
        if ("unavailable".equals(details.state()) || "unknown".equals(details.state())) throw new LockOffline();
        if (!details.canOpen()) throw new UnsupportedLatch();
        request("/api/services/lock/open", new JSONObject().put("entity_id", entityId).toString());
    }

    static boolean isAlarm(String entityId) {
        return entityId != null && entityId.matches("alarm_control_panel\\.[a-z0-9_]+");
    }

    /** Current state of an alarm panel. */
    JSONObject alarm(String id) throws IOException, org.json.JSONException {
        if (!isAlarm(id)) throw new IllegalArgumentException("Invalid alarm entity");
        var state = new JSONObject(request("/api/states/" + id, null));
        if (!id.equals(state.optString("entity_id"))) throw new IOException("Unexpected entity");
        return state;
    }

    /**
     * Arms the panel in {@code mode} (away, home, night, vacation, custom_bypass) or disarms it when
     * {@code mode} is null. {@code force} arms Alarmo with open sensors left out. Returns false when the
     * panel ignored the command (wrong code, open sensors): Home Assistant then reports no changed state.
     */
    boolean alarmCommand(String id, String mode, String code, boolean force) throws IOException, org.json.JSONException {
        if (!isAlarm(id)) throw new IllegalArgumentException("Invalid alarm entity");
        if (mode != null && !java.util.Set.of("away", "home", "night", "vacation", "custom_bypass").contains(mode))
            throw new IllegalArgumentException("Invalid alarm mode");
        var payload = new JSONObject().put("entity_id", id);
        if (code != null && !code.isEmpty()) payload.put("code", code);
        if (force && mode != null) {
            payload.put("mode", mode.equals("custom_bypass") ? "custom" : mode).put("force", true);
            return changed(id, request("/api/services/alarmo/arm", payload.toString()));
        }
        return changed(id, request("/api/services/alarm_control_panel/"
                + (mode == null ? "alarm_disarm" : "alarm_arm_" + mode), payload.toString()));
    }

    private static boolean changed(String id, String reply) {
        try {
            var states = new JSONArray(reply);
            for (int i = 0; i < states.length(); i++) {
                var state = states.optJSONObject(i);
                if (state != null && id.equals(state.optString("entity_id"))) return true;
            }
            return false;
        } catch (org.json.JSONException unexpected) {
            return true;
        }
    }

    /** Seconds left of Alarmo's exit or entry delay, 0 when none is running. */
    double alarmCountdown(String id) throws IOException, org.json.JSONException {
        if (!isAlarm(id)) throw new IllegalArgumentException("Invalid alarm entity");
        var reply = registryRequest(new JSONObject().put("type", "alarmo/countdown").put("entity_id", id));
        var result = reply.optJSONObject("result");
        return result == null ? 0 : Math.max(0, result.optDouble("remaining", 0));
    }

    /** One of Alarmo's lists (config, areas, sensors, users, automations, entities). */
    Object alarmo(String what) throws IOException, org.json.JSONException {
        if (!java.util.Set.of("config", "areas", "sensors", "users", "automations", "entities").contains(what))
            throw new IllegalArgumentException("Invalid Alarmo list");
        var reply = registryRequest(new JSONObject().put("type", "alarmo/" + what));
        if (!reply.optBoolean("success", true)) throw new IOException("Alarmo rejected the request");
        Object result = reply.opt("result");
        if (result == null || result == JSONObject.NULL) throw new IOException("Alarmo is not running");
        return result;
    }

    /** True when {@code id} is one of Alarmo's panels. */
    boolean alarmoEntity(String id) {
        try {
            var entities = (JSONArray) alarmo("entities");
            for (int i = 0; i < entities.length(); i++) {
                var entry = entities.optJSONObject(i);
                if (entry != null && id.equals(entry.optString("entity_id"))) return true;
            }
        } catch (IOException | org.json.JSONException | RuntimeException notAlarmo) {
            // Not loaded, or another alarm integration.
        }
        return false;
    }

    /** Friendly name of an entity from a recent copy of the states. Call off the main thread. */
    String friendlyName(String id) {
        try {
            var all = states(60_000);
            for (int i = 0; i < all.length(); i++) {
                var state = all.optJSONObject(i);
                if (state == null || !id.equals(state.optString("entity_id"))) continue;
                var attributes = state.optJSONObject("attributes");
                String name = attributes == null ? "" : attributes.optString("friendly_name", "");
                return name.isBlank() ? id : name;
            }
        } catch (IOException | org.json.JSONException unavailable) {
            // Fall back to the entity id.
        }
        return id;
    }

    /** True once Alarmo is loaded and answering. */
    boolean alarmoRunning() {
        try {
            alarmo("areas");
            return true;
        } catch (IOException | org.json.JSONException | RuntimeException unavailable) {
            return false;
        }
    }

    /** Saves one Alarmo setting (config, area, sensors, users, automations). Returns Alarmo's error text or null. */
    String saveAlarmo(String what, JSONObject body) throws IOException, org.json.JSONException {
        if (!java.util.Set.of("config", "area", "sensors", "users", "automations").contains(what))
            throw new IllegalArgumentException("Invalid Alarmo setting");
        var reply = new JSONObject(request("/api/alarmo/" + what, body.toString()));
        if (reply.optBoolean("success", false)) return null;
        String error = reply.optString("error", "");
        return error.isEmpty() ? "failed" : error;
    }

    /** Adds Alarmo through its config flow. Returns false when the server does not have it. */
    boolean addAlarmo() throws IOException, org.json.JSONException {
        JSONObject step;
        try {
            step = beginIntegration("alarmo");
        } catch (HttpStatus missing) {
            if (missing.code == 400 || missing.code == 404) return false;
            throw missing;
        }
        String type = step.optString("type");
        return "create_entry".equals(type) || "abort".equals(type);
    }

    /** True when Home Assistant offers {@code domain.service}. */
    boolean hasService(String domain, String service) throws IOException, org.json.JSONException {
        var all = new JSONArray(request("/api/services", null, 4 * 1024 * 1024));
        for (int i = 0; i < all.length(); i++) {
            var entry = all.optJSONObject(i);
            if (entry == null || !domain.equals(entry.optString("domain"))) continue;
            var services = entry.optJSONObject("services");
            return services != null && services.has(service);
        }
        return false;
    }

    /** Every state, fresh from the server. */
    JSONArray allStates() throws IOException, org.json.JSONException {
        return new JSONArray(request("/api/states", null, 4 * 1024 * 1024));
    }

    /**
     * How the alarm lists a sensor: its device's name, the entity's own name within that device, and whether it
     * is a setting, diagnostic or hidden entity that belongs to a device without being its main sensor.
     */
    record SensorLabel(String device, String own, boolean secondary) {}

    java.util.Map<String, SensorLabel> sensorLabels() throws IOException, org.json.JSONException {
        var entities = registryList("config/entity_registry/list");
        var devices = registryList("config/device_registry/list");
        var deviceNames = new java.util.HashMap<String, String>();
        for (int i = 0; i < devices.length(); i++) {
            var device = devices.optJSONObject(i);
            if (device == null) continue;
            String name = RoomRegistry.value(device, "name_by_user");
            if (name.isBlank()) name = RoomRegistry.value(device, "name");
            deviceNames.put(RoomRegistry.value(device, "id"), name);
        }
        var labels = new java.util.HashMap<String, SensorLabel>();
        for (int i = 0; i < entities.length(); i++) {
            var entity = entities.optJSONObject(i);
            if (entity == null) continue;
            String own = RoomRegistry.value(entity, "name");
            if (own.isBlank()) own = RoomRegistry.value(entity, "original_name");
            boolean secondary = !entity.isNull("entity_category") || !entity.isNull("hidden_by")
                    || !entity.isNull("disabled_by");
            labels.put(RoomRegistry.value(entity, "entity_id"), new SensorLabel(
                    deviceNames.getOrDefault(RoomRegistry.value(entity, "device_id"), ""), own, secondary));
        }
        return labels;
    }

    static boolean isLock(String entityId) {
        return entityId != null && entityId.matches("lock\\.[a-z0-9_]+");
    }

    static boolean isAutomation(String entityId) {
        return entityId != null && entityId.matches("automation\\.[a-z0-9_]+");
    }

    void triggerAutomation(String entityId) throws IOException, org.json.JSONException {
        if (!isAutomation(entityId)) throw new IllegalArgumentException("Invalid automation entity");
        var state = new JSONObject(request("/api/states/" + entityId, null));
        if (!"on".equals(state.optString("state"))) throw new IOException("Automation disabled");
        request("/api/services/automation/trigger",
                new JSONObject().put("entity_id", entityId).put("skip_condition", false).toString());
    }

    okhttp3.WebSocket watchTv(java.util.function.Consumer<JSONObject> listener,Runnable ready,Runnable lost) throws Exception {
        if (!"https".equals(server.getScheme()) && !TvRuntime.local(server.toString())) throw new IOException();
        String token=credential.access();
        if (!validToken(token)) throw new IOException();
        return HomeSocket.watchEvents(base().resolve("/api/websocket").toString(),token,ready,lost,listener);
    }
    static boolean isTvRingEvent(String id,String type,JSONObject row) {
        return row!=null && id.startsWith("event.") && id.equals(row.optString("entity_id"))
                && "ring".equals(row.optString("platform"))
                && ("doorbell".equals(type)||"ding".equals(row.optString("translation_key")));
    }
    int tvAlert(JSONObject event,java.util.Set<String> hidden) {
        var data=event==null?null:event.optJSONObject("data");
        if(data==null)return 0;
        String id=data.optString("entity_id");
        if(hidden.contains(id)||roomRegistry.hidden().contains(id))return 0;
        var old=data.optJSONObject("old_state");
        var next=data.optJSONObject("new_state");
        if(old==null||next==null||old.optString("state").equals(next.optString("state")))return 0;
        var attr=next.optJSONObject("attributes");
        if(attr==null)return 0;
        String type=attr.optString("device_class");
        if(id.startsWith("binary_sensor.") && "on".equals(next.optString("state"))) {
            if("smoke".equals(type))return R.string.tv_smoke;
            if("battery".equals(type))return R.string.tv_battery;
        }
        if("battery".equals(type)&&"%".equals(attr.optString("unit_of_measurement"))
                && old.optDouble("state")>20 && next.optDouble("state")>=0 && next.optDouble("state")<=20)return R.string.tv_battery;
        if(id.startsWith("event.") && !"unavailable".equals(next.optString("state")) && !"unknown".equals(next.optString("state"))){
            for(int i=0;i<registryEntities.length();i++){
                var row=registryEntities.optJSONObject(i);
                if(isTvRingEvent(id,type,row))return R.string.tv_ring;
            }
        }
        return 0;
    }

    /** Subscribes to every entity and to registry changes; see {@link HomeSocket#watchEntities}. */
    okhttp3.WebSocket watchLive(java.util.function.BooleanSupplier visible, HomeSocket.LiveListener listener)
            throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        if (!visible.getAsBoolean()) return null;
        var live = ownStates.live;
        return HomeSocket.watchEntities(base().resolve("/api/websocket").toString(), token, live,
                new HomeSocket.LiveListener() {
                    @Override public void ready() { listener.ready(); }
                    @Override public void changed(java.util.Set<String> entities) { listener.changed(entities); }
                    @Override public void registryChanged() {
                        registryChanged = true;
                        listener.registryChanged();
                    }
                    @Override public void disconnected() { listener.disconnected(); }
                });
    }

    boolean live() {
        return ownStates.live.ready();
    }

    okhttp3.WebSocket watchLights(java.util.function.BooleanSupplier visible, Runnable ready, Runnable changed, Runnable disconnected) throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        if (!visible.getAsBoolean()) return null;
        return HomeSocket.watchLights(base().resolve("/api/websocket").toString(), token, ready, changed, disconnected);
    }

    JSONObject appliance(String id, Appliance.Action action) throws IOException, org.json.JSONException {
        if (!id.matches("[a-z_]+\\.[a-z0-9_]+")) throw new IOException("Invalid entity");
        String path = "/api/states/" + id;
        var state = new JSONObject(request(path,null));
        if (!id.equals(state.optString("entity_id"))) throw new IOException("Unexpected entity");
        if (action == null) return state;
        var payload = new JSONObject().put("entity_id",id);
        if (action.value() != null) {
            var range = ApplianceRange.from(state);
            if (range == null || !range.accepts(action)) throw new IOException("Unsupported range");
            payload.put(action.key(),action.value());
        } else if (!Appliance.actions(id,state).contains(action)) throw new IOException("Unavailable action");
        request("/api/services/" + Appliance.domain(id) + "/" + action.service(),payload.toString());
        return new JSONObject(request(path,null));
    }

    /** Picks one of the sources the player itself lists. */
    JSONObject mediaSource(String id, String source) throws IOException, org.json.JSONException {
        if (!id.matches("media_player\\.[a-z0-9_]+")) throw new IOException("Invalid entity");
        var state = new JSONObject(request("/api/states/" + id, null));
        var sources = state.optJSONObject("attributes") == null ? null : state.getJSONObject("attributes").optJSONArray("source_list");
        boolean listed = false;
        for (int i = 0; sources != null && i < sources.length(); i++) listed |= source.equals(sources.optString(i));
        if (!listed) throw new IOException("Unknown source");
        request("/api/services/media_player/select_source",
                new JSONObject().put("entity_id", id).put("source", source).toString());
        return new JSONObject(request("/api/states/" + id, null));
    }

    /** Cover art from this Home Assistant (entity_picture is a local proxy path). */
    byte[] mediaArtwork(String path) throws IOException {
        if (path == null || !path.startsWith("/api/media_player_proxy/") || path.contains("..")) throw new IOException("No artwork");
        return requestBytes(path, null, 4 * 1024 * 1024, "GET");
    }

    JSONObject powerDevice(String id) throws IOException, org.json.JSONException {
        if (!PowerCard.supports(id)) throw new IllegalArgumentException("Invalid power entity");
        return new JSONObject(request("/api/states/" + id, null));
    }

    /** The model Home Assistant's device registry records for an entity, or "" when it is not known yet. */
    String deviceModel(String entityId) {
        return deviceModel(registryEntities, registryDevices, entityId);
    }

    static String deviceModel(JSONArray entities, JSONArray devices, String entityId) {
        String deviceId = "";
        for (int i = 0; i < entities.length(); i++) {
            var entity = entities.optJSONObject(i);
            if (entity != null && entityId.equals(entity.optString("entity_id"))) {
                deviceId = entity.optString("device_id", "");
                break;
            }
        }
        if (deviceId.isEmpty() || "null".equals(deviceId)) return "";
        for (int i = 0; i < devices.length(); i++) {
            var device = devices.optJSONObject(i);
            if (device != null && deviceId.equals(device.optString("id"))) {
                String model = device.isNull("model") ? "" : device.optString("model", "");
                String modelId = device.isNull("model_id") ? "" : device.optString("model_id", "");
                return (model + " " + modelId).trim();
            }
        }
        return "";
    }

    JSONObject changePowerDevice(String id, PowerCard.Setting setting, Object value) throws Exception {
        var current = powerDevice(id);
        if (!PowerCard.available(current) || !setting.accepts(current, id.startsWith("light."), value)) {
            throw new IllegalArgumentException("Invalid or unavailable device setting");
        }
        var body = new JSONObject().put("entity_id", id);
        String action = "turn_on";
        if (setting == PowerCard.Setting.POWER) {
            if (Boolean.FALSE.equals(value)) action = "turn_off";
        } else {
            body.put(setting.key, value);
        }
        request("/api/services/" + id.substring(0, id.indexOf('.')) + "/" + action, body.toString());
        return powerDevice(id);
    }

    String toggle(String id) throws Exception {
        if (readOnly(id)) throw new IllegalArgumentException("Esta entidad es de solo lectura.");
        String current = state(id);
        if (!current.equals("on") && !current.equals("off")) {
            throw new IOException("La entidad no está disponible para control.");
        }
        String domain = id.substring(0, id.indexOf('.'));
        request("/api/services/" + domain + (current.equals("on") ? "/turn_off" : "/turn_on"),
                new JSONObject().put("entity_id", id).toString());
        return state(id);
    }

    /**
     * One tap from outside the app (widget, quick settings tile, Android controls, icon shortcut).
     * Locks, alarms and anything not listed open Hogar instead: they need the in-app confirmation.
     */
    static String quickService(String entityId) {
        if (entityId == null || !entityId.matches("[a-z0-9_]+\\.[a-z0-9_]+")) return "";
        return switch (entityId.substring(0, entityId.indexOf('.'))) {
            case "light", "switch", "fan", "input_boolean", "cover", "humidifier", "siren" -> "toggle";
            case "scene", "script" -> "turn_on";
            case "automation" -> "trigger";
            case "button", "input_button" -> "press";
            default -> "";
        };
    }

    void quickAction(String entityId) throws IOException, org.json.JSONException {
        String service = quickService(entityId);
        if (service.isEmpty()) throw new IllegalArgumentException("Not a quick action");
        String domain = entityId.substring(0, entityId.indexOf('.'));
        request("/api/services/" + domain + "/" + service, new JSONObject().put("entity_id", entityId).toString());
    }

    /** Sets a light's brightness from 0 to 100; 0 turns it off. */
    void lightBrightness(String entityId, int percent) throws IOException, org.json.JSONException {
        if (!entityId.matches("light\\.[a-z0-9_]+")) throw new IllegalArgumentException("Not a light");
        int value = Math.max(0, Math.min(100, percent));
        if (value == 0) request("/api/services/light/turn_off", new JSONObject().put("entity_id", entityId).toString());
        else request("/api/services/light/turn_on", new JSONObject().put("entity_id", entityId)
                .put("brightness_pct", value).toString());
    }

    /** Live MJPEG from Home Assistant. The caller closes the connection to stop it. */
    HttpURLConnection cameraStream(String entityId) throws IOException {
        if (!isCamera(entityId)) throw new IllegalArgumentException("Invalid camera entity");
        var connection = (HttpURLConnection) base().resolve("/api/camera_proxy_stream/" + entityId).toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        RemoteAccess.apply(connection);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(20000);
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        int status = connection.getResponseCode();
        if (status < 200 || status >= 300) {
            connection.disconnect();
            throw new HttpStatus(status);
        }
        return connection;
    }

    byte[] cameraSnapshot(String entityId) throws IOException {
        if (!isCamera(entityId)) throw new IllegalArgumentException("Invalid camera entity");
        return requestBytes("/api/camera_proxy/" + entityId, null, 6 * 1024 * 1024, "GET");
    }

    record HistoryPoint(long time, String state) {}

    /** State changes of one entity since {@code since}, oldest first. */
    java.util.List<HistoryPoint> history(String entityId, java.time.Instant since) throws IOException, org.json.JSONException {
        if (!entityId.matches("[a-z0-9_]+\\.[a-z0-9_]+")) throw new IllegalArgumentException("Invalid entity");
        String path = "/api/history/period/" + since.toString() + "?filter_entity_id=" + entityId
                + "&minimal_response&no_attributes&significant_changes_only";
        return parseHistory(new JSONArray(request(path, null, 8 * 1024 * 1024)));
    }

    static java.util.List<HistoryPoint> parseHistory(JSONArray answer) {
        var points = new java.util.ArrayList<HistoryPoint>();
        var series = answer.optJSONArray(0);
        for (int i = 0; series != null && i < series.length(); i++) {
            var item = series.optJSONObject(i);
            if (item == null) continue;
            String when = item.optString("last_changed", item.optString("last_updated", ""));
            try {
                points.add(new HistoryPoint(java.time.OffsetDateTime.parse(when).toInstant().toEpochMilli(),
                        item.optString("state", "")));
            } catch (java.time.format.DateTimeParseException skipped) {
                // A point without a time cannot be drawn.
            }
        }
        return points;
    }

    record AutomationEntity(String id, String label, String state, String configId, boolean canOpen) {}

    java.util.List<AutomationEntity> automationCatalog() throws IOException, org.json.JSONException {
        return automationCatalog(0);
    }

    /** Use a positive {@code maxAgeMs} only where a catalog a few seconds old is fine. */
    java.util.List<AutomationEntity> automationCatalog(long maxAgeMs) throws IOException, org.json.JSONException {
        if (registryEntities.length() == 0) refreshRegistryIfNeeded();
        var values = states(maxAgeMs);
        var entries = new java.util.ArrayList<AutomationEntity>();
        for (int i = 0; i < values.length(); i++) {
            JSONObject value = values.getJSONObject(i);
            String id = value.optString("entity_id");
            if (!id.matches("[a-z0-9_]+\\.[a-z0-9_]+")) continue;
            JSONObject attributes = value.getJSONObject("attributes");
            entries.add(new AutomationEntity(id, attributes.optString("friendly_name", id),
                    value.optString("state"), attributes.isNull("id") ? "" : attributes.optString("id"),
                    isLock(id) && hasOpenFeature(attributes)));
        }
        entries.sort(java.util.Comparator.comparing(AutomationEntity::label, String.CASE_INSENSITIVE_ORDER));
        return entries;
    }

    static JSONObject confirmedProximityData(String id) throws org.json.JSONException {
        if (!isLock(id)) throw new IllegalArgumentException("Invalid lock");
        return new JSONObject().put("entity_id", id).put("arrival_zone", "zone.home")
                .put("walking_detected", true).put("ble_nearby", true).put("biometric_confirmed", true);
    }

    void confirmAutomationProximity(android.content.Context context, DoorProximity.Presence presence,
                                    java.util.function.BooleanSupplier foreground) throws IOException, org.json.JSONException {
        if (!"https".equalsIgnoreCase(server.getScheme())) throw new IOException("HTTPS required");
        var lock = presence.binding();
        long now = android.os.SystemClock.elapsedRealtime();
        boolean walked = DoorArrival.walked(context, now);
        boolean inside = DoorArrival.inside(context);
        boolean near = DoorProximity.Presence.recent(presence.reading(), now);
        if (!walked || !inside || !near || !presence.valid(context)) throw new IOException("Expired presence");
        var data = new JSONObject().put("entity_id", lock.id()).put("arrival_zone", "zone.home")
                .put("walking_detected", walked).put("ble_nearby", near).put("biometric_confirmed", true);
        requestBytes("/api/events/" + DoorProximity.AUTOMATION_EVENT, data.toString(), 16384, "POST",
                () -> foreground.getAsBoolean() && presence.valid(context)
                        && DoorProximity.usesAutomation(context, lock));
    }

    LeavingHome.Notice leaveHomeZone(String requestId) throws IOException, org.json.JSONException {
        return askZoneNotice(requestId, zoneTransitionData("leave"));
    }

    /** Says which objects stayed at home. The notice comes back only if «Al salir de casa» asks about them. */
    LeavingHome.Notice forgetLocators(String requestId, java.util.List<Locators.Left> items)
            throws IOException, org.json.JSONException {
        var objects = new JSONArray();
        for (var item : items) objects.put(new JSONObject().put("key", item.key()).put("name", item.name()));
        return askZoneNotice(requestId, zoneTransitionData(LeavingHome.FORGOTTEN).put("locators", objects));
    }

    /** For the automations about one object. */
    void locatorLeft(Locators.Left item) throws IOException, org.json.JSONException {
        request("/api/events/" + Locators.EVENT, new JSONObject().put("key", item.key()).put("name", item.name())
                .put("state", "left").put("at_home", item.atHome()).toString(), 16384);
    }

    private LeavingHome.Notice askZoneNotice(String requestId, JSONObject transition)
            throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        String data = transition.put("request_id", requestId).toString();
        var attempted = new java.util.concurrent.atomic.AtomicBoolean();
        try {
            return HomeSocket.zoneNotice(base().resolve("/api/websocket").toString(), token, requestId, () -> {
                attempted.set(true);
                request("/api/events/" + HOME_ZONE_EVENT, data, 16384);
            });
        } catch (IOException unavailable) {
            if (Thread.currentThread().isInterrupted()) throw unavailable;
            // Zone automations still receive the event if the session cannot listen for an answer.
            if (!attempted.get()) request("/api/events/" + HOME_ZONE_EVENT, data, 16384);
            return LeavingHome.Notice.NONE;
        }
    }

    void enterHomeZone(String requestId) throws IOException, org.json.JSONException {
        request("/api/events/" + HOME_ZONE_EVENT, zoneTransitionData("enter").put("request_id", requestId).toString(), 16384);
    }

    static final String HOME_ZONE_EVENT = "hogar_zona_casa";

    static JSONObject zoneTransitionData(String transition) throws org.json.JSONException {
        return new JSONObject().put("zone", "zone.home").put("transition", transition);
    }

    void confirmZoneNotice(String requestId) throws IOException, org.json.JSONException {
        var data = new JSONObject().put("request_id", requestId).put("action", "apagar_luces");
        request("/api/events/hogar_accion_aviso", data.toString(), 16384);
    }

    void scanAutomationTag(String tagId) throws IOException, org.json.JSONException {
        var data = new JSONObject().put("tag_id", tagId).put("device_id", JSONObject.NULL);
        request("/api/events/tag_scanned", data.toString(), 16384);
    }

    JSONObject automationTriggers() throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        return HomeSocket.firstEvent(base().resolve("/api/websocket").toString(), token,
                new JSONObject().put("type", "trigger_platforms/subscribe"));
    }

    /**
     * Entities worth offering in automation pickers: drops settings, diagnostics and hidden entities,
     * which belong to a device without being it, unless {@code keep} names them.
     */
    java.util.List<AutomationEntity> primaryEntities(java.util.List<AutomationEntity> catalog,
                                                     java.util.Set<String> keep) {
        var registry = registryEntities;
        var hidden = new java.util.HashSet<>(roomRegistry.hidden());
        for (int i = 0; i < registry.length(); i++) {
            var entity = registry.optJSONObject(i);
            if (entity != null && (!entity.isNull("entity_category") || !entity.isNull("hidden_by"))) {
                hidden.add(RoomRegistry.value(entity, "entity_id"));
            }
        }
        var result = new java.util.ArrayList<AutomationEntity>();
        for (var entry : catalog) if (!hidden.contains(entry.id()) || keep.contains(entry.id())) result.add(entry);
        return result;
    }

    /** Where an entity lives, for pickers that show device and room names instead of entity ids. */
    record Place(String device, String deviceName, String area, String areaName) {}

    record Directory(java.util.Map<String, Place> places, java.util.Map<String, JSONObject> attributes,
                     java.util.Map<String, String> areaNames, java.util.Set<String> secondary) {
        /** Settings, diagnostics and hidden entities: they belong to a device but are not the device. */
        boolean secondary(String entity) {
            return secondary.contains(entity);
        }

        Place place(String entity) {
            var found = places.get(entity);
            return found == null ? new Place("", "", "", "") : found;
        }

        JSONObject attributesOf(String entity) {
            var found = attributes.get(entity);
            return found == null ? new JSONObject() : found;
        }
    }

    Directory automationDirectory() throws IOException, org.json.JSONException {
        var entities = registryList("config/entity_registry/list");
        var devices = registryList("config/device_registry/list");
        var areas = registryList("config/area_registry/list");
        var areaNames = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < areas.length(); i++) {
            var area = areas.optJSONObject(i);
            if (area != null) areaNames.put(RoomRegistry.value(area, "area_id"), RoomRegistry.value(area, "name"));
        }
        var deviceInfo = new java.util.HashMap<String, String[]>();
        for (int i = 0; i < devices.length(); i++) {
            var device = devices.optJSONObject(i);
            if (device == null) continue;
            String name = RoomRegistry.value(device, "name_by_user");
            if (name.isBlank()) name = RoomRegistry.value(device, "name");
            deviceInfo.put(RoomRegistry.value(device, "id"), new String[]{name, RoomRegistry.value(device, "area_id")});
        }
        var places = new java.util.HashMap<String, Place>();
        var secondary = new java.util.HashSet<String>();
        for (int i = 0; i < entities.length(); i++) {
            var entity = entities.optJSONObject(i);
            if (entity == null || !entity.isNull("disabled_by")) continue;
            String id = RoomRegistry.value(entity, "entity_id");
            if (!entity.isNull("entity_category") || !entity.isNull("hidden_by")) secondary.add(id);
            String device = RoomRegistry.value(entity, "device_id");
            var info = deviceInfo.getOrDefault(device, new String[]{"", ""});
            String area = RoomRegistry.value(entity, "area_id");
            if (area.isBlank()) area = info[1];
            places.put(id, new Place(device, info[0], area, areaNames.getOrDefault(area, "")));
        }
        var values = states(5_000);
        var attributes = new java.util.HashMap<String, JSONObject>();
        for (int i = 0; i < values.length(); i++) {
            var value = values.optJSONObject(i);
            var data = value == null ? null : value.optJSONObject("attributes");
            if (data != null) attributes.put(value.optString("entity_id"), data);
        }
        return new Directory(java.util.Map.copyOf(places), java.util.Map.copyOf(attributes),
                java.util.Collections.unmodifiableMap(areaNames), java.util.Set.copyOf(secondary));
    }

    /** Home Assistant's own names for triggers and their options, in the app's language. */
    JSONObject triggerTranslations(String language) throws IOException, org.json.JSONException {
        var merged = new JSONObject();
        for (String category : java.util.List.of("triggers", "selector", "title")) {
            var result = registryRequest(new JSONObject().put("type", "frontend/get_translations")
                    .put("language", language).put("category", category)).optJSONObject("result");
            var resources = result == null ? null : result.optJSONObject("resources");
            if (resources == null) continue;
            var keys = resources.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                merged.put(key, resources.opt(key));
            }
        }
        return merged;
    }

    JSONArray deviceTriggers(String deviceId) throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        return HomeSocket.request(base().resolve("/api/websocket").toString(), token,
                new JSONObject().put("type", "device_automation/trigger/list").put("device_id", deviceId))
                .getJSONArray("result");
    }

    JSONObject deviceTriggerFields(JSONObject trigger) throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        return HomeSocket.request(base().resolve("/api/websocket").toString(), token,
                new JSONObject().put("type", "device_automation/trigger/capabilities").put("trigger", trigger))
                .getJSONObject("result");
    }

    JSONObject robotScheduleConfig(String robot) throws IOException, org.json.JSONException {
        try {
            return automationConfig(RobotSchedule.id(robot));
        } catch (HttpStatus failure) {
            if (failure.code == 404) return null;
            throw failure;
        }
    }

    byte[] robotMap(JSONObject camera, RobotCleaningHistory.Run run) throws IOException, org.json.JSONException {
        String entity = camera == null ? "" : camera.optString("entity_id");
        if (!isCamera(entity)) throw new IOException("Vacuum map unavailable");
        var freshCamera = new JSONObject(request("/api/states/" + entity, null, 1024 * 1024));
        if (!Kettle.available(freshCamera)) throw new IOException("Vacuum map unavailable");
        if (run == null) return requestBytes("/api/camera_proxy/" + entity, null, 6 * 1024 * 1024, "GET");
        // The history list can change while the dialog is open. Resolve the index again by timestamp.
        int index = 0;
        for (var listed : RobotCleaningHistory.read(freshCamera, null)) {
            if (listed.timestamp() == run.timestamp()) index = listed.mapIndex();
        }
        String token = Kettle.attributes(freshCamera).optString("access_token");
        if (index == 0 || token.isBlank()) throw new IOException("Vacuum history map unavailable");
        return requestBytes("/api/camera_history_map_proxy/" + entity + "?index=" + index
                + "&token=" + android.net.Uri.encode(token), null, 6 * 1024 * 1024, "GET");
    }

    record RobotZoneMap(byte[] image, RobotZones.Snapshot zones) {}

    /** Current map image and restricted areas. The image is fetched first: Dreame computes the
     *  calibration points only after it renders the map. */
    RobotZoneMap robotZones(JSONObject camera) throws IOException, org.json.JSONException {
        String entity = camera == null ? "" : camera.optString("entity_id");
        if (!isCamera(entity)) throw new IOException("Vacuum map unavailable");
        byte[] image = requestBytes("/api/camera_proxy/" + entity, null, 6 * 1024 * 1024, "GET");
        var state = new JSONObject(request("/api/states/" + entity, null, 1024 * 1024));
        if (!Kettle.available(state)) throw new IOException("Vacuum map unavailable");
        return new RobotZoneMap(image, RobotZones.read(Kettle.attributes(state)));
    }

    void saveRobotZones(String vacuum, List<RobotZones.Wall> walls, List<RobotZones.Box> boxes,
                        List<RobotZones.Rect> zones, List<RobotZones.Rect> noMops)
            throws IOException, org.json.JSONException {
        if (vacuum == null || !vacuum.matches("vacuum\\.[a-z0-9_]+")) throw new IOException("Invalid vacuum entity");
        request("/api/services/dreame_vacuum/vacuum_set_restricted_zone",
                RobotZones.serviceData(vacuum, walls, boxes, zones, noMops).toString());
    }

    JSONObject automationConfig(String id) throws IOException, org.json.JSONException {
        return new JSONObject(request(automationPath(id), null, 1024 * 1024));
    }

    void saveAutomation(String id, JSONObject config) throws IOException, org.json.JSONException {
        var result = new JSONObject(request(automationPath(id), config.toString(), 65536));
        if (!"ok".equals(result.optString("result"))) throw new IOException("Automation was not saved");
    }

    void setAutomationEnabled(String id, boolean enabled) throws IOException, org.json.JSONException {
        if (!isAutomation(id)) throw new IllegalArgumentException("Invalid automation entity");
        request("/api/services/automation/" + (enabled ? "turn_on" : "turn_off"),
                new JSONObject().put("entity_id", id).toString());
    }

    private static String automationPath(String id) {
        if (!id.matches("[A-Za-z0-9_-]+")) throw new IllegalArgumentException("Invalid automation ID");
        return "/api/config/automation/config/" + id;
    }

    record User(String id, String name, boolean admin) {}

    /** The signed-in Home Assistant user. */
    User currentUser() throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        var user = HomeSocket.request(base().resolve("/api/websocket").toString(), token,
                new JSONObject().put("type", "auth/current_user")).optJSONObject("result");
        if (user == null) throw new IOException("No user");
        return new User(user.optString("id", ""), user.optString("name", ""), user.optBoolean("is_admin", false));
    }

    /** True when the signed-in Home Assistant user is an administrator. */
    boolean isAdministrator() throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        var reply = HomeSocket.request(base().resolve("/api/websocket").toString(), token,
                new JSONObject().put("type", "auth/current_user"));
        var user = reply.optJSONObject("result");
        return user != null && user.optBoolean("is_admin", false);
    }

    /** False while Home Assistant is still starting (or stopping) and integrations are loading. */
    boolean coreRunning() {
        try {
            return "RUNNING".equals(new JSONObject(request("/api/config", null)).optString("state", "RUNNING"));
        } catch (IOException | org.json.JSONException failed) {
            return false;
        }
    }

    /**
     * While Home Assistant starts, its integrations add their entities one by one. Keeps the cards
     * of the previous snapshot that are not back yet, shown as unavailable, instead of dropping them.
     */
    static HomeSnapshot keepMissing(HomeSnapshot fresh, HomeSnapshot previous) {
        if (previous == null) return fresh;
        var ids = new java.util.HashSet<String>();
        fresh.devices().forEach(device -> ids.add(device.id()));
        var devices = new java.util.ArrayList<>(fresh.devices());
        for (var device : previous.devices()) {
            if (ids.add(device.id())) devices.add(unavailable(device));
        }
        var cameraIds = new java.util.HashSet<String>();
        fresh.cameras().forEach(camera -> cameraIds.add(camera.id()));
        var cameras = new java.util.ArrayList<>(fresh.cameras());
        for (var camera : previous.cameras()) {
            if (cameraIds.add(camera.id())) cameras.add(new Camera(camera.id(), camera.label(), false));
        }
        return new HomeSnapshot(java.util.List.copyOf(devices), fresh.sensors(), java.util.List.copyOf(cameras),
                fresh.weather());
    }

    static HomeSnapshot visibleSnapshot(HomeSnapshot fresh, HomeSnapshot previous, boolean complete,
                                        java.util.Set<String> hidden) {
        if (fresh==null || complete && hidden.isEmpty()) return fresh;
        // States alone cannot distinguish actual devices from hidden and auxiliary entities.
        var known = new java.util.HashSet<String>();
        if (!complete && previous!=null) {
            previous.devices().forEach(d -> known.add(d.id()));
            previous.sensors().forEach(d -> known.add(d.id()));
            previous.cameras().forEach(d -> known.add(d.id()));
        }
        java.util.function.Predicate<String> visible=id -> !hidden.contains(id) && (complete || known.contains(id));
        return new HomeSnapshot(fresh.devices().stream().filter(d -> visible.test(d.id())).collect(java.util.stream.Collectors.toList()),
                fresh.sensors().stream().filter(d -> visible.test(d.id())).collect(java.util.stream.Collectors.toList()),
                fresh.cameras().stream().filter(d -> visible.test(d.id())).collect(java.util.stream.Collectors.toList()), fresh.weather());
    }

    static boolean missesCards(HomeSnapshot fresh, HomeSnapshot previous) {
        if (previous == null) return false;
        var ids = new java.util.HashSet<String>();
        fresh.devices().forEach(device -> ids.add(device.id()));
        fresh.cameras().forEach(camera -> ids.add(camera.id()));
        return previous.devices().stream().anyMatch(device -> !ids.contains(device.id()))
                || previous.cameras().stream().anyMatch(camera -> !ids.contains(camera.id()));
    }

    /** Every card of a snapshot shown as unavailable, for while the server cannot be reached. */
    static HomeSnapshot allUnavailable(HomeSnapshot snapshot) {
        return new HomeSnapshot(snapshot.devices().stream().map(HomeAssistant::unavailable)
                .collect(java.util.stream.Collectors.toList()), snapshot.sensors(),
                snapshot.cameras().stream().map(camera -> new Camera(camera.id(), camera.label(), false))
                        .collect(java.util.stream.Collectors.toList()), snapshot.weather());
    }

    static final String KETTLE_NOT_READ = "not_read";

    private static Device unavailable(Device device) {
        return device.unavailable() ? device : new Device(device.id(), device.label(), "unavailable",
                device.kettle(), device.outlet(), device.deviceClass(), device.ring());
    }

    /** The running Home Assistant version, for example 2026.12.3. */
    String coreVersion() throws IOException, org.json.JSONException {
        return new JSONObject(request("/api/config", null)).optString("version", "");
    }

    /** Every update entity, fresh from the server. */
    JSONArray updateStates() throws IOException, org.json.JSONException {
        var all = new JSONArray(request("/api/states", null, 4 * 1024 * 1024));
        var updates = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            var state = all.optJSONObject(i);
            if (state != null && state.optString("entity_id").startsWith("update.")) updates.put(state);
        }
        return updates;
    }

    /** Open repair issues; used to tell whether an installed update asks for a restart. */
    JSONArray repairIssues() throws IOException, org.json.JSONException {
        String token = credential.access();
        if (!validToken(token)) throw new IOException("Invalid access token");
        var result = HomeSocket.request(base().resolve("/api/websocket").toString(), token,
                new JSONObject().put("type", "repairs/list_issues")).optJSONObject("result");
        return result == null ? new JSONArray() : result.optJSONArray("issues") == null
                ? new JSONArray() : result.getJSONArray("issues");
    }

    /**
     * Starts installing an update. Home Assistant keeps installing after the HTTP request gives up
     * waiting, so a read timeout means "started"; progress is read from the entity afterwards.
     */
    void installUpdate(String entityId) throws IOException, org.json.JSONException {
        if (!entityId.matches("update\\.[a-z0-9_]+")) throw new IllegalArgumentException("Invalid update entity");
        try {
            request("/api/services/update/install", new JSONObject().put("entity_id", entityId).toString());
        } catch (java.net.SocketTimeoutException stillInstalling) {
            // The install continues on the server.
        }
    }

    /** Asks Home Assistant to restart. The connection may drop while it shuts down. */
    void restartCore() throws IOException {
        try {
            request("/api/services/homeassistant/restart", "{}");
        } catch (HttpStatus refused) {
            throw refused;
        } catch (IOException stopping) {
            // Home Assistant closes connections as it stops; Casa Server starts it again.
        }
    }

    private String request(String path, String body) throws IOException {
        return request(path, body, 65536);
    }

    private String request(String path, String body, int maxBytes) throws IOException {
        return request(path, body, maxBytes, body == null ? "GET" : "POST");
    }

    private String request(String path, String body, int maxBytes, String method) throws IOException {
        return new String(requestBytes(path, body, maxBytes, method), StandardCharsets.UTF_8);
    }

    static boolean retryNotice(Exception error) {
        if (error instanceof HttpStatus http) return http.code==408 || http.code==429 || http.code>=500;
        return error instanceof IOException;
    }

    static final class HttpStatus extends IOException {
        final int code;

        HttpStatus(int code) {
            super("Home Assistant respondió HTTP " + code + ".");
            this.code = code;
        }
    }

    private byte[] requestBytes(String path, String body, int maxBytes, String method) throws IOException {
        return requestBytes(path, body, maxBytes, method, null);
    }

    private byte[] requestBytes(String path, String body, int maxBytes, String method,
                                java.util.function.BooleanSupplier valid) throws IOException {
        return requestBytes(path, body, maxBytes, method, valid, 0);
    }

    private byte[] requestBytes(String path, String body, int maxBytes, String method,
                                java.util.function.BooleanSupplier valid, int readTimeout) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) base().resolve(path).toURL().openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            RemoteAccess.apply(connection);
            connection.setConnectTimeout(5000);
            boolean lockService = body != null && path.startsWith("/api/services/lock/");
            // A button press (e.g. the kettle's Refresh) can wait for a whole Bluetooth read.
            boolean buttonPress = body != null && path.equals("/api/services/button/press");
            connection.setReadTimeout(readTimeout > 0 ? readTimeout : path.endsWith("/reload") || buttonPress
                    || (body != null && path.startsWith("/api/config/automation/"))
                    ? 30000 : lockService ? 15000 : 5000);
            connection.setRequestMethod(method);
            if (path.startsWith("/api/config/config_entries/flow")) {
                connection.setRequestProperty("HA-Frontend-Base", base().resolve("/").toString().replaceFirst("/$", ""));
            }
            String token = credential.access();
            if (!validToken(token)) throw new IOException("Invalid access token");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                if (valid != null || lockService) {
                    if (valid != null && !valid.getAsBoolean()) throw new IOException("Expired confirmation");
                    connection.setFixedLengthStreamingMode(body.getBytes(StandardCharsets.UTF_8).length);
                }
                try (var stream = connection.getOutputStream()) {
                    if (valid != null && !valid.getAsBoolean()) throw new IOException("Expired confirmation");
                    stream.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new HttpStatus(status);
            }
            // The state is checked separately. A large service response must not turn a 2xx into a failure.
            if (lockService) return new byte[0];
            try (var stream = connection.getInputStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (output.size() + count > maxBytes) {
                        throw new IOException("Respuesta demasiado grande.");
                    }
                    output.write(buffer, 0, count);
                }
                return output.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }
}
