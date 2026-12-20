package org.homeruntime.tv;

import android.app.Dialog;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** The page that gives each press of a remote its own light action. */
final class RemoteAutomationForm {
    private final HomeActivity activity;
    private final NordicPanel panel;
    private final RemoteAutomation remote;
    private final HomeAssistant.Directory directory;
    private final List<HomeAssistant.AutomationEntity> catalog;

    RemoteAutomationForm(HomeActivity activity, NordicPanel panel, RemoteAutomation remote,
                         HomeAssistant.Directory directory, List<HomeAssistant.AutomationEntity> catalog) {
        this.activity = activity;
        this.panel = panel;
        this.remote = remote;
        this.directory = directory;
        this.catalog = catalog;
    }

    /** A new remote automation with suggested actions: up and down by 10 %, double to max and min, hold to dim. */
    static RemoteAutomation create(String device, HomeAssistant.Directory directory,
                                   List<HomeAssistant.AutomationEntity> catalog) {
        var remote = new RemoteAutomation();
        remote.device = device;
        String area = "";
        for (var entry : catalog) {
            if (!entry.id().startsWith("event.")) continue;
            var place = directory.place(entry.id());
            if (!place.device().equals(device)) continue;
            remote.name = place.deviceName().isBlank() ? entry.label() : place.deviceName();
            if (area.isBlank()) area = place.area();
            var types = new ArrayList<String>();
            var listed = directory.attributesOf(entry.id()).optJSONArray("event_types");
            if (listed != null) for (int i = 0; i < listed.length(); i++) types.add(listed.optString(i));
            remote.buttons.add(new RemoteAutomation.Button(entry.id(),
                    DeviceTypes.shortName(entry.label(), place.deviceName()), List.copyOf(types)));
        }
        if (!area.isBlank() && hasLights(area, directory, catalog)) remote.area = area;
        for (var button : remote.buttons) {
            boolean lower = DeviceTypes.lowers(button.label());
            for (var press : RemoteAutomation.presses(button)) {
                var action = switch (press) {
                    case PRESS -> lower ? RemoteAutomation.Action.DOWN : RemoteAutomation.Action.UP;
                    case DOUBLE -> lower ? RemoteAutomation.Action.MIN : RemoteAutomation.Action.MAX;
                    case HOLD -> lower ? RemoteAutomation.Action.GRADUAL_DOWN : RemoteAutomation.Action.GRADUAL_UP;
                };
                remote.steps.put(RemoteAutomation.key(button.entity(), press), new RemoteAutomation.Step(action, 10));
            }
        }
        return remote;
    }

    private static boolean hasLights(String area, HomeAssistant.Directory directory,
                                     List<HomeAssistant.AutomationEntity> catalog) {
        for (var entry : catalog) {
            if (entry.id().startsWith("light.") && directory.place(entry.id()).area().equals(area)) return true;
        }
        return false;
    }

    /** Adds the target and press controls to the page. */
    void render() {
        var place = remote.buttons.isEmpty() ? null : directory.place(remote.buttons.get(0).entity());
        if (place != null && !place.areaName().isBlank()) {
            var where = new TextView(activity);
            where.setText(activity.getString(R.string.remote_place, remote.name, place.areaName()));
            foreground(where);
            panel.content.addView(where);
        }
        section(panel.section(R.string.remote_lights));
        var target = panel.automationField(0, view -> chooseTarget((Button) view));
        target.setText(targetLabel());
        var onlyOn = checkBox(R.string.remote_only_on);
        onlyOn.setChecked(remote.onlyOn);
        onlyOn.setOnCheckedChangeListener((view, checked) -> remote.onlyOn = checked);
        panel.content.addView(onlyOn);
        section(panel.section(R.string.remote_presses));
        for (var button : remote.buttons) {
            var presses = RemoteAutomation.presses(button);
            if (presses.isEmpty()) continue;
            var heading = new TextView(activity);
            heading.setText(button.label());
            heading.setTextSize(16);
            heading.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
            heading.setPadding(0, Math.round(12 * density()), 0, 0);
            foreground(heading);
            panel.content.addView(heading);
            for (var press : presses) addPress(button, press);
        }
    }

