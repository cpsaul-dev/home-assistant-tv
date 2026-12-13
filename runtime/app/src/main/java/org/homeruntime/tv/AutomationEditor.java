package org.homeruntime.tv;

import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

final class AutomationEditor {
    private final HomeActivity activity;
    private final HomeAssistant assistant;
    private final Executor worker;
    private final Runnable back;
    private List<HomeAssistant.AutomationEntity> catalog = List.of();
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
            return () -> {
                catalog = entries;
                showList();
            };
        }, R.string.entity_error);
    }

    private void showList() {
        screen(R.string.home_automations, back);
        panel.headerAction(R.string.automation_create, R.drawable.ic_home_add, view -> chooseTrigger());
        var automations = catalog.stream().filter(entry -> HomeAssistant.isAutomation(entry.id())).toList();
        if (automations.isEmpty()) status.setText(R.string.home_automations_empty);
        var grid = new android.widget.LinearLayout(activity);
        grid.setOrientation(android.widget.LinearLayout.VERTICAL);
        panel.content.addView(grid);
        panel.showAutomationTiles(grid, automations, this::details, this::confirmRun);
        finish(back);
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
                    return () -> advanced(entry.configId(), config, () -> details(entry));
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

    private void manualControl(boolean tag) {
        screen(tag ? R.string.automation_nfc : R.string.automation_manual, this::chooseTrigger);
        var name = field(R.string.automation_name, false);
        if (tag) {
            section(R.string.automation_when);
        }
        EditText tagId = tag ? field(R.string.automation_tag_id, false) : null;
        section(R.string.automation_then);
        var targets = catalog.stream().filter(entry -> switch (domain(entry)) {
            case "lock", "light", "switch", "fan", "input_boolean", "scene", "script" -> true;
            default -> false;
        }).toList();
        Picker target = picker(R.string.automation_add_action, targets, false);
        String[] service = {""};
        Button action = panel.action(0, view -> {
            String type = domain(target.value);
            var labels = type.equals("lock")
                    ? new CharSequence[]{activity.getText(R.string.home_unlock_action), activity.getText(R.string.home_lock_action)}
                    : new CharSequence[]{activity.getText(R.string.automation_turn_on), activity.getText(R.string.automation_turn_off)};
            chooseOption(R.string.automation_then, labels, index -> {
                service[0] = type + (type.equals("lock") ? (index == 0 ? ".unlock" : ".lock")
                        : (index == 0 ? ".turn_on" : ".turn_off"));
                actionLabel((Button) view, service[0]);
            });
        });
        action.setVisibility(android.view.View.GONE);
        target.changed = () -> {
            String type = domain(target.value);
            service[0] = type + (type.equals("lock") ? ".unlock" : ".turn_on");
            action.setVisibility(type.equals("scene") || type.equals("script") ? android.view.View.GONE : android.view.View.VISIBLE);
            actionLabel(action, service[0]);
        };
        String id = UUID.randomUUID().toString();
        panel.action(R.string.automation_save, view -> {
            if (input(name).isEmpty() || target.value == null || (tag && input(tagId).isEmpty())) {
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
                if (tag) triggers.put(new JSONObject().put("trigger", "tag").put("tag_id", input(tagId)));
                save(id, new JSONObject().put("alias", input(name)).put("mode", "single")
                        .put("triggers", triggers).put("actions", steps), (Button) view);
            } catch (org.json.JSONException invalid) {
                status.setText(R.string.automation_check_fields);
            }
        });
        finish(this::chooseTrigger);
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
        button.setEnabled(false);
        var feedback = status;
        feedback.setText(R.string.automation_saving);
        task(feedback, () -> {
            assistant.saveAutomation(id, config);
            return this::show;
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
        Picker picker = new Picker();
        panel.action(label, view -> {
            var labels = new CharSequence[options.size() + (optional ? 1 : 0)];
            if (optional) labels[0] = activity.getText(label);
            for (int i = 0; i < options.size(); i++) {
                var entry = options.get(i);
                labels[i + (optional ? 1 : 0)] = entry.label().equals(entry.id())
                        ? entry.label() : entry.label() + " · " + entry.id();
            }
            chooseOption(label, labels, index -> {
                picker.value = optional && index == 0 ? null : options.get(index - (optional ? 1 : 0));
                if (picker.value == null) ((Button) view).setText(label);
                else ((Button) view).setText(picker.value.label());
                picker.changed.run();
            });
        });
        return picker;
    }

    private static final class Picker {
        HomeAssistant.AutomationEntity value;
        Runnable changed = () -> {};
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
