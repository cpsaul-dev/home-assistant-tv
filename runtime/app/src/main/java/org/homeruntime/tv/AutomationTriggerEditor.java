package org.homeruntime.tv;

import android.app.Dialog;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

final class AutomationTriggerEditor {
    private final HomeActivity activity;
    private final HomeAssistant assistant;
    private final Executor worker;
    private final List<HomeAssistant.AutomationEntity> entities;
    private final NordicPanel panel;
    private final LinearLayout rows;
    private final List<JSONObject> triggers = new ArrayList<>();
    private final CheckBox confirm;
    private final java.util.Set<String> originalTags;
    private JSONObject descriptions;
    private boolean discovered;
    private Runnable bluetoothProximity;
    private String previousTag = "";
    private final java.util.Set<String> rewriteTags = new java.util.HashSet<>();
    private HomeAssistant.Directory directory;
    private JSONObject translations;
    private java.util.function.BiConsumer<String, HomeAssistant.Directory> remoteEditor;

    AutomationTriggerEditor(HomeActivity activity, HomeAssistant assistant, Executor worker,
                            List<HomeAssistant.AutomationEntity> entities, NordicPanel panel, JSONArray initial) {
        this.activity = activity;
        this.assistant = assistant;
        this.worker = worker;
        this.entities = entities;
        this.panel = panel;
        if (initial != null) {
            for (int i = 0; i < initial.length(); i++) {
                var trigger = initial.optJSONObject(i);
                if (trigger != null) triggers.add(trigger);
            }
        }
        originalTags = java.util.Set.copyOf(writableTags());
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(rows);
        panel.addAutomationStep(R.string.automation_add_trigger, view -> chooseTrigger());
        confirm = new CheckBox(activity);
        confirm.setText(R.string.nfc_confirm_scan);
        confirm.setButtonTintList(android.content.res.ColorStateList.valueOf(
                activity.savedBackdrop() == 0 ? 0xff23395b : 0xfff8f3ec));
        confirm.setMinHeight(Math.round(44 * activity.getResources().getDisplayMetrics().density));
        if (activity.savedBackdrop() != 0) panel.foregroundText(confirm);
        panel.content.addView(confirm);
        refreshRows();
    }

    private Button motionPermission;

    void addMotionPermissionControl() {
        motionPermission = panel.compactAction(panel.content, R.string.door_motion_allow,
                view -> activity.showDoorMotionPermission(this::refreshMotionPermission));
        refreshMotionPermission();
    }

    private void refreshMotionPermission() {
        if (motionPermission != null) {
            boolean needsMotion = triggers.stream().anyMatch(trigger -> !proximityLock(trigger).isEmpty())
                    && !DoorMotion.allowed(activity);
            motionPermission.setVisibility(needsMotion ? View.VISIBLE : View.GONE);
        }
    }

    void setBluetoothProximity(Runnable configure) {
        bluetoothProximity = configure;
    }

    void addBluetoothProximity(String entityId, String label) {
        if (triggers.stream().anyMatch(trigger -> entityId.equals(proximityLock(trigger)))) return;
        try {
            add(new JSONObject().put("trigger", "event")
                    .put("event_type", DoorProximity.AUTOMATION_EVENT)
                    .put("event_data", HomeAssistant.confirmedProximityData(entityId))
                    .put("alias", activity.getString(R.string.automation_bluetooth_proximity) + " · " + label));
        } catch (JSONException invalid) {
            throw new IllegalStateException(invalid);
        }
    }

    private static String proximityLock(JSONObject trigger) {
        if (!DoorProximity.AUTOMATION_EVENT.equals(trigger.optString("event_type"))) return "";
        var data = trigger.optJSONObject("event_data");
        return data == null ? "" : data.optString("entity_id");
    }

    JSONArray value() {
        return new JSONArray(triggers);
    }

    Runnable afterSave(String label, Runnable back) {
        var ids = writableTags();
        var pending = ids.stream().filter(id -> rewriteTags.contains(id)
                || !originalTags.contains(id)).collect(java.util.stream.Collectors.toList());
        boolean required = confirm.isChecked();
        boolean changedBehavior = !ids.isEmpty() && required != activity.nfcActions().confirmsTag(ids.get(0));
        var proximityLocks = triggers.stream().map(AutomationTriggerEditor::proximityLock)
                .filter(HomeAssistant::isLock).collect(java.util.stream.Collectors.toList());
        String scope = activity.dashboardScope();
        return () -> {
            for (String id : proximityLocks) DoorProximity.enableAutomation(activity, scope, id);
            if (changedBehavior) activity.nfcActions().updateWrittenTagBehavior(ids, required);
            if (pending.isEmpty()) back.run();
            else activity.nfcActions().writeAutomationTags(pending, label, required, back);
        };
    }

    private List<String> writableTags() {
        var ids = new java.util.LinkedHashSet<String>();
        for (var trigger : triggers) ids.addAll(tagIds(trigger));
        return List.copyOf(ids);
    }

