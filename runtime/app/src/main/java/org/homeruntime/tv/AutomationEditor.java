package org.homeruntime.tv;

import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

final class AutomationEditor {
    private final HomeActivity activity;
    private final HomeAssistant assistant;
    private final Executor worker;
    private final Runnable back;
    private List<HomeAssistant.AutomationEntity> catalog = List.of();
    private List<HomeAssistant.AutomationEntity> manual = List.of();
    private List<HomeAssistant.AutomationEntity> automatic = List.of();
    private List<HomeAssistant.AutomationEntity> unclassified = List.of();
    private NordicPanel panel;
    private TextView status;

    AutomationEditor(HomeActivity activity, HomeAssistant assistant, Executor worker, Runnable back) {
        this.activity = activity;
        this.assistant = assistant;
        this.worker = worker;
        this.back = back;
    }

    void show() {
        screen(R.string.home_automations, back);
        if (assistant == null) {
            status.setText(R.string.setup_required);
            finish(back);
            return;
        }
        status.setText(R.string.checking);
        finish(back);
        task(status, () -> {
            var entries = assistant.automationCatalog();
            var manualEntries = new ArrayList<HomeAssistant.AutomationEntity>();
            var automaticEntries = new ArrayList<HomeAssistant.AutomationEntity>();
            var unclassifiedEntries = new ArrayList<HomeAssistant.AutomationEntity>();
            for (var entry : entries) {
                if (!HomeAssistant.isAutomation(entry.id())) continue;
                try {
                    if (entry.configId().isEmpty()) {
                        unclassifiedEntries.add(entry);
                        continue;
                    }
                    var triggers = block(assistant.automationConfig(entry.configId()), "triggers", "trigger");
                    if (triggers == null) unclassifiedEntries.add(entry);
                    else (triggers.length() == 0 ? manualEntries : automaticEntries).add(entry);
                } catch (java.io.IOException | org.json.JSONException error) {
                    unclassifiedEntries.add(entry);
                }
            }
            return () -> {
                catalog = entries;
                manual = manualEntries;
                automatic = automaticEntries;
                unclassified = unclassifiedEntries;
                showList();
            };
        }, R.string.entity_error);
    }

    private void showList() {
        screen(R.string.home_automations, back);
        panel.headerAction(R.string.automation_create, R.drawable.ic_home_add, view -> chooseTrigger());
        if (manual.isEmpty() && automatic.isEmpty() && unclassified.isEmpty()) {
            status.setText(R.string.home_automations_empty);
        }
        showGroup(R.string.automation_manual_controls, manual);
        showGroup(R.string.automation_automatic_controls, automatic);
        showGroup(manual.isEmpty() && automatic.isEmpty() ? 0 : R.string.automation_other_controls, unclassified);
        finish(back);
    }

    private void showGroup(int heading, List<HomeAssistant.AutomationEntity> items) {
        if (items.isEmpty()) return;
        if (heading != 0) section(heading);
        var grid = new android.widget.LinearLayout(activity);
        grid.setOrientation(android.widget.LinearLayout.VERTICAL);
        panel.content.addView(grid);
        panel.showAutomationTiles(grid, items, this::details, this::confirmRun);
    }

    private static JSONArray block(JSONObject config, String current, String legacy) {
        Object value = config.has(current) ? config.opt(current) : config.opt(legacy);
        if (value instanceof JSONArray list) return list;
        if (value instanceof JSONObject item) return new JSONArray().put(item);
        return null;
    }

    private void details(HomeAssistant.AutomationEntity entry) {
        screen(R.string.home_automations, this::showList);
        status.setText(entry.label());
        if (!entry.configId().isEmpty()) {
            panel.action(R.string.home_edit_automations, view -> {
                view.setEnabled(false);
                var feedback = status;
                task(feedback, () -> {
                    JSONObject config = assistant.automationConfig(entry.configId());
                    return () -> editGraphically(entry, config);
                }, R.string.automation_read_error, (Button) view);
            });
        }
        if ("on".equals(entry.state())) {
            panel.action(R.string.home_automation_run, view -> confirmRun(entry));
        }
        if ("on".equals(entry.state()) || "off".equals(entry.state())) {
            boolean enable = "off".equals(entry.state());
            panel.action(enable ? R.string.automation_enable : R.string.automation_disable, view -> {
                view.setEnabled(false);
                task(status, () -> {
                    assistant.setAutomationEnabled(entry.id(), enable);
                    return this::show;
                }, R.string.automation_write_error, (Button) view);
            });
        }
        finish(this::showList);
    }

