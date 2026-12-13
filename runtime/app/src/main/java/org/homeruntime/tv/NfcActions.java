package org.homeruntime.tv;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.nfc.NfcAdapter;
import android.widget.Button;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

final class NfcActions {
    private record Action(String server, String entity, String label, boolean confirm, String tagId) {}

    private static final int PASSWORD_MIN_LENGTH = 12;
    private static final int PASSWORD_MAX_LENGTH = 128;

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

    void updateWrittenTagBehavior(java.util.List<String> ids, boolean confirm) {
        var edit = tagBehavior.edit();
        String origin = activity.nfcOrigin();
        for (String id : ids) {
            String key = tagBehaviorKey(origin, id);
            if (tagBehavior.contains(key)) edit.putBoolean(key, confirm);
        }
        edit.apply();
    }

    void writeAutomationTags(java.util.List<String> ids, String label, boolean confirm, Runnable back) {
        if (ids.isEmpty()) {
            back.run();
            return;
        }
        writeAutomationTag(ids, 0, label, confirm, new java.util.HashSet<>(), back);
    }

    private void writeAutomationTag(java.util.List<String> ids, int index, String label, boolean confirm,
                                    java.util.Set<String> usedTags, Runnable back) {
        String tagId = ids.get(index);
        String origin = activity.nfcOrigin();
        Action action = new Action(origin, "", label, confirm, tagId);
        var panel = new NordicPanel(activity, R.string.nfc_write_automation, true);
        if (ids.size() > 1 && adapter != null) {
            panel.status().setText(activity.getString(R.string.nfc_tag_progress, index + 1, ids.size()));
        }
        var message = panel.status();
        String id = java.util.UUID.randomUUID().toString();
        var password = new java.util.concurrent.atomic.AtomicReference<>("");
        android.widget.EditText protection = adapter == null ? null : passwordField(R.string.nfc_password_optional);
        if (protection != null) {
            panel.formInput(protection);
            protection.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                    password.set(value.toString());
                }
                @Override public void afterTextChanged(android.text.Editable value) {}
            });
        }
        var active = new AtomicBoolean(true);
        var writing = new AtomicBoolean();
        Runnable stop = () -> {
            active.set(false);
            reader = null;
            pause();
            if (protection != null) protection.setText("");
            password.set("");
        };
        Runnable close = () -> {
            stop.run();
            back.run();
        };
        boolean hasNext = index + 1 < ids.size();
        Runnable advance = () -> {
            stop.run();
            if (hasNext) writeAutomationTag(ids, index + 1, label, confirm, usedTags, back);
            else back.run();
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
        Button finish = panel.action(adapter != null && hasNext ? R.string.nfc_skip_tag : R.string.setup_guide_back,
                view -> {
                    if (writing.get()) return;
                    if (adapter != null && hasNext) advance.run();
                    else close.run();
                });
        if (adapter != null && hasNext) panel.action(R.string.setup_guide_back, view -> {
            if (!writing.get()) close.run();
        });
        activity.setPanelBack(() -> {
            if (!writing.get()) close.run();
        });
        panel.show();
        if (adapter == null) return;
        reader = tag -> {
            if (!active.get() || !writing.compareAndSet(false, true)) return;
            boolean saved = false;
            try {
                byte[] uid = tag.getId();
                String key = uid == null ? "" : android.util.Base64.encodeToString(uid, android.util.Base64.NO_WRAP);
                String passphrase = password.get();
                if (!passphrase.isEmpty() && (passphrase.isBlank() || passphrase.length() < PASSWORD_MIN_LENGTH)) {
                    throw new NfcDoorTag.WriteFailure(R.string.nfc_password_length);
                }
                if (!passphrase.isEmpty() && key.isEmpty()) {
                    throw new NfcDoorTag.WriteFailure(R.string.nfc_tag_unsupported);
                }
                if (!key.isEmpty() && usedTags.contains(key)) {
                    throw new NfcDoorTag.WriteFailure(R.string.nfc_use_another_tag);
                }
                if (activity.nfcConnection(action.server()) == null) {
                    throw new NfcDoorTag.WriteFailure(R.string.nfc_connection_needed);
                }
                var payload = NfcDoorTag.payload(id, passphrase, uid);
                saved = save(id, action, !passphrase.isEmpty());
                if (!saved) throw new NfcDoorTag.WriteFailure(R.string.nfc_tag_action_failed);
                NfcDoorTag.write(tag, payload);
                removeBindings(action.server(), java.util.Set.of(action.tagId()), id);
                if (!key.isEmpty()) usedTags.add(key);
                tagBehavior.edit().putBoolean(tagBehaviorKey(origin, tagId), confirm).apply();
                activity.runOnUiThread(() -> {
                    if (!active.get() || !message.isAttachedToWindow()) return;
                    stop.run();
                    message.setText(R.string.nfc_created);
                    writing.set(false);
                    finish.setText(hasNext ? R.string.nfc_next_tag : R.string.home_guide_done);
                    finish.setOnClickListener(view -> advance.run());
                    finish.requestFocus();
                });
            } catch (Exception exception) {
                if (saved) actions.edit().remove(id).apply();
                int reason = R.string.nfc_write_failed;
                if (exception instanceof NfcDoorTag.WriteFailure failure) reason = failure.message;
                else if (exception instanceof android.nfc.TagLostException || exception instanceof SecurityException) {
                    reason = R.string.nfc_tag_lost;
                }
                Diagnostics.record(activity, "nfc_write_error_" + reason);
                int errorMessage = reason;
                writing.set(false);
                activity.runOnUiThread(() -> {
                    if (active.get() && message.isAttachedToWindow()) message.setText(errorMessage);
                });
            }
        };
        resume();
    }

    private boolean save(String id, Action action, boolean encrypted) {
        try {
            var data = new org.json.JSONObject().put("server", action.server())
                    .put("entity", action.entity()).put("label", action.label())
                    .put("confirm", action.confirm()).put("tag_id", action.tagId()).put("encrypted", encrypted);
            return actions.edit().putString(id, data.toString()).commit();
        } catch (org.json.JSONException exception) {
            return false;
        }
    }

    void unpairTags(java.util.List<String> ids) {
        String origin = activity.nfcOrigin();
        removeBindings(origin, java.util.Set.copyOf(ids), null);
        var edit = tagBehavior.edit();
        for (String id : ids) edit.remove(tagBehaviorKey(origin, id));
        edit.apply();
    }

    private void removeBindings(String origin, java.util.Set<String> tagIds, String keepId) {
        var edit = actions.edit();
        actions.getAll().forEach((id, value) -> {
            if (id.equals(keepId) || !(value instanceof String text)) return;
            try {
                var old = new org.json.JSONObject(text);
                if (origin.equals(old.optString("server"))
                        && tagIds.contains(old.optString("tag_id"))) edit.remove(id);
            } catch (org.json.JSONException ignored) {
                // A malformed local entry cannot resolve to a valid action.
            }
        });
        edit.apply();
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
            try {
                var scan = NfcDoorTag.scan(intent);
                if (scan != null && scan.encrypted()) {
                    activity.runOnUiThread(() -> askPassword(scan));
                } else {
                    Action action = lookup(NfcDoorTag.action(scan, ""), false);
                    activity.runOnUiThread(() -> finishScan(action));
                }
            } catch (Exception exception) {
                activity.runOnUiThread(() -> finishScan(null));
            }
        }, "casa-nfc-read").start();
    }

    private android.widget.EditText passwordField(int label) {
        var field = new android.widget.EditText(activity);
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setHint(label);
        field.setSaveEnabled(false);
        field.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(PASSWORD_MAX_LENGTH)});
        return field;
    }

    private void askPassword(NfcDoorTag.Scan scan) {
        scanning.set(false);
        if (activity.isDestroyed() || !unlocked()) return;
        var dialog = new android.app.Dialog(activity);
        prompt = dialog;
        var panel = new NordicPanel(activity, R.string.nfc_protected_tag, true);
        var field = passwordField(R.string.nfc_password);
        panel.formInput(field);
        var unlock = panel.primaryAction(R.string.nfc_password_unlock, view -> {
            String password = field.getText().toString();
            if (password.length() < PASSWORD_MIN_LENGTH) {
                field.setError(activity.getString(R.string.nfc_password_length));
                return;
            }
            view.setEnabled(false);
            worker.execute(() -> {
                Action action;
                try {
                    action = lookup(NfcDoorTag.action(scan, password), true);
                } catch (java.security.GeneralSecurityException failure) {
                    action = null;
                }
                Action result = action;
                activity.runOnUiThread(() -> {
                    if (!dialog.isShowing() || activity.isDestroyed()) return;
                    if (result == null) {
                        field.setError(activity.getString(R.string.nfc_password_failed));
                        view.setEnabled(true);
                        return;
                    }
                    dialog.dismiss();
                    if (unlocked()) finishScan(result);
                });
            });
        });
        unlock.setFilterTouchesWhenObscured(true);
        panel.navigationAction(R.string.setup_guide_back, view -> dialog.dismiss());
        dialog.setOnDismissListener(ignored -> {
            field.setText("");
            prompt = null;
        });
        panel.showCompactDialog(dialog);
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

    private Action lookup(String id, boolean encrypted) {
        if (id == null) return null;
        try {
            var data = new org.json.JSONObject(actions.getString(id, ""));
            if (data.optBoolean("encrypted") != encrypted) return null;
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