    private static List<String> tagIds(JSONObject trigger) {
        if (!typeOf(trigger).equals("tag") || trigger.has("device_id")) return List.of();
        Object value = trigger.opt("tag_id");
        if (value instanceof String id && !id.isBlank()) return List.of(id);
        var ids = new ArrayList<String>();
        if (value instanceof JSONArray list) {
            for (int i = 0; i < list.length(); i++) {
                if (list.opt(i) instanceof String id && !id.isBlank()) ids.add(id);
            }
        }
        return ids;
    }

    private void refreshRows() {
        refreshMotionPermission();
        rows.removeAllViews();
        if (triggers.isEmpty()) {
            var manual = new TextView(activity);
            manual.setText(R.string.automation_manual);
            if (activity.savedBackdrop() != 0) panel.foregroundText(manual);
            rows.addView(manual);
        }
        int tagNumber = 0;
        for (int index = 0; index < triggers.size(); index++) {
            var trigger = triggers.get(index);
            var row = new LinearLayout(activity);
            int position = index;
            String title = tagIds(trigger).isEmpty() ? triggerLabel(trigger)
                    : activity.getString(R.string.automation_nfc_number, ++tagNumber);
            panel.compactAction(row, 0, view -> inspectTrigger(position, trigger)).setText(title);
            var placement = new LinearLayout.LayoutParams(-1, -2);
            placement.topMargin = Math.round(8 * activity.getResources().getDisplayMetrics().density);
            rows.addView(row, placement);
        }
        var ids = writableTags();
        String id = ids.isEmpty() ? "" : ids.get(0);
        confirm.setVisibility(id.isEmpty() ? View.GONE : View.VISIBLE);
        if (!id.equals(previousTag)) {
            previousTag = id;
            if (!id.isEmpty()) confirm.setChecked(activity.nfcActions().confirmsTag(id));
        }
    }

    private static String typeOf(JSONObject trigger) {
        return trigger.optString("trigger", trigger.optString("platform"));
    }

    private String typeLabel(String type) {
        return switch (type) {
            case "tag" -> activity.getString(R.string.automation_nfc);
            case "time" -> activity.getString(R.string.automation_time);
            case "state" -> activity.getString(R.string.automation_state_change);
            case "device" -> activity.getString(R.string.automation_device_trigger);
            default -> translated(type, "name", readable(type));
        };
    }

    private String triggerLabel(JSONObject trigger) {
        String type = typeOf(trigger);
        String detail = trigger.optString(type.equals("device") ? "type" : type.equals("time") ? "at" : "entity_id");
        if (type.isEmpty()) return activity.getString(R.string.automation_trigger_group);
        return trigger.optString("alias", detail.isBlank() ? typeLabel(type) : typeLabel(type) + " · " + readable(detail));
    }

    /** Home Assistant names its triggers as component.<domain>.triggers.<key>.<part>. */
    private String translated(String type, String part, String fallback) {
        int dot = type.indexOf('.');
        if (translations == null || dot <= 0) return fallback;
        String text = translations.optString("component." + type.substring(0, dot) + ".triggers."
                + type.substring(dot + 1) + "." + part);
        return text.isBlank() ? fallback : text;
    }

    private String optionLabel(String type, String translationKey, String value, String fallback) {
        int dot = type.indexOf('.');
        if (translations == null || dot <= 0 || translationKey.isBlank()) return fallback;
        String text = translations.optString("component." + type.substring(0, dot) + ".selector."
                + translationKey + ".options." + value);
        return text.isBlank() ? fallback : text;
    }

    private static String readable(String key) {
        return key.replace('_', ' ').replace(".", " › ");
    }

