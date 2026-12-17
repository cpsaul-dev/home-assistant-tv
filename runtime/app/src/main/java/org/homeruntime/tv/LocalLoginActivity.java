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
    static final String ADDRESS = "address";
    static final String ALLOW_HTTP = "allow_http";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private WebView web;
    private boolean exchanging;

    @SuppressLint("SetJavaScriptEnabled")
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        int port = getIntent().getIntExtra(PORT, 0);
        String address = getIntent().getStringExtra(ADDRESS);
        boolean allowHttp = address == null || getIntent().getBooleanExtra(ALLOW_HTTP, false);
        LocalHomeLogin login;
        try {
            if (address == null) {
                login = new LocalHomeLogin(port);
            } else {
                address = address.trim();
                new HomeAssistant(address, () -> "", allowHttp);
                String origin = address.endsWith("/") ? address.substring(0, address.length() - 1) : address;
                login = new LocalHomeLogin(origin, origin);
            }
        } catch (IllegalArgumentException error) {
            failed();
            return;
        }
        boolean remote = address != null;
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
        web.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_YES);
        var settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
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
                worker.execute(() -> exchange(login, code, port, remote, allowHttp));
                return true;
            }
        });
        setContentView(web);
        web.loadUrl(login.authorize());
    }

    private void exchange(LocalHomeLogin login, String code, int port, boolean remote, boolean allowHttp) {
        try {
            String refresh = login.exchange(code);
            new HomeAssistant(login.origin(), login.refreshable(refresh), allowHttp).checkConnection();
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                var settings = getSharedPreferences("connection", MODE_PRIVATE);
                try {
                    var edit = settings.edit().putString("url", login.origin())
                            .putBoolean("http", allowHttp);
                    if (remote) {
                        edit.remove("oauth_client_port").putString("oauth_client_origin", login.origin());
                    } else {
                        edit.remove("oauth_client_origin").putInt("oauth_client_port", port)
                                .putBoolean("local_ready", true).putInt("local_port", port);
                    }
                    new TokenStore(settings).save(edit, refresh);
                    setResult(RESULT_OK, new android.content.Intent().putExtra(ADDRESS, remote));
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
