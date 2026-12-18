package org.homeruntime.tv;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.*;
import android.view.View;
import android.widget.*;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** Explicit listen-only preview. No microphone, notification subscription or door actions. */
public final class RingTuneActivity extends Activity {
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private String scope;
    private SharedPreferences prefs;
    private HomeAssistant server;
    private RingLine line;
    private RingAudio audio;
    private RingProfile draft = RingProfile.DEFAULT;
    private TextView status, frequencies;
    private Button start, compare, save, reset;
    private final Button[] levels = new Button[3];
    private static final int EXPORT = 88;
    private Button record, play, export, delete;
    private RingSample sample;
    private boolean recording, expanded;
    private Button diagnostics;
    private TextView sampleHint;
    private boolean original, preview;
    private final Runnable timeout = () -> stop(preview ? R.string.ring_preview_done : failure());

    static void show(Activity host, String source) {
        host.startActivity(new Intent(host,RingTuneActivity.class).putExtra("source",source));
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = RingWatch.settings(this);
        scope = HomeConnection.scope(prefs);
        String source = getIntent().getStringExtra("source");
        if (source == null) { finish(); return; }
        var panel = new NordicPanel(this,R.string.ring_tune,true);
        panel.status().setText(R.string.ring_tune_hint);
        status = panel.status();
        status.setText(R.string.ring_connecting);
        frequencies = panel.status();
        start = panel.action(R.string.ring_measure,v -> {
            if (audio == null) begin(false);
            else stop(R.string.ring_preview_done);
        });
        panel.status().setText(R.string.ring_strength);
        var row = new NordicPanel.EqualHeightRow(this);
        panel.content.addView(row,new LinearLayout.LayoutParams(-1,-2));
        int[] labels = {R.string.ring_soft,R.string.ring_normal,R.string.ring_strong};
        var visual = HomeVisual.cream(this);
        for (int i=0;i<labels.length;i++) {
            int index = i;
            var button = levels[i] = new Button(this);
            button.setText(labels[i]);
            button.setAllCaps(false);
            button.setTextSize(HomeVisual.LABEL_SP);
            button.setTextColor(visual.controlText(false));
            button.setBackground(visual.controlBackground(false,true,HomeVisual.PILL_RADIUS));
            button.setMinHeight(HomeVisual.dp(this,HomeVisual.TOUCH_TARGET));
            button.setPadding(0,0,0,0);
            button.setOnClickListener(v -> update(new RingProfile(index,draft.hz())));
            var place = new LinearLayout.LayoutParams(0,-2,1);
            if (i>0) place.setMarginStart(HomeVisual.dp(this,HomeVisual.CONTROL_GAP));
            row.addView(button,place);
        }
        compare = panel.action(R.string.ring_original,v -> {
            original = !original;
            audio.compare(original);
            render();
        });
        save = panel.primaryAction(R.string.ring_store,v -> {
            if (!valid() || line == null) return;
            draft.save(prefs,scope,line.event());
            stop(R.string.ring_saved);
        });
        reset = panel.action(R.string.ring_reset,v -> {
            stop(R.string.ring_reset_hint);
            update(RingProfile.DEFAULT);
        });
        diagnostics = panel.action(R.string.ring_diagnostics,v -> {
            expanded = !expanded;
            render();
        });
        sampleHint = panel.status();
        sampleHint.setText(R.string.ring_sample_hint);
        record = panel.action(R.string.ring_sample_record,v -> begin(true));
        play = panel.action(R.string.ring_sample_play,v -> {
            try { sample.play(); }
            catch (RuntimeException error) { sample.stop(); status.setText(R.string.ring_sample_silent); }
        });
        export = panel.action(R.string.ring_sample_save,v -> {
            try {
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/wav")
                        .putExtra(Intent.EXTRA_TITLE,"interfono.wav"),EXPORT);
            } catch (android.content.ActivityNotFoundException error) { status.setText(R.string.ring_sample_error); }
        });
        delete = panel.action(R.string.ring_sample_delete,v -> {
            sample.stop();
            sample = null;
            status.setText(R.string.ring_sample_deleted);
            render();
        });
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
                    update(RingProfile.read(prefs,scope,line.event()));
                });
            } catch (Exception offline) { runOnUiThread(() -> status.setText(R.string.ring_missing)); }
        });
    }

    private boolean valid() { return !isFinishing() && !isDestroyed() && scope.equals(HomeConnection.scope(prefs)); }

    private void update(RingProfile profile) {
        draft = profile;
        if (audio != null) audio.configure(draft,this::measured);
        render();
    }

    private void render() {
        boolean busy = audio != null && !preview;
        start.setEnabled(line != null && !line.camera().isEmpty());
        diagnostics.setEnabled(audio == null);
        diagnostics.setText(expanded ? R.string.ring_collapse : R.string.ring_diagnostics);
        sampleHint.setVisibility(expanded && sample == null ? View.VISIBLE : View.GONE);
        record.setEnabled(start.isEnabled() && audio == null);
        record.setVisibility(expanded && sample == null ? View.VISIBLE : View.GONE);
        for (Button button : new Button[]{play,export,delete})
            button.setVisibility(expanded && sample != null && audio == null ? View.VISIBLE : View.GONE);
        start.setText(audio == null ? R.string.ring_measure : R.string.ring_stop_preview);
        compare.setVisibility(preview ? View.VISIBLE : View.GONE);
        compare.setText(original ? R.string.ring_filtered : R.string.ring_original);
        save.setEnabled(line != null && !busy);
        reset.setEnabled(line != null && !busy);
        for (int i=0;i<levels.length;i++) {
            levels[i].setSelected(i == draft.level());
            levels[i].setEnabled(line != null && !busy);
        }
        frequencies.setVisibility(line == null || busy ? View.GONE : View.VISIBLE);
        if (draft.hz().isEmpty()) frequencies.setText(R.string.ring_automatic);
        else {
            var format = java.text.NumberFormat.getNumberInstance(getResources().getConfiguration().getLocales().get(0));
            format.setMaximumFractionDigits(1);
            var values = new java.util.StringJoiner(" · ");
            for (double hz : draft.hz()) values.add(format.format(hz));
            frequencies.setText(getString(R.string.ring_frequencies,values.toString()));
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (request != EXPORT || result != RESULT_OK || !valid()) return;
        var current = sample;
        if (current == null || data == null || data.getData() == null) {
            status.setText(R.string.ring_sample_error);
            return;
        }
        worker.execute(() -> {
            boolean ok = false;
            try (var stream = getContentResolver().openOutputStream(data.getData(),"wt")) {
                if (stream != null) { current.write(stream); ok = true; }
            } catch (Exception error) { ok = false; }
            int label = ok ? R.string.ring_sample_saved : R.string.ring_sample_error;
            runOnUiThread(() -> { if (valid() && current == sample && audio == null) status.setText(label); });
        });
    }

    private int failure() { return recording ? R.string.ring_sample_failed : R.string.ring_tune_failed; }

    private void begin(boolean capture) {
        if (!valid() || line == null || audio != null) return;
        recording = capture;
        if (sample != null) sample.stop();
        original = false;
        status.setText(R.string.ring_connecting);
        audio = new RingAudio(this,line.camera(),true,
                ok -> { if (!ok) stop(failure()); },
                ok -> { if (!ok || !valid()) stop(failure()); });
        if (capture) audio.recordSample(this::measured);
        else audio.configure(draft,this::measured);
        main.postDelayed(timeout,35000);
        render();
        try { audio.connect(server,worker); }
        catch (Exception unavailable) { stop(failure()); }
    }

    private void measured(JSONObject message) {
        if (audio == null || !valid()) return;
        if ("countdown".equals(message.optString("type"))) {
            status.setText(getString(recording ? R.string.ring_sample_seconds : R.string.ring_seconds,message.optInt("data")));
            return;
        }
        if (recording) {
            if (!"sample".equals(message.optString("type"))) { stop(failure()); return; }
            try { sample = new RingSample(message.optString("data")); }
            catch (IllegalArgumentException invalid) { stop(failure()); return; }
            stop(R.string.ring_sample_ready);
            return;
        }
        var profile = RingProfile.parse(draft.level(),message.optJSONArray("data"));
        if (profile.hz().isEmpty()) { stop(R.string.ring_no_tone); return; }
        preview = true;
        status.setText(R.string.ring_preview);
        update(profile);
        main.removeCallbacks(timeout);
        main.postDelayed(timeout,30000);
    }

    private void stop(int reason) {
        main.removeCallbacks(timeout);
        if (audio != null) audio.close();
        audio = null;
        preview = recording = false;
        status.setText(reason);
        render();
    }

    @Override protected void onStop() {
        if (audio != null) stop(R.string.ring_preview_done);
        if (sample != null) sample.stop();
        super.onStop();
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        super.onDestroy();
    }
}
