package org.homeruntime.tv;

import android.app.Dialog;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

final class AutomationConditionEditor {
    private static final String PROXIMITY_EVENT = """
            trigger is defined and (trigger.platform | default('')) == 'event'
              and trigger.event.event_type == 'hogar_proximidad_confirmada'""";

    private final HomeActivity activity;
    private final NordicPanel panel;
    private final List<HomeAssistant.AutomationEntity> catalog;
    private final OptionPicker options;
    private final List<Object> conditions = new ArrayList<>();
    private final LinearLayout rows;
    private boolean changed;

    interface OptionPicker {
        void choose(int title, CharSequence[] labels, IntConsumer selected);
    }

    AutomationConditionEditor(HomeActivity activity, NordicPanel panel, List<HomeAssistant.AutomationEntity> catalog,
                              JSONArray existing, OptionPicker options) {
        this.activity = activity;
        this.panel = panel;
        this.catalog = catalog;
        this.options = options;
        if (existing != null) {
            for (int i = 0; i < existing.length(); i++) conditions.add(existing.opt(i));
        }
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(rows);
        var add = panel.compactAction(panel.content, R.string.automation_add_condition, view -> choose());
        var visual = HomeVisual.cream(activity);
        add.setTextColor(visual.controlText(false));
        add.setBackground(visual.controlBackground(false, true, HomeVisual.PILL_RADIUS));
        refresh();
    }

    void saveInto(JSONObject config) throws JSONException {
        if (!changed) return;
        config.remove("condition");
        config.put("conditions", new JSONArray(conditions));
    }

    static JSONObject proximityCondition(String label, boolean movement) throws JSONException {
        String facts = movement ? "trigger.event.data.get('walking_detected') is sameas true" : """
                trigger.event.data.get('arrival_zone') == 'zone.home'
                  and trigger.event.data.get('ble_nearby') is sameas true
                  and trigger.event.data.get('biometric_confirmed') is sameas true""";
        return new JSONObject().put("condition", "template").put("alias", label)
                .put("value_template", "{{ " + PROXIMITY_EVENT + "\n  and " + facts + " }}");
    }

    private void choose() {
        CharSequence[] labels = {activity.getText(R.string.automation_condition_state),
                activity.getText(R.string.automation_condition_movement), activity.getText(R.string.automation_condition_presence)};
        options.choose(R.string.automation_add_condition, labels, selected -> {
            try {
                var condition = selected == 0 ? new JSONObject().put("condition", "state")
                        : proximityCondition(labels[selected].toString(), selected == 1);
                edit(-1, condition);
            } catch (JSONException invalid) {
                panel.status().setText(R.string.automation_check_fields);
            }
        });
    }

    private void refresh() {
        rows.removeAllViews();
        if (conditions.isEmpty()) {
            var empty = new TextView(activity);
            empty.setText(R.string.automation_no_condition);
            if (activity.savedBackdrop() != 0) panel.foregroundText(empty);
            rows.addView(empty);
        }
        for (int i = 0; i < conditions.size(); i++) {
            if (!(conditions.get(i) instanceof JSONObject condition)) continue;
            int index = i;
            var row = new LinearLayout(activity);
            var position = new LinearLayout.LayoutParams(-1, -2);
            position.bottomMargin = Math.round(8 * activity.getResources().getDisplayMetrics().density);
            rows.addView(row, position);
            panel.compactAction(row, 0, view -> edit(index, condition)).setText(label(condition));
        }
    }

    private String label(JSONObject condition) {
        String type = condition.optString("condition");
        String label = condition.optString("alias");
        if (!label.isBlank()) return label;
        if ("state".equals(type)) {
            String id = condition.optString("entity_id");
            String entity = catalog.stream().filter(entry -> entry.id().equals(id))
                    .map(HomeAssistant.AutomationEntity::label).findFirst().orElse(id);
            if (!entity.isBlank()) return entity + " · " + condition.optString("state");
        }
        if ("template".equals(type)) return activity.getString(R.string.automation_condition_template);
        return type.isBlank() ? activity.getString(R.string.automation_condition) : type;
    }

