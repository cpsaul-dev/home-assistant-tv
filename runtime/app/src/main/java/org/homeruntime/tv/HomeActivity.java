package org.homeruntime.tv;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HomeActivity extends ComponentActivity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private NordicPanel devicePanel;
    private LinearLayout entityGrid;
    private LinearLayout sensorGrid;
    private TextView favoriteHeading;
    private LinearLayout favoriteGrid;
    private TextView sensorHeading;
    private LinearLayout cameraGrid;
    private TextView cameraHeading;
    private TextView deviceHeading;
    private final java.util.EnumMap<Category, Button> categoryButtons = new java.util.EnumMap<>(Category.class);
    private Category category = Category.ALL;
    private boolean lockCommandRunning;
    private boolean loadingLockDetails;
    private PendingLock pendingLock;
    private record PendingLock(HomeAssistant connection, String id, String expectedState, long deadline) {}
    private enum LockAction {
        LOCK(R.string.home_lock_action, "locked"),
        UNLOCK(R.string.home_unlock_action, "unlocked"),
        OPEN(R.string.home_open_door, "open");

        final int label;
        final String state;
        LockAction(int label, String state) { this.label = label; this.state = state; }
    }
    private boolean loadingDevices;
    private boolean homeResumed;
    private boolean focusFirstDevice;
    private boolean dashboardDragMode;
    private HomeAssistant.HomeSnapshot displayedSnapshot;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshVisibleHome = this::refreshDevices;
    private long connectionRetryMs = 2_000;
    private TextView status;
    private TextView weather;
    private TextView homeConnectionLabel;
    private long lastHomeNameReadMs;
    private final androidx.activity.result.ActivityResultLauncher<String> diagnosticDocument =
            Diagnostics.registerExport(this, worker, result -> {
                if (status != null) status.setText(result);
            });
    private Button refresh;
    private Button findServer;
    private SharedPreferences settings;
    private volatile HomeAssistant assistant;
    private NfcActions nfcActions;
    private Runnable stopDiscovery;
    private Runnable backAction;
    private LanHomePairing pairing;
    private static final String HOME_ASSISTANT_SERVICE = "_home-assistant._tcp";
    private static final String THREAD_SERVICE = "_meshcop._udp";
    private enum Category {
        ALL(R.string.home_category_all), CLIMATE(R.string.home_category_climate),
        SECURITY(R.string.home_category_security), PRESENCE(R.string.home_category_presence);

        final int label;
        Category(int label) { this.label = label; }
    }
    private enum Background {
        CABIN(R.string.background_cabin, R.drawable.nordic_house),
        TEIDE(R.string.background_teide, R.drawable.teide_winter),
        DACHSTEIN(R.string.background_dachstein, R.drawable.dachstein_winter),
        GROSSGLOCKNER(R.string.background_grossglockner, R.drawable.grossglockner_winter);

        final int label;
        final int image;

        Background(int label, int image) {
            this.label = label;
            this.image = image;
        }
    }
    private static final List<String> ZIGBEE_SERVICES = java.util.Arrays.asList(
            "_zigbee-coordinator._tcp", "_slzb-06._tcp", "_uzg-01._tcp", "_zigstar_gw._tcp");

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (backAction == null) finish();
                else backAction.run();
            }
        });
        Diagnostics.record(this, "client_open");
        settings = getSharedPreferences("connection", MODE_PRIVATE);
        nfcActions = new NfcActions(this, worker);
        var entry = getIntent().getComponent();
        int localPort = entry != null && "org.homeruntime.tv.LocalHomeEntry".equals(entry.getClassName())
                ? getIntent().getIntExtra("local_server_port", 0) : 0;
        rememberLocalServer(localPort);
        showEntry();
        nfcActions.handle(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        var entry = intent.getComponent();
        if (entry != null && "org.homeruntime.tv.LocalHomeEntry".equals(entry.getClassName())) {
            rememberLocalServer(intent.getIntExtra("local_server_port", 0));
            showEntry();
        } else if ("org.homeruntime.tv.OPEN_HOME".equals(intent.getAction())) {
            closePairing();
            if (stopDiscovery != null) {
                stopDiscovery.run();
                stopDiscovery = null;
            }
            showEntry();
        }
        nfcActions.handle(intent);
    }

    private void showEntry() {
        if (isQuickHome() || settings.contains("url")) showHome();
        else if (settings.getBoolean("local_ready", false)) showLocalHome();
        else showWelcome();
    }

    protected boolean isQuickHome() {
        return false;
    }

    @Override protected void onResume() {
        super.onResume();
        if (nfcActions != null) nfcActions.resume();
        homeResumed = true;
        if (entityGrid != null && entityGrid.isAttachedToWindow()) refreshDevices();
    }

    @Override protected void onPause() {
        homeResumed = false;
        refreshHandler.removeCallbacks(refreshVisibleHome);
        if (nfcActions != null) nfcActions.pause();
        super.onPause();
    }

    @Override public void onUserInteraction() {
        focusFirstDevice = false;
        super.onUserInteraction();
    }

    String nfcOrigin() {
        return settings.getString("url", "");
    }

    NfcActions nfcActions() {
        return nfcActions;
    }

    HomeAssistant nfcConnection(String expectedOrigin) {
        return expectedOrigin != null && !expectedOrigin.isEmpty() && expectedOrigin.equals(nfcOrigin())
                ? assistant : null;
    }

    void setPanelBack(Runnable action) {
        backAction = action;
    }

    private static final String SERVER_PACKAGE = "org.homeruntime.tv.server";
    private static final String IN_APP_RUNTIME_PACKAGE = "org.casa.runtimecore";
    private final androidx.activity.result.ActivityResultLauncher<Intent> localLogin =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK) return;
                if (result.getData() != null && result.getData().getBooleanExtra(LocalLoginActivity.ADDRESS, false)) {
                    showHome();
                } else showClientReady();
            });
    private final androidx.activity.result.ActivityResultLauncher<Intent> serverEntry =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    Intent data = result.getData();
                    int oldPort = settings.getInt("local_port", 18127);
                    int newPort = data == null ? oldPort : data.getIntExtra("server_port", oldPort);
                    rememberLocalServer(newPort);
                    if (settings.contains("url")) showHome();
                    else showLocalHome();
                }
            });

    private void rememberLocalServer(int port) {
        if (port < 1024 || port > 65535) return;
        int previousPort = settings.getInt("local_port", 18127);
        var edit = settings.edit().putBoolean("local_ready", true).putInt("local_port", port);
        if (("http://127.0.0.1:" + previousPort).equals(settings.getString("url", ""))) {
            edit.putString("url", "http://127.0.0.1:" + port);
        }
        edit.apply();
    }

    private record NetworkResult(boolean scanned, List<String> routers, List<String> coordinators,
                                 List<NsdServiceInfo> homes) {}

    private void showWelcome() {
        backAction = null;
        if (stopDiscovery != null) {
            stopDiscovery.run();
            stopDiscovery = null;
        }
        NordicPanel panel = new NordicPanel(this, R.string.welcome_home, true);
        panel.welcomeSpacing();
        Button connect = panel.action(R.string.pair_existing,
                view -> SetupGuide.confirm(this, false, this::showWelcome, this::discoverExisting));
        panel.action(R.string.about, view -> showAbout(this::showWelcome));
        panel.show();
        connect.requestFocus();
    }

    private void discoverExisting() {
        discoverExisting(this::showWelcome);
    }

    private void discoverExisting(Runnable back) {
        discoveryScreen(back);
        stopDiscovery = scanNetwork(true, result -> {
            stopDiscovery = null;
            if (result.homes().isEmpty()) configureDiscovered("");
            else if (result.homes().size() == 1) resolveHome(result.homes().get(0), back);
            else showNetworkChoices(result.homes(), back);
        });
    }

    private void discoveryScreen(Runnable back) {
        backAction = () -> {
            if (stopDiscovery != null) {
                stopDiscovery.run();
                stopDiscovery = null;
            }
            back.run();
        };
        NordicPanel panel = new NordicPanel(this, R.string.setup_discover, true);
        panel.status().setText(R.string.resolving_home);
        panel.progress().setIndeterminate(true);
        panel.show();
    }

    private void showNetworkChoices(List<NsdServiceInfo> servers, Runnable back) {
        backAction = back;
        NordicPanel panel = new NordicPanel(this, R.string.pair_existing, true);
        Button first = null;
        for (NsdServiceInfo server : servers) {
            Button use = panel.action(R.string.pair_existing, view -> resolveHome(server, () -> showNetworkChoices(servers, back)));
            use.setText(server.getServiceName());
            if (first == null) first = use;
        }
        panel.action(R.string.manual_address, view -> configure("", !settings.contains("url")));
        panel.show();
        if (first != null) first.requestFocus();
    }

    private Intent serverIntent() {
        var packages = getPackageManager();
        var action = "org.homeruntime.tv.OPEN_SERVER_SETTINGS";
        for (String provider : new String[]{SERVER_PACKAGE, IN_APP_RUNTIME_PACKAGE}) {
            if (!trustedServerProvider(packages, provider)) continue;
            var intent = new Intent(action).setPackage(provider);
            if (intent.resolveActivity(packages) != null) return intent;
        }
        throw new ActivityNotFoundException();
    }

    private boolean trustedServerProvider(android.content.pm.PackageManager packages, String provider) {
        if (packages.checkSignatures(getPackageName(), provider)
                == android.content.pm.PackageManager.SIGNATURE_MATCH) return true;
        if (!IN_APP_RUNTIME_PACKAGE.equals(provider) || android.os.Build.VERSION.SDK_INT < 28) return false;
        try {
            var localSigning = packages.getPackageInfo(getPackageName(),
                    android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES).signingInfo;
            if (localSigning == null || localSigning.hasMultipleSigners()) return false;
            for (var certificate : localSigning.getSigningCertificateHistory()) {
                if (packages.hasSigningCertificate(provider, certificate.toByteArray(),
                        android.content.pm.PackageManager.CERT_INPUT_RAW_X509)) return true;
            }
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            return false;
        }
        return false;
    }

    private void showLocalHome() {
        if (settings.contains("url")) {
            showClientReady();
            return;
        }
        backAction = this::showWelcome;
        NordicPanel panel = new NordicPanel(this, R.string.connection, true);
        TextView health = panel.status();
        health.setText(R.string.checking);
        int mode = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK;
        if (mode == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) {
            TextView keyboard = panel.status();
            keyboard.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_NONE);
            keyboard.setTextSize(15);
            keyboard.setText(R.string.tv_phone_keyboard);
        }
        int port = settings.getInt("local_port", 18127);
        Button open = panel.action(R.string.client_controls, view -> localLogin.launch(
                new Intent(this, LocalLoginActivity.class).putExtra(LocalLoginActivity.PORT, port)));
        panel.show();
        open.requestFocus();
        worker.execute(() -> {
            int current = RuntimeHealth.setupStatus(port);
            runOnUiThread(() -> {
                if (!isDestroyed() && health.isAttachedToWindow()) {
                    health.setText(current == 200 ? R.string.local_server_running
                            : current == 302 ? R.string.local_server_setup_pending : R.string.local_server_unavailable);
                }
            });
        });
    }

    private void showHome() {
        backAction = null;
        connectionRetryMs = 2_000;
        NordicPanel panel = new NordicPanel(this, R.string.home, false, isQuickHome());
        devicePanel = panel;
        displayedSnapshot = null;
        lastHomeNameReadMs = 0;
        homeConnectionLabel = isQuickHome() ? null : panel.homeConnectionLabel();
        focusFirstDevice = true;
        category = Category.ALL;
        categoryButtons.clear();
        android.widget.TextClock clock = new android.widget.TextClock(this);
        clock.setTextSize(18);
        panel.foregroundText(clock);
        LinearLayout conditions = new LinearLayout(this);
        conditions.setGravity(android.view.Gravity.CENTER_VERTICAL);
        conditions.addView(clock);
        weather = new TextView(this);
        weather.setTextSize(14);
        panel.foregroundText(weather);
        weather.setPaddingRelative(getResources().getDimensionPixelSize(R.dimen.home_weather_spacing), 0, 0, 0);
        weather.setText(R.string.home_weather_unavailable);
        conditions.addView(weather);
        if (!isQuickHome()) panel.content.addView(conditions);
        LinearLayout categories = new LinearLayout(this);
        if (!isQuickHome()) {
            var categoryPlacement = new LinearLayout.LayoutParams(-1, -2);
            float density = getResources().getDisplayMetrics().density;
            categoryPlacement.topMargin = Math.round(density * 14);
            categoryPlacement.bottomMargin = Math.round(density * 4);
            panel.content.addView(categories, categoryPlacement);
        }
        for (Category option : Category.values()) {
            Button button = panel.category(categories, option.label, view -> {
                if (displayedSnapshot != null && category != option) {
                    category = option;
                    renderHome(displayedSnapshot);
                }
            });
            button.setText(categoryLabel(option));
            button.setVisibility(View.GONE);
            categoryButtons.put(option, button);
        }
        status = panel.status();
        if (!isQuickHome()) {
            panel.foregroundText(status);
            status.setVisibility(View.GONE);
            status.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
                @Override public void afterTextChanged(android.text.Editable text) {
                    status.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
                }
            });
        }
        if (dashboardDragMode && !isQuickHome()) {
            var editHint = panel.status();
            panel.foregroundText(editHint);
            int type = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK;
            editHint.setText(type == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
                    ? R.string.home_edit_remote_hint : R.string.home_edit_drag_hint);
        }
        favoriteHeading = panel.section(R.string.home_favorites);
        panel.foregroundText(favoriteHeading);
        favoriteHeading.setVisibility(View.GONE);
        favoriteGrid = new LinearLayout(this);
        favoriteGrid.setOrientation(LinearLayout.VERTICAL);
        favoriteGrid.setVisibility(View.GONE);
        panel.content.addView(favoriteGrid);
        sensorHeading = panel.section(R.string.home_sensors);
        panel.foregroundText(sensorHeading);
        sensorHeading.setVisibility(android.view.View.GONE);
        sensorGrid = new LinearLayout(this);
        sensorGrid.setOrientation(LinearLayout.VERTICAL);
        sensorGrid.setVisibility(android.view.View.GONE);
        panel.content.addView(sensorGrid);
        deviceHeading = panel.section(R.string.devices_section);
        if (!isQuickHome()) panel.foregroundText(deviceHeading);
        else deviceHeading.setVisibility(View.GONE);
        entityGrid = new LinearLayout(this);
        entityGrid.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(entityGrid);
        cameraHeading = panel.section(R.string.home_cameras);
        panel.foregroundText(cameraHeading);
        cameraHeading.setVisibility(android.view.View.GONE);
        cameraGrid = new LinearLayout(this);
        cameraGrid.setOrientation(LinearLayout.VERTICAL);
        cameraGrid.setVisibility(android.view.View.GONE);
        panel.content.addView(cameraGrid);
        refresh = panel.action(R.string.retry_connection, view -> refreshDevices());
        refresh.setVisibility(View.GONE);
        findServer = isQuickHome() || usesLocalRuntime() ? null
                : panel.action(R.string.home_search_server, view -> discoverExisting(this::showHome));
        if (findServer != null) findServer.setVisibility(View.GONE);
        Button configure;
        if (isQuickHome()) {
            panel.action(R.string.setup_open_home, view -> {
                startActivity(new Intent(this, HomeActivity.class).setAction("org.homeruntime.tv.OPEN_HOME")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
                finish();
            }).requestFocus();
            configure = null;
            panel.showQuickHome();
        } else {
            configure = panel.action(R.string.client_controls, view -> configureLocal());
            panel.homeActions(this::showHomeAddMenu, this::showHomeActionsMenu);
            panel.show(background().image);
        }
        try {
            if (settings.contains("url")) {
                String address = settings.getString("url", "");
                String token = new TokenStore(settings).read();
                int clientPort = settings.getInt("oauth_client_port", 0);
                String pairingOrigin = settings.getString("oauth_client_origin", "");
                if (!pairingOrigin.isEmpty()) {
                    assistant = new HomeAssistant(address, new LocalHomeLogin(address, pairingOrigin)
                            .refreshable(token), settings.getBoolean("http", false));
                } else if (clientPort != 0 && address.matches("http://127\\.0\\.0\\.1:[0-9]{4,5}")) {
                    int port = java.net.URI.create(address).getPort();
                    assistant = new HomeAssistant(address, new LocalHomeLogin(port).refreshable(token, clientPort), true);
                } else {
                    assistant = new HomeAssistant(address, token, settings.getBoolean("http", false));
                }
                if (configure != null) configure.setVisibility(View.GONE);
                entityGrid.post(refreshVisibleHome);
                return;
            }
        } catch (Exception exception) {
            assistant = null;
        }
        boolean hasAddress = settings.contains("url");
        status.setText(hasAddress ? R.string.home_connection_failed : R.string.setup_required);
        refresh.setEnabled(false);
        if (hasAddress && findServer != null) {
            findServer.setVisibility(View.VISIBLE);
            findServer.requestFocus();
        } else if (configure != null) configure.requestFocus();
    }

    private void configureLocal() {
        if (settings.getBoolean("local_ready", false) && !settings.contains("url")) {
            configure("http://127.0.0.1:" + settings.getInt("local_port", 18127));
        } else {
            configure();
        }
    }

    private void showHomeAddMenu(View anchor) {
        var menu = new android.widget.PopupMenu(new android.view.ContextThemeWrapper(this, R.style.HomePopup), anchor);
        menu.getMenu().add(0, 1, 0, R.string.home_add_device);
        menu.getMenu().add(0, 2, 1, R.string.home_integrations);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) addDevice();
            else if (item.getItemId() == 2) showIntegrations(this::showHome);
            else return false;
            return true;
        });
        menu.show();
    }

    private void showHomeActionsMenu(View anchor) {
        if (isTvClient()) {
            showTvHomeActions(anchor);
            return;
        }
        var menu = new android.widget.PopupMenu(new android.view.ContextThemeWrapper(this, R.style.HomePopup), anchor);
        menu.getMenu().add(0, 1, 0, R.string.home_settings);
        menu.getMenu().add(0, 2, 1, dashboardDragMode ? R.string.home_finish_editing : R.string.home_edit_tiles);
        menu.getMenu().add(0, 3, 2, R.string.home_hidden_tiles);
        menu.getMenu().add(0, 4, 3, R.string.home_automations);
        menu.getMenu().add(0, 5, 4, R.string.nfc_actions);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1 -> showSettings(this::showHome);
                case 2 -> {
                    dashboardDragMode = !dashboardDragMode;
                    showHome();
                }
                case 3 -> showHiddenTiles(this::showHome);
                case 4 -> showAutomations();
                case 5 -> nfcActions.show(this::showHome);
                default -> { return false; }
            }
            return true;
        });
        menu.show();
    }

    private void showTvHomeActions(View anchor) {
        var panel = new NordicPanel(this, R.string.home_settings);
        var content = panel.content;
        content.removeView(panel.heading);
        float density = getResources().getDisplayMetrics().density;
        int inset = Math.round(12 * density);
        content.setPadding(inset, 0, inset, inset);
        int width = Math.min(336, getResources().getConfiguration().screenWidthDp - 72);
        var popup = new android.widget.PopupWindow(content, Math.round(width * density), -2, true);
        popup.setBackgroundDrawable(androidx.core.content.ContextCompat.getDrawable(this, R.drawable.home_popup));
        popup.setElevation(Math.round(12 * density));
        popup.setOutsideTouchable(true);
        popup.setOnDismissListener(() -> {
            if (anchor.isAttachedToWindow()) anchor.requestFocus();
        });
        var first = panel.action(R.string.home_settings, view -> {
            popup.dismiss();
            showSettings(this::showHome);
        });
        panel.action(dashboardDragMode ? R.string.home_finish_editing : R.string.home_edit_tiles, view -> {
            popup.dismiss();
            dashboardDragMode = !dashboardDragMode;
            showHome();
        });
        panel.action(R.string.home_hidden_tiles, view -> {
            popup.dismiss();
            showHiddenTiles(this::showHome);
        });
        panel.action(R.string.home_automations, view -> {
            popup.dismiss();
            showAutomations();
        });
        int offset = Math.round(36 * density);
        if (anchor.getLayoutDirection() != View.LAYOUT_DIRECTION_RTL) offset = -offset;
        popup.showAsDropDown(anchor, offset, Math.round(10 * density), android.view.Gravity.END);
        first.requestFocus();
    }

    private boolean isTvClient() {
        return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK)
                == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION;
    }

    private void showAutomations() {
        new AutomationEditor(this, assistant, worker, this::showHome).show();
    }

    private void showSettings(Runnable back) {
        backAction = back;
        NordicPanel panel = new NordicPanel(this, R.string.home_settings, true);
        status = panel.status();
        Button first = panel.action(R.string.configure, view -> configureLocal());
        if (!usesLocalRuntime()) panel.action(R.string.home_search_server,
                view -> discoverExisting(() -> showSettings(back)));
        if (isTvClient()) {
            try {
                Intent server = serverIntent();
                panel.action(R.string.home_open_casa_server, view -> launchServer(server));
            } catch (ActivityNotFoundException ignored) {
                // The client can manage a remote Home Assistant without a local server app.
            }
        }
        if (assistant != null) {
            panel.action(R.string.home_rename, view -> showHomeNameSettings(() -> showSettings(back)));
        }
        panel.action(R.string.home_background, view -> showBackgrounds(back));
        panel.action(R.string.home_edit_categories, view -> showCategorySettings(() -> showSettings(back)));
        if (!isTvClient()) {
            panel.action(R.string.nfc_actions, view -> nfcActions.show(() -> showSettings(back)));
            panel.action(R.string.home_location, view -> showHomeLocation(() -> showSettings(back)));
            panel.action(R.string.ventilation_reminders, view -> showVentilation(() -> showSettings(back)));
        }
        panel.action(R.string.home_integrations, view -> showIntegrations(() -> showSettings(back)));
        panel.action(R.string.devices_section, view -> showDeviceRegistry(() -> showSettings(back)));
        panel.action(R.string.home_hidden_tiles, view -> showHiddenTiles(() -> showSettings(back)));
        if (settings.getBoolean("local_ready", false)) {
            panel.action(R.string.home_web_panel, view -> openServerPage("open_configured"));
        }
        panel.action(R.string.network_setup, view -> networkSetup());
        panel.action(R.string.diagnostic, view -> new AlertDialog.Builder(this).setTitle(R.string.diagnostic)
                .setMessage(R.string.diagnostics_summary)
                .setNegativeButton(R.string.close, null)
                .setNeutralButton(R.string.diagnostics_share, (dialog, option) ->
                        Diagnostics.share(this, worker, result -> status.setText(result)))
                .setPositiveButton(R.string.diagnostics_export, (dialog, option) -> {
                    try {
                        diagnosticDocument.launch("home-runtime-cliente.txt");
                    } catch (ActivityNotFoundException exception) {
                        status.setText(R.string.diagnostics_export_error);
                    }
                }).show());
        panel.action(R.string.about, view -> showAbout(() -> showSettings(back)));
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        first.requestFocus();
    }

    private void showAbout(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.about, true);
        panel.status().setText(R.string.app_name);
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (version != null) panel.status().setText(getString(R.string.about_version, version));
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            // The installed package normally provides its version through PackageManager.
        }
        panel.status().setText(R.string.casa_credits);
        panel.action(R.string.third_party_notices, view ->
                new AlertDialog.Builder(this).setTitle(R.string.third_party_notices)
                        .setMessage(R.string.third_party_summary)
                        .setPositiveButton(R.string.close, null).show());
        var close = panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        close.requestFocus();
    }

    private void showHomeNameSettings(Runnable back) {
        backAction = back;
        HomeAssistant connection = assistant;
        var panel = new NordicPanel(this, R.string.home_rename, true);
        var name = field(panel, R.string.home_rename, "", InputType.TYPE_CLASS_TEXT);
        var message = panel.status();
        message.setText(R.string.checking);
        name.setEnabled(false);
        var save = panel.action(R.string.save, view -> {
            String value = name.getText().toString().trim();
            if (value.isEmpty()) {
                name.setError(getText(R.string.home_name_required));
                return;
            }
            view.setEnabled(false);
            name.setEnabled(false);
            message.setText(R.string.checking);
            worker.execute(() -> {
                boolean saved = false;
                try {
                    if (assistant == connection) {
                        connection.renameHome(value);
                        saved = value.equals(connection.homeName());
                    }
                } catch (java.io.IOException | org.json.JSONException ignored) {
                    // Report server refusal without including connection details.
                }
                boolean verified = saved;
                runOnUiThread(() -> {
                    if (isDestroyed() || !name.isAttachedToWindow() || assistant != connection) return;
                    if (verified) back.run();
                    else {
                        message.setText(R.string.home_rename_error);
                        name.setEnabled(true);
                        view.setEnabled(true);
                    }
                });
            });
        });
        save.setEnabled(false);
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        worker.execute(() -> {
            String current = readHomeName(connection);
            runOnUiThread(() -> {
                if (isDestroyed() || !name.isAttachedToWindow() || assistant != connection) return;
                if (current.isEmpty()) {
                    message.setText(R.string.entity_error);
                    return;
                }
                name.setText(current);
                message.setText("");
                name.setEnabled(true);
                save.setEnabled(true);
                save.requestFocus();
            });
        });
    }

    private String categoryLabel(Category option) {
        return settings.getString("category_name_" + option.name(), getString(option.label));
    }

    private boolean categoryEnabled(Category option) {
        return settings.getBoolean("category_visible_" + option.name(), true);
    }

    private void showCategorySettings(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.home_edit_categories, true);
        var fields = new java.util.EnumMap<Category, EditText>(Category.class);
        var visible = new java.util.EnumMap<Category, android.widget.CheckBox>(Category.class);
        for (Category option : Category.values()) {
            if (option == Category.ALL) continue;
            var name = field(panel, option.label, categoryLabel(option), InputType.TYPE_CLASS_TEXT);
            name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
            fields.put(option, name);
            var toggle = new android.widget.CheckBox(this);
            toggle.setText(R.string.home_category_visible);
            toggle.setTextColor(0xff262832);
            toggle.setChecked(categoryEnabled(option));
            panel.content.addView(toggle);
            visible.put(option, toggle);
        }
        panel.action(R.string.save, view -> {
            var editor = settings.edit();
            for (var entry : fields.entrySet()) {
                Category option = entry.getKey();
                String name = entry.getValue().getText().toString().trim();
                String key = "category_name_" + option.name();
                if (name.isEmpty() || name.equals(getString(option.label))) editor.remove(key);
                else editor.putString(key, name);
                editor.putBoolean("category_visible_" + option.name(), visible.get(option).isChecked());
            }
            editor.apply();
            back.run();
        }).requestFocus();
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private Background background() {
        String selection = settings.getString("home_background", Background.CABIN.name());
        for (Background item : Background.values()) {
            if (item.name().equals(selection)) return item;
        }
        return Background.CABIN;
    }

    int savedBackdrop() {
        return isQuickHome() ? 0 : background().image;
    }

    private void showBackgrounds(Runnable back) {
        backAction = () -> showSettings(back);
        NordicPanel panel = new NordicPanel(this, R.string.home_background, true);
        Background selected = background();
        Button current = null;
        for (Background item : Background.values()) {
            Button option = panel.action(item.label, view -> {
                settings.edit().putString("home_background", item.name()).apply();
                showBackgrounds(back);
            });
            if (item == selected) {
                option.setText(getString(R.string.home_background_selected, getString(item.label)));
                current = option;
            }
        }
        panel.action(R.string.setup_guide_back, view -> showSettings(back));
        panel.show(selected.image);
        if (current != null) current.requestFocus();
    }

    private void openServerPage(String destination) {
        try {
            launchServer(serverIntent().putExtra(destination, true));
        } catch (ActivityNotFoundException exception) {
            showMissingServer();
        }
    }

    private void launchServer(Intent intent) {
        try {
            serverEntry.launch(intent);
        } catch (ActivityNotFoundException | SecurityException exception) {
            showMissingServer();
        }
    }

    private void showMissingServer() {
        android.widget.Toast.makeText(this, R.string.server_app_missing, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void addDevice() {
        HomeAssistant connection = assistant;
        backAction = this::showHome;
        var panel = new NordicPanel(this, R.string.home_add_device, true);
        TextView pairingStatus = panel.status();
        pairingStatus.setText(connection == null ? R.string.setup_required : R.string.checking);
        Button zigbee = panel.action(R.string.home_pair_zigbee, view -> {
            view.setEnabled(false);
            worker.execute(() -> {
                boolean opened = false;
                try {
                    if (assistant == connection) {
                        connection.startZigbeePairing();
                        opened = true;
                    }
                } catch (java.io.IOException | org.json.JSONException ignored) {
                    // Report the failure without disclosing details of the connection.
                }
                int text = opened ? R.string.home_pair_zigbee_open : R.string.home_pair_zigbee_failed;
                runOnUiThread(() -> {
                    if (!view.isAttachedToWindow()) return;
                    pairingStatus.setText(text);
                    view.setEnabled(true);
                });
            });
        });
        zigbee.setVisibility(View.GONE);
        panel.description(R.string.home_pair_matter, R.string.home_pair_matter_hint);
        panel.action(R.string.home_integrations, view -> showIntegrations(this::addDevice));
        Button back = panel.action(R.string.setup_guide_back, view -> showHome());
        panel.show();
        back.requestFocus();
        if (connection == null) return;
        worker.execute(() -> {
            int result;
            try {
                result = connection.canPairZigbee() ? R.string.home_pair_zigbee_ready : R.string.home_pair_zigbee_missing;
            } catch (java.io.IOException | org.json.JSONException exception) {
                result = R.string.entity_error;
            }
            int message = result;
            runOnUiThread(() -> {
                if (!pairingStatus.isAttachedToWindow() || assistant != connection) return;
                pairingStatus.setText(message);
                if (message == R.string.home_pair_zigbee_ready) {
                    zigbee.setVisibility(View.VISIBLE);
                    if (back.hasFocus()) zigbee.requestFocus();
                }
            });
        });
    }

    private void showIntegrations(Runnable back) {
        backAction = back;
        HomeAssistant connection = assistant;
        var panel = new NordicPanel(this, R.string.home_integrations, true);
        var message = panel.status();
        message.setText(connection == null ? R.string.setup_required : R.string.checking);
        var reload = panel.action(R.string.reload_matter, null);
        reload.setVisibility(View.GONE);
        var matterLog = panel.action(R.string.matter_log, view -> worker.execute(() -> {
            String result;
            try {
                result = connection.matterDiagnostics();
            } catch (java.io.IOException | org.json.JSONException error) {
                result = getString(R.string.matter_log_unavailable);
            }
            String text = result.isBlank() ? getString(R.string.matter_log_empty) : result;
            runOnUiThread(() -> {
                if (view.isAttachedToWindow() && assistant == connection) {
                    new AlertDialog.Builder(this).setTitle(R.string.matter_log).setMessage(text)
                            .setPositiveButton(R.string.close, null).show();
                }
            });
        }));
        matterLog.setVisibility(View.GONE);
        var entries = new LinearLayout(this);
        entries.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(entries);
        if (connection != null) {
            panel.action(R.string.integration_add, view -> new IntegrationSetup(this, connection, worker,
                    () -> showIntegrations(back)).show());
        }
        panel.action(R.string.setup_guide_back, view -> back.run()).requestFocus();
        panel.show();
        if (connection == null) return;
        worker.execute(() -> {
            java.util.List<HomeAssistant.Integration> installed;
            try {
                installed = connection.integrations();
            } catch (java.io.IOException | org.json.JSONException exception) {
                runOnUiThread(() -> message.setText(R.string.entity_error));
                return;
            }
            runOnUiThread(() -> {
                if (!message.isAttachedToWindow() || assistant != connection) return;
                message.setVisibility(installed.isEmpty() ? View.VISIBLE : View.GONE);
                message.setText(R.string.home_integrations_empty);
                installed.stream().filter(item -> item.domain().equals("matter") && !item.entryId().isEmpty())
                        .findFirst().ifPresent(matter -> {
                            reload.setVisibility(View.VISIBLE);
                            matterLog.setVisibility(View.VISIBLE);
                            reload.setOnClickListener(view -> {
                                reload.setEnabled(false);
                                worker.execute(() -> {
                                    boolean success;
                                    try {
                                        connection.reloadIntegration(matter);
                                        success = true;
                                    } catch (java.io.IOException error) {
                                        success = false;
                                        Diagnostics.record(this, "matter_reload_failed");
                                    }
                                    boolean reloaded = success;
                                    runOnUiThread(() -> {
                                        if (!reload.isAttachedToWindow() || assistant != connection) return;
                                        if (reloaded) showIntegrations(back);
                                        else {
                                            reload.setEnabled(true);
                                            message.setText(R.string.reload_matter_failed);
                                            message.setVisibility(View.VISIBLE);
                                        }
                                    });
                                });
                            });
                        });
                panel.showMenuTiles(entries, installed,
                        item -> item.title() + "\n" + getString("loaded".equals(item.state())
                                ? R.string.home_integration_loaded : R.string.home_integration_not_loaded),
                        item -> new AlertDialog.Builder(this).setTitle(item.title())
                                .setMessage(getString(R.string.home_integration_row, item.title(), item.domain(),
                                        getString("loaded".equals(item.state())
                                                ? R.string.home_integration_loaded : R.string.home_integration_not_loaded)))
                                .setPositiveButton(R.string.close, null).show());
            });
        });
    }

    private void showDeviceRegistry(Runnable back) {
        backAction = back;
        HomeAssistant connection = assistant;
        var panel = new NordicPanel(this, R.string.devices_section, true);
        TextView message = panel.status();
        message.setText(connection == null ? R.string.setup_required : R.string.checking);
        if (connection != null) panel.action(R.string.home_add_device, view -> addDevice());
        var entries = new LinearLayout(this);
        entries.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(entries);
        panel.action(R.string.setup_guide_back, view -> back.run()).requestFocus();
        panel.show();
        if (connection == null) return;
        worker.execute(() -> {
            java.util.List<HomeAssistant.RegisteredDevice> devices;
            try {
                devices = connection.registeredDevices();
            } catch (java.io.IOException | org.json.JSONException exception) {
                runOnUiThread(() -> message.setText(R.string.home_registry_unavailable));
                return;
            }
            runOnUiThread(() -> {
                if (!message.isAttachedToWindow() || assistant != connection) return;
                message.setVisibility(devices.isEmpty() ? View.VISIBLE : View.GONE);
                message.setText(R.string.home_registry_empty);
                for (var device : devices) {
                    String details = (device.manufacturer() + " " + device.model()).trim();
                    String label = details.isEmpty() || details.equalsIgnoreCase(device.name())
                            ? device.name() : getString(R.string.home_registry_row, device.name(), details);
                    panel.categoryRow(entries, label,
                            view -> editRegisteredDevice(connection, device, () -> showDeviceRegistry(back)));
                }
            });
        });
    }

    private void editRegisteredDevice(HomeAssistant connection, HomeAssistant.RegisteredDevice device, Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.device_edit, true);
        var name = field(panel, R.string.device_name, device.name(), InputType.TYPE_CLASS_TEXT);
        var message = panel.status();
        Button save = panel.action(R.string.save, view -> {
            String value = name.getText().toString().trim();
            if (value.isEmpty()) {
                name.setError(getText(R.string.home_name_required));
                return;
            }
            updateRegisteredDevice(connection, device, value, panel, message, back);
        });
        if (!device.configEntry().isEmpty()) {
            panel.action(R.string.device_remove, view -> {
                var dialog = new android.app.Dialog(this);
                var confirmation = new NordicPanel(this, R.string.device_remove, true);
                confirmation.status().setText(getString(R.string.device_remove_confirm, device.name()));
                var cancel = confirmation.action(R.string.setup_guide_back, button -> dialog.dismiss());
                confirmation.action(R.string.device_remove, button -> {
                    dialog.dismiss();
                    updateRegisteredDevice(connection, device, null, panel, message, back);
                });
                confirmation.showDialog(dialog);
                cancel.requestFocus();
            });
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        save.requestFocus();
    }

    private void updateRegisteredDevice(HomeAssistant connection, HomeAssistant.RegisteredDevice device, String name,
                                        NordicPanel panel, TextView message, Runnable back) {
        if (assistant != connection) return;
        panel.content.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        for (int i = 0; i < panel.content.getChildCount(); i++) panel.content.getChildAt(i).setEnabled(false);
        message.setText(R.string.checking);
        worker.execute(() -> {
            boolean success = false;
            try {
                if (name == null) connection.removeDevice(device);
                else connection.renameDevice(device, name);
                success = true;
            } catch (java.io.IOException | org.json.JSONException ignored) {
                // Leave the device visible when Home Assistant rejects the operation.
            }
            boolean saved = success;
            runOnUiThread(() -> {
                if (isDestroyed() || !message.isAttachedToWindow() || assistant != connection) return;
                if (saved) {
                    back.run();
                    return;
                }
                panel.content.setDescendantFocusability(android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS);
                for (int i = 0; i < panel.content.getChildCount(); i++) panel.content.getChildAt(i).setEnabled(true);
                message.setText(R.string.device_update_failed);
            });
        });
    }

    private boolean usesLocalRuntime() {
        return settings.getBoolean("local_ready", false) && settings.getString("url", "")
                .equals("http://127.0.0.1:" + settings.getInt("local_port", 18127));
    }

    private void openCamera(HomeAssistant.Camera camera) {
        if (usesLocalRuntime()) {
            try {
                serverEntry.launch(serverIntent().putExtra("open_camera", camera.id()));
                return;
            } catch (ActivityNotFoundException exception) {
                status.setText(R.string.home_camera_browser_missing);
                return;
            }
        }
        openBrowserPage(HomeAssistant.cameraPath(camera.id()), R.string.home_camera_browser_missing);
    }

    private void openBrowserPage(String path, int missingBrowser) {
        try {
            java.net.URI server = java.net.URI.create(settings.getString("url", ""));
            if (server.getHost() == null || server.getRawUserInfo() != null
                    || !("http".equals(server.getScheme()) || "https".equals(server.getScheme()))) {
                status.setText(R.string.setup_required);
                return;
            }
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                    server.resolve(path).toString())));
        } catch (ActivityNotFoundException exception) {
            status.setText(missingBrowser);
        } catch (IllegalArgumentException exception) {
            status.setText(R.string.setup_required);
        }
    }

    private void networkSetup() {
        LinearLayout panel = column(24);
        TextView results = new TextView(this);
        panel.addView(results);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.network_setup)
                .setView(scroll).setNegativeButton(R.string.close, null)
                .setPositiveButton(R.string.configure, (ignored, which) -> configure()).create();
        dialog.show();

        boolean localThread = getPackageManager().hasSystemFeature("android.hardware.thread_network");
        String hardware = getString(localThread ? R.string.thread_hardware_present : R.string.thread_hardware_absent);
        results.setText(getString(R.string.network_searching, hardware));
        Runnable cancel = scanNetwork(false, result -> results.setText(getString(R.string.network_results, hardware,
                discoveredNames(result.routers()), discoveredNames(result.coordinators()))));
        dialog.setOnDismissListener(ignored -> cancel.run());
    }

    private Runnable scanNetwork(boolean findHomes, java.util.function.Consumer<NetworkResult> onComplete) {
        NsdManager nsd = getSystemService(NsdManager.class);
        Handler main = new Handler(Looper.getMainLooper());
        TreeSet<String> routers = new TreeSet<>();
        TreeSet<String> coordinators = new TreeSet<>();
        java.util.Map<String, NsdServiceInfo> homes = new java.util.TreeMap<>();
        List<NsdManager.DiscoveryListener> listeners = new ArrayList<>();
        java.util.Set<String> started = new java.util.HashSet<>();
        Runnable finish = () -> {
            for (NsdManager.DiscoveryListener listener : listeners) {
                try {
                    nsd.stopServiceDiscovery(listener);
                } catch (IllegalArgumentException ignored) {
                    // Android may already have stopped a failed discovery.
                }
            }
            listeners.clear();
        };
        Runnable complete = () -> {
            finish.run();
            if (isDestroyed()) return;
            Diagnostics.record(this, "dns_sd devices=" + (routers.size() + coordinators.size()) + " servers=" + homes.size());
            onComplete.accept(new NetworkResult(!started.isEmpty(), new ArrayList<>(routers),
                    new ArrayList<>(coordinators), new ArrayList<>(homes.values())));
        };
        Runnable cancel = () -> {
            main.removeCallbacks(complete);
            finish.run();
        };
        if (nsd == null) {
            main.post(complete);
            return cancel;
        }

        List<String> serviceTypes = new ArrayList<>();
        if (findHomes) serviceTypes.add(HOME_ASSISTANT_SERVICE);
        else {
            serviceTypes.addAll(ZIGBEE_SERVICES);
            serviceTypes.add(THREAD_SERVICE);
        }
        for (String type : serviceTypes) {
            TreeSet<String> names = THREAD_SERVICE.equals(type) ? routers : coordinators;
            NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
                @Override public void onDiscoveryStarted(String serviceType) {
                    main.post(() -> {
                        if (listeners.contains(this)) started.add(type);
                    });
                }
                @Override public void onDiscoveryStopped(String serviceType) {}
                @Override public void onStartDiscoveryFailed(String serviceType, int error) {}
                @Override public void onStopDiscoveryFailed(String serviceType, int error) {}
                @Override public void onServiceFound(NsdServiceInfo service) {
                    main.post(() -> {
                        if (!listeners.contains(this)) return;
                        if (HOME_ASSISTANT_SERVICE.equals(type)) homes.put(service.getServiceName(), service);
                        else names.add(service.getServiceName());
                    });
                }
                @Override public void onServiceLost(NsdServiceInfo service) {
                    main.post(() -> {
                        if (HOME_ASSISTANT_SERVICE.equals(type)) homes.remove(service.getServiceName());
                        else names.remove(service.getServiceName());
                    });
                }
            };
            try {
                nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener);
                listeners.add(listener);
            } catch (IllegalArgumentException | SecurityException ignored) {
                // A failed service type does not prevent manual setup.
            }
        }
        main.postDelayed(complete, 6000);
        return cancel;
    }

    private String discoveredNames(List<String> names) {
        return names.isEmpty() ? getString(R.string.none_detected) : String.join(", ", names);
    }

    @SuppressWarnings("deprecation")
    private void resolveHome(NsdServiceInfo server, Runnable back) {
        discoveryScreen(back);
        Handler main = new Handler(Looper.getMainLooper());
        boolean[] pending = {true};
        java.util.function.Consumer<String> finish = address -> {
            if (isDestroyed() || !pending[0]) return;
            pending[0] = false;
            stopDiscovery = null;
            configureDiscovered(address);
        };
        Runnable timeout = () -> finish.accept("");
        stopDiscovery = () -> {
            pending[0] = false;
            main.removeCallbacks(timeout);
        };
        main.postDelayed(timeout, 6000);
        NsdManager nsd = getSystemService(NsdManager.class);
        if (nsd == null) {
            finish.accept("");
            return;
        }
        try {
            nsd.resolveService(server, new NsdManager.ResolveListener() {
                @Override public void onResolveFailed(NsdServiceInfo info, int error) {
                    main.post(timeout);
                }

                @Override public void onServiceResolved(NsdServiceInfo info) {
                    java.net.InetAddress host = info.getHost();
                    String address = host instanceof java.net.Inet4Address && info.getPort() > 0
                            ? "http://" + host.getHostAddress() + ":" + info.getPort() : "";
                    if (address.isEmpty() || !HomeAssistant.privateIpv4(host.getHostAddress())) {
                        main.post(timeout);
                        return;
                    }
                    main.post(() -> {
                        if (!pending[0] || isDestroyed()) return;
                        main.removeCallbacks(timeout);
                        main.postDelayed(timeout, 6000);
                        worker.execute(() -> {
                            boolean reachable = LocalHomeLogin.serverResponds(address);
                            main.post(() -> {
                                main.removeCallbacks(timeout);
                                finish.accept(reachable ? address : "");
                            });
                        });
                    });
                }
            });
        } catch (IllegalArgumentException | SecurityException exception) {
            finish.accept("");
        }
    }

    private void launchServerLogin(String address, boolean allowHttp) {
        localLogin.launch(new Intent(this, LocalLoginActivity.class)
                .putExtra(LocalLoginActivity.ADDRESS, address)
                .putExtra(LocalLoginActivity.ALLOW_HTTP, allowHttp));
    }

    private void configure() {
        configure(settings.getString("url", ""));
    }

    private void configure(String suggestedAddress) {
        configure(suggestedAddress, status == null);
    }

    private void configureDiscovered(String address) {
        configure(address, !settings.contains("url"), address.isEmpty());
    }

    private void configure(String suggestedAddress, boolean onboarding) {
        configure(suggestedAddress, onboarding, false);
    }

    private void configure(String suggestedAddress, boolean onboarding, boolean noServerFound) {
        if (!onboarding) backAction = this::showHome;
        else if (settings.getBoolean("local_ready", false)) backAction = this::showLocalHome;
        else backAction = this::showWelcome;
        NordicPanel form = new NordicPanel(this, R.string.connection, true);
        if (noServerFound) form.status().setText(R.string.home_search_no_server);
        EditText url = field(form, R.string.server_url, suggestedAddress, InputType.TYPE_TEXT_VARIATION_URI);
        EditText token = field(form, R.string.access_token, "", InputType.TYPE_TEXT_VARIATION_PASSWORD);
        CheckBox allowHttp = new CheckBox(this);
        allowHttp.setText(R.string.allow_http);
        allowHttp.setChecked(settings.getBoolean("http", false) || (suggestedAddress.startsWith("http://127.0.0.1:")
                && settings.getBoolean("local_ready", false)));
        allowHttp.setButtonTintList(android.content.res.ColorStateList.valueOf(0xff23395b));
        form.formInput(allowHttp);
        Button signIn = form.action(R.string.ha_sign_in, view -> {
            String address = url.getText().toString().trim();
            try {
                new HomeAssistant(address, () -> "", allowHttp.isChecked());
                launchServerLogin(address, allowHttp.isChecked());
            } catch (IllegalArgumentException error) {
                url.setError(getString(R.string.ha_invalid_url));
            }
        });
        token.setVisibility(View.GONE);
        Button tokenSave = form.action(R.string.save, view -> {
            try {
                String address = url.getText().toString().trim();
                String credential = token.getText().toString().trim();
                if (credential.isEmpty() && address.equals(settings.getString("url", ""))
                        && !settings.contains("oauth_client_port") && !settings.contains("oauth_client_origin")) {
                    credential = new TokenStore(settings).read();
                }
                boolean http = allowHttp.isChecked();
                HomeAssistant candidate = new HomeAssistant(address, credential, http);
                String verifiedCredential = credential;
                Button confirm = (Button) view;
                confirm.setEnabled(false);
                worker.execute(() -> {
                    boolean connected;
                    try {
                        candidate.checkConnection();
                        connected = true;
                    } catch (java.io.IOException exception) {
                        connected = false;
                    }
                    boolean authorized = connected;
                    runOnUiThread(() -> {
                        if (isDestroyed() || !confirm.isAttachedToWindow()) return;
                        confirm.setEnabled(true);
                        if (!authorized) {
                            Diagnostics.record(this, "connection_unverified");
                            token.setError(getString(R.string.connection_unverified));
                            return;
                        }
                        try {
                            new TokenStore(settings).save(settings.edit().remove("oauth_client_port")
                                    .remove("oauth_client_origin").putString("url", address)
                                    .putBoolean("http", http), verifiedCredential);
                        } catch (Exception exception) {
                            token.setError(getString(R.string.token_store_error));
                            return;
                        }
                        assistant = candidate;
                        if (onboarding) showClientReady();
                        else showHome();
                    });
                });
            } catch (IllegalArgumentException exception) {
                token.setError(getString(R.string.connection_unverified));
            } catch (Exception exception) {
                token.setError(getString(R.string.token_store_error));
            }
        });
        tokenSave.setVisibility(View.GONE);
        form.action(R.string.ha_use_token, view -> {
            token.setVisibility(View.VISIBLE);
            tokenSave.setVisibility(View.VISIBLE);
            view.setVisibility(View.GONE);
            token.requestFocus();
        });
        if ((getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK)
                == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) {
            form.action(R.string.pair_phone, view -> showPhonePairing(url, allowHttp.isChecked(),
                    () -> configure(url.getText().toString(), onboarding), onboarding));
        }
        form.show();
        if (suggestedAddress.isEmpty()) url.requestFocus();
        else signIn.requestFocus();
    }

    private void showPhonePairing(EditText url, boolean allowHttp, Runnable back, boolean onboarding) {
        String address = url.getText().toString().trim();
        try {
            new HomeAssistant(address, () -> "", allowHttp);
            String host = java.net.URI.create(address).getHost();
            if (host.startsWith("127.") || "localhost".equalsIgnoreCase(host) || "[::1]".equals(host)) {
                url.setError(getString(R.string.pair_phone_address));
                return;
            }
        } catch (IllegalArgumentException exception) {
            url.setError(getString(R.string.pair_phone_address));
            return;
        }
        var connectivity = getSystemService(android.net.ConnectivityManager.class);
        var network = connectivity == null ? null : connectivity.getActiveNetwork();
        var links = network == null ? null : connectivity.getLinkProperties(network);
        java.net.InetAddress privateAddress = links == null ? null : links.getLinkAddresses().stream()
                .map(android.net.LinkAddress::getAddress)
                .filter(ip -> !ip.isLoopbackAddress() && HomeAssistant.privateIpv4(ip.getHostAddress()))
                .findFirst().orElse(null);
        if (privateAddress == null) {
            url.setError(getString(R.string.pair_phone_network));
            return;
        }
        NordicPanel panel = new NordicPanel(this, R.string.pair_phone, true);
        TextView message = panel.status();
        message.setText(R.string.pair_phone_scan);
        android.widget.ImageView qr = new android.widget.ImageView(this);
        qr.setContentDescription(getString(R.string.pair_phone_code));
        int size = Math.round(224 * getResources().getDisplayMetrics().density);
        var position = new LinearLayout.LayoutParams(size, size);
        position.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        panel.content.addView(qr, position);
        backAction = () -> {
            closePairing();
            back.run();
        };
        panel.action(R.string.setup_guide_back, view -> backAction.run());
        panel.show();
        new Thread(() -> {
            if (!LocalHomeLogin.serverResponds(address)) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && qr.isAttachedToWindow()) {
                        qr.setVisibility(View.GONE);
                        message.setText(R.string.pair_phone_server_unreachable);
                    }
                });
                return;
            }
            try (LanHomePairing session = new LanHomePairing(address, privateAddress)) {
                android.graphics.Bitmap image = pairingQr(session.login.authorize());
                runOnUiThread(() -> {
                    if (isDestroyed() || !qr.isAttachedToWindow()) {
                        closePairing(session);
                        return;
                    }
                    pairing = session;
                    qr.setImageBitmap(image);
                });
                String code = session.awaitCode(getString(R.string.pair_phone_received));
                String refreshToken = session.login.exchange(code);
                HomeAssistant candidate = new HomeAssistant(address, session.login.refreshable(refreshToken), allowHttp);
                candidate.checkConnection();
                runOnUiThread(() -> {
                    if (isDestroyed() || pairing != session || !qr.isAttachedToWindow()) return;
                    closePairing();
                    try {
                        new TokenStore(settings).save(settings.edit().remove("oauth_client_port")
                                .putString("oauth_client_origin", session.clientOrigin)
                                .putString("url", address).putBoolean("http", allowHttp), refreshToken);
                        assistant = candidate;
                        if (onboarding) showClientReady();
                        else showHome();
                    } catch (Exception exception) {
                        message.setText(R.string.token_store_error);
                    }
                });
            } catch (Exception exception) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && qr.isAttachedToWindow()) {
                        closePairing();
                        qr.setVisibility(android.view.View.GONE);
                        message.setText(R.string.pair_phone_failed);
                    }
                });
            }
        }, "home-runtime-pairing").start();
    }

    private static android.graphics.Bitmap pairingQr(String url) throws com.google.zxing.WriterException {
        var matrix = new com.google.zxing.qrcode.QRCodeWriter().encode(url,
                com.google.zxing.BarcodeFormat.QR_CODE, 448, 448);
        int width = matrix.getWidth();
        int height = matrix.getHeight();
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                pixels[y * width + x] = matrix.get(x, y) ? android.graphics.Color.BLACK : android.graphics.Color.WHITE;
            }
        }
        return android.graphics.Bitmap.createBitmap(pixels, width, height, android.graphics.Bitmap.Config.ARGB_8888);
    }

    private void closePairing() {
        if (pairing != null) closePairing(pairing);
        pairing = null;
    }

    private static void closePairing(LanHomePairing session) {
        try {
            session.close();
        } catch (java.io.IOException exception) {
            android.util.Log.w(Diagnostics.TAG, "pairing_close_failed");
        }
    }

    private void showClientReady() {
        backAction = this::showHome;
        NordicPanel panel = new NordicPanel(this, R.string.setup_final, true);
        TextView health = panel.status();
        health.setText(R.string.checking);
        Button open = panel.action(R.string.setup_open_home, view -> showHome());
        boolean local = usesLocalRuntime();
        if (local) {
            panel.action(R.string.manage_devices, view -> addDevice());
        }
        panel.show();
        open.requestFocus();
        HomeAssistant connection = assistant;
        int port = settings.getInt("local_port", 18127);
        worker.execute(() -> {
            boolean available = local ? RuntimeHealth.setupStatus(port) == 200 : connected(connection);
            runOnUiThread(() -> {
                if (!isDestroyed() && health.isAttachedToWindow()) {
                    health.setText(available ? R.string.local_server_running : R.string.server_unavailable);
                }
            });
        });
    }

    private static boolean connected(HomeAssistant connection) {
        if (connection == null) return false;
        try {
            connection.checkConnection();
            return true;
        } catch (java.io.IOException exception) {
            return false;
        }
    }

    private void refreshDevices() {
        HomeAssistant connection = assistant;
        if (connection == null || loadingDevices || entityGrid == null || !entityGrid.isAttachedToWindow()) return;
        refreshHandler.removeCallbacks(refreshVisibleHome);
        loadingDevices = true;
        LinearLayout grid = entityGrid;
        refresh.setEnabled(false);
        boolean firstSnapshot = displayedSnapshot == null;
        long now = android.os.SystemClock.elapsedRealtime();
        boolean needsName = lastHomeNameReadMs == 0 || now - lastHomeNameReadMs >= 20_000;
        if (firstSnapshot) status.setText(R.string.checking);
        worker.execute(() -> {
            HomeAssistant.HomeSnapshot discovered;
            try {
                discovered = connection.snapshot();
            } catch (Exception exception) {
                discovered = null;
            }
            HomeAssistant.HomeSnapshot updated = discovered;
            String name = needsName && updated != null ? readHomeName(connection) : "";
            runOnUiThread(() -> {
                loadingDevices = false;
                if (isDestroyed()) return;
                if (assistant != connection || !grid.isAttachedToWindow()) {
                    if (entityGrid != grid && entityGrid.isAttachedToWindow()) refreshDevices();
                    return;
                }
                if (updated != null && !updated.equals(displayedSnapshot)) {
                    displayedSnapshot = updated;
                    renderHome(updated);
                    if (focusFirstDevice && homeResumed) {
                        var visible = isQuickHome() ? favoriteDevices(visibleDashboardDevices(updated.devices()))
                                : visibleDashboardDevices(updated.devices());
                        View first = null;
                        if (!isQuickHome()) {
                            var favorites = explicitFavorites(visible);
                            if (!favorites.isEmpty()) first = favoriteGrid.findViewWithTag(favorites.get(0).id());
                        }
                        if (first == null && !visible.isEmpty()) first = grid.findViewWithTag(visible.get(0).id());
                        if (!isQuickHome() && first == null && !updated.cameras().isEmpty()) {
                            first = cameraGrid.findViewWithTag(updated.cameras().get(0).id());
                        }
                        if (first != null && first.requestFocus()) focusFirstDevice = false;
                    }
                }
                if (!name.isEmpty()) {
                    devicePanel.heading.setText(name);
                    lastHomeNameReadMs = now;
                }
                if (homeConnectionLabel != null) {
                    homeConnectionLabel.setVisibility(updated == null ? View.GONE : View.VISIBLE);
                }
                int statusText = updated == null ? R.string.home_connection_failed
                        : isQuickHome() ? favoriteDevices(visibleDashboardDevices(updated.devices())).isEmpty()
                                ? R.string.home_favorites_empty : R.string.home_favorites
                        : visibleDashboardDevices(updated.devices()).isEmpty() ? R.string.home_devices_empty : 0;
                status.setText(statusText == 0 ? "" : getText(statusText));
                boolean confirmingLock = confirmLockState(connection, updated);
                refresh.setEnabled(true);
                refresh.setVisibility(updated == null ? View.VISIBLE : View.GONE);
                if (findServer != null) findServer.setVisibility(refresh.getVisibility());
                long delay = updated == null ? connectionRetryMs : confirmingLock ? 750 : 20_000;
                connectionRetryMs = updated == null ? Math.min(20_000, connectionRetryMs * 2) : 2_000;
                if (homeResumed) refreshHandler.postDelayed(refreshVisibleHome, delay);
            });
        });
    }

    private void renderSensors(java.util.List<HomeAssistant.Sensor> sensors) {
        sensorHeading.setVisibility(sensors.isEmpty() ? View.GONE : View.VISIBLE);
        sensorGrid.setVisibility(sensorHeading.getVisibility());
        devicePanel.showSensorTiles(sensorGrid, sensors);
    }

    private String readHomeName(HomeAssistant connection) {
        try {
            return connection.homeName();
        } catch (java.io.IOException | org.json.JSONException exception) {
            return "";
        }
    }

    private void renderHome(HomeAssistant.HomeSnapshot home) {
        View focus = getCurrentFocus();
        Object focusedEntity = focus == null ? null : focus.getTag();
        var visibleDevices = visibleDashboardDevices(home.devices());
        if (isQuickHome()) {
            renderSensors(home.sensors());
            devicePanel.showEntityTiles(entityGrid, favoriteDevices(visibleDevices), this::selectDevice, null, null, false);
            View replacement = focusedEntity instanceof String ? entityGrid.findViewWithTag(focusedEntity) : null;
            if (replacement != null) replacement.requestFocus();
            return;
        }
        var locks = new ArrayList<HomeAssistant.Device>();
        var phones = new ArrayList<HomeAssistant.Device>();
        for (var device : visibleDevices) {
            (HomeAssistant.isLock(device.id()) ? locks : phones).add(device);
        }
        var shown = java.util.EnumSet.of(Category.ALL);
        if (!home.sensors().isEmpty() || home.weather() != null) shown.add(Category.CLIMATE);
        if (!locks.isEmpty() || !home.cameras().isEmpty()) shown.add(Category.SECURITY);
        if (!phones.isEmpty()) shown.add(Category.PRESENCE);
        shown.removeIf(option -> option != Category.ALL && !categoryEnabled(option));
        if (!shown.contains(category)) category = Category.ALL;
        for (Category option : Category.values()) {
            Button button = categoryButtons.get(option);
            button.setVisibility(shown.size() > 1 && shown.contains(option) ? View.VISIBLE : View.GONE);
            boolean selected = category == option;
            button.setSelected(selected);
            button.setTypeface(android.graphics.Typeface.DEFAULT,
                    selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
        boolean all = category == Category.ALL;
        var devices = switch (category) {
            case ALL -> visibleDevices;
            case SECURITY -> locks;
            case PRESENCE -> phones;
            case CLIMATE -> java.util.List.<HomeAssistant.Device>of();
        };
        var sensors = all || category == Category.CLIMATE ? home.sensors() : java.util.List.<HomeAssistant.Sensor>of();
        var cameras = all || category == Category.SECURITY ? home.cameras() : java.util.List.<HomeAssistant.Camera>of();
        var favorites = all ? explicitFavorites(devices) : java.util.List.<HomeAssistant.Device>of();
        favoriteHeading.setVisibility(favorites.isEmpty() ? View.GONE : View.VISIBLE);
        favoriteGrid.setVisibility(favoriteHeading.getVisibility());
        devicePanel.showEntityTiles(favoriteGrid, favorites, this::selectDevice,
                (anchor, device) -> showDashboardTileMenu(anchor, device, favorites), this::reorderDashboardTile, dashboardDragMode);
        if (!favorites.isEmpty()) {
            devices = devices.stream().filter(device -> !favorites.contains(device))
                    .collect(java.util.stream.Collectors.toList());
        }
        renderSensors(sensors);
        deviceHeading.setVisibility(devices.isEmpty() ? View.GONE : View.VISIBLE);
        entityGrid.setVisibility(deviceHeading.getVisibility());
        var remaining = devices;
        devicePanel.showEntityTiles(entityGrid, remaining, this::selectDevice,
                (anchor, device) -> showDashboardTileMenu(anchor, device, remaining), this::reorderDashboardTile, dashboardDragMode);
        cameraHeading.setVisibility(cameras.isEmpty() ? View.GONE : View.VISIBLE);
        cameraGrid.setVisibility(cameraHeading.getVisibility());
        devicePanel.showCameraTiles(cameraGrid, cameras, this::openCamera);
        HomeAssistant.Weather observation = home.weather();
        if (observation == null) weather.setText(R.string.home_weather_unavailable);
        else weather.setText(getString(R.string.home_temperature, observation.temperature(), observation.unit()));
        if (focusedEntity instanceof String) {
            View replacement = favoriteGrid.findViewWithTag(focusedEntity);
            if (replacement == null) replacement = entityGrid.findViewWithTag(focusedEntity);
            if (replacement == null) replacement = cameraGrid.findViewWithTag(focusedEntity);
            if (replacement != null) replacement.requestFocus();
        }
    }

    private java.util.List<HomeAssistant.Device> visibleDashboardDevices(java.util.List<HomeAssistant.Device> devices) {
        var hidden = settings.getStringSet("hidden_dashboard_tiles", java.util.Set.of());
        return orderedDashboardDevices(devices).stream().filter(device -> !hidden.contains(device.id()))
                .collect(java.util.stream.Collectors.toList());
    }

    private java.util.List<HomeAssistant.Device> orderedDashboardDevices(java.util.List<HomeAssistant.Device> devices) {
        var positions = new java.util.HashMap<String, Integer>();
        String[] order = settings.getString("dashboard_tile_order", "").split("\n");
        for (int i = 0; i < order.length; i++) positions.putIfAbsent(order[i], i);
        var sorted = new ArrayList<>(devices);
        sorted.sort(java.util.Comparator.comparingInt(device -> positions.getOrDefault(device.id(), Integer.MAX_VALUE)));
        return sorted;
    }

    private void showDashboardTileMenu(View anchor, HomeAssistant.Device device,
                                       java.util.List<HomeAssistant.Device> group) {
        var menu = new android.widget.PopupMenu(new android.view.ContextThemeWrapper(this, R.style.HomePopup), anchor);
        boolean favorite = settings.getStringSet("favorite_devices", java.util.Set.of()).contains(device.id());
        menu.getMenu().add(0, 1, 0, favorite ? R.string.home_tile_unfavorite : R.string.home_tile_favorite);
        menu.getMenu().add(0, 2, 1, R.string.home_tile_hide);
        int index = group.indexOf(device);
        if (index > 0) menu.getMenu().add(0, 3, 2, R.string.home_tile_earlier);
        if (index >= 0 && index < group.size() - 1) menu.getMenu().add(0, 4, 3, R.string.home_tile_later);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1 -> toggleFavorite(device);
                case 2 -> {
                    setDashboardTileHidden(device, true);
                    if (displayedSnapshot != null) renderHome(displayedSnapshot);
                }
                case 3 -> reorderDashboardTile(device, group.get(index - 1));
                case 4 -> reorderDashboardTile(device, group.get(index + 1));
                default -> { return false; }
            }
            return true;
        });
        menu.show();
    }

    private void setDashboardTileHidden(HomeAssistant.Device device, boolean hide) {
        var hidden = new java.util.HashSet<>(settings.getStringSet("hidden_dashboard_tiles", java.util.Set.of()));
        if (hide) hidden.add(device.id());
        else hidden.remove(device.id());
        settings.edit().putStringSet("hidden_dashboard_tiles", hidden).apply();
    }

    private void showHiddenTiles(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.home_hidden_tiles, true);
        var hidden = settings.getStringSet("hidden_dashboard_tiles", java.util.Set.of());
        var devices = displayedSnapshot == null ? java.util.List.<HomeAssistant.Device>of()
                : displayedSnapshot.devices().stream().filter(device -> hidden.contains(device.id()))
                        .collect(java.util.stream.Collectors.toList());
        if (devices.isEmpty()) panel.status().setText(R.string.home_hidden_tiles_empty);
        for (var device : devices) {
            var restore = panel.action(R.string.home_tile_restore, view -> {
                setDashboardTileHidden(device, false);
                showHiddenTiles(back);
            });
            restore.setText(getString(R.string.home_tile_restore_named, device.label()));
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private void reorderDashboardTile(HomeAssistant.Device source, HomeAssistant.Device target) {
        if (displayedSnapshot == null || source.id().equals(target.id())) return;
        var favorites = settings.getStringSet("favorite_devices", java.util.Set.of());
        if (category == Category.ALL && favorites.contains(source.id()) != favorites.contains(target.id())) return;
        var order = orderedDashboardDevices(displayedSnapshot.devices()).stream()
                .map(HomeAssistant.Device::id).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        int destination = order.indexOf(target.id());
        if (destination < 0 || !order.remove(source.id())) return;
        order.add(destination, source.id());
        settings.edit().putString("dashboard_tile_order", String.join("\n", order)).apply();
        renderHome(displayedSnapshot);
    }

    private java.util.List<HomeAssistant.Device> favoriteDevices(java.util.List<HomeAssistant.Device> devices) {
        var saved = settings.getStringSet("favorite_devices", null);
        return devices.stream().filter(device -> saved == null || saved.contains(device.id())).limit(4)
                .collect(java.util.stream.Collectors.toList());
    }

    private java.util.List<HomeAssistant.Device> explicitFavorites(java.util.List<HomeAssistant.Device> devices) {
        return settings.contains("favorite_devices") ? favoriteDevices(devices) : java.util.List.of();
    }

    private void toggleFavorite(HomeAssistant.Device device) {
        var favorites = new java.util.HashSet<String>();
        var saved = settings.getStringSet("favorite_devices", null);
        if (saved != null) favorites.addAll(saved);
        int message;
        if (favorites.remove(device.id())) {
            message = R.string.home_favorite_removed;
        } else if (favorites.size() >= 4) {
            message = R.string.home_favorites_limit;
        } else {
            favorites.add(device.id());
            message = R.string.home_favorite_added;
        }
        settings.edit().putStringSet("favorite_devices", favorites).apply();
        if (displayedSnapshot != null && entityGrid.isAttachedToWindow()) renderHome(displayedSnapshot);
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void selectDevice(HomeAssistant.Device device) {
        if (!HomeAssistant.isLock(device.id())) {
            status.setText(getString(R.string.device_readonly, device.label(), getString(deviceState(device.state()))));
            return;
        }
        HomeAssistant connection = assistant;
        View grid = entityGrid;
        if (connection == null || loadingLockDetails || lockCommandRunning
                || (pendingLock != null && pendingLock.connection() == connection)) return;
        loadingLockDetails = true;
        status.setText(R.string.home_lock_confirming);
        worker.execute(() -> {
            HomeAssistant.LockDetails details;
            try {
                details = connection.lockDetails(device.id());
            } catch (java.io.IOException | org.json.JSONException exception) {
                details = new HomeAssistant.LockDetails("", false);
            }
            HomeAssistant.LockDetails latest = details;
            runOnUiThread(() -> {
                loadingLockDetails = false;
                if (isDestroyed() || assistant != connection || entityGrid != grid || !grid.isAttachedToWindow()) return;
                showLockAction(device, latest);
            });
        });
    }

    private void showLockAction(HomeAssistant.Device device, HomeAssistant.LockDetails details) {
        String state = details.state();
        LockAction action = switch (state) {
            case "locked" -> LockAction.UNLOCK;
            case "unlocked", "open" -> LockAction.LOCK;
            default -> null;
        };
        if (action == null) {
            status.setText(getString(R.string.device_readonly, device.label(), getString(deviceState(state))));
            return;
        }
        status.setText("");
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this, R.string.home_device_lock, true, isQuickHome());
        panel.heading.setText(device.label());
        panel.showLockStatus(state);
        panel.compactAction(panel.content, action.label, view -> {
            dialog.dismiss();
            requestLockChange(device, action);
        });
        if (details.canOpen() && !"open".equals(state)) {
            panel.compactAction(panel.content, R.string.home_open_door, view -> {
                dialog.dismiss();
                requestLockChange(device, LockAction.OPEN);
            });
        }
        var secondary = new LinearLayout(this);
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = Math.round(8 * getResources().getDisplayMetrics().density);
        panel.content.addView(secondary, placement);
        panel.compactAction(secondary, R.string.device_history, view -> {
            dialog.dismiss();
            showLockHistory(device);
        });
        var back = panel.compactAction(secondary, R.string.setup_guide_back, view -> dialog.dismiss());
        back.setFocusableInTouchMode(true);
        panel.showCompactDialog(dialog);
        back.requestFocus();
    }

    private void showLockHistory(HomeAssistant.Device device) {
        HomeAssistant connection = assistant;
        if (connection == null) return;
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this, R.string.device_history, true, isQuickHome());
        panel.heading.setText(device.label());
        var message = panel.status();
        message.setText(R.string.checking);
        var entries = new LinearLayout(this);
        entries.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(entries);
        var back = panel.action(R.string.setup_guide_back, view -> dialog.dismiss());
        panel.showDialog(dialog);
        back.requestFocus();
        worker.execute(() -> {
            try {
                var history = connection.lockHistory(device.id());
                runOnUiThread(() -> {
                    if (isDestroyed() || !dialog.isShowing() || assistant != connection) return;
                    message.setText(history.isEmpty() ? R.string.device_history_empty : R.string.device_history_day);
                    var format = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,
                            java.text.DateFormat.SHORT);
                    for (var change : history) {
                        var row = new TextView(this);
                        row.setText(getString(R.string.device_history_row,
                                format.format(java.util.Date.from(change.at())), getString(deviceState(change.state()))));
                        panel.foregroundText(row);
                        entries.addView(row);
                    }
                });
            } catch (java.io.IOException | org.json.JSONException ignored) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && dialog.isShowing()) message.setText(R.string.device_history_failed);
                });
            }
        });
    }

    private java.util.function.Consumer<Boolean> ventilationPermissionResult;
    private final androidx.activity.result.ActivityResultLauncher<String> ventilationPermission =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                    granted -> {
                        var result = ventilationPermissionResult;
                        ventilationPermissionResult = null;
                        if (result != null) result.accept(granted);
                    });

    private void showVentilation(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.ventilation_reminders, true);
        var status = panel.status();
        status.setText(R.string.ventilation_description);
        boolean enabled = VentilationReminders.enabled(this);
        if (enabled) {
            var next = panel.status();
            var format = java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.SHORT)
                    .withLocale(getResources().getConfiguration().getLocales().get(0));
            next.setText(getString(R.string.ventilation_next, format.format(VentilationReminders.next(this))));
            panel.action(R.string.ventilation_disable, view -> {
                VentilationReminders.disable(this);
                showVentilation(back);
            });
        }
        HomeAssistant connection = assistant;
        if (connection != null) {
            panel.action(enabled ? R.string.ventilation_refresh_location : R.string.ventilation_enable, view -> {
                view.setEnabled(false);
                var notifications = getSystemService(android.app.NotificationManager.class);
                java.util.function.Consumer<Boolean> start = granted -> {
                    if (!view.isAttachedToWindow() || isDestroyed()) return;
                    if (!granted || !notifications.areNotificationsEnabled()) {
                        status.setText(R.string.ventilation_notifications_needed);
                        view.setEnabled(true);
                        return;
                    }
                    status.setText(R.string.checking);
                    worker.execute(() -> {
                        try {
                            double latitude = connection.homeZone().latitude();
                            if (!Double.isFinite(latitude) || Math.abs(latitude) > 90) {
                                throw new java.io.IOException("Invalid home latitude");
                            }
                            var zone = connection.homeTimeZone();
                            runOnUiThread(() -> {
                                if (isDestroyed() || !view.isAttachedToWindow() || assistant != connection) return;
                                VentilationReminders.enable(this, latitude < 0, zone);
                                showVentilation(back);
                            });
                        } catch (java.io.IOException | org.json.JSONException | java.time.DateTimeException error) {
                            runOnUiThread(() -> {
                                if (!view.isAttachedToWindow() || isDestroyed()) return;
                                status.setText(R.string.ventilation_home_unavailable);
                                view.setEnabled(true);
                            });
                        }
                    });
                };
                if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    ventilationPermissionResult = start;
                    ventilationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS);
                } else {
                    start.accept(true);
                }
            });
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private static final String LOCATION = android.Manifest.permission.ACCESS_COARSE_LOCATION;
    private Runnable locationPermissionResult;
    private final androidx.activity.result.ActivityResultLauncher<String> locationPermission =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                    granted -> {
                        if (granted) settings.edit().putBoolean("use_home_location", true).apply();
                        if (locationPermissionResult != null) locationPermissionResult.run();
                        locationPermissionResult = null;
                    });

    private void showHomeLocation(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.home_location, true);
        panel.status().setText(R.string.home_location_explanation);
        boolean active = settings.getBoolean("use_home_location", false)
                && checkSelfPermission(LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        panel.action(active ? R.string.home_location_disable : R.string.home_location_enable, view -> {
            if (active) {
                settings.edit().putBoolean("use_home_location", false).apply();
                showHomeLocation(back);
            } else if (checkSelfPermission(LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                settings.edit().putBoolean("use_home_location", true).apply();
                showHomeLocation(back);
            } else {
                locationPermissionResult = () -> {
                    if (view.isAttachedToWindow()) showHomeLocation(back);
                };
                locationPermission.launch(LOCATION);
            }
        });
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    void checkNearHome(HomeAssistant connection, java.util.function.Consumer<Boolean> result) {
        var manager = getSystemService(android.location.LocationManager.class);
        if (connection == null || isTvClient() || manager == null || !homeResumed
                || !settings.getBoolean("use_home_location", false)
                || checkSelfPermission(LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            result.accept(false);
            return;
        }
        try {
            String provider = android.location.LocationManager.NETWORK_PROVIDER;
            if (android.os.Build.VERSION.SDK_INT >= 30 && manager.isProviderEnabled(provider)) {
                var cancel = new android.os.CancellationSignal();
                var handler = new Handler(Looper.getMainLooper());
                Runnable timeout = () -> {
                    cancel.cancel();
                    result.accept(false);
                };
                handler.postDelayed(timeout, 4000);
                try {
                    manager.getCurrentLocation(provider, cancel, getMainExecutor(), location -> {
                        if (cancel.isCanceled()) return;
                        handler.removeCallbacks(timeout);
                        evaluateHomeLocation(connection, location, result);
                    });
                } catch (IllegalArgumentException | SecurityException error) {
                    handler.removeCallbacks(timeout);
                    result.accept(false);
                }
            } else {
                evaluateHomeLocation(connection, manager.getLastKnownLocation(provider), result);
            }
        } catch (IllegalArgumentException | SecurityException error) {
            result.accept(false);
        }
    }

    private void evaluateHomeLocation(HomeAssistant connection, android.location.Location location,
                                      java.util.function.Consumer<Boolean> result) {
        long age = android.os.SystemClock.elapsedRealtimeNanos()
                - (location != null ? location.getElapsedRealtimeNanos() : 0L);
        if (location == null || !location.hasAccuracy() || location.isFromMockProvider()
                || age < 0 || age > 15_000_000_000L) {
            result.accept(false);
            return;
        }
        worker.execute(() -> {
            boolean near = false;
            try {
                var zone = connection.homeZone();
                if (Double.isFinite(zone.radius()) && zone.radius() > 0) {
                    var distance = new float[1];
                    android.location.Location.distanceBetween(location.getLatitude(), location.getLongitude(),
                            zone.latitude(), zone.longitude(), distance);
                    near = distance[0] + 2 * location.getAccuracy() <= zone.radius();
                }
            } catch (java.io.IOException | org.json.JSONException | IllegalArgumentException ignored) {
                // Missing or unreliable location requires confirmation.
            }
            boolean inside = near;
            runOnUiThread(() -> result.accept(inside && !isDestroyed() && homeResumed
                    && assistant == connection && settings.getBoolean("use_home_location", false)
                    && android.os.SystemClock.elapsedRealtimeNanos()
                        - location.getElapsedRealtimeNanos() <= 15_000_000_000L));
        });
    }

    private void requestLockChange(HomeAssistant.Device device, LockAction action) {
        if (action == LockAction.LOCK || usesLocalRuntime()) {
            changeLock(device, action);
            return;
        }
        HomeAssistant connection = assistant;
        checkNearHome(connection, near -> {
            if (!homeResumed || isDestroyed() || assistant != connection) return;
            if (near) changeLock(device, action);
            else confirmRemoteLockChange(connection, device, action);
        });
    }

    private void confirmRemoteLockChange(HomeAssistant connection, HomeAssistant.Device device, LockAction action) {
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this, action.label, true);
        panel.status().setText(getString(R.string.home_lock_confirm_remote, device.label()));
        var back = panel.action(R.string.setup_guide_back, view -> dialog.dismiss());
        panel.action(action.label, view -> {
            dialog.dismiss();
            if (assistant == connection) changeLock(device, action);
        }).setFilterTouchesWhenObscured(true);
        panel.showDialog(dialog);
        back.requestFocus();
    }

    private void changeLock(HomeAssistant.Device device, LockAction action) {
        HomeAssistant connection = assistant;
        if (connection == null || lockCommandRunning
                || (pendingLock != null && pendingLock.connection() == connection)) return;
        lockCommandRunning = true;
        status.setText(R.string.home_lock_confirming);
        worker.execute(() -> {
            boolean sent = false;
            try {
                if (assistant == connection) {
                    switch (action) {
                        case LOCK -> connection.lock(device.id());
                        case UNLOCK -> connection.unlock(device.id());
                        case OPEN -> connection.openLock(device.id());
                    }
                    sent = true;
                }
            } catch (java.io.IOException | org.json.JSONException ignored) {
                // Report the failure without displaying connection details.
            }
            boolean accepted = sent;
            runOnUiThread(() -> {
                lockCommandRunning = false;
                if (isDestroyed() || assistant != connection) return;
                if (accepted) {
                    pendingLock = new PendingLock(connection, device.id(), action.state,
                            android.os.SystemClock.elapsedRealtime() + 12_000);
                } else {
                    android.widget.Toast.makeText(this, R.string.home_lock_command_failed,
                            android.widget.Toast.LENGTH_LONG).show();
                }
                refreshDevices();
            });
        });
    }

    private boolean confirmLockState(HomeAssistant connection, HomeAssistant.HomeSnapshot snapshot) {
        PendingLock command = pendingLock;
        if (command == null) return false;
        if (command.connection() != connection || (snapshot != null && snapshot.devices().stream()
                .anyMatch(device -> command.id().equals(device.id())
                        && command.expectedState().equals(device.state())))) {
            pendingLock = null;
            return false;
        }
        if (android.os.SystemClock.elapsedRealtime() >= command.deadline()) {
            pendingLock = null;
            status.setText(R.string.home_lock_unconfirmed);
            return false;
        }
        status.setText(R.string.home_lock_confirming);
        return true;
    }

    static int deviceState(String state) {
        return switch (state) {
            case "locked" -> R.string.home_locked;
            case "unlocked" -> R.string.home_unlocked;
            case "open" -> R.string.home_latch_open;
            case "home" -> R.string.home_presence;
            case "not_home" -> R.string.home_away;
            default -> R.string.home_status_unavailable;
        };
    }

    private EditText field(NordicPanel layout, int label, String value, int type) {
        EditText field = new EditText(this);
        field.setHint(label);
        field.setInputType(InputType.TYPE_CLASS_TEXT | type);
        field.setSingleLine();
        field.setText(value);
        layout.formInput(field);
        return field;
    }

    private LinearLayout column(int paddingDp) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(paddingDp * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);
        return layout;
    }

    @Override protected void onDestroy() {
        refreshHandler.removeCallbacks(refreshVisibleHome);
        if (nfcActions != null) nfcActions.close();
        closePairing();
        if (stopDiscovery != null) stopDiscovery.run();
        worker.shutdownNow();
        super.onDestroy();
    }
}
