package org.homeruntime.tv;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.nfc.NfcAdapter;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

final class NfcActions {
    private record Action(String server, String entity, String label, boolean confirm) {
        Action withConfirmation(boolean required) {
            return new Action(server, entity, label, required);
        }
    }

    private final HomeActivity activity;
    private final Executor worker;
    private final NfcAdapter adapter;
    private final SharedPreferences actions;
    private final AtomicBoolean scanning = new AtomicBoolean();
    private final AtomicBoolean sending = new AtomicBoolean();
    private NfcAdapter.ReaderCallback reader;
    private android.app.Dialog prompt;

    NfcActions(HomeActivity activity, Executor worker) {
        this.activity = activity;
        this.worker = worker;
        adapter = NfcAdapter.getDefaultAdapter(activity);
        actions = activity.getSharedPreferences("nfc_actions", Context.MODE_PRIVATE);
    }

    boolean canWrite() {
        return adapter != null;
    }

    void writeAutomation(HomeAssistant.AutomationEntity automation, Runnable back) {
        String origin = activity.nfcOrigin();
        if (adapter == null || activity.nfcConnection(origin) == null
                || !HomeAssistant.isAutomation(automation.id()) || !"on".equals(automation.state())) return;
        write(new Action(origin, automation.id(), automation.label(), true), back);
    }

    void show(Runnable back) {
        var panel = new NordicPanel(activity, R.string.nfc_actions, true);
        var message = panel.status();
        activity.setPanelBack(back);
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        String origin = activity.nfcOrigin();
        HomeAssistant connection = activity.nfcConnection(origin);
        if (connection == null || adapter == null || !adapter.isEnabled()) {
            message.setText(connection == null ? R.string.setup_required
                    : adapter == null ? R.string.nfc_missing : R.string.nfc_enable);
            if (adapter != null && !adapter.isEnabled()) {
                panel.action(R.string.nfc_enable_button, view -> {
                    try {
                        activity.startActivity(new android.content.Intent(android.provider.Settings.ACTION_NFC_SETTINGS));
                    } catch (android.content.ActivityNotFoundException ignored) {
                        toast(R.string.nfc_enable);
                    }
                });
            }
            return;
        }
        message.setText(R.string.checking);
        worker.execute(() -> {
            java.util.List<HomeAssistant.Device> targets;
            try {
                var home = connection.snapshot();
                targets = new java.util.ArrayList<>(home.devices());
                targets.removeIf(item -> !HomeAssistant.isLock(item.id()));
                targets.addAll(home.automations());
            } catch (Exception exception) {
                activity.runOnUiThread(() -> message.setText(R.string.entity_error));
                return;
            }
            activity.runOnUiThread(() -> {
                if (!message.isAttachedToWindow()) return;
                message.setText(targets.isEmpty() ? R.string.nfc_no_targets : R.string.nfc_choose_target);
                for (HomeAssistant.Device target : targets) {
                    var option = panel.action(R.string.nfc_create, view -> chooseBehavior(HomeAssistant.isLock(target.id()), required ->
                            write(new Action(origin, target.id(), target.label(), required), back)));
                    option.setText(activity.getString(R.string.nfc_create_for, target.label()));
                }
                for (String id : actions.getAll().keySet()) {
                    Action stored = lookup(id);
                    if (stored != null && stored.server().equals(origin)) {
                        var behavior = panel.action(R.string.nfc_behavior, view -> chooseBehavior(HomeAssistant.isLock(stored.entity()), required -> {
                            if (!save(id, stored.withConfirmation(required))) toast(R.string.nfc_write_failed);
                            show(back);
                        }));
                        behavior.setText(activity.getString(R.string.nfc_behavior_for, stored.label(),
                                activity.getString(stored.confirm() ? R.string.nfc_ask
                                        : HomeAssistant.isLock(stored.entity()) ? R.string.nfc_direct_home : R.string.nfc_direct)));
                        var remove = panel.action(R.string.nfc_remove, view -> {
                            actions.edit().remove(id).apply();
                            show(back);
                        });
                        remove.setText(activity.getString(R.string.nfc_remove_for, stored.label()));
                    }
                }
            });
        });
    }

    private void chooseBehavior(boolean door, java.util.function.Consumer<Boolean> choice) {
        var dialog = new android.app.Dialog(activity);
        var panel = new NordicPanel(activity, R.string.nfc_behavior, true);
        panel.action(door ? R.string.nfc_direct_home : R.string.nfc_direct, view -> {
            dialog.dismiss();
            choice.accept(false);
        }).requestFocus();
        panel.action(R.string.nfc_ask, view -> {
            dialog.dismiss();
            choice.accept(true);
        });
        panel.action(R.string.setup_guide_back, view -> dialog.dismiss());
        panel.showDialog(dialog);
    }

    private boolean save(String id, Action action) {
        try {
            var data = new org.json.JSONObject().put("server", action.server())
                    .put("entity", action.entity()).put("label", action.label()).put("confirm", action.confirm());
            return actions.edit().putString(id, data.toString()).commit();
        } catch (org.json.JSONException exception) {
            return false;
        }
    }