    private void addPress(RemoteAutomation.Button button, RemoteAutomation.Press press) {
        String key = RemoteAutomation.key(button.entity(), press);
        var check = checkBox(switch (press) {
            case PRESS -> R.string.remote_press;
            case DOUBLE -> R.string.remote_double;
            case HOLD -> R.string.remote_hold;
        });
        panel.content.addView(check);
        var action = panel.automationField(0, view -> chooseAction(key, press, (Button) view));
        var current = remote.steps.get(key);
        check.setChecked(current != null);
        action.setVisibility(current == null ? View.GONE : View.VISIBLE);
        if (current != null) action.setText(stepLabel(current));
        check.setOnCheckedChangeListener((view, checked) -> {
            if (checked && !remote.steps.containsKey(key)) {
                boolean lower = DeviceTypes.lowers(button.label());
                var suggested = switch (press) {
                    case PRESS -> lower ? RemoteAutomation.Action.DOWN : RemoteAutomation.Action.UP;
                    case DOUBLE -> lower ? RemoteAutomation.Action.MIN : RemoteAutomation.Action.MAX;
                    case HOLD -> lower ? RemoteAutomation.Action.GRADUAL_DOWN : RemoteAutomation.Action.GRADUAL_UP;
                };
                remote.steps.put(key, new RemoteAutomation.Step(suggested, 10));
            } else if (!checked) remote.steps.remove(key);
            var step = remote.steps.get(key);
            action.setVisibility(step == null ? View.GONE : View.VISIBLE);
            if (step != null) action.setText(stepLabel(step));
        });
    }

    private record Target(String area, String light, String label) {}

    private List<Target> targets() {
        var found = new ArrayList<Target>();
        var areas = new LinkedHashMap<String, String>();
        for (var entry : catalog) {
            if (!entry.id().startsWith("light.")) continue;
            var place = directory.place(entry.id());
            if (!place.area().isBlank()) areas.put(place.area(), place.areaName());
        }
        for (var area : areas.entrySet()) {
            found.add(new Target(area.getKey(), "", activity.getString(R.string.remote_area_lights, area.getValue())));
        }
        for (var entry : catalog) {
            if (!entry.id().startsWith("light.")) continue;
            String area = directory.place(entry.id()).areaName();
            found.add(new Target("", entry.id(), area.isBlank() ? entry.label() : entry.label() + " · " + area));
        }
        return found;
    }

    private String targetLabel() {
        if (!remote.area.isBlank()) {
            String name = directory.areaNames().getOrDefault(remote.area, remote.area);
            return activity.getString(R.string.remote_area_lights, name);
        }
        if (remote.lights.size() == 1) {
            for (var entry : catalog) if (entry.id().equals(remote.lights.get(0))) return entry.label();
        }
        if (!remote.lights.isEmpty()) return activity.getResources().getQuantityString(R.plurals.remote_some_lights,
                remote.lights.size(), remote.lights.size());
        return activity.getString(R.string.remote_choose_lights);
    }

