package org.homeruntime.tv;

import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

final class IntegrationSetup {
    private record Field(String name, boolean required, Supplier<Object> value) {}

    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final Executor worker;
    private final Runnable back;
    private String flowId;
    private boolean closed;
    private boolean busy;
    private boolean discovered;
    private java.util.Set<String> before;
    private boolean captured;

    IntegrationSetup(HomeActivity activity, HomeAssistant connection, Executor worker, Runnable back) {
        this.activity = activity;
        this.connection = connection;
        this.worker = worker;
        this.back = back;
    }

    void show() {
        var panel = panel();
        TextView status = panel.status();
        status.setText(R.string.checking);
        var search = new EditText(activity);
        search.setSingleLine(true);
        search.setHint(R.string.integration_search);
        panel.formInput(search);
        var rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(rows);
        panel.action(R.string.setup_guide_back, view -> close());
        panel.show();
        worker.execute(() -> {
            try {
                var catalog = connection.integrationCatalog();
                activity.runOnUiThread(() -> {
                    if (closed || !status.isAttachedToWindow()) return;
                    status.setVisibility(View.GONE);
                    Runnable refresh = () -> showMatches(panel, rows, status, catalog,
                            search.getText().toString().trim().toLowerCase(Locale.ROOT));
                    search.addTextChangedListener(new TextWatcher() {
                        @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
                        @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                            refresh.run();
                        }
                        @Override public void afterTextChanged(Editable value) {}
                    });
                    refresh.run();
                });
            } catch (IOException | JSONException exception) {
                activity.runOnUiThread(() -> status.setText(R.string.integration_request_failed));
            }
        });
    }

    void openDiscovery(String id) {
        discovered = true;
        var panel = panel();
        var status = panel.status();
        panel.action(R.string.setup_guide_back, view -> close());
        panel.show();
        request(status, () -> connection.continueIntegration(id, null), () -> {});
    }

    private void showMatches(NordicPanel panel, LinearLayout rows, TextView status, List<String> catalog, String query) {
        var matches = catalog.stream().filter(domain -> domain.contains(query)
                || readable(domain).toLowerCase(Locale.ROOT).contains(query)).limit(24).collect(java.util.stream.Collectors.toList());
        panel.showMenuTiles(rows, matches, IntegrationSetup::readable, domain -> {
            if (busy) return;
            rows.setVisibility(View.GONE);
            request(status, () -> connection.beginIntegration(domain), () -> rows.setVisibility(View.VISIBLE));
        });
        if (matches.isEmpty()) {
            var empty = new TextView(activity);
            empty.setText(R.string.integration_no_matches);
            empty.setTextColor(HomeVisual.INK);
            empty.setTextSize(HomeVisual.LABEL_SP);
            rows.addView(empty);
        }
    }

    private NordicPanel panel() {
        activity.setPanelBack(this::close);
        return new NordicPanel(activity, R.string.integration_add, true);
    }

    private void showStep(JSONObject step) {
        if (closed || activity.isDestroyed()) {
            if (!discovered) cancel(step.optString("flow_id"));
            return;
        }
        flowId = step.optString("flow_id");
        var panel = panel();
        TextView status = panel.status();
        String type = step.optString("type");
        if ("create_entry".equals(type) || "abort".equals(type)) {
            flowId = null;
            var results = new PairingResults(activity, connection, worker, panel, back);
            if ("create_entry".equals(type)) results.watch(before, false);
            status.setText("create_entry".equals(type) ? R.string.integration_added : R.string.integration_aborted);
        } else if ("form".equals(type)) {
            showForm(panel, status, step);
        } else if ("menu".equals(type)) {
            showMenu(panel, status, step.opt("menu_options"));
        } else if ("progress".equals(type) || "progress_done".equals(type)) {
            status.setText(R.string.integration_progress);
            panel.action(R.string.integration_check_progress, view -> advance(view, status, null));
        } else {
            status.setText(R.string.integration_step_unsupported);
        }
        panel.action(R.string.setup_guide_back, view -> close());
        panel.show();
    }

    private void showForm(NordicPanel panel, TextView status, JSONObject step) {
        var errors = step.optJSONObject("errors");
        if (errors != null && errors.length() > 0) status.setText(R.string.integration_invalid);
        else status.setText(R.string.integration_fill);
        var schema = step.optJSONArray("data_schema");
        var fields = new ArrayList<Field>();
        if (schema != null) {
            for (int i = 0; i < schema.length(); i++) {
                JSONObject item = schema.optJSONObject(i);
                Field field = item == null ? null : renderField(panel, item);
                if (field == null) {
                    status.setText(R.string.integration_step_unsupported);
                    return;
                }
                fields.add(field);
            }
        }
        panel.action(R.string.integration_continue, view -> {
            var input = new JSONObject();
            try {
                for (Field field : fields) {
                    Object value = field.value().get();
                    if (value != null) input.put(field.name(), value);
                    else if (field.required()) throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException | JSONException exception) {
                status.setText(R.string.integration_invalid);
                return;
            }
            advance(view, status, input);
        });
    }

    private Field renderField(NordicPanel panel, JSONObject item) {
        String name = item.optString("name");
        if (name.isEmpty()) return null;
        String label = fieldLabel(name);
        boolean required = item.optBoolean("required");
        String type = item.optString("type");
        JSONObject selector = item.optJSONObject("selector");
        Object initial = item.opt("default");
        if (initial == null) {
            JSONObject description = item.optJSONObject("description");
            if (description != null) initial = description.opt("suggested_value");
        }
        if ("boolean".equals(type) || selector != null && selector.has("boolean")) {
            var check = new CheckBox(activity);
            check.setText(label);
            check.setChecked(Boolean.TRUE.equals(initial));
            panel.formInput(check);
            return new Field(name, required, check::isChecked);
        }
        JSONObject select = selector == null ? null : selector.optJSONObject("select");
        if ("select".equals(type) || select != null && !select.optBoolean("multiple")) {
            JSONArray options = select == null ? item.optJSONArray("options") : select.optJSONArray("options");
            if (options == null || options.length() == 0) return null;
            return renderChoice(panel, name, label, required, initial, options);
        }
        JSONObject text = selector == null ? null : selector.optJSONObject("text");
        boolean numeric = "integer".equals(type) || "float".equals(type)
                || selector != null && selector.has("number");
        if (!numeric && !"string".equals(type) && text == null) return null;
        if (text != null && (text.optBoolean("multiple") || text.optBoolean("multiline"))) return null;
        var field = new EditText(activity);
        field.setSingleLine(true);
        field.setHint(label);
        boolean masked = name.toLowerCase(Locale.ROOT).matches(".*(password|token|secret|api_key).*")
                || text != null && "password".equals(text.optString("type"));
        field.setInputType(numeric ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED
                | ("integer".equals(type) ? 0 : InputType.TYPE_NUMBER_FLAG_DECIMAL)
                : InputType.TYPE_CLASS_TEXT | (masked ? InputType.TYPE_TEXT_VARIATION_PASSWORD : 0));
        if (!masked && initial != null && initial != JSONObject.NULL) field.setText(initial.toString());
        panel.formInput(field);
        return new Field(name, required, () -> {
            String value = field.getText().toString();
            if (value.trim().isEmpty()) return null;
            if (!numeric) return value;
            if ("integer".equals(type)) return Long.valueOf(value);
            double number = Double.parseDouble(value);
            if (!Double.isFinite(number)) throw new IllegalArgumentException();
            return number;
        });
    }

    private Field renderChoice(NordicPanel panel, String name, String label, boolean required,
                               Object initial, JSONArray options) {
        var labels = new ArrayList<String>();
        var values = new ArrayList<Object>();
        if (!required) {
            labels.add(activity.getString(R.string.integration_choice_unset));
            values.add(null);
        }
        for (int i = 0; i < options.length(); i++) {
            Object entry = options.opt(i);
            Object value = entry;
            String title;
            if (entry instanceof JSONObject object) {
                value = object.opt("value");
                title = object.optString("label", String.valueOf(value));
            } else if (entry instanceof JSONArray pair && pair.length() == 2) {
                value = pair.opt(0);
                title = pair.optString(1);
            } else {
                title = String.valueOf(entry);
            }
            if (!(value instanceof String || value instanceof Number)) return null;
            values.add(value);
            labels.add(title);
        }
        var prompt = panel.section(0);
        prompt.setText(label);
        int[] selected = { Math.max(0, values.indexOf(initial)) };
        var choose = panel.action(0, view -> {
            var dialog = new android.app.Dialog(activity);
            var optionsPanel = new NordicPanel(activity, R.string.integration_choose, true);
            optionsPanel.heading.setText(label);
            for (int i = 0; i < labels.size(); i++) {
                int index = i;
                optionsPanel.categoryRow(optionsPanel.content, labels.get(i), option -> {
                    selected[0] = index;
                    ((android.widget.Button) view).setText(labels.get(index));
                    dialog.dismiss();
                });
            }
            optionsPanel.action(R.string.close, option -> dialog.dismiss());
            optionsPanel.showDialog(dialog);
        });
        choose.setText(labels.get(selected[0]));
        return new Field(name, required, () -> values.get(selected[0]));
    }

    private String fieldLabel(String name) {
        return switch (name) {
            case "address", "device_address" -> activity.getString(R.string.integration_field_address);
            case "host", "hostname" -> activity.getString(R.string.integration_field_host);
            case "port" -> activity.getString(R.string.integration_field_port);
            case "name" -> activity.getString(R.string.integration_field_name);
            case "username" -> activity.getString(R.string.integration_field_username);
            case "password" -> activity.getString(R.string.integration_field_password);
            case "bindkey", "bind_key" -> activity.getString(R.string.integration_field_bindkey);
            default -> readable(name);
        };
    }

    private void showMenu(NordicPanel panel, TextView status, Object options) {
        if (options instanceof JSONArray values) {
            for (int i = 0; i < values.length(); i++) addMenuItem(panel, status, values.optString(i));
        } else if (options instanceof JSONObject values) {
            for (var names = values.keys(); names.hasNext();) addMenuItem(panel, status, names.next());
        } else {
            status.setText(R.string.integration_step_unsupported);
        }
    }

    private void addMenuItem(NordicPanel panel, TextView status, String option) {
        if (option.isEmpty()) return;
        var button = panel.action(R.string.integration_continue, view -> {
            try {
                advance(view, status, new JSONObject().put("next_step_id", option));
            } catch (JSONException exception) {
                status.setText(R.string.integration_invalid);
            }
        });
        button.setText(readable(option));
    }

    private void advance(View button, TextView status, JSONObject input) {
        if (busy) return;
        if (flowId == null || !flowId.matches("[a-zA-Z0-9_-]+")) {
            status.setText(R.string.integration_request_failed);
            return;
        }
        String id = flowId;
        button.setEnabled(false);
        request(status, () -> connection.continueIntegration(id, input), () -> button.setEnabled(true));
    }

    @FunctionalInterface
    private interface Request { JSONObject run() throws IOException, JSONException; }

    private void request(TextView status, Request request, Runnable onFailure) {
        busy = true;
        status.setVisibility(View.VISIBLE);
        status.setText(R.string.checking);
        worker.execute(() -> {
            try {
                if (!captured) {
                    before = PairingResults.capture(activity, connection);
                    captured = true;
                }
                JSONObject result = request.run();
                activity.runOnUiThread(() -> {
                    busy = false;
                    showStep(result);
                });
            } catch (IOException | JSONException exception) {
                activity.runOnUiThread(() -> {
                    busy = false;
                    if (closed) return;
                    status.setText(R.string.integration_request_failed);
                    onFailure.run();
                });
            }
        });
    }

    private void close() {
        closed = true;
        if (!discovered) cancel(flowId);
        back.run();
    }

    private void cancel(String id) {
        if (id == null || !id.matches("[a-zA-Z0-9_-]+") || worker instanceof java.util.concurrent.ExecutorService service
                && service.isShutdown()) return;
        worker.execute(() -> {
            try {
                connection.cancelIntegration(id);
            } catch (IOException ignored) {
                // A server may already have completed or removed the flow.
            }
        });
    }

    private static String readable(String value) {
        if (value.isEmpty()) return value;
        String label = value.replace('_', ' ');
        return Character.toUpperCase(label.charAt(0)) + label.substring(1);
    }
}
