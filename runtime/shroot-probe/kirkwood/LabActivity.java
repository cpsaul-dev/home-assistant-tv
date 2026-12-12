package org.casa.runtimecore;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Optional local entry point for the diagnostic package. */
public final class LabActivity extends Activity {
    private WebView browser;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        showControls();
        String camera = getIntent().getStringExtra("open_camera");
        if (camera != null && camera.matches("camera\\.[a-z0-9_]+")) {
            openHome("/?more-info-entity-id=" + camera);
        } else if (getIntent().getBooleanExtra("open_configured", false)) {
            openHome("/");
        }
    }

    private void showControls() {
        var panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        panel.setPadding(padding, padding, padding, padding);
        var description = new TextView(this);
        description.setText("Casa Core Lab · isolated Home Assistant on localhost");
        var launch = new Button(this);
        launch.setText("Start local Home Assistant test");
        launch.setOnClickListener(view -> {
            startForegroundService(new Intent(this, CoreLab.class).setAction(CoreLab.RUN_CONTINUOUSLY));
            launch.setEnabled(false);
            description.setText("Home Assistant is preparing or starting.");
        });
        panel.addView(description);
        panel.addView(launch);
        var open = new Button(this);
        open.setText("Open Home Assistant");
        open.setOnClickListener(view -> openHome("/"));
        panel.addView(open);
        var settings = getSharedPreferences(CoreLab.SETTINGS, MODE_PRIVATE);
        var lan = new CheckBox(this);
        lan.setText("Allow local network access on next start");
        lan.setChecked(settings.getBoolean(CoreLab.LAN_ENABLED, false));
        lan.setOnCheckedChangeListener((view, enabled) ->
                settings.edit().putBoolean(CoreLab.LAN_ENABLED, enabled).apply());
        panel.addView(lan);
        var boot = new CheckBox(this);
        boot.setText("Start Home Assistant when the device starts");
        boot.setChecked(settings.getBoolean(CoreLab.START_ON_BOOT, false));
        boot.setOnCheckedChangeListener((view, enabled) ->
                settings.edit().putBoolean(CoreLab.START_ON_BOOT, enabled).apply());
        panel.addView(boot);
        setContentView(panel);
        launch.requestFocus();
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void openHome(String path) {
        int port;
        try {
            port = CoreLab.configuredPort(getFilesDir());
        } catch (java.io.IOException | org.json.JSONException error) {
            android.widget.Toast.makeText(this, "Home Assistant is not ready.", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        browser = new WebView(this);
        browser.getSettings().setJavaScriptEnabled(true);
        browser.getSettings().setDomStorageEnabled(true);
        browser.getSettings().setAllowFileAccess(false);
        browser.getSettings().setAllowContentAccess(false);
        browser.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri target = request.getUrl();
                return !"http".equals(target.getScheme()) || !"127.0.0.1".equals(target.getHost())
                        || target.getPort() != port;
            }
        });
        setContentView(browser);
        browser.requestFocus();
        browser.loadUrl("http://127.0.0.1:" + port + path);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (browser == null) {
            super.onBackPressed();
            return;
        }
        var previous = browser;
        browser = null;
        showControls();
        previous.destroy();
    }

    @Override protected void onDestroy() {
        if (browser != null) browser.destroy();
        super.onDestroy();
    }
}
