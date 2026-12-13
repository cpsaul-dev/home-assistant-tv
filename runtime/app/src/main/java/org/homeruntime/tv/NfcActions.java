package org.homeruntime.tv;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.nfc.NfcAdapter;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

final class NfcActions {
    private record Action(String server, String entity, String label, boolean confirm, String tagId) {}

    private final HomeActivity activity;
    private final Executor worker;
    private final NfcAdapter adapter;
    private final SharedPreferences actions;
    private final SharedPreferences tagBehavior;
    private final AtomicBoolean scanning = new AtomicBoolean();
    private final AtomicBoolean sending = new AtomicBoolean();
    private NfcAdapter.ReaderCallback reader;
    private android.app.Dialog prompt;

    NfcActions(HomeActivity activity, Executor worker) {
        this.activity = activity;
        this.worker = worker;
        adapter = NfcAdapter.getDefaultAdapter(activity);
        actions = activity.getSharedPreferences("nfc_actions", Context.MODE_PRIVATE);
        tagBehavior = activity.getSharedPreferences("nfc_tag_behavior", Context.MODE_PRIVATE);
    }

    boolean confirmsTag(String tagId) {
        return tagBehavior.getBoolean(tagBehaviorKey(activity.nfcOrigin(), tagId), true);
    }

    private static String tagBehaviorKey(String origin, String tagId) {
        return origin + "\n" + tagId;
    }

    void writeAutomationTag(String tagId, String label, boolean confirm, Runnable back) {
        String origin = activity.nfcOrigin();
        Action action = new Action(origin, "", label, confirm, tagId);
        var panel = new NordicPanel(activity, R.string.nfc_write_automation, true);
        var message = panel.status();
        String id = java.util.UUID.randomUUID().toString();
        var payload = NfcDoorTag.payload(id);
        var active = new AtomicBoolean(true);
        var writing = new AtomicBoolean();
        Runnable close = () -> {
            active.set(false);
            reader = null;
            pause();
            back.run();
        };
        message.setText(adapter == null ? R.string.nfc_saved_write_on_phone : R.string.nfc_hold_to_replace);
        if (adapter != null && !adapter.isEnabled()) {
            panel.action(R.string.nfc_enable_button, view -> {
                try {
                    activity.startActivity(new Intent(android.provider.Settings.ACTION_NFC_SETTINGS));
                } catch (android.content.ActivityNotFoundException ignored) {
                    toast(R.string.nfc_enable);
                }
            });
        }
        var finish = panel.action(R.string.setup_guide_back, view -> close.run());
        activity.setPanelBack(close);
        panel.show();
        if (adapter == null) return;
        reader = tag -> {
            if (!active.get() || !writing.compareAndSet(false, true)) return;
            boolean saved = false;
            try {
                if (activity.nfcConnection(action.server()) == null) {
                    throw new NfcDoorTag.WriteFailure(R.string.nfc_connection_needed);
                }
                saved = save(id, action);
                if (!saved) throw new NfcDoorTag.WriteFailure(R.string.nfc_tag_action_failed);
                NfcDoorTag.write(tag, payload);
                tagBehavior.edit().putBoolean(tagBehaviorKey(origin, tagId), confirm).apply();
                activity.runOnUiThread(() -> {
                    if (!active.get() || !message.isAttachedToWindow()) return;
                    reader = null;
                    pause();
                    message.setText(R.string.nfc_created);
                    finish.setText(R.string.home_guide_done);
                    finish.requestFocus();
                });
            } catch (Exception exception) {
                if (saved) actions.edit().remove(id).apply();
                int reason = R.string.nfc_write_failed;
                if (exception instanceof NfcDoorTag.WriteFailure failure) reason = failure.message;
                else if (exception instanceof android.nfc.TagLostException) reason = R.string.nfc_tag_lost;
                int errorMessage = reason;
                writing.set(false);
                activity.runOnUiThread(() -> {
                    if (active.get() && message.isAttachedToWindow()) message.setText(errorMessage);
                });
            }
        };
        resume();
    }

    private boolean save(String id, Action action) {
        try {
            var data = new org.json.JSONObject().put("server", action.server())
                    .put("entity", action.entity()).put("label", action.label())
                    .put("confirm", action.confirm()).put("tag_id", action.tagId());
            return actions.edit().putString(id, data.toString()).commit();
        } catch (org.json.JSONException exception) {
            return false;
        }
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
        boolean confirm = action.tagId().isEmpty() ? action.confirm()
                : tagBehavior.getBoolean(tagBehaviorKey(action.server(), action.tagId()), action.confirm());
        if (confirm) {
            confirmScan(action, false);
        } else if (!action.tagId().isEmpty() || HomeAssistant.isLock(action.entity())) {
            activity.checkNearHome(activity.nfcConnection(action.server()), near -> {
                if (activity.isDestroyed() || !unlocked()) return;
                if (near) execute(action);
                else confirmScan(action, true);
            });
        } else execute(action);
    }

    private void confirmScan(Action action, boolean offerLocation) {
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
        if (offerLocation) activity.addHomeLocationOptIn(panel);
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
                if (!action.tagId().isEmpty()) server.scanAutomationTag(action.tagId());
                else if (HomeAssistant.isLock(action.entity())) server.unlock(action.entity());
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
                    data.getString("label"), data.optBoolean("confirm", true), data.optString("tag_id"));
            return !result.tagId().isEmpty() || HomeAssistant.isLock(result.entity())
                    || HomeAssistant.isAutomation(result.entity()) ? result : null;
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
