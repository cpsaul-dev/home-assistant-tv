package org.casa.runtimecore;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;
import android.text.SpannableString;
import android.text.style.StyleSpan;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.Executors;
import org.json.JSONException;

/** Small management UI for the independently installed Casa Server package. */
public final class LabActivity extends Activity {
    private static final int PAPER = 0xffece6df;
    private static final int INK = 0xff262832;
    private static final int ACCENT = 0xff2e405b;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private WebView browser;
    private Button serverTile;
    private boolean visible;
    private static final int BLE_PERMISSION_REQUEST = 10;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!visible || browser != null) return;
            worker.execute(() -> {
                boolean core = health();
                boolean matter = matterListening();
                ui.post(() -> {
                    if (visible && browser == null && serverTile != null) {
                        setTileLabel(serverTile, R.string.server, core
                                ? matter ? R.string.running : R.string.matter_starting
                                : R.string.offline);
                        ui.postDelayed(this, 2500);
                    }
                });
            });
        }
    };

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

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        refresh.run();
    }

    @Override protected void onPause() {
        visible = false;
        ui.removeCallbacks(refresh);
        super.onPause();
    }

    private void showControls() {
        var scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(PAPER);
        FrameLayout screen = new FrameLayout(this);
        scroll.addView(screen);
        var panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(24), dp(16), dp(24));
        int available = getResources().getConfiguration().screenWidthDp;
        var placement = new FrameLayout.LayoutParams(dp(Math.min(remainingWidth(available), 864)),
                -2, Gravity.CENTER);
        screen.addView(panel, placement);
        var title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextColor(INK);
        title.setTextSize(34);
        title.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        panel.addView(title);

        var tiles = new LinearLayout(this);
        tiles.setBaselineAligned(false);
        boolean horizontal = available >= 600;
        tiles.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        var tilesPlacement = new LinearLayout.LayoutParams(-1, -2);
        tilesPlacement.topMargin = dp(26);
        panel.addView(tiles, tilesPlacement);
        serverTile = tile(tiles, horizontal, R.string.server, R.string.checking, this::serverControls);
        tile(tiles, horizontal, R.string.update, R.string.view_updates, () -> openHome("/config/updates"));
        tile(tiles, horizontal, R.string.cloudflare, tunnelConfigured() ? R.string.configured : R.string.not_configured,
                this::configureTunnel);
        var about = new Button(this);
        about.setText(R.string.about);
        about.setAllCaps(false);
        about.setOnClickListener(view -> showAbout());
        var aboutPlacement = new LinearLayout.LayoutParams(-2, -2);
        aboutPlacement.gravity = Gravity.END;
        aboutPlacement.topMargin = dp(12);
        panel.addView(about, aboutPlacement);
        setContentView(scroll);
        serverTile.requestFocus();
    }

    private static int remainingWidth(int width) {
        return Math.max(160, width - 32);
    }

    private Button tile(LinearLayout row, boolean horizontal, int title, int detail, Runnable action) {
        var tile = new Button(this);
        setTileLabel(tile, title, detail);
        tile.setStateListAnimator(null);
        tile.setAllCaps(false);
        tile.setGravity(Gravity.CENTER);
        tile.setTextSize(16);
        tile.setPadding(dp(16), dp(10), dp(16), dp(10));
        tile.setOnClickListener(view -> action.run());
        var background = new StateListDrawable();
        int[] focus = {android.R.attr.state_focused};
        background.addState(focus, rounded(ACCENT));
        background.addState(new int[0], rounded(0xfffffbf4));
        tile.setBackground(background);
        tile.setTextColor(new ColorStateList(new int[][]{focus, {}}, new int[]{Color.WHITE, INK}));
        var place = new LinearLayout.LayoutParams(horizontal ? 0 : -1,
                horizontal ? dp(100) : dp(76), horizontal ? 1f : 0f);
        if (row.getChildCount() != 0) {
            if (horizontal) place.setMarginStart(dp(14));
            else place.topMargin = dp(8);
        }
        row.addView(tile, place);
        return tile;
    }

    private void setTileLabel(Button tile, int title, int detail) {
        String heading = getString(title);
        var label = new SpannableString(heading + "\n" + getString(detail));
        label.setSpan(new StyleSpan(Typeface.BOLD), 0, heading.length(), 0);
        if (!android.text.TextUtils.equals(tile.getText(), label)) tile.setText(label);
    }

    private GradientDrawable rounded(int fill) {
        var background = new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(18));
        return background;
    }

    private void showAbout() {
        new AlertDialog.Builder(this, R.style.CasaDialog)
                .setTitle(R.string.about)
                .setMessage(getString(R.string.casa_credits) + "\n\n" + getString(R.string.third_party_summary))
                .setPositiveButton(android.R.string.ok, null).show();
    }

    private void serverControls() {
        int[] labels = {R.string.start, R.string.stop, R.string.open, R.string.boot, R.string.ble_settings};
        new AlertDialog.Builder(this, R.style.CasaDialog).setTitle(R.string.server)
                .setItems(Arrays.stream(labels).mapToObj(this::getText).toArray(CharSequence[]::new),
                        (dialog, selected) -> {
                            if (selected == 0) startServer();
                            else if (selected == 1) stopService(new Intent(this, CoreLab.class));
                            else if (selected == 2) openHome("/");
                            else if (selected == 3) bootSetting();
                            else configureBluetooth();
                        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void configureBluetooth() {
        var settings = getSharedPreferences(CoreLab.SETTINGS, MODE_PRIVATE);
        boolean enabled = settings.getBoolean(BleAdvertisements.ENABLED, false);
        new AlertDialog.Builder(this, R.style.CasaDialog)
                .setTitle(R.string.ble_settings)
                .setMessage(R.string.ble_explanation)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(enabled ? R.string.ble_disable : R.string.ble_enable,
                        (dialog, button) -> {
                            if (enabled || bluetoothPermissionsGranted()) {
                                saveBluetooth(!enabled);
                            } else {
                                requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_SCAN,
                                        android.Manifest.permission.BLUETOOTH_CONNECT}, BLE_PERMISSION_REQUEST);
                            }
                        }).show();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == BLE_PERMISSION_REQUEST && bluetoothPermissionsGranted()) saveBluetooth(true);
    }

    private boolean bluetoothPermissionsGranted() {
        return checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN)
                == android.content.pm.PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void saveBluetooth(boolean enabled) {
        getSharedPreferences(CoreLab.SETTINGS, MODE_PRIVATE).edit()
                .putBoolean(BleAdvertisements.ENABLED, enabled).apply();
        Toast.makeText(this, R.string.ble_restart, Toast.LENGTH_LONG).show();
    }

    private void bootSetting() {
        var settings = getSharedPreferences(CoreLab.SETTINGS, MODE_PRIVATE);
        String[] labels = {getString(R.string.boot), getString(R.string.lan)};
        String[] keys = {CoreLab.START_ON_BOOT, CoreLab.LAN_ENABLED};
        boolean[] choices = {settings.getBoolean(keys[0], false), settings.getBoolean(keys[1], false)};
        new AlertDialog.Builder(this, R.style.CasaDialog).setTitle(R.string.server)
                .setMultiChoiceItems(labels, choices, (dialog, position, enabled) -> choices[position] = enabled)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, button) -> settings.edit()
                        .putBoolean(keys[0], choices[0]).putBoolean(keys[1], choices[1]).apply()).show();
    }

    private boolean tunnelConfigured() {
        return new File(getFilesDir(), CloudflareRuntime.TOKEN).isFile();
    }

    private void configureTunnel() {
        try {
            if (!Arrays.asList(getAssets().list("")).contains(CloudflareRuntime.ASSET)) {
                new AlertDialog.Builder(this, R.style.CasaDialog).setTitle(R.string.cloudflare).setMessage(R.string.connector_missing)
                        .setPositiveButton(android.R.string.ok, null).show();
                return;
            }
        } catch (IOException error) {
            return;
        }
        var input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setSingleLine(true);
        input.setHint(R.string.token);
        new AlertDialog.Builder(this, R.style.CasaDialog).setTitle(R.string.cloudflare).setMessage(R.string.tunnel_help)
                .setView(input)
                .setNeutralButton(R.string.remove_token, (dialog, button) -> saveToken(""))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, button) -> saveToken(input.getText().toString().trim()))
                .show();
    }

    private void saveToken(String token) {
        try {
            var path = new File(getFilesDir(), CloudflareRuntime.TOKEN).toPath();
            if (token.isEmpty()) Files.deleteIfExists(path);
            else if (!token.matches("[A-Za-z0-9_+=/.-]{32,8192}")) {
                Toast.makeText(this, R.string.invalid_token, Toast.LENGTH_SHORT).show();
                return;
            } else Files.write(path, token.getBytes(StandardCharsets.UTF_8));
            showControls();
            Toast.makeText(this, R.string.tunnel_restart, Toast.LENGTH_LONG).show();
        } catch (IOException error) {
            Toast.makeText(this, R.string.tunnel_save_error, Toast.LENGTH_LONG).show();
        }
    }

    private void startServer() {
        startForegroundService(new Intent(this, CoreLab.class).setAction(CoreLab.RUN_CONTINUOUSLY));
    }

    private boolean health() {
        HttpURLConnection connection = null;
        try {
            int port = CoreLab.configuredPort(getFilesDir());
            connection = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/").openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(700);
            connection.setReadTimeout(700);
            int status = connection.getResponseCode();
            return status == 200 || status == 302;
        } catch (IOException | JSONException error) {
            return false;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static boolean matterListening() {
        try (var socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", 39581), 450);
            return true;
        } catch (IOException error) {
            return false;
        }
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void openHome(String path) {
        int port;
        try {
            port = CoreLab.configuredPort(getFilesDir());
        } catch (IOException | JSONException error) {
            Toast.makeText(this, R.string.offline, Toast.LENGTH_SHORT).show();
            return;
        }
        ui.removeCallbacks(refresh);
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
        refresh.run();
    }

    @Override protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        if (browser != null) browser.destroy();
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