    private void chooseTarget(Button button) {
        var options = targets();
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.remote_lights, true);
        if (options.isEmpty()) body.status().setText(R.string.automation_no_entities);
        for (var option : options) {
            body.compactAction(body.content, 0, view -> {
                remote.area = option.area();
                remote.lights = option.light().isBlank() ? new ArrayList<>() : new ArrayList<>(List.of(option.light()));
                button.setText(targetLabel());
                dialog.dismiss();
            }).setText(option.label());
        }
        body.navigationAction(R.string.setup_guide_back, view -> dialog.dismiss());
        body.showCompactDialog(dialog);
    }

    private void chooseAction(String key, RemoteAutomation.Press press, Button field) {
        var current = remote.steps.get(key);
        var chosen = new RemoteAutomation.Step[]{current};
        var dialog = new Dialog(activity);
        var body = new NordicPanel(activity, R.string.automation_then, true);
        var grid = new LinearLayout(activity);
        grid.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(grid);
        var actions = new ArrayList<RemoteAutomation.Action>(List.of(RemoteAutomation.Action.ON,
                RemoteAutomation.Action.OFF, RemoteAutomation.Action.UP, RemoteAutomation.Action.DOWN,
                RemoteAutomation.Action.MAX, RemoteAutomation.Action.MIN));
        if (press == RemoteAutomation.Press.HOLD) {
            actions.add(RemoteAutomation.Action.GRADUAL_UP);
            actions.add(RemoteAutomation.Action.GRADUAL_DOWN);
        }
        var amount = new LinearLayout(activity);
        amount.setOrientation(LinearLayout.HORIZONTAL);
        var less = body.compactAction(amount, 0, null);
        var value = body.compactAction(amount, 0, null);
        var more = body.compactAction(amount, 0, null);
        less.setText("−");
        more.setText("+");
        less.setContentDescription(activity.getString(R.string.remote_less));
        more.setContentDescription(activity.getString(R.string.remote_more));
        value.setClickable(false);
        value.setFocusable(false);
        Runnable refresh = () -> {
            boolean percent = hasPercent(chosen[0].action());
            amount.setVisibility(percent ? View.VISIBLE : View.GONE);
            value.setText(activity.getString(R.string.remote_percent, chosen[0].percent()));
            for (int row = 0; row < grid.getChildCount(); row++) {
                var cells = (LinearLayout) grid.getChildAt(row);
                for (int i = 0; i < cells.getChildCount(); i++) {
                    if (cells.getChildAt(i) instanceof Button tile) {
                        tile.setSelected(tile.getTag() == chosen[0].action());
                        tile.setActivated(tile.getTag() == chosen[0].action());
                        tile.setTypeface(android.graphics.Typeface.DEFAULT, tile.getTag() == chosen[0].action()
                                ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
                    }
                }
            }
        };
        body.showMenuTiles(grid, actions, this::actionLabel, action -> {
            chosen[0] = new RemoteAutomation.Step(action, chosen[0].percent());
            refresh.run();
        });
        for (int row = 0, index = 0; row < grid.getChildCount(); row++) {
            var cells = (LinearLayout) grid.getChildAt(row);
            for (int i = 0; i < cells.getChildCount(); i++) {
                if (cells.getChildAt(i) instanceof Button tile && index < actions.size()) tile.setTag(actions.get(index++));
            }
        }
        less.setOnClickListener(view -> {
            chosen[0] = new RemoteAutomation.Step(chosen[0].action(), Math.max(5, chosen[0].percent() - 5));
            refresh.run();
        });
        more.setOnClickListener(view -> {
            chosen[0] = new RemoteAutomation.Step(chosen[0].action(), Math.min(50, chosen[0].percent() + 5));
            refresh.run();
        });
        var amountLabel = new TextView(activity);
        amountLabel.setText(R.string.remote_amount);
        amountLabel.setPadding(0, Math.round(12 * density()), 0, 0);
        body.content.addView(amountLabel);
        body.content.addView(amount);
        amount.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                amountLabel.setVisibility(amount.getVisibility()));
        body.primaryAction(R.string.remote_done, view -> {
            remote.steps.put(key, chosen[0]);
            field.setText(stepLabel(chosen[0]));
            dialog.dismiss();
        });
        body.navigationAction(R.string.setup_guide_back, view -> dialog.dismiss());
        refresh.run();
        amountLabel.setVisibility(amount.getVisibility());
        body.showCompactDialog(dialog);
    }

    private static boolean hasPercent(RemoteAutomation.Action action) {
        return switch (action) {
            case UP, DOWN, GRADUAL_UP, GRADUAL_DOWN -> true;
            default -> false;
        };
    }

    private String actionLabel(RemoteAutomation.Action action) {
        return activity.getString(switch (action) {
            case ON -> R.string.remote_action_on;
            case OFF -> R.string.remote_action_off;
            case UP -> R.string.remote_action_up;
            case DOWN -> R.string.remote_action_down;
            case MAX -> R.string.remote_action_max;
            case MIN -> R.string.remote_action_min;
            case GRADUAL_UP -> R.string.remote_action_gradual_up;
            case GRADUAL_DOWN -> R.string.remote_action_gradual_down;
        });
    }

    private String stepLabel(RemoteAutomation.Step step) {
        String label = actionLabel(step.action());
        return step.action() == RemoteAutomation.Action.UP || step.action() == RemoteAutomation.Action.DOWN
                ? label + " " + activity.getString(R.string.remote_percent, step.percent()) : label;
    }

    private CheckBox checkBox(int label) {
        var check = new CheckBox(activity);
        check.setText(label);
        check.setButtonTintList(android.content.res.ColorStateList.valueOf(
                activity.savedBackdrop() == 0 ? 0xff23395b : 0xfff8f3ec));
        check.setMinHeight(Math.round(44 * density()));
        if (activity.savedBackdrop() != 0) panel.foregroundText(check);
        return check;
    }

    private void section(TextView label) {
        foreground(label);
    }

    private void foreground(TextView view) {
        if (activity.savedBackdrop() != 0) panel.foregroundText(view);
    }

    private float density() {
        return activity.getResources().getDisplayMetrics().density;
    }

    static String defaultName(RemoteAutomation remote, HomeAssistant.Directory directory) {
        if (remote.buttons.isEmpty()) return remote.name;
        String area = directory.place(remote.buttons.get(0).entity()).areaName();
        return area.isBlank() ? remote.name : remote.name + " · " + area;
    }
}
