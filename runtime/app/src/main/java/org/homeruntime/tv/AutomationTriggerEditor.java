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
        var add = panel.compactAction(panel.content, R.string.automation_add_trigger, view -> chooseTrigger());
        var visual = HomeVisual.cream(activity);
        add.setTextColor(visual.controlText(false));
        add.setBackground(visual.controlBackground(false, true, HomeVisual.PILL_RADIUS));
        add.setText(activity.getString(R.string.automation_add_trigger_action, activity.getString(R.string.automation_add_trigger)));
        add.setContentDescription(activity.getString(R.string.automation_add_trigger));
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
            default -> readable(type);
        };
    }

    private String triggerLabel(JSONObject trigger) {
        String type = typeOf(trigger);
        String detail = trigger.optString(type.equals("device") ? "type" : type.equals("time") ? "at" : "entity_id");
        if (type.isEmpty()) return activity.getString(R.string.automation_trigger_group);
        return trigger.optString("alias", detail.isBlank() ? typeLabel(type) : typeLabel(type) + " · " + readable(detail));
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
            JSONObject result = catalog;
            boolean loaded = found;
            return () -> {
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
        addZoneChoice(body, choices, dialog, R.string.zone_trigger_enter, "enter");
        addZoneChoice(body, choices, dialog, R.string.zone_trigger_leave, "leave");
        body.categoryRow(choices, typeLabel("tag"), view -> {
            try {
                add(new JSONObject().put("trigger", "tag").put("tag_id", UUID.randomUUID().toString()));
                dialog.dismiss();
            } catch (JSONException invalid) {
                throw new IllegalStateException(invalid);
            }
        });
        body.categoryRow(choices, typeLabel("device"), view -> {
            dialog.dismiss();
            chooseDevice();
        });
        var types = new ArrayList<String>(List.of("time", "state"));
        if (descriptions != null) descriptions.keys().forEachRemaining(type -> {
            if (!type.isBlank() && !List.of("tag", "device", "time", "state").contains(type)) types.add(type);
        });
        types.sort(Comparator.comparing(this::typeLabel, String.CASE_INSENSITIVE_ORDER));
        for (String type : types) {
            body.categoryRow(choices, typeLabel(type), view -> {
                dialog.dismiss();
                configure(type, new JSONObject(), this::add);
            });
        }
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
            } catch (JSONException invalid) {
                throw new IllegalStateException(invalid);
            }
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
            if (description != null && description.has("target") && !custom.has("target")) {
                custom.put("target", new JSONObject().put("required", true).put("selector",
                        new JSONObject().put("target", description.optJSONObject("target"))));
            }
            showFields(typeLabel(type), type, existing, custom, save);
        } catch (JSONException invalid) {
            throw new IllegalStateException(invalid);
        }
    }

    private static JSONObject metadata(String type, boolean required) throws JSONException {
        return new JSONObject().put("required", required).put("selector", new JSONObject().put(type, new JSONObject()));
    }

    private void showFields(String title, String type, JSONObject existing, JSONObject fields,
                            Consumer<JSONObject> save) {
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
                Object previous = existing.has(key) ? existing.opt(key) : metadata.opt("default");
                readers.add(field(body, key, metadata, previous));
            }
        }
        body.action(R.string.save, view -> {
            try {
                var result = new JSONObject(existing.toString());
                result.remove("platform");
                result.put("trigger", type);
                for (var reader : readers) {
                    Object value = reader.value().read();
                    if (value == null || value instanceof String text && text.isBlank()) {
                        if (reader.required()) throw new IllegalArgumentException(reader.label());
                        result.remove(reader.key());
                    } else result.put(reader.key(), value);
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

    private Field field(NordicPanel body, String key, JSONObject metadata, Object previous) {
        String label = readable(key);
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
                    candidates.put(entry.label() + " · " + entry.id(), entry.id());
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
                if (item instanceof JSONObject option) candidates.put(option.optString("label", option.optString("value")),
                        option.opt("value"));
                else if (item != null) candidates.put(item.toString(), item);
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
