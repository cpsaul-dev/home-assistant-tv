package org.homeruntime.tv;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.KeyEvent;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.activity.ComponentActivity;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LocalLoginActivity extends ComponentActivity {
    static final String PORT = "port";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private WebView web;
    private boolean exchanging;

    @SuppressLint("SetJavaScriptEnabled")
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        int port = getIntent().getIntExtra(PORT, 0);
        if (port < 1024 || port > 65535) {
            finish();
            return;
        }
        LocalHomeLogin login = new LocalHomeLogin(port);
        web = new WebView(this) {
            @Override public boolean dispatchKeyEvent(KeyEvent event) {
                int key = event.getKeyCode();
                if (key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_DPAD_UP) {
                    int modifiers = key == KeyEvent.KEYCODE_DPAD_UP ? KeyEvent.META_SHIFT_ON : 0;
                    event = new KeyEvent(event.getDownTime(), event.getEventTime(), event.getAction(),
                            KeyEvent.KEYCODE_TAB, event.getRepeatCount(), modifiers, event.getDeviceId(),
                            0, event.getFlags(), event.getSource());
                }
                return super.dispatchKeyEvent(event);
            }
        };
        var settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!login.local(request.getUrl())) return true;
                if (!LocalHomeLogin.CALLBACK.equals(request.getUrl().getPath())) return false;
                if (!request.isForMainFrame() || exchanging) return true;
                String code = login.accept(request.getUrl());
                if (code == null) {
                    failed();
                    return true;
                }
                exchanging = true;
                worker.execute(() -> exchange(login, code, port));
                return true;
            }
        });
        setContentView(web);
        web.loadUrl(login.authorize());
    }

    private void exchange(LocalHomeLogin login, String code, int port) {
        try {
            String refresh = login.exchange(code);
            new HomeAssistant(login.origin(), login.refreshable(refresh, port), true).checkConnection();
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                var settings = getSharedPreferences("connection", MODE_PRIVATE);
                try {
                    new TokenStore(settings).save(settings.edit().remove("oauth_client_origin").putString("url", login.origin())
                            .putBoolean("http", true).putInt("oauth_client_port", port)
                            .putBoolean("local_ready", true).putInt("local_port", port), refresh);
                    setResult(RESULT_OK);
                    finish();
                } catch (Exception exception) {
                    failed();
                }
            });
        } catch (Exception exception) {
            runOnUiThread(this::failed);
        }
    }

    private void failed() {
        if (isDestroyed()) return;
        Diagnostics.record(this, "local_login_failed");
        Toast.makeText(this, R.string.connection_unverified, Toast.LENGTH_LONG).show();
        finish();
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        if (web != null) {
            web.stopLoading();
            web.destroy();
        }
        super.onDestroy();
    }
}