    private void inspectTrigger(int index, JSONObject trigger) {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.automation_when, true);
        var status = body.status();
        status.setText(triggerLabel(trigger));
        if (!proximityLock(trigger).isEmpty()) body.status().setText(R.string.automation_proximity_details);
        String type = typeOf(trigger);
        if (proximityLock(trigger).isEmpty() && !type.isBlank() && !type.equals("device") && !type.equals("tag")) {
            body.action(R.string.automation_edit_trigger, view -> {
                Runnable edit = () -> {
                    dialog.dismiss();
                    configure(type, trigger, updated -> {
                        triggers.set(index, updated);
                        refreshRows();
                    });
                };
                if (descriptions != null) edit.run();
                else request(dialog, status, () -> {
                    var current = assistant.automationTriggers();
                    return () -> {
                        descriptions = current;
                        discovered = true;
                        edit.run();
                    };
                });
            });
        }
        var tags = tagIds(trigger);
        if (!tags.isEmpty()) {
            body.action(R.string.automation_nfc_rewrite, view -> {
                rewriteTags.addAll(tags);
                dialog.dismiss();
            });
            body.action(R.string.automation_nfc_unpair, view -> {
                dialog.dismiss();
                confirmUnpair(index, trigger, tags);
            });
        }
        body.action(R.string.automation_remove_trigger, view -> {
            triggers.remove(index);
            refreshRows();
            dialog.dismiss();
        });
        close(body, dialog);
    }

    private void confirmUnpair(int index, JSONObject trigger, List<String> tags) {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.automation_nfc_unpair, true);
        body.status().setText(R.string.automation_nfc_unpair_message);
        body.primaryAction(R.string.automation_nfc_unpair, view -> {
            activity.nfcActions().unpairTags(tags);
            rewriteTags.removeAll(tags);
            refreshRows();
            dialog.dismiss();
            android.widget.Toast.makeText(activity, R.string.automation_nfc_unpaired,
                    android.widget.Toast.LENGTH_SHORT).show();
        }).setFilterTouchesWhenObscured(true);
        var back = body.navigationAction(R.string.setup_guide_back, view -> {
            dialog.dismiss();
            inspectTrigger(index, trigger);
        });
        body.showCompactDialog(dialog);
        back.requestFocus();
    }

    private void chooseTrigger() {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.automation_add_trigger, true);
        var message = body.status();
        var choices = new LinearLayout(activity);
        choices.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(choices);
        body.action(R.string.setup_guide_back, view -> dialog.dismiss());
        renderChoices(body, choices, dialog);
        body.showCompactDialog(dialog);
        if (descriptions != null) {
            message.setVisibility(discovered ? View.GONE : View.VISIBLE);
            if (!discovered) message.setText(R.string.automation_trigger_connection);
            return;
        }
        message.setText(R.string.checking);
        request(dialog, message, () -> {
            JSONObject catalog;
            boolean found;
            try {
                catalog = assistant.automationTriggers();
                found = true;
            } catch (java.io.IOException | JSONException unavailable) {
                catalog = new JSONObject();
                found = false;
            }
            JSONObject names = translations;
            if (names == null) {
                try {
                    names = assistant.triggerTranslations(language());
                } catch (java.io.IOException | JSONException unavailable) {
                    names = null;
                }
            }
            JSONObject result = catalog;
            JSONObject loadedNames = names;
            boolean loaded = found;
            return () -> {
                translations = loadedNames;
                descriptions = result;
                discovered = loaded;
                if (loaded) message.setVisibility(View.GONE);
                else message.setText(R.string.automation_trigger_connection);
                renderChoices(body, choices, dialog);
                body.resizeCompactDialog(dialog);
            };
        });
    }

    private void renderChoices(NordicPanel body, LinearLayout choices, Dialog dialog) {
        choices.removeAllViews();
        body.categoryRow(choices, activity.getString(R.string.automation_trigger_device), view -> {
            dialog.dismiss();
            chooseDeviceKind();
        });
        body.categoryRow(choices, typeLabel("time"), view -> {
            dialog.dismiss();
            configure("time", new JSONObject(), this::add);
        });
        addZoneChoice(body, choices, dialog, R.string.zone_trigger_enter, "enter");
        addZoneChoice(body, choices, dialog, R.string.zone_trigger_leave, "leave");
        if (activity.isPhoneClient() && NovaLocate.available(activity)) {
            body.categoryRow(choices, activity.getString(R.string.locator_trigger_row), view -> {
                dialog.dismiss();
                chooseLocator();
            });
        }
        body.categoryRow(choices, activity.getString(R.string.automation_trigger_more), view -> {
            dialog.dismiss();
            chooseMore();
        });
    }

    /** Everything that is not a device: manual runs, NFC, raw state and Home Assistant's other triggers. */
    private void chooseMore() {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.automation_trigger_more, true);
        var choices = new LinearLayout(activity);
        choices.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(choices);
        body.categoryRow(choices, activity.getString(R.string.automation_manual), view -> {
            triggers.clear();
            refreshRows();
            dialog.dismiss();
        });
        if (bluetoothProximity != null) {
            body.categoryRow(choices, activity.getString(R.string.automation_bluetooth_proximity), view -> {
                dialog.dismiss();
                bluetoothProximity.run();
            });
        }
        body.categoryRow(choices, typeLabel("tag"), view -> {
            try {
                add(new JSONObject().put("trigger", "tag").put("tag_id", UUID.randomUUID().toString()));
                dialog.dismiss();
            } catch (JSONException invalid) {
                throw new IllegalStateException(invalid);
            }
        });
        body.categoryRow(choices, typeLabel("state"), view -> {
            dialog.dismiss();
            configure("state", new JSONObject(), this::add);
        });
        body.categoryRow(choices, typeLabel("device"), view -> {
            dialog.dismiss();
            chooseDevice();
        });
        var types = new ArrayList<String>();
        if (descriptions != null) descriptions.keys().forEachRemaining(type -> {
            int dot = type.indexOf('.');
            boolean device = dot > 0 && DeviceTypes.grouped(type.substring(0, dot));
            if (!type.isBlank() && !device && !List.of("tag", "device", "time", "state").contains(type)) types.add(type);
        });
        types.sort(Comparator.comparing(this::typeLabel, String.CASE_INSENSITIVE_ORDER));
        for (String type : types) {
            body.categoryRow(choices, typeLabel(type), view -> {
                dialog.dismiss();
                configure(type, new JSONObject(), this::add);
            });
        }
        close(body, dialog);
    }

    private String language() {
        return activity.getResources().getConfiguration().getLocales().get(0).getLanguage();
    }

    void setRemoteEditor(java.util.function.BiConsumer<String, HomeAssistant.Directory> editor) {
        remoteEditor = editor;
    }

    private void withDirectory(Dialog dialog, TextView status, Runnable ready) {
        if (directory != null && translations != null && descriptions != null) {
            status.setVisibility(View.GONE);
            ready.run();
            return;
        }
        request(dialog, status, () -> {
            var places = assistant.automationDirectory();
            JSONObject names;
            try {
                names = assistant.triggerTranslations(language());
            } catch (java.io.IOException | JSONException unavailable) {
                names = new JSONObject();
            }
            JSONObject catalog = descriptions;
            if (catalog == null) {
                try {
                    catalog = assistant.automationTriggers();
                    discovered = true;
                } catch (java.io.IOException | JSONException unavailable) {
                    catalog = new JSONObject();
                }
            }
            JSONObject loadedNames = names;
            JSONObject loadedCatalog = catalog;
            return () -> {
                directory = places;
                translations = loadedNames;
                descriptions = loadedCatalog;
                status.setVisibility(View.GONE);
                ready.run();
            };
        });
    }

    private List<HomeAssistant.AutomationEntity> members(DeviceTypes.Kind kind) {
        var found = new ArrayList<HomeAssistant.AutomationEntity>();
        for (var entry : entities) {
            if (kind.contains(entry.id()) && !directory.secondary(entry.id())) found.add(entry);
        }
        return found;
    }

    /** One row per physical device; entities without a device stand on their own. */
    private LinkedHashMap<String, List<HomeAssistant.AutomationEntity>> devicesOf(DeviceTypes.Kind kind) {
        var found = new LinkedHashMap<String, List<HomeAssistant.AutomationEntity>>();
        for (var entry : members(kind)) {
            String device = directory.place(entry.id()).device();
            found.computeIfAbsent(device.isBlank() ? entry.id() : device, key -> new ArrayList<>()).add(entry);
        }
        return found;
    }

    /** Remotes are devices with event entities; each one becomes a single tile. */
    private LinkedHashMap<String, List<HomeAssistant.AutomationEntity>> remotes() {
        var found = new LinkedHashMap<String, List<HomeAssistant.AutomationEntity>>();
        for (var entry : entities) {
            if (!entry.id().startsWith("event.") || directory.secondary(entry.id())) continue;
            String device = directory.place(entry.id()).device();
            if (device.isBlank()) continue;
            found.computeIfAbsent(device, key -> new ArrayList<>()).add(entry);
        }
        return found;
    }

    private void chooseDeviceKind() {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.automation_which_device, true);
        var status = body.status();
        var grid = new LinearLayout(activity);
        grid.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(grid);
        close(body, dialog);
        withDirectory(dialog, status, () -> {
            var kinds = new ArrayList<DeviceTypes.Kind>();
            var counts = new java.util.HashMap<String, Integer>();
            for (var kind : DeviceTypes.KINDS) {
                int count = kind.id().equals(DeviceTypes.REMOTES) ? remotes().size() : devicesOf(kind).size();
                if (count == 0) continue;
                kinds.add(kind);
                counts.put(kind.id(), count);
            }
            if (kinds.isEmpty()) {
                status.setVisibility(View.VISIBLE);
                status.setText(R.string.automation_no_entities);
            }
            body.showMenuTiles(grid, kinds, kind -> activity.getString(kind.label()) + "\n" + counts.get(kind.id()),
                    kind -> {
                        dialog.dismiss();
                        if (kind.id().equals(DeviceTypes.REMOTES)) chooseRemote();
                        else chooseMember(kind);
                    }, DeviceTypes.Kind::icon);
            body.resizeCompactDialog(dialog);
        });
    }

    private String placeLabel(String entity, String label) {
        String area = directory.place(entity).areaName();
        return area.isBlank() ? label : label + " · " + area;
    }

    private void chooseRemote() {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.device_kind_remotes, true);
        var options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(options);
        for (var entry : remotes().entrySet()) {
            var first = entry.getValue().get(0);
            var place = directory.place(first.id());
            String name = place.deviceName().isBlank() ? first.label() : place.deviceName();
            body.categoryRow(options, place.areaName().isBlank() ? name : name + " · " + place.areaName(), view -> {
                dialog.dismiss();
                if (remoteEditor != null) remoteEditor.accept(entry.getKey(), directory);
            });
        }
        close(body, dialog);
    }

    private void chooseMember(DeviceTypes.Kind kind) {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, kind.label(), true);
        var options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(options);
        for (var group : devicesOf(kind).values()) {
            var first = group.get(0);
            var place = directory.place(first.id());
            String name = group.size() > 1 && !place.deviceName().isBlank() ? place.deviceName() : first.label();
            body.categoryRow(options, placeLabel(first.id(), name), view -> {
                dialog.dismiss();
                if (group.size() == 1) chooseWhatHappens(first);
                else choosePart(kind, name, group);
            });
        }
        close(body, dialog);
    }

    /** A device with several controls of the same kind, such as a power strip with two sockets. */
    private void choosePart(DeviceTypes.Kind kind, String device, List<HomeAssistant.AutomationEntity> parts) {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, kind.label(), true);
        body.status().setText(device);
        var options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(options);
        for (var entry : parts) {
            body.categoryRow(options, DeviceTypes.shortName(entry.label(), device), view -> {
                dialog.dismiss();
                chooseWhatHappens(entry);
            });
        }
        close(body, dialog);
    }

    /** Home Assistant's triggers that can watch this entity, named in the app's language. */
    private void chooseWhatHappens(HomeAssistant.AutomationEntity entry) {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.automation_what_happens, true);
        body.status().setText(placeLabel(entry.id(), entry.label()));
        var options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(options);
        var deviceClass = directory.attributesOf(entry.id()).optString("device_class");
        var types = new ArrayList<String>();
        if (descriptions != null) descriptions.keys().forEachRemaining(type -> {
            var description = descriptions.optJSONObject(type);
            var target = description == null ? null : description.optJSONObject("target");
            if (target != null && targets(target.opt("entity"), entry.id(), deviceClass)) types.add(type);
        });
        types.sort(Comparator.comparing(this::typeLabel, String.CASE_INSENSITIVE_ORDER));
        for (String type : types) {
            body.categoryRow(options, typeLabel(type), view -> {
                dialog.dismiss();
                try {
                    var preset = new JSONObject().put("target", new JSONObject()
                            .put("entity_id", new JSONArray().put(entry.id())));
                    configure(type, preset, this::add);
                } catch (JSONException invalid) {
                    throw new IllegalStateException(invalid);
                }
            });
        }
        String domain = entry.id().substring(0, entry.id().indexOf('.'));
        boolean switchable = List.of("light", "switch", "fan", "input_boolean", "siren").contains(domain);
        if (switchable && !types.contains(domain + ".turned_on")) {
            // Without Home Assistant's new triggers (a Labs feature), offer on and off as plain state changes.
            for (String state : List.of("on", "off")) {
                body.categoryRow(options, activity.getString(state.equals("on")
                        ? R.string.automation_turns_on : R.string.automation_turns_off), view -> {
                    dialog.dismiss();
                    try {
                        add(new JSONObject().put("trigger", "state").put("entity_id", entry.id()).put("to", state)
                                .put("alias", activity.getString(state.equals("on") ? R.string.automation_turns_on
                                        : R.string.automation_turns_off) + " · " + entry.label()));
                    } catch (JSONException invalid) {
                        throw new IllegalStateException(invalid);
                    }
                });
            }
        }
        body.categoryRow(options, typeLabel("state"), view -> {
            dialog.dismiss();
            try {
                configure("state", new JSONObject().put("entity_id", entry.id()), this::add);
            } catch (JSONException invalid) {
                throw new IllegalStateException(invalid);
            }
        });
        close(body, dialog);
    }

    static boolean targets(Object filter, String entity, String deviceClass) {
        if (filter instanceof JSONArray filters) {
            for (int i = 0; i < filters.length(); i++) if (targets(filters.opt(i), entity, deviceClass)) return true;
            return false;
        }
        if (!(filter instanceof JSONObject entry)) return false;
        if (!entry.has("domain") || !matchesDomain(entity, entry)) return false;
        Object classes = entry.opt("device_class");
        if (classes == null) return true;
        if (classes instanceof String value) return value.equals(deviceClass);
        if (classes instanceof JSONArray values) {
            for (int i = 0; i < values.length(); i++) if (values.optString(i).equals(deviceClass)) return true;
        }
        return false;
    }

    private void addZoneChoice(NordicPanel body, LinearLayout choices, Dialog dialog, int label,
                               String transition) {
        body.categoryRow(choices, activity.getString(label), view -> {
            try {
                add(new JSONObject().put("trigger", "event")
                        .put("event_type", HomeAssistant.HOME_ZONE_EVENT)
                        .put("event_data", HomeAssistant.zoneTransitionData(transition))
                        .put("alias", activity.getString(label)));
                dialog.dismiss();
                activity.ensureHomeZoneReporting();
            } catch (JSONException invalid) {
                throw new IllegalStateException(invalid);
            }
        });
    }

    private void chooseLocator() {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.locator_trigger_row, true);
        var status = body.status();
        var options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(options);
        close(body, dialog);
        request(dialog, status, () -> {
            var items = NovaLocate.list(activity, null, null, null);
            return () -> {
                status.setVisibility(items == null || items.isEmpty() ? View.VISIBLE : View.GONE);
                status.setText(items == null ? R.string.locators_unavailable : R.string.leaving_locators_none);
                if (items != null) for (var item : items) body.categoryRow(options, item.name(), view -> {
                    try {
                        add(new JSONObject().put("trigger", "event").put("event_type", Locators.EVENT)
                                .put("event_data", new JSONObject().put("key", item.key()).put("state", "left"))
                                .put("alias", activity.getString(R.string.locator_trigger_name, item.name())));
                    } catch (JSONException invalid) {
                        throw new IllegalStateException(invalid);
                    }
                    dialog.dismiss();
                    worker.execute(() -> Locators.followTrigger(activity.getApplicationContext(), item.key()));
                    activity.ensureHomeZoneReporting();
                });
                body.resizeCompactDialog(dialog);
            };
        });
    }

    private void add(JSONObject trigger) {
        triggers.add(trigger);
        refreshRows();
    }

    private void chooseDevice() {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.automation_device_trigger, true);
        var status = body.status();
        var options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(options);
        close(body, dialog);
        request(dialog, status, () -> {
            var devices = assistant.registeredDevices();
            return () -> {
                status.setVisibility(devices.isEmpty() ? View.VISIBLE : View.GONE);
                if (devices.isEmpty()) status.setText(R.string.home_registry_empty);
                for (var device : devices) body.categoryRow(options, device.name(), view -> {
                    dialog.dismiss();
                    chooseDeviceTrigger(device);
                });
                body.resizeCompactDialog(dialog);
            };
        });
    }

    private void chooseDeviceTrigger(HomeAssistant.RegisteredDevice device) {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.automation_device_trigger, true);
        var status = body.status();
        var options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(options);
        close(body, dialog);
        request(dialog, status, () -> {
            var listed = assistant.deviceTriggers(device.id());
            return () -> {
                status.setVisibility(listed.length() == 0 ? View.VISIBLE : View.GONE);
                if (listed.length() == 0) status.setText(R.string.automation_no_device_triggers);
                for (int i = 0; i < listed.length(); i++) {
                    var item = listed.optJSONObject(i);
                    if (item == null) continue;
                    String subtype = item.optString("subtype");
                    String label = readable(item.optString("type")) + (subtype.isBlank() ? "" : " · " + readable(subtype));
                    body.categoryRow(options, label, view -> request(dialog, status, () -> {
                        var capabilities = assistant.deviceTriggerFields(item);
                        var trigger = new JSONObject(item.toString());
                        trigger.remove("metadata");
                        trigger.remove("platform");
                        trigger.put("trigger", "device");
                        var fields = new JSONObject();
                        var extra = capabilities.optJSONArray("extra_fields");
                        if (extra != null) {
                            for (int j = 0; j < extra.length(); j++) {
                                JSONObject field = extra.optJSONObject(j);
                                if (field != null && !field.optString("name").isBlank()) {
                                    fields.put(field.optString("name"), field);
                                }
                            }
                        }
                        return () -> {
                            dialog.dismiss();
                            if (fields.length() == 0) add(trigger);
                            else showFields(typeLabel("device"), "device", trigger, fields, this::add);
                        };
                    }));
                }
                body.resizeCompactDialog(dialog);
            };
        });
    }

    private void configure(String type, JSONObject existing, Consumer<JSONObject> save) {
        var description = descriptions == null ? null : descriptions.optJSONObject(type);
        var fields = description == null ? null : description.optJSONObject("fields");
        try {
            var custom = fields == null ? new JSONObject() : new JSONObject(fields.toString());
            if (type.equals("time") && !custom.has("at")) {
                custom.put("at", metadata("time", true));
            }
            if (type.equals("state") && !custom.has("entity_id")) {
                custom.put("entity_id", metadata("entity", true));
                custom.put("from", metadata("text", false));
                custom.put("to", metadata("text", false));
            }
            boolean preset = existing.has("target");
            if (preset && targetCount(existing.opt("target")) == 1) custom.remove("behavior");
            if (description != null && description.has("target") && !custom.has("target") && !preset) {
                custom.put("target", new JSONObject().put("required", true).put("selector",
                        new JSONObject().put("target", description.optJSONObject("target"))));
            }
            showFields(typeLabel(type), type, existing, custom, save,
                    description != null && description.has("target"));
        } catch (JSONException invalid) {
            throw new IllegalStateException(invalid);
        }
    }

    private static JSONObject metadata(String type, boolean required) throws JSONException {
        return new JSONObject().put("required", required).put("selector", new JSONObject().put(type, new JSONObject()));
    }

    private void showFields(String title, String type, JSONObject existing, JSONObject fields,
                            Consumer<JSONObject> save) {
        showFields(title, type, existing, fields, save, false);
    }

    private static int targetCount(Object target) {
        if (!(target instanceof JSONObject value)) return 0;
        Object entity = value.opt("entity_id");
        if (entity instanceof String) return value.length() == 1 ? 1 : 2;
        if (entity instanceof JSONArray list && value.length() == 1) return list.length();
        return 2;
    }

    /** Newer Home Assistant triggers take a target and keep their fields under {@code options}. */
    private void showFields(String title, String type, JSONObject existing, JSONObject fields,
                            Consumer<JSONObject> save, boolean nested) {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.automation_when, true);
        var status = body.status();
        status.setText(title);
        var readers = new ArrayList<Field>();
        var keys = fields.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            var metadata = fields.optJSONObject(key);
            if (metadata != null) {
                var stored = nested && !key.equals("target") ? existing.optJSONObject("options") : existing;
                Object previous = stored != null && stored.has(key) ? stored.opt(key) : metadata.opt("default");
                readers.add(field(body, type, key, metadata, previous));
            }
        }
        body.action(R.string.save, view -> {
            try {
                var result = new JSONObject(existing.toString());
                result.remove("platform");
                result.put("trigger", type);
                var options = result.optJSONObject("options");
                if (nested && options == null) options = new JSONObject();
                if (nested && fields.has("behavior") == false && targetCount(result.opt("target")) == 1
                        && descriptionHasField(type, "behavior")) options.put("behavior", "any");
                for (var reader : readers) {
                    Object value = reader.value().read();
                    var into = nested && !reader.key().equals("target") ? options : result;
                    if (value == null || value instanceof String text && text.isBlank()) {
                        if (reader.required()) throw new IllegalArgumentException(reader.label());
                        into.remove(reader.key());
                    } else into.put(reader.key(), value);
                }
                if (nested) {
                    if (options.length() == 0) result.remove("options");
                    else result.put("options", options);
                }
                save.accept(result);
                dialog.dismiss();
            } catch (JSONException | IllegalArgumentException invalid) {
                status.setText(R.string.automation_check_fields);
            }
        });
        close(body, dialog);
    }

    private record Field(String key, String label, boolean required, Value value) {}
    private interface Value { Object read() throws JSONException; }
    private interface Request { Runnable run() throws Exception; }

    private boolean descriptionHasField(String type, String key) {
        var description = descriptions == null ? null : descriptions.optJSONObject(type);
        var fields = description == null ? null : description.optJSONObject("fields");
        return fields != null && fields.has(key);
    }

    private Field field(NordicPanel body, String type, String key, JSONObject metadata, Object previous) {
        String label = key.equals("target") ? activity.getString(R.string.automation_select_device)
                : translated(type, "fields." + key + ".name", readable(key));
        boolean required = metadata.optBoolean("required");
        var selectors = metadata.optJSONObject("selector");
        String format = selectors == null || !selectors.keys().hasNext()
                ? metadata.optString("type") : selectors.keys().next();
        var options = selectors == null ? new JSONObject() : selectors.optJSONObject(format);
        if (options == null) options = new JSONObject();
        if (required) label += " *";
        if (format.equals("boolean")) {
            var toggle = new CheckBox(activity);
            toggle.setText(label);
            toggle.setTextColor(0xff262832);
            toggle.setButtonTintList(android.content.res.ColorStateList.valueOf(0xff23395b));
            toggle.setChecked(Boolean.TRUE.equals(previous));
            body.content.addView(toggle);
            return new Field(key, label, required, toggle::isChecked);
        }
        if (format.equals("entity") || format.equals("target")) {
            var candidates = new LinkedHashMap<String, Object>();
            var filter = options.opt(format.equals("target") ? "entity" : "filter");
            for (var entry : entities) {
                if (matchesDomain(entry.id(), filter) && matchesDomain(entry.id(), options)) {
                    candidates.put(directory == null ? entry.label() + " · " + entry.id()
                            : placeLabel(entry.id(), entry.label()), entry.id());
                }
            }
            boolean target = format.equals("target");
            Object value = target && previous instanceof JSONObject prior ? prior.opt("entity_id") : previous;
            var picker = select(body, label, candidates, value, options.optBoolean("multiple"));
            return new Field(key, label, required, () -> {
                Object selected = picker.read();
                if (!target || selected == null) return selected;
                var result = previous instanceof JSONObject prior ? new JSONObject(prior.toString()) : new JSONObject();
                return result.put("entity_id", selected);
            });
        }
        if (format.equals("duration")) {
            var prior = previous instanceof JSONObject data ? data : new JSONObject();
            var parts = new LinkedHashMap<String, EditText>();
            for (String part : List.of("hours", "minutes", "seconds")) {
                var value = new EditText(activity);
                value.setHint(switch (part) {
                    case "hours" -> R.string.automation_duration_hours;
                    case "minutes" -> R.string.automation_duration_minutes;
                    default -> R.string.automation_duration_seconds;
                });
                value.setInputType(InputType.TYPE_CLASS_NUMBER);
                if (prior.has(part)) value.setText(prior.optString(part));
                body.formInput(value);
                parts.put(part, value);
            }
            return new Field(key, label, required, () -> {
                var duration = new JSONObject(prior.toString());
                for (var entry : parts.entrySet()) {
                    String value = entry.getValue().getText().toString().trim();
                    if (value.isEmpty()) duration.remove(entry.getKey());
                    else duration.put(entry.getKey(), Integer.parseInt(value));
                }
                return duration.length() == 0 ? null : duration;
            });
        }
        JSONArray entries = options.optJSONArray("options");
        if (format.equals("select") && entries != null) {
            var candidates = new LinkedHashMap<String, Object>();
            for (int i = 0; i < entries.length(); i++) {
                Object item = entries.opt(i);
                String translationKey = options.optString("translation_key");
                if (item instanceof JSONObject option) candidates.put(optionLabel(type, translationKey,
                        option.optString("value"), option.optString("label", option.optString("value"))),
                        option.opt("value"));
                else if (item != null) candidates.put(optionLabel(type, translationKey, item.toString(),
                        readable(item.toString())), item);
            }
            return new Field(key, label, required, select(body, label, candidates, previous, options.optBoolean("multiple")));
        }
        var editor = new EditText(activity);
        editor.setHint(label);
        boolean number = format.equals("number") || format.equals("integer") || format.equals("float");
        boolean time = format.equals("time");
        boolean structured = format.equals("object") || previous instanceof JSONObject
                || previous instanceof JSONArray;
        editor.setInputType(number ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED : InputType.TYPE_CLASS_TEXT);
        editor.setSingleLine(!structured);
        if (previous != null && previous != JSONObject.NULL) editor.setText(previous.toString());
        body.formInput(editor);
        return new Field(key, label, required, () -> {
            String input = editor.getText().toString().trim();
            if (input.isEmpty()) return null;
            if (number) return Double.valueOf(input);
            if (time) {
                if (!input.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9](?::[0-5][0-9])?")) {
                    if (input.equals(previous)) return previous;
                    throw new IllegalArgumentException(key);
                }
                return input.length() == 5 ? input + ":00" : input;
            }
            return structured ? new JSONTokener(input).nextValue() : input;
        });
    }

    private static boolean matchesDomain(String entity, Object filter) {
        if (filter instanceof JSONArray filters && filters.length() > 0) {
            for (int i = 0; i < filters.length(); i++) if (matchesDomain(entity, filters.opt(i))) return true;
            return false;
        }
        if (!(filter instanceof JSONObject entry)) return true;
        Object domain = entry.opt("domain");
        if (domain instanceof String value) return entity.startsWith(value + ".");
        if (domain instanceof JSONArray values && values.length() > 0) {
            for (int i = 0; i < values.length(); i++) if (entity.startsWith(values.optString(i) + ".")) return true;
            return false;
        }
        return true;
    }

    private Value select(NordicPanel body, String label, LinkedHashMap<String, Object> choices, Object previous,
                         boolean multiple) {
        Object[] selected = {previous};
        Button button = body.action(0, view -> {
            var dialog = new Dialog(activity);
            var options = new NordicPanel(activity, R.string.automation_when, true);
            var selection = new ArrayList<Object>();
            if (selected[0] instanceof JSONArray values) {
                for (int i = 0; i < values.length(); i++) selection.add(values.opt(i));
            } else if (selected[0] != null && selected[0] != JSONObject.NULL) selection.add(selected[0]);
            for (var option : choices.entrySet()) {
                if (multiple) {
                    var check = new CheckBox(activity);
                    check.setText(option.getKey());
                    check.setTextColor(0xff262832);
                    check.setButtonTintList(android.content.res.ColorStateList.valueOf(0xff23395b));
                    check.setChecked(selection.contains(option.getValue()));
                    check.setOnCheckedChangeListener((control, checked) -> {
                        if (checked) selection.add(option.getValue());
                        else selection.remove(option.getValue());
                    });
                    options.content.addView(check);
                } else options.categoryRow(options.content, option.getKey(), control -> {
                    selected[0] = option.getValue();
                    ((Button) view).setText(option.getKey());
                    dialog.dismiss();
                });
            }
            if (multiple) options.action(R.string.save, control -> {
                selected[0] = selection.isEmpty() ? null : new JSONArray(selection);
                ((Button) view).setText(selection.isEmpty() ? label : label + " · " + selection.size());
                dialog.dismiss();
            });
            close(options, dialog);
        });
        button.setText(previous == null || previous == JSONObject.NULL ? label : label + " · " + previous);
        return () -> selected[0];
    }

    private void close(NordicPanel body, Dialog dialog) {
        body.action(R.string.setup_guide_back, view -> dialog.dismiss());
        body.showCompactDialog(dialog);
    }

    private void request(Dialog dialog, TextView message, Request work) {
        message.setVisibility(View.VISIBLE);
        message.setText(R.string.checking);
        worker.execute(() -> {
            Runnable result;
            try {
                result = work.run();
            } catch (Exception problem) {
                result = () -> message.setText(R.string.automation_trigger_connection);
            }
            Runnable update = result;
            activity.runOnUiThread(() -> {
                if (!activity.isDestroyed() && dialog.isShowing()) update.run();
            });
        });
    }
}
