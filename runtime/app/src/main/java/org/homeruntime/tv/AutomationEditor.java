package org.homeruntime.tv;

import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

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
    private TextView listAnchor;
    private TextView loadingList;
    private final android.os.Handler listUpdates = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final long LIST_REFRESH_MS = 20_000;
    private boolean loaded;
    private record TriggerKind(boolean automatic, long validUntil) {}
    private final java.util.Map<String, TriggerKind> triggerKinds = new java.util.HashMap<>();
    private boolean runInProgress;
    private String lastSavedId = "";
    private String searchText = "";
    private final java.util.List<java.util.function.Predicate<String>> filters = new ArrayList<>();

    AutomationEditor(HomeActivity activity, HomeAssistant assistant, Executor worker, Runnable back) {
        this.activity = activity;
        this.assistant = assistant;
        this.worker = worker;
        this.back = back;
    }

    void createForDevice(HomeAssistant.Device device) {
        screen(R.string.automation_create, back);
        status.setText(R.string.checking);
        finish(back);
        task(status, () -> {
            var entries = assistant.automationCatalog();
            var target = entries.stream().filter(entry -> entry.id().equals(device.id())).findFirst()
                    .orElseThrow(() -> new java.io.IOException("Automation target unavailable"));
            return () -> {
                catalog = entries;
                var config = new JSONObject(java.util.Map.of("alias", device.label()));
                controlForm(UUID.randomUUID().toString(), config,
                        new ControlDraft(target.id(), actionsFor(target).get(0)), back, true);
            };
        }, R.string.entity_error);
    }

    void showCached() {
        show();
    }

    android.os.Bundle saveVisibleList() {
        if (!loaded || status != listAnchor || !status.isAttachedToWindow()) return null;
        try {
            var entries = new JSONArray();
            for (var entry : catalog) {
                int group = manual.contains(entry) ? 1 : automatic.contains(entry) ? 2 : unclassified.contains(entry) ? 3 : 0;
                entries.put(new JSONObject().put("id", entry.id()).put("label", entry.label())
                        .put("state", entry.state()).put("config", entry.configId()).put("open", entry.canOpen()).put("group", group));
            }
            String encoded = entries.toString();
            if (encoded.length() > 100_000) return null;
            var saved = new android.os.Bundle();
            saved.putString("entries", encoded);
            saved.putString("search", searchText);
            var scroll = listScroll();
            if (scroll != null) saved.putInt("scroll", scroll.getScrollY());
            return saved;
        } catch (JSONException invalid) {
            return null;
        }
    }

    void restore(android.os.Bundle saved) {
        try {
            searchText = saved.getString("search", "");
            var entries = new JSONArray(saved.getString("entries", "[]"));
            var all = new ArrayList<HomeAssistant.AutomationEntity>();
            var manualEntries = new ArrayList<HomeAssistant.AutomationEntity>();
            var automaticEntries = new ArrayList<HomeAssistant.AutomationEntity>();
            var otherEntries = new ArrayList<HomeAssistant.AutomationEntity>();
            for (int i = 0; i < entries.length(); i++) {
                var item = entries.getJSONObject(i);
                var entry = new HomeAssistant.AutomationEntity(item.getString("id"), item.getString("label"),
                        item.getString("state"), item.getString("config"), item.getBoolean("open"));
                all.add(entry);
                switch (item.getInt("group")) {
                    case 1 -> manualEntries.add(entry);
                    case 2 -> automaticEntries.add(entry);
                    case 3 -> otherEntries.add(entry);
                    default -> { }
                }
            }
            catalog = all;
            manual = manualEntries;
            automatic = automaticEntries;
            unclassified = otherEntries;
            loaded = true;
            showList();
            var scroll = listScroll();
            if (scroll != null) scroll.post(() -> scroll.scrollTo(0, saved.getInt("scroll")));
        } catch (JSONException invalid) {
            show();
        }
    }

    private android.widget.ScrollView listScroll() {
        for (var parent = status.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof android.widget.ScrollView scroll) return scroll;
        }
        return null;
    }

    void show() {
        if (loaded) showList();
        else {
            screen(R.string.home_automations, back);
            status.setText(assistant == null ? R.string.setup_required : R.string.checking);
            finish(back);
            listAnchor = status;
        }
        refreshList(listAnchor);
    }

    private void scheduleListRefresh(TextView anchor) {
        listUpdates.removeCallbacksAndMessages(null);
        listUpdates.postDelayed(() -> {
            if (activity.isDestroyed() || status != anchor || !anchor.isAttachedToWindow()) return;
            if (activity.getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                refreshList(anchor);
            } else scheduleListRefresh(anchor);
        }, LIST_REFRESH_MS);
    }

    private void refreshList(TextView anchor) {
        if (assistant == null || loadingList == anchor) return;
        loadingList = anchor;
        String saved = lastSavedId;
        var lastManual = manual.stream().map(HomeAssistant.AutomationEntity::id).collect(java.util.stream.Collectors.toSet());
        var lastAutomatic = automatic.stream().map(HomeAssistant.AutomationEntity::id).collect(java.util.stream.Collectors.toSet());
        worker.execute(() -> {
            List<HomeAssistant.AutomationEntity> entries = null;
            var manualEntries = new ArrayList<HomeAssistant.AutomationEntity>();
            var automaticEntries = new ArrayList<HomeAssistant.AutomationEntity>();
            var unclassifiedEntries = new ArrayList<HomeAssistant.AutomationEntity>();
            try {
                entries = assistant.automationCatalog();
                for (int attempt = 0; !saved.isEmpty() && attempt < 3
                        && entries.stream().noneMatch(entry -> HomeAssistant.isAutomation(entry.id())
                                && saved.equals(entry.configId())); attempt++) {
                    Thread.sleep(350L * (attempt + 1));
                    entries = assistant.automationCatalog();
                }
                for (var entry : entries) {
                    if (!HomeAssistant.isAutomation(entry.id())) continue;
                    try {
                        if (entry.configId().isEmpty()) {
                            unclassifiedEntries.add(entry);
                            continue;
                        }
                        long now = android.os.SystemClock.elapsedRealtime();
                        var kind = triggerKinds.get(entry.configId());
                        if (kind == null || now >= kind.validUntil()) {
                            var triggers = configuredTriggers(assistant.automationConfig(entry.configId()));
                            if (triggers == null) {
                                unclassifiedEntries.add(entry);
                                continue;
                            }
                            kind = new TriggerKind(triggers.length() != 0, now + 60_000);
                            triggerKinds.put(entry.configId(), kind);
                        }
                        (kind.automatic() ? automaticEntries : manualEntries).add(entry);
                    } catch (java.io.IOException | JSONException error) {
                        if (lastManual.contains(entry.id())) manualEntries.add(entry);
                        else if (lastAutomatic.contains(entry.id())) automaticEntries.add(entry);
                        else unclassifiedEntries.add(entry);
                    }
                }
            } catch (java.io.IOException | JSONException ignored) {
                entries = null;
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                entries = null;
            }
            var latest = entries;
            activity.runOnUiThread(() -> {
                if (loadingList == anchor) loadingList = null;
                if (activity.isDestroyed() || anchor != listAnchor || status != anchor || !anchor.isAttachedToWindow()) return;
                if (latest == null) {
                    if (!loaded) updateListStatus(anchor, R.string.entity_error);
                    scheduleListRefresh(anchor);
                    return;
                }
                boolean changed = !loaded || !manual.equals(manualEntries) || !automatic.equals(automaticEntries)
                        || !unclassified.equals(unclassifiedEntries) || !saved.isEmpty();
                catalog = latest;
                manual = manualEntries;
                automatic = automaticEntries;
                unclassified = unclassifiedEntries;
                loaded = true;
                if (changed) {
                    var previous = listScroll();
                    int y = previous == null ? 0 : previous.getScrollY();
                    showList();
                    var current = listScroll();
                    if (current != null) current.post(() -> current.scrollTo(0, y));
                } else scheduleListRefresh(anchor);
            });
        });
    }

    private static void updateListStatus(TextView view, int message) {
        if (message != 0) view.setText(message);
        view.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
    }

    private void showList() {
        screen(R.string.home_automations, back);
        listAnchor = status;
        var create = panel.headerAction(R.string.automation_create, R.drawable.ic_home_add,
                view -> controlForm(UUID.randomUUID().toString(), new JSONObject(), null, this::showList));
        updateListStatus(status, 0);
        if (!lastSavedId.isEmpty()) {
            boolean available = catalog.stream().anyMatch(entry -> HomeAssistant.isAutomation(entry.id())
                    && lastSavedId.equals(entry.configId()));
            updateListStatus(status, available ? R.string.automation_saved : R.string.automation_saved_pending);
            if (available) lastSavedId = "";
        } else if (manual.isEmpty() && automatic.isEmpty() && unclassified.isEmpty()) {
            updateListStatus(status, R.string.home_automations_empty);
        }
        filters.clear();
        var starting = withLeavingHome();
        var search = field(R.string.automation_search, false);
        search.setSingleLine(true);
        if (searchText.isEmpty()) {
            search.setVisibility(View.GONE);
            androidx.core.view.OneShotPreDrawListener.add(panel.content, () -> {
                var scroll = listScroll();
                if (scroll != null && (scroll.canScrollVertically(1) || scroll.canScrollVertically(-1))) {
                    search.setVisibility(View.VISIBLE);
                }
            });
        }
        search.setText(searchText);
        search.setSelection(search.length());
        showGroup(R.string.automation_automatic_controls, starting);
        showGroup(R.string.automation_manual_controls, manual);
        showGroup(R.string.automation_other_controls, unclassified);
        var empty = panel.status();
        if (activity.savedBackdrop() != 0) panel.foregroundText(empty);
        empty.setText(R.string.automation_no_matches);
        applySearch(empty);
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(android.text.Editable s) {
                if (!search.isAttachedToWindow()) return;
                searchText = s.toString();
                applySearch(empty);
            }
        });
        finish(back);
        scheduleListRefresh(listAnchor);
        if (activity.isTvClient()) {
            create.setFocusableInTouchMode(true);
            create.post(create::requestFocus);
        }
    }

    /** The ready-made «Al salir de casa» card goes first, also before it exists in Home Assistant. */
    private List<HomeAssistant.AutomationEntity> withLeavingHome() {
        var items = new ArrayList<>(automatic);
        var saved = catalog.stream().filter(entry -> LeavingHome.ID.equals(entry.configId())).findFirst().orElse(null);
        if (saved == null) {
            items.add(0, new HomeAssistant.AutomationEntity("automation." + LeavingHome.ID,
                    activity.getString(R.string.leaving_title), "off", LeavingHome.ID, false));
        } else if (items.remove(saved)) items.add(0, saved);
        return items;
    }

    private void openLeavingHome(boolean created, Runnable previous) {
        var feedback = status;
        task(feedback, () -> {
            var config = created ? assistant.automationConfig(LeavingHome.ID) : new JSONObject();
            var choices = created ? LeavingHome.read(config) : new LeavingHome();
            var replaced = choices == null ? List.<HomeAssistant.AutomationEntity>of() : otherLeavingNotices();
            var objects = activity.isPhoneClient() ? NovaLocate.list(activity, null, null, null) : null;
            // After reinstalling Hogar, opening the form is enough to follow them again.
            if (objects != null && created && choices != null) Locators.followLeaving(activity, choices.locators);
            return () -> {
                if (choices == null) {
                    // Rewritten by hand in Home Assistant: the general editor keeps those changes.
                    catalog.stream().filter(entry -> LeavingHome.ID.equals(entry.configId())).findFirst()
                            .ifPresent(entry -> editGraphically(entry, config));
                } else leavingForm(config, choices, replaced, objects, previous);
            };
        }, R.string.automation_read_error);
    }

    private List<HomeAssistant.AutomationEntity> otherLeavingNotices() {
        var found = new ArrayList<HomeAssistant.AutomationEntity>();
        for (var entry : catalog) {
            if (!HomeAssistant.isAutomation(entry.id()) || !"on".equals(entry.state())
                    || entry.configId().isEmpty() || LeavingHome.ID.equals(entry.configId())) continue;
            try {
                if (LeavingHome.asksAboutLights(assistant.automationConfig(entry.configId()))) found.add(entry);
            } catch (java.io.IOException | JSONException unreadable) {
                // An automation that cannot be read is left alone.
            }
        }
        return found;
    }

    private void leavingForm(JSONObject config, LeavingHome choices,
                             List<HomeAssistant.AutomationEntity> replaced,
                             List<NovaLocate.Item> objects, Runnable previous) {
        screen(R.string.leaving_title, previous);
        NordicPanel.hideWhenEmpty(status);
        panel.switchCard(R.drawable.ic_home_bulb, R.string.leaving_lights_row, choices.lights, null,
                (view, checked) -> choices.lights = checked).setText(R.string.leaving_lights_detail);
        var available = new java.util.LinkedHashMap<String, String>();
        for (var entry : choices(config)) if (LeavingHome.isOutlet(entry.id())) available.put(entry.id(), entry.label());
        if (!available.isEmpty()) {
            choiceCard(R.drawable.ic_home_outlet, R.string.leaving_outlets_row, available, choices.outlets,
                    () -> activity.getResources().getQuantityString(R.plurals.leaving_outlets_chosen,
                            choices.outlets.size(), choices.outlets.size()), () -> {});
        }
        if (catalog.stream().anyMatch(entry -> HomeAssistant.isLock(entry.id()))) {
            panel.switchCard(R.drawable.ic_home_lock, R.string.leaving_doors_row, choices.doors, null,
                    (view, checked) -> choices.doors = checked).setText(R.string.leaving_doors_detail);
        } else choices.doors = false;
        var empty = new TextView[1];
        Runnable explain = () -> {
            if (empty[0] != null) empty[0].setText(choices.locators.isEmpty() ? R.string.leaving_empty_detail
                    : R.string.leaving_empty_locators);
        };
        if (objects != null) {
            if (objects.isEmpty() && choices.locators.isEmpty()) {
                var card = panel.settingsCard(0);
                panel.infoRow(card, activity.getText(R.string.leaving_locators_row),
                        activity.getText(R.string.leaving_locators_none), R.string.leaving_locators_open, false, view -> {
                            var open = NovaLocate.open(activity);
                            if (open != null) activity.startActivity(open);
                        });
            } else {
                var names = new java.util.LinkedHashMap<>(choices.locatorNames);
                for (var item : objects) names.put(item.key(), item.name());
                choices.locatorNames.putAll(names);
                choiceCard(R.drawable.ic_robot_pin, R.string.leaving_locators_row, names, choices.locators,
                        () -> choices.locators.stream().map(names::get).sorted(String.CASE_INSENSITIVE_ORDER)
                                .collect(java.util.stream.Collectors.joining(", ")), explain);
            }
        }
        empty[0] = panel.switchCard(R.drawable.ic_home_phone, R.string.leaving_empty_row, choices.onlyWhenEmpty, null,
                (view, checked) -> choices.onlyWhenEmpty = checked);
        explain.run();
        if (!replaced.isEmpty()) {
            var note = panel.status();
            if (activity.savedBackdrop() != 0) panel.foregroundText(note);
            note.setText(activity.getString(R.string.leaving_replaces, replaced.stream()
                    .map(entry -> "«" + entry.label() + "»").collect(java.util.stream.Collectors.joining(", "))));
        }
        panel.automationSave(view -> {
            if (choices.empty()) {
                updateListStatus(status, R.string.leaving_choose_something);
                status.announceForAccessibility(status.getText());
                return;
            }
            try {
                var updated = choices.applyTo(config, activity.getString(R.string.leaving_title),
                        activity.getString(R.string.leaving_description));
                saveLeavingHome(updated, replaced, objects == null ? null : List.copyOf(choices.locators), (Button) view);
            } catch (JSONException invalid) {
                updateListStatus(status, R.string.automation_check_fields);
            }
        });
        finish(previous);
    }

    private void saveLeavingHome(JSONObject config, List<HomeAssistant.AutomationEntity> replaced,
                                 List<String> locators, Button button) {
        button.setEnabled(false);
        updateListStatus(status, R.string.automation_saving);
        task(status, () -> {
            assistant.saveAutomation(LeavingHome.ID, config);
            if (locators != null) Locators.followLeaving(activity, locators);
            for (var entry : replaced) assistant.setAutomationEnabled(entry.id(), false);
            triggerKinds.remove(LeavingHome.ID);
            return () -> {
                lastSavedId = LeavingHome.ID;
                show();
                activity.ensureHomeZoneReporting();
            };
        }, R.string.automation_write_error, button);
    }

    /** A switch that stands for a list of choices: turning it on opens the list, turning it off clears it. */
    private void choiceCard(int icon, int label, java.util.Map<String, String> options, java.util.Set<String> chosen,
                            java.util.function.Supplier<String> summary, Runnable changed) {
        var toggle = new android.widget.CompoundButton[1];
        var detail = new TextView[1];
        Runnable refresh = () -> {
            detail[0].setText(chosen.isEmpty() ? activity.getString(R.string.leaving_outlets_choose) : summary.get());
            if (toggle[0] != null && toggle[0].isChecked() == chosen.isEmpty()) toggle[0].setChecked(!chosen.isEmpty());
            changed.run();
        };
        Runnable choose = () -> chooseFrom(label, options, chosen, refresh);
        detail[0] = panel.switchCard(icon, label, !chosen.isEmpty(), choose, (view, checked) -> {
            toggle[0] = view;
            if (checked && chosen.isEmpty()) choose.run();
            else if (!checked && !chosen.isEmpty()) {
                chosen.clear();
                refresh.run();
            }
        });
        toggle[0] = (android.widget.CompoundButton) ((android.view.ViewGroup) detail[0].getParent().getParent())
                .getChildAt(2);
        refresh.run();
    }

    private void chooseFrom(int title, java.util.Map<String, String> available, java.util.Set<String> chosen, Runnable changed) {
        var dialog = new android.app.Dialog(activity);
        var options = new NordicPanel(activity, title, true);
        var card = options.settingsCard(0);
        for (var entry : available.entrySet()) {
            options.switchRow(card, entry.getValue(), chosen.contains(entry.getKey()), (view, checked) -> {
                if (checked) chosen.add(entry.getKey());
                else chosen.remove(entry.getKey());
            });
        }
        options.navigationAction(R.string.setup_guide_back, view -> dialog.dismiss());
        dialog.setOnDismissListener(closed -> changed.run());
        options.showCompactDialog(dialog);
    }

    private void showGroup(int heading, List<HomeAssistant.AutomationEntity> items) {
        if (items.isEmpty()) return;
        var label = panel.section(heading);
        if (activity.savedBackdrop() != 0) panel.foregroundText(label);
        var grid = new android.widget.LinearLayout(activity);
        grid.setOrientation(android.widget.LinearLayout.VERTICAL);
        panel.content.addView(grid);
        var cards = new ArrayList<View>();
        var layout = panel;
        for (var item : items) {
            if (LeavingHome.ID.equals(item.configId())) {
                boolean created = catalog.stream().anyMatch(entry -> LeavingHome.ID.equals(entry.configId()));
                Runnable open = () -> openLeavingHome(created, this::showList);
                cards.add(panel.automationTile(item, R.string.leaving_card_detail, open,
                        created ? () -> details(item) : open, button -> {
                            if (created) changeEnabled(item, button);
                            else {
                                button.setChecked(false);
                                open.run();
                            }
                        }));
                continue;
            }
            cards.add(panel.automationTile(item, () -> {
                if (item.configId().isEmpty()) details(item);
                else editItem(item);
            }, () -> details(item), button -> changeEnabled(item, button)));
        }
        filters.add(query -> {
            var results = new ArrayList<View>();
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                if (normalized(item.label() + " " + item.id()).contains(query)) results.add(cards.get(i));
            }
            layout.automationGrid(grid, results);
            label.setVisibility(results.isEmpty() ? View.GONE : View.VISIBLE);
            grid.setVisibility(label.getVisibility());
            return !results.isEmpty();
        });
    }

    static String normalized(String text) {
        return java.text.Normalizer.normalize(text.strip().toLowerCase(java.util.Locale.ROOT),
                java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
    }

    private void applySearch(TextView empty) {
        String query = normalized(searchText);
        boolean found = false;
        for (var filter : filters) found |= filter.test(query);
        empty.setVisibility(found ? View.GONE : View.VISIBLE);
    }

    private void editItem(HomeAssistant.AutomationEntity entry) {
        var feedback = status;
        task(feedback, () -> {
            JSONObject config = assistant.automationConfig(entry.configId());
            return () -> editGraphically(entry, config);
        }, R.string.automation_read_error);
    }

    private void changeEnabled(HomeAssistant.AutomationEntity item, android.widget.CompoundButton button) {
        boolean enable = button.isChecked();
        button.setEnabled(false);
        var anchor = status;
        worker.execute(() -> {
            try {
                assistant.setAutomationEnabled(item.id(), enable);
                activity.runOnUiThread(() -> {
                    if (activity.usesConnection(assistant))
                        DoorRules.refresh(activity, assistant, activity.dashboardScope(), true);
                    if (anchor.isAttachedToWindow() && anchor == listAnchor) {
                        button.setEnabled(true);
                        refreshList(anchor);
                    }
                });
            } catch (Exception error) {
                Diagnostics.record(activity, "automation_operation_failed");
                activity.runOnUiThread(() -> {
                    if (!button.isAttachedToWindow()) return;
                    button.setChecked(!enable);
                    button.setEnabled(true);
                    updateListStatus(anchor, R.string.automation_write_error);
                });
            }
        });
    }

    private static JSONArray block(JSONObject config, String current, String legacy) {
        Object value = config.has(current) ? config.opt(current) : config.opt(legacy);
        if (value instanceof JSONArray list) return list;
        if (value instanceof JSONObject item) return new JSONArray().put(item);
        return null;
    }

    private static JSONArray configuredTriggers(JSONObject config) {
        if (!config.has("triggers") && !config.has("trigger")) {
            return config.has("use_blueprint") ? null : new JSONArray();
        }
        return block(config, "triggers", "trigger");
    }

    private void details(HomeAssistant.AutomationEntity entry) {
        screen(R.string.home_automations, this::showList);
        status.setText(entry.label());
        if (!entry.configId().isEmpty()) {
            panel.action(R.string.automation_trace, view -> activity.openAutomationTrace(entry.configId()));
            panel.primaryAction(R.string.home_edit_automations, view -> {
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
                    return () -> {
                        DoorRules.refresh(activity, assistant, activity.dashboardScope(), true);
                        show();
                    };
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
            authorizeRun(entry, status);
        }).setFilterTouchesWhenObscured(true);
        var cancel = confirmation.navigationAction(R.string.setup_guide_back, view -> dialog.dismiss());
        confirmation.showCompactDialog(dialog);
        cancel.requestFocus();
    }

    private void authorizeRun(HomeAssistant.AutomationEntity entry, TextView anchor) {
        if (runInProgress) return;
        runInProgress = true;
        worker.execute(() -> {
            JSONObject config = null;
            if (!entry.configId().isEmpty()) try {
                config = assistant.automationConfig(entry.configId());
            } catch (java.io.IOException | JSONException unavailable) { }
            var data = config;
            activity.runOnUiThread(() -> {
                runInProgress = false;
                if (activity.isDestroyed() || !anchor.isAttachedToWindow()) return;
                var draft = data == null ? null : editableControl(data);
                boolean knownSafe = draft != null && switch (draft.service()) {
                    case "lock.lock", "light.turn_on", "light.turn_off", "switch.turn_on", "switch.turn_off",
                            "fan.turn_on", "fan.turn_off", "input_boolean.turn_on", "input_boolean.turn_off" -> true;
                    default -> false;
                };
                Runnable run = () -> runAutomation(entry, anchor);
                if (knownSafe) run.run();
                else {
                    String target = draft != null && HomeAssistant.isLock(draft.entity()) ? draft.entity() : "";
                    var device = new HomeAssistant.Device(target, entry.label(), "", null, false);
                    activity.authorizeSensitiveAction(assistant, device, R.string.home_automation_run,
                            R.string.home_automation_run, run);
                }
            });
        });
    }

    private void runAutomation(HomeAssistant.AutomationEntity entry, TextView anchor) {
        if (runInProgress) return;
        runInProgress = true;
        worker.execute(() -> {
            boolean sent = false;
            try {
                assistant.triggerAutomation(entry.id());
                sent = true;
            } catch (java.io.IOException | JSONException ignored) { }
            boolean accepted = sent;
            activity.runOnUiThread(() -> {
                runInProgress = false;
                if (activity.isDestroyed() || !anchor.isAttachedToWindow()) return;
                updateListStatus(anchor, accepted ? R.string.automation_execution_requested : R.string.nfc_action_failed);
                anchor.announceForAccessibility(anchor.getText());
            });
        });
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
        options.navigationAction(R.string.setup_guide_back, view -> dialog.dismiss());
        options.showCompactDialog(dialog);
    }

    private static final String COMBINED_LOCK_ALIAS = "Unlock and open";

    private record ControlDraft(String entity, String service) {}

    private ControlDraft editableControl(JSONObject config) {
        if (config.has("use_blueprint") || configuredTriggers(config) == null) return null;
        var steps = block(config, "actions", "action");
        if (steps == null || steps.length() < 1 || steps.length() > 2) return null;
        var step = steps.optJSONObject(steps.length() - 1);
        if (step == null) return null;
        boolean combinedLockAction = steps.length() == 1 && step.length() == 3
                && "lock.open".equals(step.optString("action", step.optString("service")))
                && COMBINED_LOCK_ALIAS.equals(step.optString("alias"));
        if (step.length() != 2 && !combinedLockAction) return null;
        var target = step.optJSONObject("target");
        if (target == null || target.length() != 1) return null;
        String entity = target.optString("entity_id");
        String service = step.optString("action", step.optString("service"));
        int dot = entity.indexOf('.');
        if (dot < 1 || !catalog.stream().anyMatch(entry -> entry.id().equals(entity))) return null;
        String domain = entity.substring(0, dot);
        if (!(service.startsWith(domain + ".") && switch (service) {
            case "lock.unlock", "lock.lock", "lock.open", "light.turn_on", "light.turn_off", "switch.turn_on", "switch.turn_off",
                    "fan.turn_on", "fan.turn_off", "input_boolean.turn_on", "input_boolean.turn_off",
                    "scene.turn_on", "script.turn_on" -> true;
            default -> false;
        })) return null;
        if (steps.length() == 2) {
            var first = steps.optJSONObject(0);
            if (first == null) return null;
            var firstTarget = first.optJSONObject("target");
            if (service.equals("lock.open") && first.length() == 2
                    && "lock.unlock".equals(first.optString("action", first.optString("service")))
                    && firstTarget != null && firstTarget.length() == 1 && entity.equals(firstTarget.optString("entity_id"))) {
                return new ControlDraft(entity, "lock.unlock_and_open");
            }
            if (!service.equals("lock.unlock") || first.length() != 3
                    || !"state".equals(first.optString("condition")) || !"locked".equals(first.optString("state"))
                    || !entity.equals(first.optString("entity_id"))) return null;
        }
        return new ControlDraft(entity, combinedLockAction ? "lock.unlock_and_open" : service);
    }

    private void editGraphically(HomeAssistant.AutomationEntity entry, JSONObject config) {
        Runnable previous = () -> details(entry);
        if (LeavingHome.ID.equals(entry.configId()) && config.optJSONObject("variables") != null
                && config.optJSONObject("variables").has("al_salir")) {
            openLeavingHome(true, previous);
            return;
        }
        if (RemoteAutomation.isRemote(config)) {
            remoteForm(entry.configId(), config, RemoteAutomation.read(config), null, previous);
            return;
        }
        var draft = editableControl(config);
        if (draft != null) {
            controlForm(entry.configId(), config, draft, previous);
            return;
        }
        screen(R.string.home_edit_automations, previous);
        status.setText(R.string.automation_graphical_limited);
        NordicPanel.hideWhenEmpty(status);
        var name = field(R.string.automation_name, false);
        name.setText(config.optString("alias", entry.label()));
        section(R.string.automation_when);
        JSONArray starts = configuredTriggers(config);
        var triggerEditor = config.has("use_blueprint") || starts == null ? null
                : new AutomationTriggerEditor(activity, assistant, worker, choices(config), panel, starts);
        if (triggerEditor != null) {
            triggerEditor.setRemoteEditor((device, directory) -> remoteForm(entry.configId(),
                    withAlias(config, input(name)), RemoteAutomationForm.create(device, directory, choices(config)),
                    directory, previous));
        }
        if (triggerEditor == null) summarize(starts, "trigger", "platform");
        else if (activity.isPhoneClient() && DoorProximity.supported(activity)) {
            var form = panel;
            triggerEditor.setBluetoothProximity(() -> bluetoothProximity(null, form, previous, triggerEditor));
            triggerEditor.addMotionPermissionControl();
        }
        section(R.string.automation_condition);
        var conditions = conditionEditor(config);
        section(R.string.automation_then);
        summarize(block(config, "actions", "action"), "action", "service");
        panel.automationSave(view -> {
            try {
                if (input(name).isEmpty()) {
                    status.setText(R.string.automation_check_fields);
                    return;
                }
                var updated = new JSONObject(config.toString());
                updated.remove("id");
                String label = input(name);
                if (conditions != null) conditions.saveInto(updated);
                if (triggerEditor != null) {
                    updated.remove("trigger");
                    updated.put("triggers", triggerEditor.value());
                }
                save(entry.configId(), updated.put("alias", label), (Button) view,
                        triggerEditor == null ? this::show : triggerEditor.afterSave(label, this::show));
            } catch (org.json.JSONException invalid) {
                status.setText(R.string.automation_check_fields);
            }
        });
        panel.advancedEditor(view -> advanced(entry.configId(), config, () -> editGraphically(entry, config)));
        finish(previous);
    }

    private void summarize(JSONArray items, String key, String legacy) {
        if (items == null || items.length() == 0) return;
        for (int i = 0; i < items.length(); i++) {
            var item = items.optJSONObject(i);
            if (item == null) continue;
            var label = panel.status();
            String alias = item.optString("alias").strip();
            String type = item.optString(key, item.optString(legacy));
            label.setText(activity.getString(R.string.step_numbered, i + 1, alias.isEmpty() ? stepName(item, type) : alias));
            if (activity.savedBackdrop() != 0) panel.foregroundText(label);
        }
    }

    private String stepName(JSONObject item, String type) {
        if (type.equals("light.turn_off")) return activity.getString(R.string.step_lights_off);
        if (type.equals("light.turn_on")) return activity.getString(R.string.step_lights_on);
        if (type.startsWith("lock.") && List.of("lock.unlock", "lock.lock", "lock.open", "lock.unlock_and_open").contains(type))
            return activity.getString(actionLabel(type));
        if (!type.isBlank()) return type.replace('_', ' ');
        if (HomeSocket.LEAVING_NOTICE.equals(item.optString("event"))) return activity.getString(R.string.step_light_notice);
        if (item.has("wait_for_trigger") || item.has("wait_template")) {
            String timeout = item.optString("timeout");
            return activity.getString(R.string.step_wait) + (timeout.matches("[0-9]+:[0-9]{2}:[0-9]{2}") ? " · " + timeout : "");
        }
        for (var key : List.of("variables","event","condition","delay","choose","if","repeat","parallel","sequence","stop")) {
            if (item.has(key)) return activity.getString(switch (key) {
                case "variables" -> R.string.step_variables;
                case "event" -> R.string.step_event;
                case "condition" -> R.string.step_condition;
                case "delay" -> R.string.step_delay;
                case "choose", "if" -> R.string.step_choose;
                case "repeat" -> R.string.step_repeat;
                case "parallel" -> R.string.step_parallel;
                case "sequence" -> R.string.step_sequence;
                default -> R.string.step_stop;
            });
        }
        return activity.getString(R.string.step_custom);
    }

    private void controlForm(String id, JSONObject config, ControlDraft draft, Runnable previous) {
        controlForm(id, config, draft, previous, draft == null);
    }

    private void controlForm(String id, JSONObject config, ControlDraft draft, Runnable previous, boolean creating) {
        screen(creating ? R.string.automation_create : R.string.home_edit_automations, previous);
        NordicPanel.hideWhenEmpty(status);
        var name = field(R.string.automation_name, false);
        name.setText(config.optString("alias"));
        section(R.string.automation_when);
        var triggers = new AutomationTriggerEditor(activity, assistant, worker, choices(config), panel,
                configuredTriggers(config));
        if (activity.isPhoneClient() && DoorProximity.supported(activity)) triggers.addMotionPermissionControl();
        triggers.setRemoteEditor((device, directory) -> remoteForm(id, withAlias(config, input(name)),
                RemoteAutomationForm.create(device, directory, choices(config)), directory, previous));
        section(R.string.automation_condition);
        var conditions = conditionEditor(config);
        section(R.string.automation_then);
        var targets = choices(config).stream().filter(entry -> switch (domain(entry)) {
            case "lock", "light", "switch", "fan", "input_boolean", "scene", "script" -> true;
            default -> false;
        }).collect(java.util.stream.Collectors.toList());
        Picker target = picker(R.string.automation_select_device, targets, false);
        String[] service = {""};
        Button action = panel.automationField(R.string.automation_add_action, view -> {
            if (target.value == null) return;
            List<String> services = actionsFor(target.value);
            CharSequence[] labels = services.stream().map(value -> activity.getText(actionLabel(value)))
                    .toArray(CharSequence[]::new);
            chooseOption(R.string.automation_then, labels, index -> {
                service[0] = services.get(index);
                ((Button) view).setText(actionLabel(service[0]));
            });
        });
        action.setEnabled(false);
        var form = panel;
        if (activity.isPhoneClient() && DoorProximity.supported(activity)) {
            triggers.setBluetoothProximity(() -> bluetoothProximity(target.value, form, previous, triggers));
        }
        target.changed = () -> {
            List<String> services = actionsFor(target.value);
            service[0] = services.get(0);
            action.setEnabled(services.size() > 1);
            action.setText(actionLabel(service[0]));
        };
        if (draft != null) {
            targets.stream().filter(entry -> entry.id().equals(draft.entity())).findFirst().ifPresent(target::select);
            if (target.value != null) {
                service[0] = draft.service();
                action.setText(actionLabel(service[0]));
            }
        }
        panel.automationSave(view -> {
            String label = input(name);
            if (label.isEmpty() || target.value == null || service[0].isEmpty()) {
                status.setText(R.string.automation_check_fields);
                return;
            }
            try {
                var steps = new JSONArray();
                String entity = target.value.id();
                if (service[0].equals("lock.unlock")) {
                    steps.put(new JSONObject().put("condition", "state").put("entity_id", entity).put("state", "locked"));
                }
                if (service[0].equals("lock.unlock_and_open")) {
                    steps.put(serviceCall("lock.open", entity).put("alias", COMBINED_LOCK_ALIAS));
                } else steps.put(serviceCall(service[0], entity));
                var updated = new JSONObject(config.toString());
                updated.remove("id");
                updated.remove("trigger");
                updated.remove("action");
                if (!updated.has("mode")) updated.put("mode", "single");
                if (conditions != null) conditions.saveInto(updated);
                save(id, updated.put("alias", label).put("triggers", triggers.value()).put("actions", steps),
                        (Button) view, triggers.afterSave(label, this::show));
            } catch (org.json.JSONException invalid) {
                status.setText(R.string.automation_check_fields);
            }
        });
        if (creating) panel.advancedEditor(view -> advanced(id, config, previous));
        finish(previous);
    }

    /** Pickers skip settings and diagnostic entities, but keep any the automation already uses. */
    private List<HomeAssistant.AutomationEntity> choices(JSONObject config) {
        var used = new java.util.HashSet<String>();
        var matcher = java.util.regex.Pattern.compile("[a-z0-9_]+\\.[a-z0-9_]+").matcher(config.toString());
        while (matcher.find()) used.add(matcher.group());
        return assistant.primaryEntities(catalog, used);
    }

    private static JSONObject withAlias(JSONObject config, String alias) {
        try {
            var copy = new JSONObject(config.toString());
            if (!alias.isEmpty()) copy.put("alias", alias);
            return copy;
        } catch (JSONException invalid) {
            return config;
        }
    }

    /** One automation for a whole remote: each press it reports gets its own light action. */
    private void remoteForm(String id, JSONObject config, RemoteAutomation remote,
                            HomeAssistant.Directory directory, Runnable previous) {
        if (directory == null) {
            screen(R.string.remote_title, previous);
            status.setText(R.string.checking);
            finish(previous);
            task(status, () -> {
                var places = assistant.automationDirectory();
                var entries = catalog.isEmpty() ? assistant.automationCatalog() : catalog;
                return () -> {
                    catalog = entries;
                    remoteForm(id, config, remote, places, previous);
                };
            }, R.string.automation_read_error);
            return;
        }
        screen(R.string.remote_title, previous);
        NordicPanel.hideWhenEmpty(status);
        var name = field(R.string.automation_name, false);
        String alias = config.optString("alias");
        name.setText(alias.isBlank() ? RemoteAutomationForm.defaultName(remote, directory) : alias);
        new RemoteAutomationForm(activity, panel, remote, directory, choices(config)).render();
        panel.automationSave(view -> {
            String label = input(name);
            if (label.isEmpty() || !remote.hasTarget() || remote.steps.isEmpty()) {
                status.setText(R.string.remote_check_fields);
                status.setVisibility(View.VISIBLE);
                return;
            }
            try {
                save(id, remote.applyTo(config).put("alias", label), (Button) view);
            } catch (JSONException invalid) {
                status.setText(R.string.automation_check_fields);
                status.setVisibility(View.VISIBLE);
            }
        });
        panel.advancedEditor(view -> advanced(id, config, previous));
        finish(previous);
    }

    private AutomationConditionEditor conditionEditor(JSONObject config) {
        var existing = block(config, "conditions", "condition");
        if (config.has("use_blueprint") || (existing == null && (config.has("condition") || config.has("conditions")))) {
            summarize(existing, "condition", "condition");
            return null;
        }
        return new AutomationConditionEditor(activity, panel, choices(config), existing, this::chooseOption);
    }

    private static JSONObject serviceCall(String service, String entity) throws JSONException {
        return new JSONObject().put("action", service).put("target", new JSONObject().put("entity_id", entity));
    }

    private void bluetoothProximity(HomeAssistant.AutomationEntity selected, NordicPanel form, Runnable previous,
                                    AutomationTriggerEditor triggers) {
        java.util.function.Consumer<HomeAssistant.AutomationEntity> configure = lock -> {
            var binding = DoorProximity.binding(activity);
            if (binding != null && lock.id().equals(binding.id()) && activity.dashboardScope().equals(binding.scope())) {
                triggers.addBluetoothProximity(lock.id(), lock.label());
                return;
            }
            activity.configureAutomationProximity(lock.id(), lock.label(), form.content, () -> {
                var current = DoorProximity.binding(activity);
                if (current != null && lock.id().equals(current.id())
                        && activity.dashboardScope().equals(current.scope())) {
                    triggers.addBluetoothProximity(lock.id(), lock.label());
                }
                activity.setPanelBack(previous);
                form.showFullPage();
            });
        };
        if (selected != null && HomeAssistant.isLock(selected.id())) {
            configure.accept(selected);
            return;
        }
        var locks = catalog.stream().filter(entry -> HomeAssistant.isLock(entry.id()))
                .collect(java.util.stream.Collectors.toList());
        var labels = locks.stream().map(HomeAssistant.AutomationEntity::label).toArray(CharSequence[]::new);
        chooseOption(R.string.door_proximity_title, labels, index -> configure.accept(locks.get(index)));
    }

    private static List<String> actionsFor(HomeAssistant.AutomationEntity entry) {
        String domain = domain(entry);
        return switch (domain) {
            case "lock" -> entry.canOpen() ? List.of("lock.unlock", "lock.lock", "lock.open", "lock.unlock_and_open")
                    : List.of("lock.unlock", "lock.lock");
            case "scene", "script" -> List.of(domain + ".turn_on");
            default -> List.of(domain + ".turn_on", domain + ".turn_off");
        };
    }

    private int actionLabel(String service) {
        return switch (service) {
            case "lock.unlock" -> R.string.home_unlock_action;
            case "lock.lock" -> R.string.home_lock_action;
            case "lock.open" -> R.string.home_open_door;
            case "lock.unlock_and_open" -> R.string.home_unlock_and_open;
            default -> service.endsWith(".turn_off") ? R.string.automation_turn_off : R.string.automation_turn_on;
        };
    }

    private void advanced(String id, JSONObject config, Runnable previous) {
        screen(R.string.automation_advanced, previous);
        status.setText(R.string.automation_json_hint);
        var editor = field(R.string.automation_advanced, true);
        try {
            editor.setText(AutomationYaml.format(config));
        } catch (org.json.JSONException error) {
            status.setText(R.string.automation_read_error);
            finish(previous);
            return;
        }
        panel.automationSave(view -> {
            try {
                var data = AutomationYaml.parse(input(editor));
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
            triggerKinds.remove(id);
            return () -> {
                lastSavedId = id;
                after.run();
                DoorRules.refresh(activity, assistant, activity.dashboardScope(), true);
            };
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
        if (!activity.isPhoneClient()) panel.navigationAction(R.string.setup_guide_back, view -> previous.run());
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
        picker.button = panel.automationField(label, view -> {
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
                Diagnostics.record(activity, "automation_operation_failed");
                update = () -> {
                    updateListStatus(anchor, failure);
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
