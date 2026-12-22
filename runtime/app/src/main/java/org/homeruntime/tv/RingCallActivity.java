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
    private boolean answered;
    private Button decline;
    private boolean oldSpeaker, muted, connected, incoming, resumed, opening;
    private TextView status;
    private final DoorCheck doorCheck = new DoorCheck();
    private HomeVisual visual;
    static final String VOICE = "ring_improve_voice";

    private android.widget.LinearLayout controls;
    private Button listen, mute, speaker, door, hang;
    private final Runnable timeout = () -> end(R.string.ring_failed);

    @Override protected void onCreate(Bundle saved) {
        if (getIntent().hasExtra("incoming")) setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(saved);
        prefs = RingWatch.settings(this);
        scope = HomeConnection.scope(prefs);
        String source = getIntent().getStringExtra("source");
        incoming = getIntent().hasExtra("incoming");
        if (!incoming) {

            getWindow().setWindowAnimations(0);
        }
        if (source == null || incoming && (saved != null || !validIncoming(source))) { finish(); return; }
        if (incoming) {
            if (!RingWatch.pending(this,getIntent().getLongExtra("incoming",0))) { finish(); return; }
            prefs.registerOnSharedPreferenceChangeListener(callState);
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (Build.VERSION.SDK_INT >= 27) {
                setShowWhenLocked(true);
                setTurnScreenOn(true);
            } else getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                    android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        if (getIntent().hasExtra("scope") && !scope.equals(getIntent().getStringExtra("scope"))) {
            finish();
            return;
        }
        visual = HomeVisual.cream(this);
        var panel = new NordicPanel(this,R.string.ring_label,true);
        var label = getIntent().getStringExtra("label");
        if (label != null && !label.isBlank()) panel.heading.setText(label);
        var battery = getIntent().getStringExtra("battery");
        if (battery != null && !battery.isBlank()) panel.showDeviceBattery(battery);
        status = panel.status();
        status.setText(R.string.ring_connecting);
        NordicPanel.hideWhenEmpty(status);
        controls = new NordicPanel.EqualHeightRow(this);
        var position = new android.widget.LinearLayout.LayoutParams(-1,-2);
        position.topMargin = HomeVisual.dp(this,HomeVisual.CONTROL_GAP);
        panel.content.addView(controls,position);
        mute = panel.compactAction(controls,R.string.ring_mute,v -> {
            if (!connected || audio == null) return;
            muted = !muted;
            audio.mute(muted);
            updateMic();
        });
        speaker = panel.compactAction(controls,R.string.ring_speaker,v -> speaker(!route.isSpeakerphoneOn()));
        hang = panel.compactAction(controls,R.string.ring_hang,v -> {
            end(R.string.ring_done);
            if (incoming) finish();
            else status.setText("");
        });
        decorate(hang,R.drawable.ic_ring_hang,false);
        door = panel.primaryAction(R.string.ring_door,v -> authenticate());
        door.setFilterTouchesWhenObscured(true);
        listen = panel.action(incoming ? R.string.ring_pickup : R.string.ring_answer, v -> permission());
        icon(door,R.drawable.ic_home_lock_open);
        icon(listen,R.drawable.ic_ring_listen);
        if (incoming) {
            decline = panel.action(R.string.ring_ignore,v -> {
                if (RingWatch.pending(this,getIntent().getLongExtra("incoming",0))) RingWatch.dismiss(this);
                finish();
            });
            decline.setBackground(visual.shape(visual.errorText,HomeVisual.TILE_RADIUS,android.graphics.Color.TRANSPARENT));
            decline.setTextColor(visual.onPrimary);
            panel.showFullPage();
            var bars=androidx.core.view.WindowCompat.getInsetsController(getWindow(),getWindow().getDecorView());
            bars.setAppearanceLightStatusBars(true);
            bars.setAppearanceLightNavigationBars(true);
            if (getIntent().getBooleanExtra("answer",false)) answer();
        } else {
            panel.showCompactActivity();
            motion = CardMotion.open(getWindow(), CardReturn.takeDashboard(), source);
        }
        render();
        worker.execute(() -> {
            try {
                var ha = HomeConnection.open(prefs);
                var result = ha.ringLine(source);
                runOnUiThread(() -> {
                    if (!valid()) return;
                    server = ha;
                    line = result;
                    status.setText(line.camera().isEmpty() ? getText(R.string.ring_missing) : "");
                    render();
                    if (incoming && answered && resumed && validIncoming(source) && !line.camera().isEmpty()) permission();
                    else if (incoming && !answered) status.setText(R.string.ring_incoming);
                });
            } catch (Exception offline) { runOnUiThread(() -> status.setText(R.string.ring_missing)); }
        });
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener callState = (p,key) -> {
        if (RingWatch.PENDING.equals(key) && !answered && !RingWatch.pending(this,getIntent().getLongExtra("incoming",0))) finish();
    };

    private void answer() {
        if (!RingWatch.pending(this,getIntent().getLongExtra("incoming",0))) { finish(); return; }
        answered = true;
        RingWatch.dismiss(this);
        render();
    }

    private boolean validIncoming(String event) {
        long age = System.currentTimeMillis() - getIntent().getLongExtra("incoming",0);
        return age >= -5000 && age < RingWatch.TIMEOUT && scope.equals(getIntent().getStringExtra("scope"))
                && event.equals(RingWatch.selected(prefs));
    }

    private boolean valid() { return !isFinishing() && !isDestroyed() && scope.equals(HomeConnection.scope(prefs)); }
    private void icon(Button button,int resource) {
        var image = androidx.appcompat.content.res.AppCompatResources.getDrawable(this,resource).mutate();
        image.setTintList(button.getTextColors());
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(image,null,null,null);
        button.setCompoundDrawablePadding(HomeVisual.dp(this,HomeVisual.CONTROL_GAP));
    }

    private void decorate(Button button,int resource,boolean active) {
        button.setSelected(active);
        button.setMinWidth(0);
        button.setTextSize(HomeVisual.LABEL_SP);
        button.setBackground(visual.controlBackground(false,true,HomeVisual.TILE_RADIUS));
        button.setTextColor(visual.controlText(false));
        if (button == hang) {
            button.setBackground(visual.shape(visual.errorText,HomeVisual.TILE_RADIUS,android.graphics.Color.TRANSPARENT));
            button.setTextColor(visual.onPrimary);
        }
        var image = androidx.appcompat.content.res.AppCompatResources.getDrawable(this,resource).mutate();
        image.setTintList(button.getTextColors());
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(null,image,null,null);
    }

    private void updateMic() {
        mute.setText(muted ? R.string.ring_unmute : R.string.ring_mute);
        decorate(mute,R.drawable.ic_ring_mic,!muted);
        if (connected) status.setText(muted ? R.string.ring_muted : R.string.ring_talking);
    }

    private void render() {
        listen.setVisibility(audio == null ? View.VISIBLE : View.GONE);
        listen.setEnabled(line != null && !line.camera().isEmpty());
        if (incoming) {
            decline.setVisibility(audio == null ? View.VISIBLE : View.GONE);
            door.setVisibility(connected ? View.VISIBLE : View.GONE);
        }
        door.setEnabled(!opening && line != null && !line.button().isEmpty());
        controls.setVisibility(audio != null ? View.VISIBLE : View.GONE);
        mute.setEnabled(connected);
        speaker.setEnabled(connected);
    }

    private void permission() {
        if (!valid() || audio != null || line == null || line.camera().isEmpty()) return;
        if (incoming && !answered) {
            answer();
            if (!answered) return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);
        else begin();
    }

    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (code != 1 || results.length != 1 || results[0] != PackageManager.PERMISSION_GRANTED)
            status.setText(R.string.ring_permissions);
        else main.post(() -> { if (resumed) permission(); });
    }

    private void begin() {
        if (!resumed || incoming && !validIncoming(line.event())) { status.setText(R.string.ring_failed); return; }
        status.setText(R.string.ring_connecting);
        route = getSystemService(AudioManager.class);
        oldMode = route.getMode();
        oldSpeaker = route.isSpeakerphoneOn();
        route.setMode(AudioManager.MODE_IN_COMMUNICATION);
        speaker(false);
        muted = !incoming;
        updateMic();
        boolean enabled = prefs.getBoolean(VOICE,true);
        audio = new RingAudio(this,line.camera(),enabled,active -> {
            if (!active && valid()) status.setText(R.string.ring_voice_unavailable);
        },ok -> {
            if (!ok || !valid()) { end(R.string.ring_failed); return; }
            connected = true;
            main.removeCallbacks(timeout);
            main.postDelayed(timeout,300000);
            updateMic();
            render();
        });
        render();
        main.postDelayed(timeout,35000);
        audio.initialMute(muted);
        audio.configure(RingProfile.read(prefs,scope,line.event()),null);
        try { audio.connect(server,worker); }
        catch (Exception unavailable) { end(R.string.ring_failed); }
    }

    private void speaker(boolean value) {
        route.setSpeakerphoneOn(value);
        speaker.setText(R.string.ring_speaker);
        decorate(speaker,R.drawable.ic_robot_speaker,value);
    }

    private void end(int message) {
        if (message == R.string.ring_failed) Diagnostics.record(this, "call_session_failed");
        main.removeCallbacks(timeout);
        doorCheck.cancel();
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
        if (!valid() || line == null || line.button().isEmpty() || opening || !resumed) return;
        var lock = getSystemService(KeyguardManager.class);
        if (lock.isDeviceLocked()) {
            lock.requestDismissKeyguard(this,new KeyguardManager.KeyguardDismissCallback() {
                @Override public void onDismissSucceeded() { main.post(() -> { if (!lock.isDeviceLocked()) authenticate(); }); }
            });
            return;
        }
        doorCheck.begin(this,server,worker,R.string.ring_door,getString(R.string.ring_label),() -> {
            if (valid() && resumed && !opening && !lock.isDeviceLocked()) verify(lock);
        });
    }

    private void verify(KeyguardManager lock) {
        finger.request(this,() -> {
            if (!valid() || !resumed || opening || lock.isDeviceLocked()) return;
            opening = true;
            door.setEnabled(false);
            worker.execute(() -> {
                try {
                    if (!scope.equals(HomeConnection.scope(prefs))) return;
                    server.openRingDoor(line.event(),line.button());
                    runOnUiThread(() -> {
                        if (!valid()) return;
                        status.setText(R.string.ring_sent);
                        main.postDelayed(() -> { opening=false; render(); },3000);
                    });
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

    private CardMotion motion;

    @Override public void finish() {
        if (motion != null && !isFinishing() && resumed && motion.close(this::finishCall)) return;
        finishCall();
    }

    private void finishCall() {
        if (motion != null) motion.dispose();
        super.finish();
        if (!incoming) overridePendingTransition(0,0);
    }

    @Override protected void onResume() { super.onResume(); resumed = true; }
    @Override protected void onPause() { resumed = false; doorCheck.cancel(); finger.cancel(); super.onPause(); }
    @Override protected void onStop() {
        end(R.string.ring_done);
        if (incoming) finish();
        super.onStop();
    }
    @Override protected void onDestroy() {
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(callState);
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        super.onDestroy();
    }
}