    private void confirmRun(HomeAssistant.AutomationEntity entry) {
        var dialog = new android.app.Dialog(activity);
        var confirmation = new NordicPanel(activity, R.string.home_automation_run, true);
        confirmation.status().setText(entry.label());
        confirmation.action(R.string.home_automation_run, view -> {
            dialog.dismiss();
            task(status, () -> {
                assistant.triggerAutomation(entry.id());
                return () -> status.setText(R.string.nfc_action_sent);
            }, R.string.nfc_action_failed);
        }).setFilterTouchesWhenObscured(true);
        var cancel = confirmation.action(R.string.setup_guide_back, view -> dialog.dismiss());
        confirmation.showCompactDialog(dialog);
        cancel.requestFocus();
    }

    private void chooseOption(int title, CharSequence[] labels, java.util.function.IntConsumer selected) {
        var dialog = new android.app.Dialog(activity);
        var options = new NordicPanel(activity, title, true);
        if (labels.length == 0) options.status().setText(R.string.automation_no_entities);
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            options.compactAction(options.content, 0, view -> {
                dialog.dismiss();
                selected.accept(index);
            }).setText(labels[i]);
        }
        options.compactAction(options.content, R.string.setup_guide_back, view -> dialog.dismiss());
        options.showCompactDialog(dialog);
    }

    private record ControlDraft(String entity, String service, JSONObject trigger) {}

    private ControlDraft editableControl(JSONObject config) {
        if (config.has("use_blueprint")) return null;
        var triggers = block(config, "triggers", "trigger");
        var steps = block(config, "actions", "action");
        if (triggers == null || triggers.length() > 1 || steps == null
                || steps.length() < 1 || steps.length() > 2) return null;
        var trigger = triggers.optJSONObject(0);
        if (triggers.length() == 1 && trigger == null) return null;
        if (trigger != null) {
            String type = trigger.optString("trigger", trigger.optString("platform"));
            if (type.equals("tag")) {
                if (!(trigger.opt("tag_id") instanceof String)) return null;
            } else if (type.equals("time")) {
                if (!(trigger.opt("at") instanceof String at) || !at.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9](?::[0-5][0-9])?")) return null;
            } else if (type.equals("state")) {
                if (!(trigger.opt("entity_id") instanceof String)
                        || (!trigger.isNull("to") && !(trigger.opt("to") instanceof String))) return null;
            } else return null;
        }
        var step = steps.optJSONObject(steps.length() - 1);
        if (step == null || step.length() != 2) return null;
        var target = step.optJSONObject("target");
        if (target == null || target.length() != 1) return null;
        String entity = target.optString("entity_id");
        String service = step.optString("action", step.optString("service"));
        int dot = entity.indexOf('.');
        if (dot < 1 || !catalog.stream().anyMatch(entry -> entry.id().equals(entity))) return null;
        String domain = entity.substring(0, dot);
        if (!(service.startsWith(domain + ".") && switch (service) {
            case "lock.unlock", "lock.lock", "light.turn_on", "light.turn_off", "switch.turn_on", "switch.turn_off",
                    "fan.turn_on", "fan.turn_off", "input_boolean.turn_on", "input_boolean.turn_off",
                    "scene.turn_on", "script.turn_on" -> true;
            default -> false;
        })) return null;
        if (steps.length() == 2) {
            var guard = steps.optJSONObject(0);
            if (!service.equals("lock.unlock") || guard == null || guard.length() != 3
                    || !guard.optString("condition").equals("state") || !guard.optString("state").equals("locked")
                    || !guard.optString("entity_id").equals(entity)) return null;
        }
        return new ControlDraft(entity, service, trigger);
    }

    private void editGraphically(HomeAssistant.AutomationEntity entry, JSONObject config) {
        Runnable previous = () -> details(entry);
        var draft = editableControl(config);
        if (draft != null) {
            String type = draft.trigger() == null ? "" : draft.trigger().optString("trigger", draft.trigger().optString("platform"));
            controlForm(type, entry.configId(), config, draft, previous);
            return;
        }
        screen(R.string.home_edit_automations, previous);
        status.setText(R.string.automation_graphical_limited);
        var name = field(R.string.automation_name, false);
        name.setText(config.optString("alias", entry.label()));
        section(R.string.automation_when);
        summarize(block(config, "triggers", "trigger"), "trigger", "platform");
        section(R.string.automation_then);
        summarize(block(config, "actions", "action"), "action", "service");
        panel.action(R.string.automation_save, view -> {
            try {
                if (input(name).isEmpty()) {
                    status.setText(R.string.automation_check_fields);
                    return;
                }
                var updated = new JSONObject(config.toString());
                updated.remove("id");
                save(entry.configId(), updated.put("alias", input(name)), (Button) view);
            } catch (org.json.JSONException invalid) {
                status.setText(R.string.automation_check_fields);
            }
        });
        panel.action(R.string.automation_advanced, view -> advanced(entry.configId(), config, () -> editGraphically(entry, config)));
        finish(previous);
    }

    private void summarize(JSONArray items, String key, String legacy) {
        if (items == null || items.length() == 0) return;
        for (int i = 0; i < items.length(); i++) {
            var item = items.optJSONObject(i);
            if (item == null) continue;
            var label = panel.status();
            label.setText(item.optString("alias", item.optString(key, item.optString(legacy, activity.getString(R.string.automation_advanced)))));
            if (activity.savedBackdrop() != 0) panel.foregroundText(label);
        }
    }

    private void manualControl(boolean tag) {
        controlForm(tag ? "tag" : "", UUID.randomUUID().toString(), new JSONObject(), null, this::chooseTrigger);
    }

    private void controlForm(String type, String id, JSONObject config, ControlDraft draft, Runnable previous) {
        boolean tag = type.equals("tag");
        boolean timed = type.equals("time");
        boolean stateTrigger = type.equals("state");
        int title = draft != null ? R.string.home_edit_automations : tag ? R.string.automation_nfc : R.string.automation_manual;
        screen(title, previous);
        var name = field(R.string.automation_name, false);
        name.setText(config.optString("alias"));
        if (!type.isEmpty()) section(R.string.automation_when);
        Picker triggerEntity = stateTrigger ? picker(R.string.automation_entity, catalog, false) : null;
        EditText triggerValue = type.isEmpty() || tag ? null
                : field(timed ? R.string.automation_time_hint : R.string.automation_to_state, false);
        String tagId = !tag ? "" : draft == null ? UUID.randomUUID().toString() : draft.trigger().optString("tag_id");
        var confirmTag = tag ? new android.widget.CheckBox(activity) : null;
        if (confirmTag != null) {
            var hint = panel.status();
            hint.setText(R.string.nfc_write_after_save);
            if (activity.savedBackdrop() != 0) panel.foregroundText(hint);
            confirmTag.setText(R.string.nfc_confirm_scan);
            confirmTag.setChecked(activity.nfcActions().confirmsTag(tagId));
            confirmTag.setMinHeight(Math.round(44 * activity.getResources().getDisplayMetrics().density));
            confirmTag.setFocusable(true);
            if (activity.savedBackdrop() != 0) panel.foregroundText(confirmTag);
            panel.content.addView(confirmTag);
        }
        if (draft != null && triggerValue != null) {
            String field = timed ? "at" : "to";
            if (!draft.trigger().isNull(field)) triggerValue.setText(draft.trigger().optString(field));
            if (stateTrigger) {
                catalog.stream().filter(entry -> entry.id().equals(draft.trigger().optString("entity_id")))
                        .findFirst().ifPresent(triggerEntity::select);
            }
        }
        section(R.string.automation_then);
        var targets = catalog.stream().filter(entry -> switch (domain(entry)) {
            case "lock", "light", "switch", "fan", "input_boolean", "scene", "script" -> true;
            default -> false;
        }).toList();
        Picker target = picker(R.string.automation_add_action, targets, false);
        String[] service = {""};
        Button action = panel.action(0, view -> {
            String targetDomain = domain(target.value);
            var labels = targetDomain.equals("lock")
                    ? new CharSequence[]{activity.getText(R.string.home_unlock_action), activity.getText(R.string.home_lock_action)}
                    : new CharSequence[]{activity.getText(R.string.automation_turn_on), activity.getText(R.string.automation_turn_off)};
            chooseOption(R.string.automation_then, labels, index -> {
                service[0] = targetDomain + (targetDomain.equals("lock") ? (index == 0 ? ".unlock" : ".lock")
                        : (index == 0 ? ".turn_on" : ".turn_off"));
                actionLabel((Button) view, service[0]);
            });
        });
        action.setVisibility(android.view.View.GONE);
        target.changed = () -> {
            String targetDomain = domain(target.value);
            service[0] = targetDomain + (targetDomain.equals("lock") ? ".unlock" : ".turn_on");
            action.setVisibility(targetDomain.equals("scene") || targetDomain.equals("script") ? android.view.View.GONE : android.view.View.VISIBLE);
            actionLabel(action, service[0]);
        };
        if (draft != null) {
            targets.stream().filter(entry -> entry.id().equals(draft.entity())).findFirst().ifPresent(target::select);
            service[0] = draft.service();
            actionLabel(action, service[0]);
        }
        panel.action(R.string.automation_save, view -> {
            String value = triggerValue == null ? "" : input(triggerValue);
            if (input(name).isEmpty() || target.value == null || (tag && tagId.isEmpty())
                    || (timed && !value.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9](?::[0-5][0-9])?"))
                    || (stateTrigger && triggerEntity.value == null)) {
                status.setText(R.string.automation_check_fields);
                return;
            }
            try {
                var steps = new JSONArray();
                String entity = target.value.id();
                if (service[0].equals("lock.unlock")) {
                    steps.put(new JSONObject().put("condition", "state").put("entity_id", entity).put("state", "locked"));
                }
                steps.put(new JSONObject().put("action", service[0])
                        .put("target", new JSONObject().put("entity_id", entity)));
                var triggers = new JSONArray();
                if (!type.isEmpty()) {
                    var trigger = draft == null ? new JSONObject().put("trigger", type)
                            : new JSONObject(draft.trigger().toString());
                    if (tag) trigger.put("tag_id", tagId);
                    if (timed) trigger.put("at", value.length() == 5 ? value + ":00" : value);
                    if (stateTrigger) {
                        trigger.put("entity_id", triggerEntity.value.id());
                        if (!value.isEmpty()) trigger.put("to", value);
                        else if (trigger.has("to")) trigger.put("to", JSONObject.NULL);
                    }
                    triggers.put(trigger);
                }
                var updated = new JSONObject(config.toString());
                updated.remove("id");
                updated.remove("trigger");
                updated.remove("action");
                if (!updated.has("mode")) updated.put("mode", "single");
                String label = input(name);
                boolean writeTag = tag && (draft == null || !draft.trigger().has("device_id"));
                boolean confirm = confirmTag == null || confirmTag.isChecked();
                Runnable after = writeTag
                        ? () -> activity.nfcActions().writeAutomationTag(tagId, label, confirm, this::show) : this::show;
                save(id, updated.put("alias", label).put("triggers", triggers).put("actions", steps), (Button) view, after);
            } catch (org.json.JSONException invalid) {
                status.setText(R.string.automation_check_fields);
            }
        });
        finish(previous);
    }

    private void actionLabel(Button button, String service) {
        button.setText(switch (service) {
            case "lock.unlock" -> R.string.home_unlock_action;
            case "lock.lock" -> R.string.home_lock_action;
            default -> service.endsWith(".turn_off") ? R.string.automation_turn_off : R.string.automation_turn_on;
        });
    }

    private void chooseTrigger() {
        screen(R.string.automation_create, this::showList);
        section(R.string.automation_when);
        panel.action(R.string.automation_manual, view -> manualControl(false));
        panel.action(R.string.automation_nfc, view -> manualControl(true));
        panel.action(R.string.automation_time, view -> guided(true));
        panel.action(R.string.automation_state_change, view -> guided(false));
        panel.action(R.string.automation_advanced, view ->
                advanced(UUID.randomUUID().toString(), new JSONObject(), this::chooseTrigger));
        finish(this::showList);
    }

    private void guided(boolean timed) {
        screen(R.string.automation_create, this::chooseTrigger);
        var name = field(R.string.automation_name, false);
        section(R.string.automation_when);
        Picker trigger = timed ? null : picker(R.string.automation_entity, catalog, false);
        EditText at = field(timed ? R.string.automation_time_hint : R.string.automation_to_state, false);
        if (timed) at.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        section(R.string.automation_condition);
        Picker condition = picker(R.string.automation_no_condition, catalog, true);
        EditText conditionState = field(R.string.automation_required_state, false);
        conditionState.setVisibility(android.view.View.GONE);
        condition.changed = () -> conditionState.setVisibility(condition.value == null
                ? android.view.View.GONE : android.view.View.VISIBLE);
        section(R.string.automation_then);
        var targets = catalog.stream().filter(item -> switch (domain(item)) {
            case "light", "switch", "fan", "input_boolean", "scene", "script" -> true;
            default -> false;
        }).toList();
        Picker target = picker(R.string.automation_entity, targets, false);
        boolean[] turnOn = { true };
        Button action = panel.action(R.string.automation_turn_on, view -> {
            boolean offAvailable = target.value != null && !"scene".equals(domain(target.value));
            if (!offAvailable) return;
            chooseOption(R.string.automation_then,
                    new CharSequence[]{activity.getText(R.string.automation_turn_on),
                            activity.getText(R.string.automation_turn_off)}, index -> {
                        turnOn[0] = index == 0;
                        ((Button) view).setText(turnOn[0] ? R.string.automation_turn_on : R.string.automation_turn_off);
                    });
        });
        target.changed = () -> {
            turnOn[0] = true;
            action.setText("scene".equals(domain(target.value)) ? R.string.automation_activate : R.string.automation_turn_on);
        };
        String id = UUID.randomUUID().toString();
        panel.action(R.string.automation_save, view -> {
            String triggerValue = input(at);
            String requiredState = input(conditionState);
            if (input(name).isEmpty() || target.value == null
                    || (timed && !triggerValue.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"))
                    || (!timed && trigger.value == null)
                    || (condition.value != null && requiredState.isEmpty())) {
                status.setText(R.string.automation_check_fields);
                status.announceForAccessibility(status.getText());
                return;
            }
            try {
                JSONObject start = timed ? new JSONObject().put("trigger", "time").put("at", triggerValue + ":00")
                        : new JSONObject().put("trigger", "state").put("entity_id", trigger.value.id())
                                .put("to", triggerValue.isEmpty() ? JSONObject.NULL : triggerValue);
                var conditions = new JSONArray();
                if (condition.value != null) {
                    conditions.put(new JSONObject().put("condition", "state")
                            .put("entity_id", condition.value.id()).put("state", requiredState));
                }
                JSONObject step = new JSONObject().put("action", domain(target.value) + (turnOn[0] ? ".turn_on" : ".turn_off"))
                        .put("target", new JSONObject().put("entity_id", target.value.id()));
                save(id, new JSONObject().put("alias", input(name)).put("mode", "single")
                        .put("triggers", new JSONArray().put(start)).put("conditions", conditions)
                        .put("actions", new JSONArray().put(step)), (Button) view);
            } catch (org.json.JSONException invalid) {
                status.setText(R.string.automation_check_fields);
            }
        });
        finish(this::chooseTrigger);
        status.setText(R.string.automation_state_hint);
    }

    private void advanced(String id, JSONObject config, Runnable previous) {
        screen(R.string.automation_advanced, previous);
        status.setText(R.string.automation_json_hint);
        var editor = field(R.string.automation_advanced, true);
        try {
            editor.setText(config.toString(2));
        } catch (org.json.JSONException error) {
            status.setText(R.string.automation_read_error);
            finish(previous);
            return;
        }
        panel.action(R.string.automation_save, view -> {
            try {
                var parser = new JSONTokener(input(editor));
                if (!(parser.nextValue() instanceof JSONObject data) || parser.nextClean() != 0
                        || data.length() == 0) {
                    throw new org.json.JSONException("Expected an object");
                }
                data.remove("id");
                save(id, data, (Button) view);
            } catch (org.json.JSONException invalid) {
                editor.setError(activity.getString(R.string.automation_invalid_json));
                editor.requestFocus();
            }
        });
        finish(previous);
    }

    private void save(String id, JSONObject config, Button button) {
        save(id, config, button, this::show);
    }

    private void save(String id, JSONObject config, Button button, Runnable after) {
        button.setEnabled(false);
        var feedback = status;
        feedback.setText(R.string.automation_saving);
        task(feedback, () -> {
            assistant.saveAutomation(id, config);
            return after;
        }, R.string.automation_write_error, button);
    }

    private void screen(int title, Runnable previous) {
        activity.setPanelBack(previous);
        panel = new NordicPanel(activity, title, false);
        status = panel.status();
        if (activity.savedBackdrop() != 0) panel.foregroundText(status);
    }

    private void section(int title) {
        var label = panel.section(title);
        if (activity.savedBackdrop() != 0) panel.foregroundText(label);
    }

    private void finish(Runnable previous) {
        panel.action(R.string.setup_guide_back, view -> previous.run());
        panel.showFullPage();
    }

    private EditText field(int hint, boolean multiline) {
        EditText field = new EditText(activity);
        field.setHint(hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | (multiline
                ? InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS : 0));
        field.setGravity(Gravity.TOP | Gravity.START);
        if (multiline) {
            field.setMinLines(6);
            field.setMaxLines(12);
            field.setTypeface(android.graphics.Typeface.MONOSPACE);
        }
        panel.fullPageInput(field);
        return field;
    }

    private static String input(EditText field) {
        return field.getText().toString().trim();
    }

    private static String domain(HomeAssistant.AutomationEntity entry) {
        return entry.id().substring(0, entry.id().indexOf('.'));
    }

    private Picker picker(int label, List<HomeAssistant.AutomationEntity> options, boolean optional) {
        Picker picker = new Picker(activity.getText(label));
        picker.button = panel.action(label, view -> {
            var labels = new CharSequence[options.size() + (optional ? 1 : 0)];
            if (optional) labels[0] = activity.getText(label);
            for (int i = 0; i < options.size(); i++) {
                var entry = options.get(i);
                labels[i + (optional ? 1 : 0)] = entry.label().equals(entry.id())
                        ? entry.label() : entry.label() + " · " + entry.id();
            }
            chooseOption(label, labels, index -> {
                picker.select(optional && index == 0 ? null : options.get(index - (optional ? 1 : 0)));
            });
        });
        return picker;
    }

    private static final class Picker {
        final CharSequence placeholder;
        Button button;
        HomeAssistant.AutomationEntity value;
        Runnable changed = () -> {};

        Picker(CharSequence placeholder) {
            this.placeholder = placeholder;
        }

        void select(HomeAssistant.AutomationEntity entry) {
            value = entry;
            button.setText(entry == null ? placeholder : entry.label());
            changed.run();
        }
    }

    private interface Operation {
        Runnable execute() throws Exception;
    }

    private void task(TextView anchor, Operation operation, int failure, Button... controls) {
        worker.execute(() -> {
            Runnable update;
            try {
                update = operation.execute();
            } catch (Exception error) {
                update = () -> {
                    anchor.setText(failure);
                    anchor.announceForAccessibility(anchor.getText());
                };
            }
            Runnable result = update;
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed() || !anchor.isAttachedToWindow()) return;
                for (Button control : controls) control.setEnabled(true);
                result.run();
            });
        });
    }
}