    private void edit(int index, JSONObject condition) {
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.automation_edit_condition, true);
        var feedback = body.status();
        String type = condition.optString("condition");
        boolean simpleState = "state".equals(type)
                && (!condition.has("entity_id") || condition.opt("entity_id") instanceof String)
                && (!condition.has("state") || condition.opt("state") instanceof String);
        EditText label = field(body, R.string.automation_name, condition.optString("alias"), false);
        Supplier<JSONObject> editor;
        if ("template".equals(type) && condition.opt("value_template") instanceof String) {
            String value = condition.optString("value_template");
            if (value.contains(DoorProximity.AUTOMATION_EVENT)) {
                feedback.setText(R.string.automation_condition_proximity_help);
            }
            EditText template = field(body, R.string.automation_condition_template, value, true);
            editor = () -> updated(condition, required(template), null);
        } else if (simpleState) {
            EditText entity = field(body, R.string.automation_condition_entity, condition.optString("entity_id"), false);
            body.compactAction(body.content, R.string.automation_select_device, view -> {
                var labels = catalog.stream().map(entry -> entry.label() + " · " + entry.id()).toArray(CharSequence[]::new);
                options.choose(R.string.automation_condition_entity, labels,
                        selected -> entity.setText(catalog.get(selected).id()));
            });
            EditText state = field(body, R.string.automation_required_state, condition.optString("state"), false);
            editor = () -> updated(condition, required(state), required(entity));
        } else {
            label.setVisibility(android.view.View.GONE);
            EditText raw = field(body, R.string.automation_advanced, condition.toString(), true);
            editor = () -> parse(required(raw));
        }
        body.primaryAction(R.string.save, view -> {
            try {
                var result = editor.get();
                if (label.getVisibility() == android.view.View.VISIBLE) {
                    String name = label.getText().toString().trim();
                    if (name.isBlank()) result.remove("alias");
                    else result.put("alias", name);
                }
                if (index < 0) conditions.add(result);
                else conditions.set(index, result);
                changed = true;
                refresh();
                dialog.dismiss();
            } catch (IllegalArgumentException | JSONException invalid) {
                feedback.setText(R.string.automation_check_fields);
            }
        });
        if (index >= 0) body.action(R.string.automation_remove_condition, view -> {
            conditions.remove(index);
            changed = true;
            refresh();
            dialog.dismiss();
        });
        body.navigationAction(R.string.setup_guide_back, view -> dialog.dismiss());
        body.showCompactDialog(dialog);
    }

    private EditText field(NordicPanel body, int hint, String value, boolean multiline) {
        var field = new EditText(activity);
        field.setHint(hint);
        field.setText(value);
        field.setInputType(InputType.TYPE_CLASS_TEXT | (multiline
                ? InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS : 0));
        if (multiline) {
            field.setMinLines(3);
            field.setMaxLines(5);
        }
        body.formInput(field);
        return field;
    }

    private static String required(EditText field) {
        String value = field.getText().toString().trim();
        if (value.isBlank()) throw new IllegalArgumentException("Empty condition field");
        return value;
    }

    private static JSONObject updated(JSONObject original, String value, String entity) {
        try {
            var result = new JSONObject(original.toString());
            if (entity == null) return result.put("value_template", value);
            if (!entity.matches("[a-z0-9_]+\\.[a-z0-9_]+")) throw new IllegalArgumentException("Invalid entity");
            return result.put("entity_id", entity).put("state", value);
        } catch (JSONException invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }

    private static JSONObject parse(String source) {
        try {
            var reader = new JSONTokener(source);
            if (reader.nextValue() instanceof JSONObject result && reader.nextClean() == 0
                    && !result.optString("condition").isBlank()) return result;
        } catch (JSONException invalid) {
            throw new IllegalArgumentException(invalid);
        }
        throw new IllegalArgumentException("Invalid condition");
    }
}
