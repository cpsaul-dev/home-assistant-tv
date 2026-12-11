package org.homeruntime.tv;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.contract.ActivityResultContracts;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ServerWebActivity extends ComponentActivity {
    static final String BACKUPS = "backups";
    static final String DASHBOARD = "dashboard";
    static final String DEVICES = "devices";
    static final String CAMERA = "camera";
    static final String RETURN_AFTER_SETUP = "return_after_setup";
    static final String PORT = "port";
    private int port;
    private final ExecutorService transfers = Executors.newSingleThreadExecutor();
    private WebView web;
    private ValueCallback<Uri[]> incomingFile;
    private String outgoingFile;
    private int onboardingNavigationKey = KeyEvent.KEYCODE_UNKNOWN;
    private boolean returningToHome;

    private final androidx.activity.result.ActivityResultLauncher<android.content.Intent> selectFile =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (incomingFile == null) return;
                ValueCallback<Uri[]> callback = incomingFile;
                incomingFile = null;
                callback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(
                        result.getResultCode(), result.getData()));
            });

    private final androidx.activity.result.ActivityResultLauncher<String> saveFile =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/octet-stream"), destination -> {
                String address = outgoingFile;
                outgoingFile = null;
                if (destination == null || address == null) return;
                transfers.execute(() -> saveDownload(address, destination));
            });

    @SuppressLint("SetJavaScriptEnabled")
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        port = getIntent().getIntExtra(PORT, RuntimeInstaller.PORT);
        if (state != null) outgoingFile = state.getString("pending_download");
        web = new WebView(this) {
            @Override public boolean dispatchKeyEvent(KeyEvent event) {
                return super.dispatchKeyEvent(onboardingKey(event, getUrl()));
            }
        };
        var settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !local(request.getUrl());
            }

            @Override public void onPageFinished(WebView view, String url) {
                if (isTvOnboarding(url) && url.equals(view.getUrl())) {
                    view.evaluateJavascript("document.body.style.zoom = '0.66'", null);
                }
                returnAfterSetup(url);
            }

            @Override public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                returnAfterSetup(url);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                                        FileChooserParams params) {
                if (incomingFile != null) incomingFile.onReceiveValue(null);
                incomingFile = callback;
                try {
                    selectFile.launch(params.createIntent());
                } catch (ActivityNotFoundException exception) {
                    incomingFile = null;
                    callback.onReceiveValue(null);
                    notifyTransfer(R.string.server_transfer_failed);
                }
                return true;
            }
        });
        web.setDownloadListener((address, userAgent, disposition, mime, length) -> {
            if (!local(Uri.parse(address)) || outgoingFile != null) return;
            outgoingFile = address;
            try {
                saveFile.launch(URLUtil.guessFileName(address, disposition, mime));
            } catch (ActivityNotFoundException exception) {
                outgoingFile = null;
                notifyTransfer(R.string.server_transfer_failed);
            }
        });
        setContentView(web);
        String path = "/";
        if (getIntent().getBooleanExtra(BACKUPS, false)) path = "/config/backup";
        if (getIntent().getBooleanExtra(DASHBOARD, false)) path = "/casa-tv/casa";
        if (getIntent().getBooleanExtra(DEVICES, false)) path = HomeAssistant.DEVICES_PATH;
        String camera = getIntent().getStringExtra(CAMERA);
        if (HomeAssistant.isCamera(camera)) path = HomeAssistant.cameraPath(camera);
        web.loadUrl("http://127.0.0.1:" + port + path);
    }

    private void returnAfterSetup(String address) {
        if (returningToHome || address == null || !getIntent().getBooleanExtra(RETURN_AFTER_SETUP, false)) return;
        Uri uri = Uri.parse(address);
        String path = uri.getPath();
        if (!local(uri) || path == null
                || !(path.equals("/home") || path.startsWith("/home/")
                || path.startsWith("/lovelace") || path.startsWith("/dashboard"))) return;
        returningToHome = true;
        transfers.execute(() -> {
            boolean complete = RuntimeHealth.setupStatus(port) == 200;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (!complete) {
                    returningToHome = false;
                    return;
                }
                Intent home = new Intent("org.homeruntime.tv.OPEN_LOCAL_HOME").setPackage("org.homeruntime.tv")
                        .putExtra("local_server_port", port)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                try {
                    startActivity(home);
                    finish();
                } catch (ActivityNotFoundException exception) {
                    returningToHome = false;
                }
            });
        });
    }

    private KeyEvent onboardingKey(KeyEvent event, String address) {
        int key = event.getKeyCode();
        if (event.getAction() == KeyEvent.ACTION_UP && key == onboardingNavigationKey) {
            onboardingNavigationKey = KeyEvent.KEYCODE_UNKNOWN;
            return asTab(event);
        }
        if ((key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_DPAD_UP)
                && isTvLocalPage(address)) {
            onboardingNavigationKey = key;
            return asTab(event);
        }
        return event;
    }

    private boolean isTvOnboarding(String address) {
        return isTvLocalPage(address) && "/onboarding.html".equals(Uri.parse(address).getPath());
    }

    private boolean isTvLocalPage(String address) {
        int mode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK;
        if (mode != Configuration.UI_MODE_TYPE_TELEVISION || address == null) return false;
        return local(Uri.parse(address));
    }

    private static KeyEvent asTab(KeyEvent event) {
        int modifiers = event.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP ? KeyEvent.META_SHIFT_ON : 0;
        return new KeyEvent(event.getDownTime(), event.getEventTime(), event.getAction(),
                KeyEvent.KEYCODE_TAB, event.getRepeatCount(), modifiers, event.getDeviceId(),
                0, event.getFlags(), event.getSource());
    }

    private boolean local(Uri uri) {
        return "http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost())
                && uri.getPort() == port && uri.getUserInfo() == null;
    }

    private void saveDownload(String address, Uri destination) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(30000);
            String cookies = CookieManager.getInstance().getCookie(address);
            if (cookies != null) connection.setRequestProperty("Cookie", cookies);
            if (connection.getResponseCode() != 200) throw new IOException("Download unavailable");
            try (var source = connection.getInputStream();
                 var output = getContentResolver().openOutputStream(destination, "wt")) {
                if (output == null) throw new IOException("Destination unavailable");
                byte[] buffer = new byte[128 * 1024];
                int count;
                while ((count = source.read(buffer)) != -1) output.write(buffer, 0, count);
            }
            notifyTransfer(R.string.server_transfer_saved);
        } catch (IOException | SecurityException exception) {
            Diagnostics.record(this, "backup_download_failed");
            notifyTransfer(R.string.server_transfer_failed);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private void notifyTransfer(int text) {
        runOnUiThread(() -> {
            if (!isDestroyed()) Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (outgoingFile != null) state.putString("pending_download", outgoingFile);
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        if (incomingFile != null) incomingFile.onReceiveValue(null);
        transfers.shutdownNow();
        web.stopLoading();
        web.destroy();
        super.onDestroy();
    }
}