    private void write(Action action, Runnable back) {
        if (!adapter.isEnabled()) {
            toast(R.string.nfc_enable);
            return;
        }
        var panel = new NordicPanel(activity, R.string.nfc_create, true);
        var message = panel.status();
        message.setText(R.string.nfc_hold_blank);
        Runnable cancel = () -> {
            reader = null;
            pause();
            show(back);
        };
        activity.setPanelBack(cancel);
        panel.action(R.string.setup_guide_back, view -> cancel.run());
        panel.show();
        String id = java.util.UUID.randomUUID().toString();
        AtomicBoolean writing = new AtomicBoolean();
        reader = tag -> {
            if (!writing.compareAndSet(false, true)) return;
            try {
                if (activity.nfcConnection(action.server()) == null) {
                    throw new NfcDoorTag.WriteFailure(R.string.nfc_connection_needed);
                }
                NfcDoorTag.write(tag, id);
                if (!save(id, action)) throw new NfcDoorTag.WriteFailure(R.string.nfc_tag_action_failed);
                activity.runOnUiThread(() -> {
                    if (!message.isAttachedToWindow()) return;
                    reader = null;
                    pause();
                    message.setText(R.string.nfc_created);
                });
            } catch (Exception exception) {
                int reason = R.string.nfc_write_failed;
                if (exception instanceof NfcDoorTag.WriteFailure failure) reason = failure.message;
                else if (exception instanceof android.nfc.TagLostException) reason = R.string.nfc_tag_lost;
                int errorMessage = reason;
                writing.set(false);
                activity.runOnUiThread(() -> {
                    if (message.isAttachedToWindow()) message.setText(errorMessage);
                });
            }
        };
        resume();
    }

    void handle(Intent intent) {
        if (adapter == null || prompt != null || sending.get()
                || !NfcAdapter.ACTION_NDEF_DISCOVERED.equals(intent.getAction())
                || !NfcDoorTag.MIME.equals(intent.getType())) return;
        if (!unlocked()) {
            toast(R.string.nfc_unlock_screen);
            return;
        }
        if (!scanning.compareAndSet(false, true)) return;
        new Thread(() -> {
            Action action;
            try {
                action = lookup(NfcDoorTag.action(intent));
            } catch (Exception exception) {
                activity.runOnUiThread(() -> finishScan(null));
                return;
            }
            activity.runOnUiThread(() -> finishScan(action));
        }, "casa-nfc-read").start();
    }

    private void finishScan(Action action) {
        scanning.set(false);
        if (activity.isDestroyed()) return;
        if (action == null || activity.nfcConnection(action.server()) == null) {
            toast(R.string.nfc_unknown);
            return;
        }
        if (action.confirm()) {
            confirmScan(action);
        } else if (HomeAssistant.isLock(action.entity())) {
            activity.checkNearHome(activity.nfcConnection(action.server()), near -> {
                if (activity.isDestroyed() || !unlocked()) return;
                if (near) execute(action);
                else confirmScan(action);
            });
        } else execute(action);
    }

    private void confirmScan(Action action) {
        var dialog = new android.app.Dialog(activity);
        prompt = dialog;
        dialog.setOnDismissListener(ignored -> prompt = null);
        var panel = new NordicPanel(activity, R.string.nfc_run, true);
        panel.status().setText(activity.getString(R.string.nfc_run_question, action.label()));
        var confirm = panel.action(R.string.nfc_run, view -> {
            dialog.dismiss();
            execute(action);
        });
        confirm.setFilterTouchesWhenObscured(true);
        panel.action(R.string.setup_guide_back, view -> dialog.dismiss());
        panel.showDialog(dialog);
    }

    private boolean unlocked() {
        KeyguardManager keyguard = activity.getSystemService(KeyguardManager.class);
        return keyguard != null && keyguard.isDeviceSecure() && !keyguard.isDeviceLocked()
                && !keyguard.isKeyguardLocked();
    }

    private void execute(Action action) {
        if (!sending.compareAndSet(false, true)) return;
        worker.execute(() -> {
            try {
                if (!unlocked()) {
                    toast(R.string.nfc_unlock_screen);
                    return;
                }
                HomeAssistant server = activity.nfcConnection(action.server());
                if (server == null) {
                    toast(R.string.nfc_unknown);
                    return;
                }
                if (HomeAssistant.isLock(action.entity())) server.unlock(action.entity());
                else server.triggerAutomation(action.entity());
                toast(R.string.nfc_action_sent);
            } catch (Exception exception) {
                toast(R.string.nfc_action_failed);
            } finally {
                sending.set(false);
            }
        });
    }

    private Action lookup(String id) {
        if (id == null) return null;
        try {
            var data = new org.json.JSONObject(actions.getString(id, ""));
            Action result = new Action(data.getString("server"), data.getString("entity"),
                    data.getString("label"), data.optBoolean("confirm", true));
            return HomeAssistant.isLock(result.entity()) || HomeAssistant.isAutomation(result.entity()) ? result : null;
        } catch (org.json.JSONException exception) {
            return null;
        }
    }

    void resume() {
        if (adapter != null && reader != null && adapter.isEnabled()) {
            adapter.enableReaderMode(activity, reader, NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B
                    | NfcAdapter.FLAG_READER_NFC_F | NfcAdapter.FLAG_READER_NFC_V, null);
        }
    }

    void pause() {
        if (adapter != null) adapter.disableReaderMode(activity);
    }

    void close() {
        reader = null;
        if (prompt != null) prompt.dismiss();
    }

    private void toast(int text) {
        activity.runOnUiThread(() -> {
            if (!activity.isDestroyed()) android.widget.Toast.makeText(activity, text, android.widget.Toast.LENGTH_LONG).show();
        });
    }
}
