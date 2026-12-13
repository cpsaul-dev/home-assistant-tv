package org.homeruntime.tv;

import android.app.AlertDialog;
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
        panel.action(R.string.automation_create, view -> chooseTrigger());
        var automations = catalog.stream().filter(entry -> HomeAssistant.isAutomation(entry.id())).toList();
        if (automations.isEmpty()) status.setText(R.string.home_automations_empty);
        var grid = new android.widget.LinearLayout(activity);
        grid.setOrientation(android.widget.LinearLayout.VERTICAL);
        panel.content.addView(grid);
        panel.showMenuTiles(grid, automations, entry -> {
            int state = switch (entry.state()) {
                case "on" -> R.string.automation_enabled;
                case "off" -> R.string.automation_disabled;
                default -> R.string.automation_unavailable;
            };
            return activity.getString(R.string.automation_list_item, entry.label(), activity.getString(state));
        }, this::details);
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
            panel.action(R.string.home_automation_run, view ->
                    new AlertDialog.Builder(activity).setTitle(entry.label())
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.home_automation_run, (dialog, selected) ->
                                    task(status, () -> {
                                        assistant.triggerAutomation(entry.id());
                                        return () -> status.setText(R.string.nfc_action_sent);
                                    }, R.string.nfc_action_failed))
                            .show());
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

    private void chooseTrigger() {
        screen(R.string.automation_create, this::showList);
        panel.section(R.string.automation_when);
        panel.action(R.string.automation_time, view -> guided(true));
        panel.action(R.string.automation_state_change, view -> guided(false));
        panel.action(R.string.automation_advanced, view ->
                advanced(UUID.randomUUID().toString(), new JSONObject(), this::chooseTrigger));
        finish(this::showList);
    }

    private void guided(boolean timed) {
        screen(R.string.automation_create, this::chooseTrigger);
        var name = field(R.string.automation_name, false);
        panel.section(R.string.automation_when);
        Picker trigger = timed ? null : picker(R.string.automation_entity, catalog, false);
        EditText at = field(timed ? R.string.automation_time_hint : R.string.automation_to_state, false);
        if (timed) at.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        panel.section(R.string.automation_condition);
        Picker condition = picker(R.string.automation_no_condition, catalog, true);
        EditText conditionState = field(R.string.automation_required_state, false);
        conditionState.setVisibility(android.view.View.GONE);
        condition.changed = () -> conditionState.setVisibility(condition.value == null
                ? android.view.View.GONE : android.view.View.VISIBLE);
        panel.section(R.string.automation_then);
        var targets = catalog.stream().filter(item -> switch (domain(item)) {
            case "light", "switch", "fan", "input_boolean", "scene", "script" -> true;
            default -> false;
        }).toList();
        Picker target = picker(R.string.automation_entity, targets, false);
        boolean[] turnOn = { true };
        Button action = panel.action(R.string.automation_turn_on, view -> {
            boolean offAvailable = target.value != null && !"scene".equals(domain(target.value));
            if (!offAvailable) return;
            new AlertDialog.Builder(activity).setTitle(R.string.automation_then)
                    .setItems(new CharSequence[]{activity.getText(R.string.automation_turn_on),
                            activity.getText(R.string.automation_turn_off)},
                            (dialog, index) -> {
                                turnOn[0] = index == 0;
                                ((Button) view).setText(turnOn[0] ? R.string.automation_turn_on : R.string.automation_turn_off);
                            }).show();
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
        panel = new NordicPanel(activity, title, true);
        status = panel.status();
    }

    private void finish(Runnable previous) {
        panel.action(R.string.setup_guide_back, view -> previous.run());
        panel.show();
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
        panel.formInput(field);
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
            var dialog = new AlertDialog.Builder(activity).setTitle(label)
                    .setNegativeButton(android.R.string.cancel, null);
            if (labels.length == 0) dialog.setMessage(R.string.automation_no_entities);
            else dialog.setItems(labels, (ignored, index) -> {
                picker.value = optional && index == 0 ? null : options.get(index - (optional ? 1 : 0));
                if (picker.value == null) ((Button) view).setText(label);
                else ((Button) view).setText(picker.value.label());
                picker.changed.run();
            });
            dialog.show();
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
