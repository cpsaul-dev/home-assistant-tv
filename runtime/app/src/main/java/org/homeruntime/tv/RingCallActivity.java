package org.homeruntime.tv;

import android.Manifest;
import android.app.*;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.*;
import android.view.View;
import android.widget.*;
import java.util.concurrent.Executors;

public final class RingCallActivity extends Activity {
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final RingFingerprint finger = new RingFingerprint();
    private SharedPreferences prefs;
    private String scope;
    private HomeAssistant server;
    private RingLine line;
    private RingAudio audio;
    private AudioManager route;
    private int oldMode;
    private boolean oldSpeaker, muted, connected, incoming, resumed, opening;
    private TextView status, hint;
    static final String VOICE = "ring_improve_voice";
    private Button improve;
    private android.widget.LinearLayout controls;
    private Button listen, toggle, mute, speaker, door, hang;
    private final Runnable timeout = () -> end(R.string.ring_failed);

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = RingWatch.settings(this);
        scope = HomeConnection.scope(prefs);
        String source = getIntent().getStringExtra("source");
        incoming = getIntent().hasExtra("incoming");
        if (source == null || incoming && (saved != null || !validIncoming(source))) { finish(); return; }
        if (incoming) {
            RingWatch.dismiss(this);
            if (Build.VERSION.SDK_INT >= 27) {
                setShowWhenLocked(true);
                setTurnScreenOn(true);
            }
        }
        var panel = new NordicPanel(this,R.string.ring_calls,true);
        status = panel.status();
        status.setText(R.string.ring_connecting);
        listen = panel.primaryAction(R.string.ring_answer, v -> permission(1));
        controls = new NordicPanel.EqualHeightRow(this);
        var position = new android.widget.LinearLayout.LayoutParams(-1,-2);
        position.topMargin = HomeVisual.dp(this,HomeVisual.CONTROL_GAP);
        panel.content.addView(controls,position);
        mute = panel.compactAction(controls,R.string.ring_mute,v -> {
            muted = !muted;
            audio.mute(muted);
            mute.setText(muted ? R.string.ring_unmute : R.string.ring_mute);
        });
        speaker = panel.compactAction(controls,R.string.ring_speaker,v -> speaker(!route.isSpeakerphoneOn()));
        improve = panel.action(R.string.ring_voice_on,v -> {
            boolean enabled = !prefs.getBoolean(VOICE,true);
            prefs.edit().putBoolean(VOICE,enabled).apply();
            improve.setText(enabled ? R.string.ring_voice_on : R.string.ring_voice_off);
            audio.improveVoice(enabled);
        });
        door = panel.primaryAction(R.string.ring_door,v -> authenticate());
        door.setFilterTouchesWhenObscured(true);
        hang = panel.navigationAction(R.string.ring_hang,v -> { end(R.string.ring_done); finish(); });
        toggle = panel.action(R.string.ring_enable,v -> {
            if (enabled()) subscribe("");
            else permission(2);
        });
        hint = panel.status();
        hint.setText(R.string.ring_hint);
        panel.show();
        render();
        worker.execute(() -> {
            try {
                var ha = HomeConnection.open(prefs);
                var result = ha.ringLine(source);
                runOnUiThread(() -> {
                    if (!valid()) return;
                    server = ha;
                    line = result;
                    status.setText(line.camera().isEmpty() ? R.string.ring_missing : R.string.ring_available);
                    render();
                    if (incoming && getIntent().getBooleanExtra("answer",false) && resumed && validIncoming(source) && !line.camera().isEmpty()) permission(1);
                });
            } catch (Exception offline) { runOnUiThread(() -> status.setText(R.string.ring_missing)); }
        });
    }

    private boolean validIncoming(String event) {
        long age = System.currentTimeMillis() - getIntent().getLongExtra("incoming",0);
        return age >= -5000 && age < 45000 && scope.equals(getIntent().getStringExtra("scope"))
                && event.equals(RingWatch.selected(prefs));
    }

    private boolean valid() { return !isFinishing() && !isDestroyed() && scope.equals(HomeConnection.scope(prefs)); }
    private boolean enabled() { return !RingWatch.selected(prefs).isEmpty(); }
    private void render() {
        hint.setVisibility(!incoming && audio == null ? View.VISIBLE : View.GONE);
        boolean ready = line != null && !line.camera().isEmpty();
        listen.setVisibility(audio == null && ready ? View.VISIBLE : View.GONE);
        toggle.setVisibility(!incoming && audio == null && (ready || enabled()) ? View.VISIBLE : View.GONE);
        toggle.setText(enabled() ? R.string.ring_disable : R.string.ring_enable);
        door.setVisibility(connected && !line.button().isEmpty() ? View.VISIBLE : View.GONE);
        controls.setVisibility(connected ? View.VISIBLE : View.GONE);
        improve.setVisibility(connected ? View.VISIBLE : View.GONE);

        hang.setVisibility(audio != null || incoming ? View.VISIBLE : View.GONE);
        hang.setText(audio == null ? android.R.string.cancel : R.string.ring_hang);
    }

    private boolean granted(String key) { return checkSelfPermission(key) == PackageManager.PERMISSION_GRANTED; }
    private void permission(int action) {
        if (!valid() || audio != null || line == null || line.camera().isEmpty()) return;
        var needs = new java.util.ArrayList<String>();
        if (!granted(Manifest.permission.RECORD_AUDIO)) needs.add(Manifest.permission.RECORD_AUDIO);
        if (action == 2 && Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS))
            needs.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!needs.isEmpty()) requestPermissions(needs.toArray(new String[0]),action);
        else if (action == 2) subscribe(line.event());
        else begin();
    }

    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (results.length == 0 || java.util.Arrays.stream(results).anyMatch(r -> r != PackageManager.PERMISSION_GRANTED))
            status.setText(R.string.ring_permissions);
        else main.post(() -> { if (resumed) permission(code); });
    }

    private void subscribe(String event) {
        if (!valid()) return;
        if (!event.isEmpty() && !getSystemService(NotificationManager.class).areNotificationsEnabled()) {
            status.setText(R.string.ring_permissions);
            return;
        }
        try {
            RingWatch.enable(this,event);
            status.setText(event.isEmpty() ? R.string.ring_disabled : R.string.ring_enabled);
        } catch (IllegalStateException | SecurityException denied) {
            RingWatch.enable(this,"");
            status.setText(R.string.ring_permissions);
        }
        render();
    }

    private void begin() {
        if (!resumed || incoming && !validIncoming(line.event())) { status.setText(R.string.ring_failed); return; }
        status.setText(R.string.ring_connecting);
        route = getSystemService(AudioManager.class);
        oldMode = route.getMode();
        oldSpeaker = route.isSpeakerphoneOn();
        route.setMode(AudioManager.MODE_IN_COMMUNICATION);
        speaker(false);
        muted = false;
        mute.setText(R.string.ring_mute);
        boolean enabled = prefs.getBoolean(VOICE,true);
        improve.setText(enabled ? R.string.ring_voice_on : R.string.ring_voice_off);
        audio = new RingAudio(this,line.camera(),enabled,active -> {
            improve.setText(active ? R.string.ring_voice_on : R.string.ring_voice_unavailable);
        },ok -> {
            if (!ok || !valid()) { end(R.string.ring_failed); return; }
            connected = true;
            main.removeCallbacks(timeout);
            main.postDelayed(timeout,300000);
            status.setText(R.string.ring_talking);
            render();
        });
        render();
        main.postDelayed(timeout,35000);
        audio.configure(RingProfile.read(prefs,scope,line.event()),null);
        try { audio.connect(server,worker); }
        catch (Exception unavailable) { end(R.string.ring_failed); }
    }

    private void speaker(boolean value) {
        route.setSpeakerphoneOn(value);
        speaker.setText(value ? R.string.ring_earpiece : R.string.ring_speaker);
    }

    private void end(int message) {
        main.removeCallbacks(timeout);
        finger.cancel();
        if (audio == null) return;
        connected = false;
        audio.close();
        audio = null;
        route.setSpeakerphoneOn(oldSpeaker);
        route.setMode(oldMode);
        status.setText(message);
        render();
    }

    private void authenticate() {
        if (!valid() || !connected || opening || !resumed) return;
        var lock = getSystemService(KeyguardManager.class);
        if (lock.isDeviceLocked()) {
            lock.requestDismissKeyguard(this,new KeyguardManager.KeyguardDismissCallback() {
                @Override public void onDismissSucceeded() { main.post(() -> { if (!lock.isDeviceLocked()) authenticate(); }); }
            });
            return;
        }
        finger.request(this,() -> {
            if (!valid() || !connected || !resumed || opening || lock.isDeviceLocked()) return;
            opening = true;
            door.setEnabled(false);
            worker.execute(() -> {
                try {
                    if (!scope.equals(HomeConnection.scope(prefs))) return;
                    server.openRingDoor(line.event(),line.button());
                    runOnUiThread(() -> status.setText(R.string.ring_sent));
                } catch (Exception error) {
                    runOnUiThread(() -> {
                        opening = false;
                        door.setEnabled(true);
                        status.setText(R.string.ring_door_failed);
                    });
                }
            });
        });
    }

    @Override protected void onResume() { super.onResume(); resumed = true; }
    @Override protected void onPause() { resumed = false; finger.cancel(); super.onPause(); }
    @Override protected void onStop() {
        end(R.string.ring_done);
        if (incoming) finish();
        super.onStop();
    }
    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        super.onDestroy();
    }
}
