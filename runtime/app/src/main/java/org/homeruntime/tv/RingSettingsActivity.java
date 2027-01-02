package org.homeruntime.tv;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import java.util.concurrent.Executors;

/** Per-phone call preferences and per-intercom controls, separate from the live call. */
public final class RingSettingsActivity extends Activity {
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private String scope;
    private Button voice, toggle, screen;
    private TextView status;
    private String event;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = RingWatch.settings(this);
        scope = HomeConnection.scope(prefs);
        var panel = new NordicPanel(this,R.string.home_ring,true).settingsLayout();
        status = panel.status();
        status.setText(R.string.checking);
        panel.show();
        worker.execute(() -> {
            try {
                var server = HomeConnection.open(prefs);
                server.refreshRooms();
                var devices = server.snapshot().devices().stream()
                        .filter(d -> d.ring()!=null && d.ring().camera().isEmpty())
                        .collect(java.util.stream.Collectors.toList());
                runOnUiThread(() -> {
                    if (!valid()) return;
                    if (devices.size()==1) show(server,devices.get(0));
                    else {
                        if (devices.isEmpty()) status.setText(R.string.ring_not_found);
                        else status.setVisibility(View.GONE);
                        for (var device : devices) panel.action(device.label().isEmpty() ? R.string.ring_label : 0,
                                v -> show(server,device)).setText(device.label());
                        external(panel);
                    }
                });
            } catch (Exception offline) {
                runOnUiThread(() -> {
                    if (!valid()) return;
                    status.setText(R.string.ring_missing);
                    external(panel);
                });
            }
        });
    }

    private boolean valid() {
        return !isFinishing() && !isDestroyed() && scope.equals(HomeConnection.scope(prefs));
    }

    private void show(HomeAssistant server, HomeAssistant.Device device) {
        if (!valid()) return;
        var panel = new NordicPanel(this,R.string.home_ring,true).settingsLayout();
        status = panel.status();
        status.setText(device.label());
        toggle = panel.action(R.string.ring_enable,v -> {
            if (!valid() || event == null) return;
            if (event.equals(RingWatch.selected(prefs))) subscribe("");
            else if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},1);
            else subscribe(event);
        });
        toggle.setEnabled(false);
        if (Build.VERSION.SDK_INT>=34) {
            screen = panel.action(R.string.ring_screen,v -> {
                try {
                    startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                            android.net.Uri.parse("package:"+getPackageName())));
                } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
                    status.setText(R.string.ring_permissions);
                }
            });
        }
        voice = panel.action(R.string.ring_voice_on,v -> {
            if (!valid()) return;
            prefs.edit().putBoolean(RingCallActivity.VOICE,!prefs.getBoolean(RingCallActivity.VOICE,true)).apply();
            render();
        });
        var tune = panel.action(R.string.ring_tune,v -> {
            if (valid()) RingTuneActivity.show(this,device.id());
        });
        tune.setEnabled(false);
        var options = CardQuickAction.choices(device,false);
        if (options.size()>1) {
            panel.status().setText(R.string.card_quick_action);
            panel.status().setText(R.string.door_gestures);
            var row = new NordicPanel.EqualHeightRow(this);
            panel.content.addView(row,new android.widget.LinearLayout.LayoutParams(-1,-2));
            for (var option : options) {
                var button = panel.compactAction(row,option == CardQuickAction.MENU ? R.string.ring_details : R.string.ring_door,v -> {
                    if (!valid()) return;
                    prefs.edit().putString(CardQuickAction.key(scope,device.id()),option.name()).apply();
                    for(int i=0;i<row.getChildCount();i++) row.getChildAt(i).setSelected(row.getChildAt(i)==v);
                });
                button.setSelected(option==CardQuickAction.read(prefs,scope,device));
            }
        }
        external(panel);
        panel.show();
        render();
        worker.execute(() -> {
            try {
                var line = server.ringLine(device.id());
                runOnUiThread(() -> {
                    if (!valid()) return;
                    event = line.event();
                    boolean ready = !line.camera().isEmpty();
                    toggle.setEnabled(ready || event.equals(RingWatch.selected(prefs)));
                    tune.setEnabled(ready);
                    if (!ready) status.setText(R.string.ring_missing);
                    render();
                });
            } catch (Exception missing) { runOnUiThread(() -> status.setText(R.string.ring_missing)); }
        });
    }

    private void external(NordicPanel panel) {
        var launch = getPackageManager().getLaunchIntentForPackage("com.ringapp");
        if (launch != null) panel.action(R.string.home_ring_open_app,v -> {
            try { startActivity(launch); }
            catch (android.content.ActivityNotFoundException | SecurityException unavailable) { v.setEnabled(false); }
        });
    }

    private void render() {
        if (voice == null) return;
        if (screen != null) screen.setText(RingWatch.fullScreen(this) ? R.string.ring_screen : R.string.ring_screen_grant);
        voice.setText(prefs.getBoolean(RingCallActivity.VOICE,true) ? R.string.ring_voice_on : R.string.ring_voice_off);
        toggle.setText(RingWatch.selected(prefs).equals(event) ? R.string.ring_disable : R.string.ring_enable);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!valid()) finish();
        else render();
    }

    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (code==1 && event!=null && results.length==1 && results[0]==PackageManager.PERMISSION_GRANTED)
            subscribe(event);
        else status.setText(R.string.ring_permissions);
    }

    private void subscribe(String selected) {
        if (!valid()) return;
        if (!selected.isEmpty() && !getSystemService(NotificationManager.class).areNotificationsEnabled()) {
            status.setText(R.string.ring_permissions);
            return;
        }
        try {
            RingWatch.enable(this,selected);
            status.setText(selected.isEmpty() ? R.string.ring_disabled : R.string.ring_enabled);
        } catch (IllegalStateException | SecurityException denied) {
            RingWatch.enable(this,"");
            status.setText(R.string.ring_permissions);
        }
        render();
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
