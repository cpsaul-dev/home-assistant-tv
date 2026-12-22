package org.homeruntime.tv;
import org.casa.diagnostics.TechnicalReports;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.MotionEvent;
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
    private final ExecutorService pairingWorker = new java.util.concurrent.ThreadPoolExecutor(
            0, 1, 30, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.SynchronousQueue<>());
    private final ExecutorService deviceControls = Executors.newSingleThreadExecutor();
    private NordicPanel devicePanel;
    private LinearLayout entityGrid;
    private LinearLayout sensorGrid;
    private android.widget.HorizontalScrollView sensorStrip;
    private TextView favoriteHeading;
    private LinearLayout favoriteGrid;
    private LinearLayout unavailableGrid;
    private TextView sensorHeading;
    private LinearLayout cameraGrid;
    private TextView cameraHeading;
    private TextView deviceHeading;
    private TextView unavailableHeading;
    private android.widget.HorizontalScrollView categoryStrip;
    private TextView emptyRoom;
    private String selectedRoom;
    private RoomRegistry syncedRooms = RoomRegistry.EMPTY;
    private String roomScope;
    private RoomMenu roomMenu;
    private String localRoomsSource;
    private List<Room> cachedLocalRooms = List.of();
    private boolean savingRoom;
    private Runnable closeRoomDrawer;
    private float roomSwipeX;
    private float roomSwipeY;
    private int roomSwipeDirection;
    private boolean watchingRoomSwipe;
    private boolean roomSwipeCaptured;
    private long roomSwipeStarted;
    private boolean roomSwipeFromEdge;
    private android.app.Dialog remoteOpening;
    private Runnable swipeToCloseRooms;
    private boolean guideRequested;
    private boolean guideShowing;
    private final java.util.EnumMap<Category, Button> categoryButtons = new java.util.EnumMap<>(Category.class);
    private Category category = Category.ALL;
    /** Selected category made by the user, or null when a built-in one is selected. */
    private String customCategory;
    private final java.util.LinkedHashMap<String, Button> customCategoryButtons = new java.util.LinkedHashMap<>();
    private boolean lockCommandRunning;
    private boolean quickRobotRunning;
    private Intent proximityIntent;
    private android.os.CancellationSignal doorAuthentication;
    private final DoorProximitySetup proximitySetup = new DoorProximitySetup(this);
    private boolean loadingLockDetails;
    private PendingLock pendingLock;
    private record PendingLock(HomeAssistant connection, String id, String expectedState, long deadline) {}
    private enum LockAction {
        LOCK(R.string.home_lock_action, "locked"),
        UNLOCK(R.string.home_unlock_action, "unlocked"),
        OPEN(R.string.home_open_door, "open"),
        UNLOCK_AND_OPEN(R.string.home_unlock_and_open, "open");

        final int label;
        final String state;
        LockAction(int label, String state) { this.label = label; this.state = state; }
    }
    private boolean loadingDevices;
    private boolean refreshPending;
    private boolean watchingPullRefresh;
    private boolean pullRefreshCaptured;
    private okhttp3.WebSocket lightUpdates;
    private boolean connectingLights;
    private volatile int lightUpdatesGeneration;
    private final ExecutorService subscriptionWorker = Executors.newSingleThreadExecutor();
    private boolean subscriptionReady;
    private final Runnable reconnectLights = this::watchDashboardLights;
    /** Keeps the live subscription briefly after leaving, so a quick return shows current states at once. */
    private final Runnable lingerExpired = this::stopDashboardLights;
    static final long LIVE_LINGER_MS = 120_000;
    /** With a live subscription the timer only rereads the home name and server status. */
    static final long LIVE_REFRESH_MS = 60_000;
    private long liveRefreshAt;
    private long lastRefreshUptime;
    private final java.util.Set<String> powerCommands = new java.util.HashSet<>();
    private volatile boolean homeResumed;
    private boolean focusFirstDevice;
    private boolean dashboardDragMode;
    private HomeAssistant.HomeSnapshot displayedSnapshot;
    private HomeAssistant.HomeSnapshot cachedDashboard;
    private String cachedDashboardScope;
    private String cachedHomeName = "";
    private AutomationEditor automationEditor;
    private String automationScope;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshVisibleHome = this::refreshDevices;
    private ConnectivityManager dashboardNetworkManager;
    private Network dashboardNetwork;
    private int dashboardNetworkGeneration;
    private final ConnectivityManager.NetworkCallback dashboardNetworkCallback =
            new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) {
                    runOnUiThread(() -> dashboardNetworkChanged(network));
                }

                @Override public void onLost(Network network) {
                    runOnUiThread(() -> {
                        if (network.equals(dashboardNetwork)) dashboardNetworkChanged(null);
                    });
                }
            };
    private boolean dashboardFailed;
    private boolean lightsInterrupted;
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
        ALL(R.string.home_category_all), CLIMATE(R.string.home_sensors),
        SECURITY(R.string.home_category_security), CAMERAS(R.string.home_cameras),
        PRESENCE(R.string.home_category_presence), ACCESSORIES(R.string.home_category_accessories);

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
        // Some TV boxes give opaque windows a 16-bit surface, which bands the backdrop photos.
        getWindow().setFormat(android.graphics.PixelFormat.RGBA_8888);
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
        restoreDashboard(saved);
        nfcActions.handle(getIntent());
        showEntry();
        rememberDoorEntry(getIntent());
        if (saved != null && assistant != null && dashboardScope().equals(saved.getString("cache_scope"))) {
            var list = saved.getBundle("automation_list");
            if (list != null) {
                automationEditor = new AutomationEditor(this, assistant, worker, this::showHome);
                automationScope = dashboardScope();
                automationEditor.restore(list);
            }
        }
        if (!isQuickHome() && Intent.ACTION_MAIN.equals(getIntent().getAction())
                && TechnicalReports.needsConsent()) showReportPrivacy(true);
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
            if (entityGrid == null || !entityGrid.isAttachedToWindow()) showEntry();
        }
        nfcActions.handle(intent);
        rememberDoorEntry(intent);
    }

    private void rememberDoorEntry(Intent intent) {
        if (DoorProximity.OPEN.equals(intent.getAction()) || DoorWidget.isEntry(intent)) proximityIntent = intent;
    }

    String dashboardScope() {
        return HomeConnection.scope(settings);
    }

    private void restoreDashboard(Bundle saved) {
        String scope = dashboardScope();
        if (saved != null && scope.equals(saved.getString("cache_scope"))) {
            cachedDashboard = DashboardCache.decode(saved.getString("dashboard"));
            cachedHomeName = saved.getString("dashboard_name", "");
        }
        var store = HomeStore.of(this);
        migrateDashboardCache(store, scope);
        if (cachedDashboard == null) {
            var entry = store.load(scope);
            if (entry != null) {
                cachedDashboard = DashboardCache.decode(entry.dashboard);
                cachedHomeName = entry.name;
            }
        }
        if (cachedDashboard != null) cachedDashboardScope = scope;
    }

    /** Moves the old 100 KB cache out of the preferences file into the home store, once. */
    private void migrateDashboardCache(HomeStore store, String scope) {
        if (!settings.contains("dashboard_cache")) return;
        if (scope.equals(settings.getString("dashboard_cache_scope", ""))) {
            store.save(scope, settings.getString("dashboard_cache", ""), settings.getString("dashboard_cache_name", ""));
        }
        settings.edit().remove("dashboard_cache").remove("dashboard_cache_scope").remove("dashboard_cache_name").apply();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("cache_scope", dashboardScope());
        if (cachedDashboard != null && dashboardScope().equals(cachedDashboardScope)) {
            String encoded = DashboardCache.encode(cachedDashboard);
            if (encoded.length() <= 100_000) out.putString("dashboard", encoded);
            out.putString("dashboard_name", cachedHomeName);
        }
        if (automationEditor != null && dashboardScope().equals(automationScope)) {
            var list = automationEditor.saveVisibleList();
            if (list != null) out.putBundle("automation_list", list);
        }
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
        if (liveCamera != null) liveCamera.resume();
        if (isTvClient()) TvExtras.resume(this);
        if (isPhoneClient()) {
            RingWatch.recover(this);
            HomePush.recover(this);
            RingDelivery.sync(this,false);
        }
        if (nfcActions != null) nfcActions.resume();
        homeResumed = true;
        if (isPhoneClient() && !isQuickHome()) BatteryAlerts.foreground(this);
        resumeDashboard();
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        var pending = proximityIntent;
        proximityIntent = null;
        if (!isPhoneClient() || isQuickHome()) return;
        HomeZoneAlerts.register(this);
        var binding = DoorProximity.binding(this);
        if (binding != null && !binding.scope().equals(dashboardScope())) {
            DoorProximity.disable(this);
        } else if (binding != null) {
            DoorRules.refresh(this, assistant, dashboardScope(), false);
            refreshDoorArrival();
            DoorProximity.resumeScan(this);
            DoorArrival.resolveUnknownZone(this);
        }
        if (pending == null) return;
        if (DoorWidget.isEntry(pending)) {
            showEntry();
            if (assistant == null || entityGrid == null || displayedSnapshot == null) return;
            var locks = visibleDashboardDevices(displayedSnapshot.devices()).stream()
                    .filter(device -> HomeAssistant.isLock(device.id()))
                    .collect(java.util.stream.Collectors.toList());
            var lock = binding != null && binding.scope().equals(dashboardScope())
                    ? locks.stream().filter(device -> binding.id().equals(device.id())).findFirst().orElse(null)
                    : locks.size() == 1 ? locks.get(0) : null;
            if (lock != null) selectDevice(lock);
            return;
        }
        var selected = DoorProximity.consume(this, pending, dashboardScope());
        if (selected == null) return;
        var device = new HomeAssistant.Device(selected.id(), selected.label(), "", null, false);
        if (DoorProximity.usesAutomation(this, selected)) {
            var connection = assistant;
            if (connection == null || Build.VERSION.SDK_INT < 30) return;
            verifyDoor(device, R.string.automation_confirm_proximity, () -> {
                if (!sameOpening(connection, selected.scope())) return;
                DoorProximity.confirmAfterBiometric(this, selected, presence -> {
                    if (!sameOpening(connection, selected.scope())) return;
                    if (presence == null || !presence.valid(this)) {
                        quickFeedback(R.string.door_proximity_not_confirmed);
                        return;
                    }
                    deviceControls.execute(() -> {
                        if (!homeResumed || assistant != connection || !selected.scope().equals(dashboardScope())) return;
                        if (!presence.valid(this)) {
                            runOnUiThread(() -> {
                                if (sameOpening(connection, selected.scope())) {
                                    quickFeedback(R.string.door_proximity_not_confirmed);
                                }
                            });
                            return;
                        }
                        try {
                            connection.confirmAutomationProximity(this, presence,
                                    () -> homeResumed && assistant == connection && selected.scope().equals(dashboardScope()));
                        } catch (java.io.IOException | org.json.JSONException failure) {
                            Diagnostics.record(this, "automation_event_unconfirmed");
                            runOnUiThread(() -> {
                                if (sameOpening(connection, selected.scope())) {
                                    quickFeedback(R.string.automation_trigger_connection);
                                }
                            });
                        }
                    });
                });
            });
        } else quickDoor(device, CardQuickAction.UNLOCK_AND_OPEN);
    }

    private boolean loadingDoorArrival;

    void refreshDoorArrival() {
        var binding = DoorProximity.binding(this);
        var connection = assistant;
        if (binding == null || !binding.scope().equals(dashboardScope())
                || !DoorProximity.backgroundPermission(this)) return;
        if (DoorArrival.hasZone(this)) {
            DoorArrival.ensureRegistered(this);
            return;
        }
        if (connection == null || loadingDoorArrival) return;
        loadingDoorArrival = true;
        worker.execute(() -> {
            HomeAssistant.HomeZone zone = null;
            try {
                zone = connection.homeZone();
            } catch (java.io.IOException | org.json.JSONException ignored) {
                // Keep BLE off until Home Assistant provides a valid zone.
            }
            var home = zone;
            runOnUiThread(() -> {
                loadingDoorArrival = false;
                if (!isDestroyed() && home != null && assistant == connection
                        && binding.equals(DoorProximity.binding(this)) && binding.scope().equals(dashboardScope())) {
                    DoorArrival.setZone(this, home);
                    DoorArrival.resolveUnknownZone(this);
                }
            });
        });
    }

    @Override protected void onStart() {
        super.onStart();
        dashboardNetworkManager = getSystemService(ConnectivityManager.class);
        if (dashboardNetworkManager != null) {
            dashboardNetworkChanged(dashboardNetworkManager.getActiveNetwork());
            dashboardNetworkManager.registerDefaultNetworkCallback(dashboardNetworkCallback);
        }
    }

    private void dashboardNetworkChanged(Network network) {
        if (dashboardNetworkManager == null || java.util.Objects.equals(network, dashboardNetwork)) return;
        dashboardNetwork = network;
        dashboardNetworkGeneration++;
        if (homeResumed) Diagnostics.record(this, network == null ? "network_lost" : "network_changed");
        if (!homeResumed || entityGrid == null || !entityGrid.isAttachedToWindow()) return;
        stopDashboardLights();
        resumeDashboard();
    }

    private void resumeDashboard() {
        connectionRetryMs = 2_000;
        refreshHandler.removeCallbacks(lingerExpired);
        // Another screen took over the shared live list (and has since closed): subscribe again.
        if (lightUpdates != null && subscriptionReady && assistant != null && !assistant.live()) stopDashboardLights();
        watchDashboardLights();
        refreshHandler.removeCallbacks(refreshVisibleHome);
        refreshHandler.post(refreshVisibleHome);
    }

    private void watchDashboardLights() {
        var connection = assistant;
        var grid = entityGrid;
        if (!homeResumed || connection == null || lightUpdates != null || connectingLights
                || grid == null || !grid.isAttachedToWindow()) return;
        int generation = ++lightUpdatesGeneration;
        connectingLights = true;
        subscriptionWorker.execute(() -> {
            if (!homeResumed || generation != lightUpdatesGeneration) return;
            Runnable disconnected = () -> runOnUiThread(() -> {
                if (lightUpdatesGeneration != generation) return;
                if (!lightsInterrupted) Diagnostics.record(this, "state_subscription_interrupted");
                lightsInterrupted = true;
                stopDashboardLights();
                if (homeResumed && grid.isAttachedToWindow()) {
                    refreshHandler.postDelayed(reconnectLights, connectionRetryMs);
                }
            });
            try {
                var socket = connection.watchLive(
                        () -> homeResumed && generation == lightUpdatesGeneration, new HomeSocket.LiveListener() {
                    @Override public void ready() {
                        runOnUiThread(() -> {
                            if (lightUpdatesGeneration == generation && assistant == connection && homeResumed
                                    && grid.isAttachedToWindow()) {
                                if (lightsInterrupted) Diagnostics.record(HomeActivity.this, "state_subscription_restored");
                                lightsInterrupted = false;
                                subscriptionReady = true;
                                if (homeConnectionLabel != null) homeConnectionLabel.setVisibility(View.VISIBLE);
                                // The full list just arrived: redraw from it without downloading.
                                scheduleVisibleRefresh();
                            }
                        });
                    }
                    @Override public void changed(java.util.Set<String> entities) {
                        runOnUiThread(() -> {
                            if (generation == lightUpdatesGeneration && assistant == connection) scheduleLiveRefresh();
                        });
                    }
                    @Override public void registryChanged() {
                        runOnUiThread(() -> {
                            if (generation == lightUpdatesGeneration && assistant == connection) scheduleLiveRefresh();
                        });
                    }
                    @Override public void disconnected() { disconnected.run(); }
                });
                if (socket == null) return;
                runOnUiThread(() -> {
                    if (lightUpdatesGeneration == generation && homeResumed && grid.isAttachedToWindow()
                            && assistant == connection) {
                        connectingLights = false;
                        lightUpdates = socket;
                    }
                    else socket.cancel();
                });
            } catch (Exception unavailable) {
                disconnected.run();
            }
        });
    }

    private void stopDashboardLights() {
        lightUpdatesGeneration++;
        subscriptionReady = false;
        connectingLights = false;
        refreshHandler.removeCallbacks(reconnectLights);
        if (lightUpdates != null) {
            lightUpdates.cancel();
            lightUpdates = null;
        }
    }

    /**
     * Redraws after live changes at most about once a second: sensors that report every second
     * must not keep pushing the redraw back, and an already queued redraw is kept.
     */
    private void scheduleLiveRefresh() {
        if (!homeResumed || entityGrid == null || !entityGrid.isAttachedToWindow()) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (liveRefreshAt > now) return;
        liveRefreshAt = Math.max(now + 350, lastRefreshUptime + 1_000);
        refreshHandler.removeCallbacks(refreshVisibleHome);
        refreshHandler.postAtTime(refreshVisibleHome, liveRefreshAt);
    }

    private void scheduleVisibleRefresh() {
        if (!homeResumed || entityGrid == null || !entityGrid.isAttachedToWindow()) return;
        refreshHandler.removeCallbacks(refreshVisibleHome);
        refreshHandler.postDelayed(refreshVisibleHome, 350);
    }

    @Override protected void onStop() {
        if (liveCamera != null) liveCamera.pause();
        if (isPhoneClient()) {
            // Widgets, tiles and shortcuts show what changed while Hogar was open.
            QuickTargets.refresh(this);
            PhoneSensorsJob.now(this);
        }
        if (dashboardNetworkManager != null) {
            dashboardNetworkManager.unregisterNetworkCallback(dashboardNetworkCallback);
            dashboardNetworkManager = null;
        }
        proximitySetup.stop();
        if (doorAuthentication != null) {
            var active = doorAuthentication;
            doorAuthentication = null;
            active.cancel();
        }
        super.onStop();
    }

    @Override protected void onPause() {
        homeResumed = false;
        if (devicePanel != null) devicePanel.showDashboardRefresh(false);
        if (lightUpdates != null) {
            refreshHandler.removeCallbacks(lingerExpired);
            refreshHandler.postDelayed(lingerExpired, LIVE_LINGER_MS);
        } else stopDashboardLights();
        doorCheck.cancel();
        if (remoteOpening != null) remoteOpening.dismiss();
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
            edit.putString("scope_local_url", settings.getString("scope_local_url", "http://127.0.0.1:" + previousPort));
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
        panel.status().setText(R.string.welcome_question);
        Button connect = panel.action(R.string.welcome_existing,
                view -> SetupGuide.confirm(this, false, this::showWelcome, this::discoverExisting));
        panel.action(R.string.welcome_install, view -> offerServer());
        if (Homes.list(this).size() > 1) panel.action(R.string.homes_title, view -> showHomes(this::showWelcome));
        panel.action(R.string.about, view -> showAbout(this::showWelcome));
        panel.show();
        connect.requestFocus();
    }

    private void offerServer() {
        serverEntry.launch(new Intent(this,ServerSetupActivity.class));
    }

    private void discoverExisting() {
        discoverExisting(this::showWelcome);
    }

    private void discoverExisting(Runnable back) {
        discoveryScreen(back);
        stopDiscovery = scanNetwork(true, result -> {
            stopDiscovery = null;
            if (result.homes().isEmpty()) configureDiscovered("", back, true);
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
        panel.action(R.string.manual_address, view -> configureDiscovered("", back, false));
        panel.show();
        if (first != null) first.requestFocus();
    }

    private Intent serverIntent() {
        var packages = getPackageManager();
        var action = "org.homeruntime.tv.OPEN_SERVER_SETTINGS";
        for (String provider : new String[]{SERVER_PACKAGE, IN_APP_RUNTIME_PACKAGE}) {
            if (!trustedServerProvider(this, provider)) continue;
            var intent = new Intent(action).setPackage(provider);
            if (intent.resolveActivity(packages) != null) return intent;
        }
        throw new ActivityNotFoundException();
    }

    static boolean trustedServerProvider(android.app.Activity host, String provider) {
        var packages = host.getPackageManager();
        String client = host.getPackageName();
        if (packages.checkSignatures(client, provider)
                == android.content.pm.PackageManager.SIGNATURE_MATCH) return true;
        if (!IN_APP_RUNTIME_PACKAGE.equals(provider) || android.os.Build.VERSION.SDK_INT < 28) return false;
        try {
            var localSigning = packages.getPackageInfo(client,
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
        String healthKey = String.valueOf(port);
        showSavedHealth(health, RuntimeHealth.saved(settings, "local", healthKey), HomeActivity::localHealthText);
        worker.execute(() -> {
            int current = RuntimeHealth.setupStatus(port);
            RuntimeHealth.remember(settings, "local", healthKey, current);
            runOnUiThread(() -> {
                if (!isDestroyed() && health.isAttachedToWindow()) health.setText(localHealthText(current));
            });
        });
    }

    private static int localHealthText(int status) {
        return status == 200 ? R.string.local_server_running
                : status == 302 ? R.string.local_server_setup_pending : R.string.local_server_unavailable;
    }

    private static int clientHealthText(int status) {
        return status == 200 ? R.string.local_server_running : R.string.server_unavailable;
    }

    /** Shows the last check at once; if it is over a minute old, says that a new check is running. */
    private void showSavedHealth(TextView health, RuntimeHealth.Saved saved,
                                 java.util.function.IntUnaryOperator text) {
        if (!saved.known()) return;
        CharSequence last = getText(text.applyAsInt(saved.status()));
        health.setText(saved.fresh(System.currentTimeMillis()) ? last : getString(R.string.health_rechecking, last));
    }

    private void showHome() {
        backAction = null;
        closeRoomDrawer = null;
        swipeToCloseRooms = null;
        connectionRetryMs = 2_000;
        NordicPanel panel = new NordicPanel(this, R.string.home, false, isQuickHome());
        devicePanel = panel;
        String roomConnectionScope = dashboardScope();
        if (!roomConnectionScope.equals(roomScope)) {
            syncedRooms = roomConnectionScope.equals(settings.getString("room_cache_scope", ""))
                    ? RoomRegistry.decode(settings.getString("room_cache", "")) : RoomRegistry.EMPTY;
            selectedRoom = null;
            roomScope = roomConnectionScope;
        }
        displayedSnapshot = roomConnectionScope.equals(cachedDashboardScope) ? cachedDashboard : null;
        if (displayedSnapshot == null) cachedHomeName = "";
        lastHomeNameReadMs = 0;
        homeConnectionLabel = isQuickHome() ? null : panel.homeConnectionLabel();
        focusFirstDevice = true;
        category = Category.ALL;
        customCategory = null;
        categoryButtons.clear();
        customCategoryButtons.clear();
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
        var categoryRow = new LinearLayout(this);
        for (Category option : Category.values()) {
            Button button = panel.category(categoryRow, option.label, view -> {
                // While editing, a category opens its editor instead of filtering.
                if (dashboardDragMode && option != Category.ALL) {
                    showCategoryEditor(option, this::showHome);
                    return;
                }
                if (displayedSnapshot != null && (category != option || customCategory != null)) {
                    category = option;
                    customCategory = null;
                    renderHome(displayedSnapshot);
                }
            });
            button.setText(categoryLabel(option));
            button.setVisibility(View.GONE);
            categoryButtons.put(option, button);
        }
        if (!isQuickHome()) {
            for (String id : customCategories()) {
                Button button = panel.category(categoryRow, R.string.home_category_all, view -> {
                    if (dashboardDragMode) {
                        showCustomCategoryEditor(id, this::showHome);
                        return;
                    }
                    if (displayedSnapshot != null && !id.equals(customCategory)) {
                        category = Category.ALL;
                        customCategory = id;
                        renderHome(displayedSnapshot);
                    }
                });
                button.setText(customCategoryName(id));
                button.setVisibility(View.GONE);
                customCategoryButtons.put(id, button);
            }
            if (dashboardDragMode) {
                Button add = panel.category(categoryRow, R.string.home_category_new,
                        view -> showCustomCategoryEditor(null, this::showHome));
                add.setText(getString(R.string.home_category_new));
            }
        }
        categoryStrip = panel.categoryStrip(categoryRow);
        status = panel.status();
        if (!isQuickHome()) panel.foregroundText(status);
        // An empty status line left a blank band under the quick panel's title on TV.
        NordicPanel.hideWhenEmpty(status);
        if (dashboardDragMode && !isQuickHome()) {
            panel.content.addView(editBar(), editBarPlacement());
            backAction = this::finishDashboardDrag;
        }
        if (!isQuickHome()) {
            var placement = new LinearLayout.LayoutParams(-1, -2);
            float density = getResources().getDisplayMetrics().density;
            placement.topMargin = Math.round(density * 8);
            placement.bottomMargin = Math.round(density * 8);
            panel.content.addView(categoryStrip, placement);
        }
        sensorHeading = panel.section(R.string.home_sensors);
        panel.foregroundText(sensorHeading);
        sensorHeading.setVisibility(android.view.View.GONE);
        sensorGrid = new LinearLayout(this);
        sensorStrip = isQuickHome() ? null : panel.sensorStrip(sensorGrid);
        View sensorContainer = sensorStrip == null ? sensorGrid : sensorStrip;
        sensorGrid.setOrientation(isQuickHome() ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        sensorContainer.setVisibility(View.GONE);
        panel.content.addView(sensorContainer);
        favoriteHeading = panel.section(R.string.home_favorites);
        panel.foregroundText(favoriteHeading);
        favoriteHeading.setVisibility(View.GONE);
        favoriteGrid = new LinearLayout(this);
        favoriteGrid.setOrientation(LinearLayout.VERTICAL);
        favoriteGrid.setVisibility(View.GONE);
        panel.content.addView(favoriteGrid);
        deviceHeading = panel.section(R.string.devices_section);
        panel.foregroundText(deviceHeading);
        if (isQuickHome()) deviceHeading.setVisibility(View.GONE);
        if (!isQuickHome()) {
            emptyRoom = panel.status();
            panel.foregroundText(emptyRoom);
            emptyRoom.setText(R.string.home_room_empty);
            emptyRoom.setVisibility(View.GONE);
        }
        entityGrid = new LinearLayout(this);
        entityGrid.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(entityGrid);
        unavailableHeading = panel.section(R.string.home_unavailable_devices);
        panel.foregroundText(unavailableHeading);
        unavailableHeading.setVisibility(View.GONE);
        unavailableGrid = new LinearLayout(this);
        unavailableGrid.setOrientation(LinearLayout.VERTICAL);
        unavailableGrid.setVisibility(View.GONE);
        panel.content.addView(unavailableGrid);
        panel.unavailableSection = unavailableGrid;
        cameraHeading = panel.section(R.string.home_cameras);
        panel.foregroundText(cameraHeading);
        cameraHeading.setVisibility(android.view.View.GONE);
        cameraGrid = new LinearLayout(this);
        cameraGrid.setOrientation(LinearLayout.VERTICAL);
        cameraGrid.setVisibility(android.view.View.GONE);
        panel.content.addView(cameraGrid);
        if (!isQuickHome()) {
            panel.content.removeView(status);
            panel.content.addView(status);
        }
        refresh = panel.action(R.string.retry_connection, view -> refreshDevices());
        refresh.setVisibility(View.GONE);
        findServer = isQuickHome() || usesLocalRuntime() ? null
                : panel.action(R.string.home_search_server, view -> discoverExisting(this::showHome));
        if (findServer != null) findServer.setVisibility(View.GONE);
        Button configure;
        if (isQuickHome()) {
            // Favourites only, grouped by kind. Each section appears only when it has favourites.
            sceneHeading = panel.section(R.string.quick_scenes);
            sceneGrid = quickSection(panel, sceneHeading);
            automationHeading = panel.section(R.string.quick_automations);
            automationGrid = quickSection(panel, automationHeading);
            // A quiet link at the end: the favourites are what this panel is for.
            panel.quietAction(R.string.setup_open_home, view -> {
                startActivity(new Intent(this, HomeActivity.class).setAction("org.homeruntime.tv.OPEN_HOME")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
                finish();
            }).requestFocus();
            configure = null;
            panel.showQuickHome();
        } else {
            configure = panel.action(R.string.client_controls, view -> configureLocal());
            panel.homeActions(this::showRooms, this::showHomeAddMenu, this::showHomeActionsMenu);
            panel.show(background().image);
            var screen = getResources().getConfiguration();
            boolean phone = isPhoneClient();
            boolean tv = isTvClient();
            int drawerWidth = phone ? Math.min(screen.screenWidthDp * 68 / 100, 230) : tv ? 248 : 210;
            panel.prepareRoomDrawer(drawerWidth, phone ? 36 : tv ? 88 : 68, phone);
            if (!tv) panel.enableRoomSwipe(this::showRooms, phone);
        }
        if (displayedSnapshot != null) {
            if (!cachedHomeName.isEmpty()) devicePanel.heading.setText(cachedHomeName);
            renderHome(displayedSnapshot);
        }
        try {
            if (settings.contains("url")) {
                stopDashboardLights();
                var dashboard = entityGrid;
                dashboard.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override public void onViewAttachedToWindow(View view) { }
                    @Override public void onViewDetachedFromWindow(View view) {
                        view.removeOnAttachStateChangeListener(this);
                        if (entityGrid == dashboard) stopDashboardLights();
                    }
                });
                assistant = HomeConnection.open(settings);
                watchDashboardLights();
                assistant.seedRoomRegistry(syncedRooms);
                if (configure != null) configure.setVisibility(View.GONE);
                dashboard.post(() -> {
                    if (dashboard == entityGrid && homeResumed && !loadingDevices) resumeDashboard();
                });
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

    private record HeaderOption(int label, int icon, Runnable open) {}

    private void showHomeAddMenu(View anchor) {
        var pairing = devicePairing();
        showHeaderMenu(anchor, java.util.List.of(
                new HeaderOption(R.string.home_protocol_zigbee, R.drawable.ic_protocol_zigbee, pairing::showZigbee),
                new HeaderOption(R.string.home_protocol_matter, R.drawable.ic_protocol_matter, pairing::checkMatter),
                new HeaderOption(R.string.home_protocol_bluetooth, R.drawable.ic_protocol_bluetooth, pairing::showBluetooth),
                new HeaderOption(R.string.light_group_create, 0, this::showLightGroupForm)));
    }

    private void showLightGroupForm() {
        var connection = assistant;
        if (connection == null || displayedSnapshot == null) return;
        var lights = visibleDashboardDevices(displayedSnapshot.devices()).stream()
                .filter(device -> device.id().startsWith("light."))
                .collect(java.util.stream.Collectors.toList());
        Runnable back = this::showHome;
        backAction = back;
        var panel = new NordicPanel(this, R.string.light_group_create, false);
        var notice = panel.status();
        if (savedBackdrop() != 0) panel.foregroundText(notice);
        if (lights.size() < 2) {
            notice.setText(R.string.light_group_need_members);
        } else {
            var name = new EditText(this);
            name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            name.setSingleLine(true);
            name.setHint(R.string.light_group_name);
            panel.fullPageInput(name);
            var heading = panel.section(R.string.light_group_members);
            if (savedBackdrop() != 0) panel.foregroundText(heading);
            var selected = new java.util.LinkedHashSet<String>();
            var counts = lights.stream().collect(java.util.stream.Collectors.groupingBy(
                    HomeAssistant.Device::label, java.util.stream.Collectors.counting()));
            var save = new Button[1];
            for (var light : lights) {
                String label = counts.get(light.label()) > 1 ? light.label() + " · " + light.id() : light.label();
                var check = categoryCheckbox(panel, label, false);
                check.setMinHeight(HomeVisual.dp(this, HomeVisual.TOUCH_TARGET));
                if (savedBackdrop() != 0) {
                    panel.foregroundText(check);
                    check.setButtonTintList(android.content.res.ColorStateList.valueOf(HomeVisual.LIGHT_CONTROL_SURFACE));
                }
                check.setOnCheckedChangeListener((view, checked) -> {
                    if (checked) selected.add(light.id());
                    else selected.remove(light.id());
                    save[0].setEnabled(selected.size() >= 2);
                });
            }
            save[0] = panel.primaryAction(R.string.light_group_save, view -> {
                String title = name.getText().toString().strip();
                if (title.isBlank()) {
                    name.setError(getText(R.string.light_group_name));
                    name.requestFocus();
                    return;
                }
                var members = java.util.List.copyOf(selected);
                if (members.size() < 2) return;
                view.setEnabled(false);
                setGroupInputsEnabled(panel.content, false);
                notice.setText(R.string.automation_saving);
                worker.execute(() -> {
                    boolean created = false;
                    try {
                        connection.createLightGroup(title, members);
                        created = true;
                    } catch (java.io.IOException | org.json.JSONException ignored) { }
                    boolean success = created;
                    runOnUiThread(() -> {
                        if (isDestroyed() || assistant != connection) return;
                        if (success) {
                            quickFeedback(R.string.light_group_saved);
                            if (view.isAttachedToWindow()) back.run();
                            else refreshDevices();
                        } else if (view.isAttachedToWindow()) {
                            notice.setText(R.string.light_group_error);
                            setGroupInputsEnabled(panel.content, true);
                            view.setEnabled(selected.size() >= 2);
                        }
                    });
                });
            });
            save[0].setEnabled(false);
        }
        panel.navigationAction(R.string.setup_guide_back, view -> back.run());
        panel.showFullPage();
    }

    private static void setGroupInputsEnabled(LinearLayout content, boolean enabled) {
        for (int i = 0; i < content.getChildCount(); i++) {
            var input = content.getChildAt(i);
            if (input instanceof EditText || input instanceof CheckBox) input.setEnabled(enabled);
        }
    }

    private void showHomeActionsMenu(View anchor) {
        var options = new ArrayList<HeaderOption>();
        options.add(new HeaderOption(R.string.home_settings, 0, () -> showSettings(this::showHome)));
        if (isPhoneClient()) {
            options.add(dashboardDragMode ? new HeaderOption(R.string.home_finish_editing, 0, this::finishDashboardDrag)
                    : new HeaderOption(R.string.home_edit_order, 0, this::startDashboardDrag));
        }
        options.add(new HeaderOption(R.string.home_automations, 0, this::showAutomations));
        showHeaderMenu(anchor, options);
    }

    private void showHeaderMenu(View anchor, java.util.List<HeaderOption> options) {
        if (!anchor.isShown()) return;
        var panel = new NordicPanel(this, R.string.home_settings);
        var content = panel.content;
        content.removeView(panel.heading);
        float density = getResources().getDisplayMetrics().density;
        int inset = Math.round(8 * density);
        content.setPadding(inset, inset, inset, inset);
        int width = Math.min(isTvClient() ? 260 : 232, getResources().getConfiguration().screenWidthDp - 32);
        var popup = new android.widget.PopupWindow(content, Math.round(width * density), -2, true);
        popup.setBackgroundDrawable(androidx.core.content.ContextCompat.getDrawable(this, R.drawable.home_popup));
        popup.setElevation(Math.round(6 * density));
        popup.setOutsideTouchable(true);
        popup.setOnDismissListener(() -> {
            if (isTvClient() && anchor.isAttachedToWindow()) anchor.requestFocus();
        });
        Button first = null;
        for (var option : options) {
            if (option.label() == R.string.light_group_create) panel.menuDivider(content);
            var button = panel.compactAction(content, option.label(), view -> {
                popup.dismiss();
                option.open().run();
            });
            if (option.icon() != 0) panel.roomIcon(button, option.icon());
            if (option.label() == R.string.home_settings && updatesSummary.attention())
                UpdatesPanel.markButton(button, 0);
            if (first == null) first = button;
        }
        popup.showAsDropDown(anchor, 0, Math.round(8 * density), android.view.Gravity.END);
        if (first != null && isTvClient()) first.requestFocus();
    }

    boolean isTvClient() {
        return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK)
                == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION;
    }

    boolean isPhoneClient() {
        return !isTvClient() && getResources().getConfiguration().smallestScreenWidthDp < 600;
    }

    private AutomationEditor automationEditor() {
        String scope = dashboardScope();
        if (automationEditor == null || !scope.equals(automationScope)) {
            automationEditor = new AutomationEditor(this, assistant, worker, this::showHome);
            automationScope = scope;
        }
        return automationEditor;
    }

    private void showAutomations() {
        automationEditor().showCached();
    }

    private record GuideStep(View anchor, int title, int message) {}

    private void showInterfaceGuide() {
        guideShowing = true;
        guideRequested = false;
        boolean phone = isPhoneClient();
        var steps = new ArrayList<GuideStep>();
        steps.add(new GuideStep(devicePanel.roomGuideAnchor(), R.string.home_rooms,
                isTvClient() ? R.string.home_guide_rooms_tv
                        : phone ? R.string.home_guide_rooms_phone : R.string.home_guide_rooms_tablet));
        var target = dashboardGuideTile();
        if (target != null) {
            steps.add(new GuideStep(target, R.string.devices_section,
                    isTvClient() ? R.string.home_guide_tiles_tv : R.string.home_guide_tiles_touch));
        }
        steps.add(new GuideStep(devicePanel.addGuideAnchor(), R.string.home_add_device,
                phone ? R.string.home_guide_add_device_phone : R.string.home_guide_add_device));
        steps.add(new GuideStep(devicePanel.settingsGuideAnchor(),R.string.home_automations,R.string.guide_manage));
        if (phone) steps.add(new GuideStep(devicePanel.settingsGuideAnchor(),R.string.settings_alerts,R.string.guide_mobile));
        if (target != null) steps.add(new GuideStep(target,R.string.home_favorites,R.string.guide_favorites));
        showGuideStep(steps, 0);
    }

    private static View firstFocusable(View view) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view.isFocusable()) return view;
        if (view instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = firstFocusable(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private View dashboardGuideTile() {
        for (LinearLayout grid : List.of(favoriteGrid, entityGrid, unavailableGrid, cameraGrid)) {
            if (!grid.isShown() || grid.getChildCount() == 0) continue;
            var first = grid.getChildAt(0);
            return first instanceof LinearLayout row ? row.getChildAt(0) : first;
        }
        return null;
    }

    private void showGuideStep(List<GuideStep> steps, int index) {
        var step = steps.get(index);
        var root = (android.widget.FrameLayout) findViewById(android.R.id.content);
        if (!root.isAttachedToWindow() || !entityGrid.isAttachedToWindow()) {
            guideShowing = false;
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int inset = Math.round(12 * density);
        View anchor = step.anchor();
        var bounds = new android.graphics.Rect();
        int[] rootPosition = new int[2];
        root.getLocationOnScreen(rootPosition);
        if (anchor == null || !anchor.getGlobalVisibleRect(bounds)) {
            bounds.set(inset, root.getHeight() / 3, inset * 2, root.getHeight() / 3 + inset * 4);
        } else {
            int[] anchorPosition = new int[2];
            anchor.getLocationOnScreen(anchorPosition);
            int x = anchorPosition[0] - rootPosition[0];
            int y = anchorPosition[1] - rootPosition[1];
            bounds.set(x, y, x + anchor.getWidth(), y + anchor.getHeight());
            bounds.inset(-inset / 3, -inset / 3);
            if (!bounds.intersect(0, 0, root.getWidth(), root.getHeight())) bounds.setEmpty();
        }
        var highlight = new android.graphics.drawable.GradientDrawable();
        highlight.setCornerRadius(inset);
        highlight.setColor(android.graphics.Color.TRANSPARENT);
        highlight.setStroke(Math.max(2, Math.round(2 * density)), android.graphics.Color.WHITE);
        highlight.setBounds(bounds);
        root.getOverlay().add(highlight);

        var panel = new NordicPanel(this, step.title());
        panel.heading.setTextSize(20);
        panel.content.setPadding(inset, inset, inset, inset);
        panel.status().setText(step.message());
        var actions = new LinearLayout(this);
        panel.content.addView(actions);
        int width = Math.min(root.getWidth() - inset * 2, Math.round(336 * density));
        var popup = new android.widget.PopupWindow(panel.content, width, -2, true);
        popup.setBackgroundDrawable(androidx.core.content.ContextCompat.getDrawable(this, R.drawable.home_popup));
        popup.setElevation(inset);
        boolean[] advance = {false};
        boolean last = index == steps.size() - 1;
        var primary = panel.compactAction(actions,
                last ? R.string.home_guide_done : R.string.home_guide_next, view -> {
                    advance[0] = !last;
                    popup.dismiss();
                });
        var skip = panel.compactAction(actions, R.string.home_guide_skip, view -> popup.dismiss());
        // On the cream popup a cream button reads as plain text: mark the way forward.
        panel.stylePrimary(primary);
        primary.setGravity(android.view.Gravity.CENTER);
        if (isTvClient()) {
            primary.setFocusableInTouchMode(true);
            skip.setFocusableInTouchMode(true);
        }
        popup.setOnDismissListener(() -> {
            root.getOverlay().remove(highlight);
            if (advance[0]) {
                root.post(() -> {
                    if (!isDestroyed()) showGuideStep(steps, index + 1);
                });
                return;
            }
            guideShowing = false;
            settings.edit().putBoolean("interface_guide_seen", true).apply();
            var tile = dashboardGuideTile();
            if (tile != null) tile.requestFocus();
        });
        panel.content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.AT_MOST));
        int height = panel.content.getMeasuredHeight();
        int x = Math.max(inset, Math.min(bounds.left, root.getWidth() - width - inset));
        int y = bounds.bottom + inset;
        if (y + height > root.getHeight() - inset) y = Math.max(inset, bounds.top - height - inset);
        // The highlight coordinates are absolute screen positions.
        @android.annotation.SuppressLint("RtlHardcoded")
        int screenGravity = android.view.Gravity.LEFT | android.view.Gravity.TOP;
        popup.showAtLocation(root, screenGravity,
                x + rootPosition[0], y + rootPosition[1]);
        primary.post(primary::requestFocus);
    }

    private void showSettings(Runnable back) {
        showSettings(back, null);
    }

    private void showSettings(Runnable back, SettingsGroup selected) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.home_settings, true).settingsLayout();
        Button focus = null;
        var updates = updatesSummary;
        // Updates always sit first so the position never moves; the dot marks pending ones.
        if (updates.admin()) {
            var button = panel.setting(R.string.updates_title, view -> showUpdates(back));
            if (updates.attention()) {
                UpdatesPanel.markButton(button, updates.pending());
                focus = button;
            }
        }
        for (var group : SettingsGroup.values()) {
            if (!group.visible(isTvClient())) continue;
            var button = panel.setting(group.title, view -> showSettingsGroup(group, back, 0));
            if (focus == null || group == selected) focus = button;
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        if (focus != null) focus.requestFocus();
        checkUpdates(false);
    }

    // Home Assistant updates (admins only): orange dot on the menu button and in Settings.
    private static final long UPDATES_CHECK_MS = 15 * 60_000;
    private final ExecutorService updatesWorker = Executors.newSingleThreadExecutor();
    private volatile Updates.Summary updatesSummary = Updates.Summary.NONE;
    private long updatesCheckedAt;
    private boolean updatesChecking;

    private void checkUpdates(boolean force) {
        var home = assistant;
        long now = android.os.SystemClock.elapsedRealtime();
        if (home == null || updatesChecking || isQuickHome()
                || !force && updatesCheckedAt != 0 && now - updatesCheckedAt < UPDATES_CHECK_MS) return;
        updatesChecking = true;
        updatesCheckedAt = now;
        updatesWorker.execute(() -> {
            Updates.Summary summary = null;
            try {
                summary = UpdatesPanel.load(this, home);
            } catch (Exception unreadable) {
                // Keep the last known state; try again on the next check.
            }
            var result = summary;
            runOnUiThread(() -> {
                updatesChecking = false;
                if (result != null && !isDestroyed()) applyUpdates(result);
            });
        });
    }

    private void applyUpdates(Updates.Summary summary) {
        updatesSummary = summary;
        showUpdatesDot();
    }

    private void showUpdatesDot() {
        if (devicePanel != null) UpdatesPanel.markDot(devicePanel.settingsGuideAnchor(), updatesSummary.attention());
    }

    private void showUpdates(Runnable exit) {
        Runnable back = () -> showSettings(exit);
        backAction = back;
        new UpdatesPanel(this, updatesWorker, () -> assistant, this::applyUpdates).show(back);
    }

    private void showSettingsGroup(SettingsGroup group, Runnable exit, int selected) {
        Runnable back = () -> showSettings(exit, group);
        backAction = back;
        var panel = new NordicPanel(this, group.title, true).settingsLayout();
        status = panel.status();
        NordicPanel.hideWhenEmpty(status);
        var items = new java.util.LinkedHashMap<Integer, java.util.function.Consumer<Runnable>>();
        switch (group) {
            case DASHBOARD -> {
                items.put(R.string.home_background, this::showBackgrounds);
                items.put(R.string.home_rooms_edit, next -> showRoomList(next, null));
                items.put(R.string.home_edit_categories, this::showCategorySettings);
                items.put(R.string.home_hidden_tiles, this::showHiddenTiles);
                if (isPhoneClient()) items.put(R.string.quick_access_title, this::showQuickAccess);
                if (isTvClient()) {
                    items.put(R.string.quick_sensors, ignored -> chooseQuickSensors());
                    items.put(R.string.tv_actions, ignored -> chooseQuickActions());
                    items.put(R.string.tv_extras, ignored -> TvExtras.options(this));
                }
            }
            case DEVICES -> {
                items.put(R.string.settings_my_devices, this::showDeviceRegistry);
                items.put(R.string.home_integrations, this::showIntegrations);
                items.put(R.string.network_setup, ignored -> networkSetup());
            }
            case ALERTS -> {
                // Only app-wide alerts live here. Lock and location options belong to the lock
                // card and to automations, where they are used.
                if (isPhoneClient()) {
                    items.put(R.string.push_title, ignored -> checkNotifications(false));
                    items.put(R.string.battery_alerts_title, this::showBatteryAlerts);
                }
                items.put(R.string.ventilation_reminders, this::showVentilation);
            }
            case PERMISSIONS -> {
                showPhonePermissions(back);
                return;
            }
            case SERVER -> {
                if (assistant != null) items.put(R.string.home_rename, this::showHomeNameSettings);
                if (settings.contains("url") && !TvRuntime.local(settings.getString("url", ""))) {
                    items.put(R.string.connection_title, this::showConnection);
                } else {
                    items.put(R.string.configure, this::configureFromSettings);
                    if (!usesLocalRuntime()) items.put(R.string.home_search_server, this::discoverExisting);
                }
                items.put(R.string.homes_title, this::showHomes);
                if (isTvClient()) {
                    try {
                        Intent server = serverIntent();
                        items.put(R.string.home_open_casa_server, ignored -> launchServer(server));
                    } catch (ActivityNotFoundException ignored) {
                        // Remote-only TV client.
                    }
                }
                if (settings.getBoolean("local_ready", false)) {
                    items.put(R.string.home_web_panel, ignored -> openServerPage("open_configured"));
                }
            }
            case HELP -> {
                if (assistant != null) items.put(R.string.home_interface_guide, ignored -> {
                    guideRequested = true;
                    showHome();
                });
                items.put(R.string.diagnostic, ignored -> showClientDiagnostics());
                items.put(R.string.sentry_privacy, ignored -> showReportPrivacy(false));
                items.put(R.string.about, this::showAbout);
            }
        }
        Button focus = null;
        for (var entry : items.entrySet()) {
            int label = entry.getKey();
            var button = panel.setting(label, view -> entry.getValue().accept(
                    () -> showSettingsGroup(group, exit, label)));
            if (focus == null || label == selected) focus = button;
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        if (focus != null) focus.requestFocus();
    }

    private android.app.Dialog reportDialog;

    private void showReportPrivacy(boolean onboarding) {
        var dialog = new android.app.Dialog(this);
        reportDialog = dialog;
        boolean enabled = TechnicalReports.enabled();
        var panel = new NordicPanel(this, onboarding ? R.string.sentry_title : R.string.sentry_privacy, true);
        if (TechnicalReports.available()) {
            if (!onboarding) panel.status().setText(enabled ? R.string.sentry_enabled : R.string.sentry_disabled);
            panel.status().setText(R.string.sentry_help);
            panel.primaryAction(enabled ? R.string.sentry_off : R.string.sentry_share, v -> {
                TechnicalReports.setEnabled(!enabled);
                dialog.dismiss();
            });
            panel.action(enabled ? R.string.sentry_keep : R.string.sentry_later, v -> {
                if (!enabled) TechnicalReports.setEnabled(false);
                dialog.dismiss();
            });
            if (onboarding) dialog.setOnCancelListener(d -> {
                if (TechnicalReports.needsConsent()) TechnicalReports.setEnabled(false);
            });
        } else {
            panel.status().setText(R.string.sentry_unavailable);
            panel.action(R.string.close, v -> dialog.dismiss());
        }
        panel.action(R.string.home_privacy, v -> ServerSetupActivity.document(this,
                getString(R.string.home_privacy_url), R.string.home_privacy));
        panel.showCompactDialog(dialog);
    }

    private void showClientDiagnostics() {
        var dialog = new android.app.Dialog(this);
        var options = new NordicPanel(this, R.string.diagnostic, true).settingsLayout();
        options.status().setText(R.string.diagnostics_summary);
        options.action(Diagnostics.enabled(this) ? R.string.diagnostics_disable : R.string.diagnostics_enable,
                button -> {
                    boolean enabled = !Diagnostics.enabled(this);
                    Diagnostics.setEnabled(this, enabled);
                    ((Button) button).setText(enabled ? R.string.diagnostics_disable : R.string.diagnostics_enable);
                });
        options.action(R.string.diagnostics_export, button -> {
            dialog.dismiss();
            try {
                diagnosticDocument.launch("home-runtime-cliente.txt");
            } catch (ActivityNotFoundException exception) {
                status.setText(R.string.diagnostics_export_error);
            }
        });
        options.action(R.string.diagnostics_share, button -> {
            dialog.dismiss();
            Diagnostics.share(this, worker, result -> status.setText(result));
        });
        options.action(R.string.close, button -> dialog.dismiss());
        options.showCompactDialog(dialog);
    }

    private void showAbout(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.about, true).settingsLayout();
        panel.status().setText(R.string.app_name);
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (version != null) panel.status().setText(getString(R.string.about_version, version));
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            // The installed package normally provides its version through PackageManager.
        }
        panel.status().setText(R.string.casa_credits);
        panel.action(R.string.home_privacy, view -> ServerSetupActivity.document(this,
                getString(R.string.home_privacy_url), R.string.home_privacy));
        panel.action(R.string.third_party_notices, view -> showInformation(
                getText(R.string.third_party_notices), getText(R.string.third_party_summary)));
        var close = panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        close.requestFocus();
    }

    private void showHomeNameSettings(Runnable back) {
        backAction = back;
        HomeAssistant connection = assistant;
        var panel = new NordicPanel(this, R.string.home_rename, true).settingsLayout();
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

    private record CategoryMember(String id, String label, Category automaticCategory) {}

    private java.util.Set<String> categorySelection(Category option) {
        return settings.getStringSet("category_members_" + option.name(), null);
    }

    private boolean inCategory(Category option, java.util.Set<String> selection,
                               String id, Category automaticCategory) {
        return option == Category.ALL || (selection == null
                ? option == automaticCategory : selection.contains(id));
    }

    private Category defaultDeviceCategory(HomeAssistant.Device device) {
        String id = device.id();
        if (device.ring() != null && !device.ring().camera().isEmpty()) return Category.CAMERAS;
        if (device.ring() != null || device.smoke() || HomeAssistant.isLock(id)
                || id.startsWith("alarm_control_panel.")) return Category.SECURITY;
        if (id.startsWith("device_tracker.") || id.startsWith("person.")) return Category.PRESENCE;
        if (id.startsWith("binary_sensor.")) {
            return switch (device.deviceClass()) {
                case "door","window","opening","motion","garage_door","moisture","gas" -> Category.SECURITY;
                case "presence","occupancy" -> Category.PRESENCE;
                default -> Category.CLIMATE;
            };
        }
        if (id.startsWith("climate.") || id.startsWith("humidifier.") || id.startsWith("fan.")) return Category.CLIMATE;
        return Category.ACCESSORIES;
    }

    private java.util.List<String> customCategories() {
        String stored = settings.getString("custom_categories", "");
        var ids = new ArrayList<String>();
        for (String id : stored.split("\n")) if (!id.isBlank()) ids.add(id);
        return ids;
    }

    private String customCategoryName(String id) {
        return settings.getString("custom_category_name_" + id, getString(R.string.home_category_new));
    }

    private java.util.Set<String> customCategoryMembers(String id) {
        return settings.getStringSet("custom_category_members_" + id, java.util.Set.of());
    }

    /** Creates (id null) or edits a category made by the user: a name and the devices in it. */
    private void showCustomCategoryEditor(String id, Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, id == null ? R.string.home_category_create : R.string.home_category_edit, true).settingsLayout();
        var name = field(panel, R.string.home_category_name, id == null ? "" : customCategoryName(id), InputType.TYPE_CLASS_TEXT);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
        var heading = panel.status();
        heading.setText(R.string.home_category_members);
        var members = dashboardMembers();
        if (members.isEmpty()) heading.setText(R.string.home_category_no_members);
        var current = id == null ? java.util.Set.<String>of() : customCategoryMembers(id);
        var choices = new java.util.LinkedHashMap<String, android.widget.CheckBox>();
        for (var member : members) choices.put(member.id(), categoryCheckbox(panel, member.label(), current.contains(member.id())));
        panel.action(R.string.save, view -> {
            String label = name.getText().toString().trim();
            if (label.isEmpty()) {
                name.setError(getString(R.string.home_category_name_required));
                name.requestFocus();
                return;
            }
            String key = id != null ? id : Long.toString(System.currentTimeMillis(), 36);
            var selected = new java.util.HashSet<String>();
            choices.forEach((member, box) -> { if (box.isChecked()) selected.add(member); });
            var ids = customCategories();
            if (!ids.contains(key)) ids.add(key);
            settings.edit().putString("custom_categories", String.join("\n", ids))
                    .putString("custom_category_name_" + key, label)
                    .putStringSet("custom_category_members_" + key, selected).apply();
            back.run();
        });
        if (id != null) {
            // Two taps: the first turns the button into a confirmation.
            boolean[] armed = {false};
            var delete = panel.action(R.string.home_category_delete, null);
            delete.setOnClickListener(view -> {
                if (!armed[0]) {
                    armed[0] = true;
                    delete.setText(R.string.home_category_delete_confirm);
                    return;
                }
                var ids = customCategories();
                ids.remove(id);
                settings.edit().putString("custom_categories", String.join("\n", ids))
                        .remove("custom_category_name_" + id).remove("custom_category_members_" + id).apply();
                if (id.equals(customCategory)) customCategory = null;
                back.run();
            });
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        name.requestFocus();
    }

    /** Edit mode bar: the hint and a small "Listo" pill in the accent colour. */
    private View editBar() {
        float density = getResources().getDisplayMetrics().density;
        var bar = new LinearLayout(this);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        int pad = Math.round(10 * density);
        bar.setPadding(Math.round(14 * density), pad, pad, pad);
        var shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(0x59141c30);
        shape.setCornerRadius(18 * density);
        bar.setBackground(shape);
        var hint = new TextView(this);
        hint.setText(R.string.home_edit_hint);
        hint.setTextColor(android.graphics.Color.WHITE);
        hint.setTextSize(14);
        bar.addView(hint, new LinearLayout.LayoutParams(0, -2, 1));
        var done = new Button(this);
        done.setText(R.string.home_edit_done);
        done.setAllCaps(false);
        done.setTextSize(15);
        done.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        done.setTextColor(HomeVisual.INK);
        done.setStateListAnimator(null);
        var check = androidx.appcompat.content.res.AppCompatResources.getDrawable(this, R.drawable.ic_check);
        if (check != null) {
            check = check.mutate();
            check.setTint(HomeVisual.INK);
            int size = Math.round(18 * density);
            check.setBounds(0, 0, size, size);
            done.setCompoundDrawablesRelative(check, null, null, null);
            done.setCompoundDrawablePadding(Math.round(6 * density));
        }
        var pill = new android.graphics.drawable.GradientDrawable();
        pill.setColor(0xfff3c56b);
        pill.setCornerRadius(24 * density);
        done.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33283a5b), pill, null));
        done.setMinHeight(Math.round(44 * density));
        done.setMinimumHeight(Math.round(44 * density));
        done.setPadding(Math.round(16 * density), 0, Math.round(18 * density), 0);
        done.setOnClickListener(view -> finishDashboardDrag());
        var placement = new LinearLayout.LayoutParams(-2, -2);
        placement.setMarginStart(Math.round(12 * density));
        bar.addView(done, placement);
        return bar;
    }

    private LinearLayout.LayoutParams editBarPlacement() {
        float density = getResources().getDisplayMetrics().density;
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = Math.round(12 * density);
        return placement;
    }

    private void showCategorySettings(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.home_edit_categories, true).settingsLayout();
        for (Category option : Category.values()) {
            if (option == Category.ALL) continue;
            panel.categoryRow(panel.content, categoryLabel(option),
                    view -> showCategoryEditor(option, () -> showCategorySettings(back)));
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private void showCategoryEditor(Category option, Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, option.label, true).settingsLayout();
        var name = field(panel, option.label, categoryLabel(option), InputType.TYPE_CLASS_TEXT);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
        var visible = categoryCheckbox(panel, getString(R.string.home_category_visible), categoryEnabled(option));
        var heading = panel.status();
        heading.setText(R.string.home_category_members);
        var members = dashboardMembers();
        if (members.isEmpty()) heading.setText(R.string.home_category_no_members);
        var selection = categorySelection(option);
        var choices = new java.util.LinkedHashMap<String, android.widget.CheckBox>();
        for (var member : members) {
            var checkbox = categoryCheckbox(panel, member.label(),
                    inCategory(option, selection, member.id(), member.automaticCategory()));
            choices.put(member.id(), checkbox);
        }
        panel.action(R.string.save, view -> {
            var editor = settings.edit();
            String label = name.getText().toString().trim();
            String nameKey = "category_name_" + option.name();
            if (label.isEmpty() || label.equals(getString(option.label))) editor.remove(nameKey);
            else editor.putString(nameKey, label);
            editor.putBoolean("category_visible_" + option.name(), visible.isChecked());
            var selected = new java.util.HashSet<String>();
            if (selection != null) selected.addAll(selection);
            boolean changed = false;
            for (var member : members) {
                boolean checked = choices.get(member.id()).isChecked();
                changed |= checked != inCategory(option, selection, member.id(), member.automaticCategory());
                if (checked) selected.add(member.id());
                else selected.remove(member.id());
            }
            if (changed) editor.putStringSet("category_members_" + option.name(), selected);
            editor.apply();
            back.run();
        });
        if (selection != null) {
            panel.action(R.string.home_category_reset, view -> {
                settings.edit().remove("category_members_" + option.name()).apply();
                showCategoryEditor(option, back);
            });
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        visible.requestFocus();
    }

    private List<CategoryMember> dashboardMembers() {
        var snapshot = displayedSnapshot;
        var members = new ArrayList<CategoryMember>();
        if (snapshot != null) {
            for (var device : visibleDashboardDevices(snapshot.devices())) {
                members.add(new CategoryMember(device.id(), device.label(), defaultDeviceCategory(device)));
            }
            for (var sensor : snapshot.sensors()) {
                members.add(new CategoryMember(sensor.id(), sensor.label(), Category.CLIMATE));
            }
            for (var camera : snapshot.cameras()) {
                members.add(new CategoryMember(camera.id(), camera.label(), Category.CAMERAS));
            }
        }
        return members;
    }

    private enum RoomIcon {
        HOME(R.string.home_room_generic, R.drawable.ic_room_home),
        LIVING(R.string.home_room_living, R.drawable.ic_room_living),
        BEDROOM(R.string.home_room_bedroom, R.drawable.ic_room_bedroom),
        KITCHEN(R.string.home_room_kitchen, R.drawable.ic_room_kitchen),
        BATHROOM(R.string.home_room_bathroom, R.drawable.ic_room_bathroom),
        GARAGE(R.string.home_room_garage, R.drawable.ic_room_garage);

        final int label;
        final int drawable;

        RoomIcon(int label, int drawable) {
            this.label = label;
            this.drawable = drawable;
        }

        String registryIcon() {
            return switch (this) {
                case HOME -> "mdi:home";
                case LIVING -> "mdi:sofa";
                case BEDROOM -> "mdi:bed";
                case KITCHEN -> "mdi:stove";
                case BATHROOM -> "mdi:shower";
                case GARAGE -> "mdi:garage";
            };
        }

        static RoomIcon fromRegistry(String value) {
            for (RoomIcon icon : values()) if (icon.registryIcon().equals(value)) return icon;
            return HOME;
        }

        static RoomIcon decode(String value) {
            for (RoomIcon icon : values()) if (icon.name().equals(value)) return icon;
            return HOME;
        }
    }

    private record Room(String id, String label, RoomIcon icon) {
        boolean synced() { return id.startsWith("ha:"); }
        String areaId() { return id.substring(3); }
    }

    private record RoomMenu(List<RoomRegistry.Area> areas, List<Room> locals, List<Room> destinations) {}

    private List<Room> rooms() {
        var areas = syncedRooms.areas();
        var locals = localRoomSnapshot();
        if (roomMenu == null || !roomMenu.areas().equals(areas) || roomMenu.locals() != locals) {
            var combined = new ArrayList<Room>();
            for (var area : areas) {
                combined.add(new Room("ha:" + area.id(), area.label(), RoomIcon.fromRegistry(area.icon())));
            }
            combined.addAll(locals);
            roomMenu = new RoomMenu(areas, locals, List.copyOf(combined));
        }
        return roomMenu.destinations();
    }

    private List<Room> localRooms() {
        return new ArrayList<>(localRoomSnapshot());
    }

    private List<Room> localRoomSnapshot() {
        String source = settings.getString("dashboard_rooms", "[]");
        if (source.equals(localRoomsSource)) return cachedLocalRooms;
        var rooms = new ArrayList<Room>();
        try {
            var stored = new org.json.JSONArray(source);
            for (int i = 0; i < stored.length(); i++) {
                var room = stored.getJSONObject(i);
                rooms.add(new Room(room.getString("id"), room.getString("label"), RoomIcon.decode(room.optString("icon"))));
            }
        } catch (org.json.JSONException invalid) {
            Diagnostics.record(this, "dashboard_rooms_invalid");
        }
        localRoomsSource = source;
        cachedLocalRooms = List.copyOf(rooms);
        return cachedLocalRooms;
    }

    private boolean rememberRooms(RoomRegistry latest) {
        if (latest.equals(syncedRooms)) return false;
        syncedRooms = latest;
        String encoded = latest.encode();
        if (!encoded.isEmpty()) settings.edit().putString("room_cache_scope", roomScope)
                .putString("room_cache", encoded).apply();
        return true;
    }

    private void writeRooms(SharedPreferences.Editor editor, List<Room> rooms) {
        var stored = new org.json.JSONArray();
        for (var room : rooms) {
            if (room.synced()) continue;
            stored.put(new org.json.JSONObject(java.util.Map.of("id", room.id(), "label", room.label(), "icon", room.icon().name())));
        }
        editor.putString("dashboard_rooms", stored.toString());
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                roomSwipeCaptured = false;
                pullRefreshCaptured = false;
                watchingPullRefresh = !isTvClient() && !isQuickHome() && !guideShowing && !dashboardDragMode
                        && closeRoomDrawer == null && assistant != null && devicePanel != null
                        && entityGrid != null && entityGrid.isAttachedToWindow() && devicePanel.dashboardAtTop();
                roomSwipeX = event.getX();
                roomSwipeY = event.getY();
                roomSwipeStarted = event.getEventTime();
                boolean phone = isPhoneClient();
                boolean fromLeft = phone || getWindow().getDecorView().getLayoutDirection() != View.LAYOUT_DIRECTION_RTL;
                swipeToCloseRooms = closeRoomDrawer;
                roomSwipeFromEdge = devicePanel != null && devicePanel.isRoomSwipeAtEdge(event.getRawX(), fromLeft);
                roomSwipeDirection = (fromLeft ? 1 : -1) * (swipeToCloseRooms == null ? 1 : -1);
                watchingRoomSwipe = !isTvClient() && !isQuickHome() && !guideShowing
                        && entityGrid != null && entityGrid.isAttachedToWindow() && devicePanel != null
                        && !dashboardDragMode && (swipeToCloseRooms != null
                        || ((phone || devicePanel.isRoomSwipeAtEdge(event.getRawX(), fromLeft))
                        && !stripConsumesRoomSwipe(categoryStrip, event)
                        && !stripConsumesRoomSwipe(sensorStrip, event)));
            }
            case MotionEvent.ACTION_MOVE -> {
                if (roomSwipeCaptured || pullRefreshCaptured) return true;
                if (watchingPullRefresh) {
                    float dx = Math.abs(event.getX() - roomSwipeX);
                    float dy = event.getY() - roomSwipeY;
                    int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
                    if (dy < -slop || dx > slop && dx >= dy) watchingPullRefresh = false;
                    else if (dy >= HomeVisual.dp(this, 58) && dy > dx * 1.5f) {
                        watchingRoomSwipe = false;
                        pullRefreshCaptured = true;
                        var cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                        return true;
                    }
                }
                if (watchingRoomSwipe) {
                    int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
                    float dx = (event.getX() - roomSwipeX) * roomSwipeDirection;
                    float dy = Math.abs(event.getY() - roomSwipeY);
                    boolean hardSwipe = roomSwipeFromEdge || swipeToCloseRooms != null;
                    int distance = hardSwipe ? slop * 2 : Math.max(slop * 3, HomeVisual.dp(this, 32));
                    if (dx < -slop || (dy > slop && dy >= dx)
                            || (!hardSwipe && event.getEventTime() - roomSwipeStarted
                            >= android.view.ViewConfiguration.getLongPressTimeout())) watchingRoomSwipe = false;
                    else if (dx >= distance && dx >= (hardSwipe ? 1.5f : 2f) * dy) {
                        watchingRoomSwipe = false;
                        roomSwipeCaptured = true;
                        var cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                        return true;
                    }
                }
            }
            case MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                watchingPullRefresh = false;
                if (pullRefreshCaptured) {
                    if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) pullRefreshCaptured = false;
                    return true;
                }
                watchingRoomSwipe = false;
                if (roomSwipeCaptured) {
                    roomSwipeCaptured = false;
                    return true;
                }
            }
            case MotionEvent.ACTION_UP -> {
                watchingRoomSwipe = false;
                watchingPullRefresh = false;
                if (pullRefreshCaptured) {
                    pullRefreshCaptured = false;
                    if (event.getY() - roomSwipeY >= HomeVisual.dp(this, 58)) {
                        devicePanel.showDashboardRefresh(true);
                        refreshDevices();
                    }
                    return true;
                }
                if (roomSwipeCaptured) {
                    roomSwipeCaptured = false;
                    if (swipeToCloseRooms != null) {
                        if (swipeToCloseRooms == closeRoomDrawer) swipeToCloseRooms.run();
                    } else if (entityGrid != null && entityGrid.isAttachedToWindow()) {
                        showRooms(entityGrid);
                    }
                    return true;
                }
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private boolean stripConsumesRoomSwipe(android.widget.HorizontalScrollView strip, MotionEvent event) {
        if (strip == null || !strip.isShown()
                || (!strip.canScrollHorizontally(-1) && !strip.canScrollHorizontally(1))) return false;
        int[] location = new int[2];
        strip.getLocationOnScreen(location);
        var bounds = new android.graphics.Rect(location[0], location[1],
                location[0] + strip.getWidth(), location[1] + strip.getHeight());
        return bounds.contains((int) event.getRawX(), (int) event.getRawY());
    }

    // The drawer intercepts D-pad input before the focused view handles it.
    @android.annotation.SuppressLint("RestrictedApi")
    @Override public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (isTvClient() && closeRoomDrawer != null) {
            if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (event.getAction() == android.view.KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    closeRoomDrawer.run();
                }
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
        if (isTvClient() && !isQuickHome() && event.getAction() == android.view.KeyEvent.ACTION_DOWN
                && event.getKeyCode() == android.view.KeyEvent.KEYCODE_DPAD_LEFT && event.getRepeatCount() == 0
                && entityGrid != null && entityGrid.isAttachedToWindow()) {
            View focus = getCurrentFocus();
            if (focus != null && focus.focusSearch(View.FOCUS_LEFT) == null) {
                showRooms(focus);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void showRooms(View anchor) {
        if (closeRoomDrawer != null) {
            closeRoomDrawer.run();
            return;
        }
        var panel = new NordicPanel(this, R.string.home_rooms);
        float density = getResources().getDisplayMetrics().density;
        int inset = Math.round(12 * density);
        var rooms = rooms();
        panel.heading.setTextSize(isPhoneClient() ? 24 : 26);
        panel.heading.setTextColor(android.graphics.Color.WHITE);
        // The dashboard keeps its own inset after translating by the drawer width.
        // On phones, align the room buttons to that boundary.
        var dashboard = devicePanel;
        panel.content.setPadding(inset, dashboard.roomHeadingInset(), inset, inset);
        panel.content.addView(new View(this), new LinearLayout.LayoutParams(1, Math.round(10 * density)));
        var drawer = new ScrollView(this);
        drawer.addView(panel.content);
        Runnable previousBack = backAction;
        Runnable close = new Runnable() {
            @Override public void run() {
                if (closeRoomDrawer != this) return;
                closeRoomDrawer = null;
                backAction = previousBack;
                dashboard.closeRoomDrawer(() -> {
                    if (anchor.isShown()) anchor.requestFocus();
                });
            }
        };
        closeRoomDrawer = close;
        backAction = close;
        var first = panel.roomDestination(getString(R.string.home_rooms_all_short),
                getString(R.string.home_rooms_all), R.drawable.ic_room_home, selectedRoom == null,
                view -> chooseRoom(close, null));
        enableRoomEditing(first, close, null);
        if (!rooms.isEmpty()) {
            ((LinearLayout.LayoutParams) first.getLayoutParams()).bottomMargin = Math.round(8 * density);
        }
        for (var room : rooms) {
            boolean active = room.id().equals(selectedRoom);
            String label = room.synced() ? room.label() : getString(R.string.home_room_local, room.label());
            var button = panel.roomDestination(label, label, room.icon().drawable, active,
                    view -> chooseRoom(close, room.id()));
            enableRoomEditing(button, close, room);
            if (active) first = button;
        }
        dashboard.openRoomDrawer(drawer, close);
        first.post(first::requestFocus);
    }

    private void enableRoomEditing(View button, Runnable close, Room room) {
        button.setOnLongClickListener(view -> {
            close.run();
            showRoomList(this::showHome, room);
            return true;
        });
    }

    private void chooseRoom(Runnable close, String id) {
        selectedRoom = id;
        category = Category.ALL;
        close.run();
        if (displayedSnapshot != null) renderHome(displayedSnapshot);
    }

    private void showRoomList(Runnable back, Room focusRoom) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.home_rooms_edit, true).settingsLayout();
        panel.headerAction(R.string.home_room_create, R.drawable.ic_home_add,
                view -> showRoomPresets(() -> showRoomList(back, null)));
        var rooms = rooms();
        Button focus = null;
        for (int i = 0; i < rooms.size(); i++) {
            Room room = rooms.get(i);
            var row = new LinearLayout(this);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            var placement = new LinearLayout.LayoutParams(-1, -2);
            placement.topMargin = Math.round(6 * getResources().getDisplayMetrics().density);
            panel.content.addView(row, placement);
            var edit = panel.compactAction(row, R.string.home_rooms_edit,
                    view -> {
                        Runnable previous = () -> showRoomList(back, room);
                        showRoomEditor(room, room.icon(), false, previous, previous);
                    });
            edit.setText(room.synced() ? room.label() : getString(R.string.home_room_local, room.label()));
            panel.roomIcon(edit, room.icon().drawable);
            int index = i;
            var earlier = panel.roomControl(row, R.string.home_tile_earlier, R.drawable.ic_home_up,
                    view -> moveRoom(rooms, index, index - 1, back));
            var later = panel.roomControl(row, R.string.home_tile_later, R.drawable.ic_home_down,
                    view -> moveRoom(rooms, index, index + 1, back));
            earlier.setEnabled(i > 0 && rooms.get(i - 1).synced() == room.synced());
            later.setEnabled(i + 1 < rooms.size() && rooms.get(i + 1).synced() == room.synced());
            if (room.equals(focusRoom)) focus = edit;
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        if (focus != null) focus.requestFocus();
    }

    private void moveRoom(List<Room> rooms, int index, int to, Runnable back) {
        if (to < 0 || to >= rooms.size()) return;
        Room room = rooms.get(index);
        if (room.synced() != rooms.get(to).synced()) return;
        rooms.remove(index);
        rooms.add(to, room);
        if (room.synced()) {
            var ids = rooms.stream().filter(Room::synced).map(Room::areaId).collect(java.util.stream.Collectors.toList());
            updateRooms(null, connection -> connection.reorderRooms(ids), () -> showRoomList(back, room));
            return;
        }
        var editor = settings.edit();
        writeRooms(editor, rooms);
        editor.apply();
        showRoomList(back, room);
    }

    private void showRoomPresets(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.home_room_create, true).settingsLayout();
        RoomIcon[] options = {RoomIcon.LIVING, RoomIcon.BEDROOM, RoomIcon.KITCHEN,
                RoomIcon.BATHROOM, RoomIcon.GARAGE, RoomIcon.HOME};
        for (int i = 0; i < options.length; i += 2) {
            var row = new LinearLayout(this);
            var position = new LinearLayout.LayoutParams(-1, -2);
            position.topMargin = Math.round(8 * getResources().getDisplayMetrics().density);
            panel.content.addView(row, position);
            for (int j = i; j < i + 2; j++) {
                RoomIcon option = options[j];
                boolean custom = option == RoomIcon.HOME;
                var button = panel.compactAction(row, custom ? R.string.home_room_custom : option.label,
                        view -> showRoomEditor(null, option, custom, () -> showRoomPresets(back), back));
                panel.roomIcon(button, custom ? R.drawable.ic_home_edit : option.drawable);
            }
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private void showRoomEditor(Room room, RoomIcon preset, boolean customNew, Runnable back, Runnable afterSave) {
        backAction = back;
        var panel = new NordicPanel(this, room == null ? R.string.home_room_create : R.string.home_rooms_edit, true).settingsLayout();
        RoomIcon[] selectedIcon = {preset};
        var suggested = new TextView(this);
        if (room != null || customNew) {
            var icons = new java.util.EnumMap<RoomIcon, View>(RoomIcon.class);
            panel.section(R.string.home_room_icon);
            RoomIcon[] options = RoomIcon.values();
            for (int i = 0; i < options.length; i += 3) {
                var row = new LinearLayout(this);
                var position = new LinearLayout.LayoutParams(-1, -2);
                position.topMargin = Math.round(8 * getResources().getDisplayMetrics().density);
                panel.content.addView(row, position);
                for (int j = i; j < Math.min(i + 3, options.length); j++) {
                    RoomIcon option = options[j];
                    var button = panel.roomIconChoice(row, option.label, option.drawable, view -> {
                        selectedIcon[0] = option;
                        icons.forEach((icon, choice) -> choice.setSelected(icon == option));
                        suggested.setText(option.label);
                    });
                    button.setSelected(option == selectedIcon[0]);
                    icons.put(option, button);
                }
            }
        }
        var custom = room == null ? null : categoryCheckbox(panel, getString(R.string.home_room_custom_name),
                room.synced() || !room.label().equals(getString(preset.label)));
        var name = field(panel, R.string.home_room_name, room == null ? "" : room.label(), InputType.TYPE_CLASS_TEXT);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
        boolean startsCustom = customNew || (custom != null && custom.isChecked());
        name.setVisibility(startsCustom ? View.VISIBLE : View.GONE);
        panel.formInput(suggested);
        suggested.setTextSize(15);
        suggested.setText(preset.label);
        suggested.setVisibility(startsCustom ? View.GONE : View.VISIBLE);
        if (custom != null) custom.setOnCheckedChangeListener((button, checked) -> {
            name.setVisibility(checked ? View.VISIBLE : View.GONE);
            suggested.setVisibility(checked ? View.GONE : View.VISIBLE);
            if (checked) name.requestFocus();
        });
        String id = room == null ? "" : room.id();
        String key = "dashboard_room_members_" + id;
        var legacyMembers = room == null || room.synced() ? java.util.Set.<String>of()
                : settings.getStringSet(key, java.util.Set.of());
        var choices = new java.util.LinkedHashMap<RoomRegistry.Assignment, CheckBox>();
        var members = dashboardMembers();
        var status = panel.status();
        status.setText(members.isEmpty() ? R.string.home_category_no_members : R.string.home_room_members);
        String areaId = room != null && room.synced() ? room.areaId() : null;
        var assignments = new java.util.LinkedHashMap<RoomRegistry.Assignment, Boolean>();
        var missingLegacy = new java.util.HashSet<>(legacyMembers);
        missingLegacy.removeAll(syncedRooms.assignments().keySet());
        for (var member : members) {
            var assignment = syncedRooms.assignments().get(member.id());
            if (assignment == null) continue;
            boolean selected = areaId != null ? areaId.equals(assignment.area()) : legacyMembers.contains(member.id());
            assignments.merge(assignment, selected, (previous, next) -> previous || next);
            if (!choices.containsKey(assignment)) {
                String label = assignment.label().isBlank() ? member.label() : assignment.label();
                choices.put(assignment, categoryCheckbox(panel, label, selected));
            }
        }
        assignments.forEach((assignment, checked) -> choices.get(assignment).setChecked(checked));
        panel.action(R.string.save, view -> {
            boolean usesCustomName = customNew || (custom != null && custom.isChecked());
            String label = usesCustomName ? name.getText().toString().trim() : getString(selectedIcon[0].label);
            if (label.isEmpty()) {
                name.setError(getString(R.string.home_room_name_required));
                name.requestFocus();
                return;
            }
            String targetName = label;
            String areaIcon = room != null && room.synced() && selectedIcon[0] == room.icon()
                    ? null : selectedIcon[0].registryIcon();
            var changed = new java.util.LinkedHashMap<RoomRegistry.Assignment, Boolean>();
            choices.forEach((assignment, checkbox) -> {
                if (areaId == null ? checkbox.isChecked() : checkbox.isChecked() != assignments.get(assignment)) {
                    changed.put(assignment, checkbox.isChecked());
                }
            });
            if (areaId == null) {
                for (String legacyMember : legacyMembers) {
                    var existing = syncedRooms.assignments().get(legacyMember);
                    if (existing != null && !choices.containsKey(existing)) changed.put(existing, true);
                }
            }
            view.setEnabled(false);
            updateRooms(status, connection -> {
                var latest = connection.refreshRooms();
                String targetId = areaId;
                // Reuse a matching area when importing a local room or retrying a partial creation.
                if (targetId == null) {
                    targetId = latest.areas().stream().filter(area -> area.label().equalsIgnoreCase(targetName))
                            .map(RoomRegistry.Area::id).findFirst().orElse(null);
                }
                targetId = connection.saveRoom(targetId, targetName, areaIcon);
                for (var entry : changed.entrySet()) {
                    var requested = entry.getKey();
                    String finalAreaId = targetId;
                    var actual = latest.assignments().values().stream()
                            .filter(current -> current.device() == requested.device() && current.id().equals(requested.id()))
                            .findFirst().orElse(null);
                    if (actual == null) continue;
                    if (entry.getValue()) {
                        if (!finalAreaId.equals(actual.area())) connection.assignRoom(actual, finalAreaId);
                    } else if (finalAreaId.equals(actual.area())) {
                        connection.assignRoom(actual, null);
                    }
                }
            }, () -> {
                if (room != null && !room.synced()) {
                    var locals = localRooms();
                    locals.remove(room);
                    var editor = settings.edit();
                    if (missingLegacy.isEmpty()) editor.remove(key);
                    else {
                        locals.add(room);
                        editor.putStringSet(key, missingLegacy);
                    }
                    writeRooms(editor, locals);
                    editor.apply();
                    if (id.equals(selectedRoom)) selectedRoom = null;
                }
                afterSave.run();
            }, view);
        });
        if (room != null) {
            panel.action(R.string.home_room_delete, view -> {
                var confirm = new NordicPanel(this, R.string.home_room_delete, true).settingsLayout();
                confirm.status().setText(getString(R.string.home_room_delete_confirm, room.label()));
                Runnable cancel = () -> showRoomEditor(room, room.icon(), false, back, afterSave);
                backAction = cancel;
                confirm.action(R.string.home_room_delete, action -> {
                    if (room.synced()) {
                        action.setEnabled(false);
                        var feedback = confirm.status();
                        updateRooms(feedback, connection -> connection.deleteRoom(room.areaId()), () -> {
                            if (id.equals(selectedRoom)) selectedRoom = null;
                            back.run();
                        }, action);
                        return;
                    }
                    var updated = localRooms();
                    updated.remove(room);
                    var editor = settings.edit().remove(key);
                    writeRooms(editor, updated);
                    editor.apply();
                    if (id.equals(selectedRoom)) selectedRoom = null;
                    back.run();
                });
                confirm.action(R.string.setup_guide_back, action -> cancel.run()).requestFocus();
                confirm.show();
            });
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    @FunctionalInterface
    private interface RoomUpdate {
        void run(HomeAssistant connection) throws Exception;
    }

    private void updateRooms(TextView feedback, RoomUpdate update, Runnable done, View... disabled) {
        HomeAssistant connection = assistant;
        if (connection == null || savingRoom) {
            for (View control : disabled) control.setEnabled(true);
            if (feedback != null) feedback.setText(R.string.home_room_sync_failed);
            return;
        }
        if (feedback != null) feedback.setText(R.string.checking);
        savingRoom = true;
        worker.execute(() -> {
            boolean successful = false;
            try {
                update.run(connection);
                successful = true;
            } catch (Exception failure) {
                Diagnostics.record(this, "home_room_sync_failed");
            }
            try {
                connection.refreshRooms();
            } catch (Exception failure) {
                successful = false;
            }
            boolean saved = successful;
            runOnUiThread(() -> {
                savingRoom = false;
                for (View control : disabled) control.setEnabled(true);
                if (isDestroyed() || assistant != connection) return;
                rememberRooms(connection.roomRegistry());
                if (feedback != null && !feedback.isAttachedToWindow()) return;
                if (saved) done.run();
                else if (feedback != null) feedback.setText(R.string.home_room_sync_failed);
                else android.widget.Toast.makeText(this, R.string.home_room_sync_failed, android.widget.Toast.LENGTH_LONG).show();
            });
        });
    }

    private android.widget.CheckBox categoryCheckbox(NordicPanel panel, String label, boolean checked) {
        var checkbox = new android.widget.CheckBox(this);
        checkbox.setText(label);
        checkbox.setTextColor(HomeVisual.INK);
        int[][] states = {{android.R.attr.state_checked}, {android.R.attr.state_focused}, {}};
        checkbox.setButtonTintList(new android.content.res.ColorStateList(states,
                new int[]{HomeVisual.NAVY, HomeVisual.NAVY, HomeVisual.MUTED}));
        checkbox.setChecked(checked);
        checkbox.setFocusable(true);
        checkbox.setMinHeight(Math.round(44 * getResources().getDisplayMetrics().density));
        panel.content.addView(checkbox);
        return checkbox;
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
        backAction = back;
        NordicPanel panel = new NordicPanel(this, R.string.home_background, true).settingsLayout();
        var choices = new java.util.EnumMap<Background, Button>(Background.class);
        Background selected = background();
        for (Background item : Background.values()) {
            Button option = panel.action(item.label, view -> {
                Background previous = background();
                if (previous == item) return;
                settings.edit().putString("home_background", item.name()).apply();
                if (!panel.replaceBackdrop(previous.image, item.image)) {
                    showBackgrounds(back);
                    return;
                }
                choices.get(previous).setText(previous.label);
                choices.get(item).setText(getString(R.string.home_background_selected, getString(item.label)));
            });
            choices.put(item, option);
            if (item == selected) {
                option.setText(getString(R.string.home_background_selected, getString(item.label)));
            }
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show(selected.image);
        choices.get(selected).requestFocus();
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

    private Runnable matterResults;
    private final androidx.activity.result.ActivityResultLauncher<androidx.activity.result.IntentSenderRequest> newMatter =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult(),
                    result -> {
                        int message = MatterSetupService.finishSession(result.getResultCode() == RESULT_OK);
                        Diagnostics.record(this, message == R.string.home_pair_matter_joined
                                ? "matter_android_finished" : "matter_android_cancelled_or_unconfirmed");
                        quickFeedback(message);
                        Runnable callback = matterResults;
                        matterResults = null;
                        if (callback != null) callback.run();
                        if (message == R.string.home_pair_matter_joined) scheduleVisibleRefresh();
                    });

    void commissionNewMatter(HomeAssistant server, android.widget.TextView status, android.view.View button,
                             PairingResults results) {
        button.setEnabled(false);
        status.setText(R.string.home_pair_pending);
        worker.execute(() -> {
            var before = PairingResults.capture(this, server);
            runOnUiThread(() -> {
                if (isDestroyed() || !button.isAttachedToWindow() || assistant != server) return;
                button.setEnabled(true);
                launchMatter(server, status, button, () -> results.watch(before, false));
            });
        });
    }

    private void launchMatter(HomeAssistant server, android.widget.TextView status, android.view.View button,
                              Runnable results) {
        if (assistant != server || server == null) return;
        if (Build.VERSION.SDK_INT < 27) {
            status.setText(R.string.matter_android_unavailable);
            return;
        }
        if (!MatterSetupService.begin(server)) {
            status.setText(R.string.matter_in_progress);
            return;
        }
        Diagnostics.record(this, "matter_android_started");
        button.setEnabled(false);
        status.setText(R.string.home_pair_pending);
        Runnable failed = () -> {
            Diagnostics.record(this, "matter_android_setup_unavailable");
            matterResults = null;
            MatterSetupService.cancel(server);
            button.setEnabled(true);
            status.setText(R.string.matter_android_unavailable);
        };
        try {
            var request = com.google.android.gms.home.matter.commissioning.CommissioningRequest.builder()
                    .setCommissioningService(new android.content.ComponentName(this, MatterSetupService.class)).build();
            com.google.android.gms.home.matter.Matter.getCommissioningClient(this).commissionDevice(request)
                    .addOnCompleteListener(task -> {
                        if (task.getException() instanceof com.google.android.gms.common.api.ApiException failure) {
                            Diagnostics.record(this, "matter_play_status_" + failure.getStatusCode());
                        }
                        if (!task.isSuccessful() || assistant != server || !homeResumed
                                || !status.isAttachedToWindow() || isDestroyed()) {
                            failed.run();
                            return;
                        }
                        button.setEnabled(true);
                        status.setText(R.string.matter_new_info);
                        try {
                            matterResults = results;
                            newMatter.launch(new androidx.activity.result.IntentSenderRequest.Builder(task.getResult()).build());
                        } catch (RuntimeException unavailable) {
                            failed.run();
                        }
                    });
        } catch (RuntimeException unavailable) {
            failed.run();
        }
    }

    private java.util.function.BiConsumer<String, Integer> matterQrReply;
    private final androidx.activity.result.ActivityResultLauncher<Intent> matterQr =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), result -> {
                var reply = matterQrReply;
                matterQrReply = null;
                Intent data = result.getData();
                String code = result.getResultCode() == RESULT_OK && data != null
                        ? HomeAssistant.matterCode(data.getStringExtra(MatterQrActivity.CODE_EXTRA)) : "";
                int error = result.getResultCode() == RESULT_FIRST_USER && data != null
                        ? data.getIntExtra(MatterQrActivity.ERROR_EXTRA, R.string.home_pair_scan_failed) : 0;
                if (reply != null) reply.accept(code, error);
                else if (!code.isEmpty() && assistant != null) devicePairing().showMatter(code);
            });

    void scanMatterQr(java.util.function.BiConsumer<String, Integer> reply) {
        matterQrReply = reply;
        try {
            matterQr.launch(new Intent(this, MatterQrActivity.class));
        } catch (IllegalStateException | ActivityNotFoundException | SecurityException unavailable) {
            matterQrReply = null;
            Diagnostics.record(this, "matter_qr_launch_failed");
            reply.accept("", R.string.home_pair_scan_failed);
        }
    }

    private DevicePairing devicePairing() {
        HomeAssistant connection = assistant;
        return new DevicePairing(this, connection, worker, pairingWorker, () -> assistant == connection, this::showHome);
    }

    private void addDevice() {
        devicePairing().show();
    }

    private void showIntegrations(Runnable back) {
        backAction = back;
        HomeAssistant connection = assistant;
        var panel = new NordicPanel(this, R.string.home_integrations, true).settingsLayout();
        var message = panel.status();
        message.setText(connection == null ? R.string.setup_required : R.string.checking);
        var ring = isPhoneClient() && connection != null ? panel.action(R.string.home_ring, v ->
                startActivity(new Intent(this,RingSettingsActivity.class))) : null;
        if (ring != null && (displayedSnapshot == null || displayedSnapshot.devices().stream()
                .noneMatch(d -> d.ring() != null && d.ring().camera().isEmpty()))) ring.setVisibility(View.GONE);
        if (connection != null) {
            panel.action(R.string.alarm_add, v -> new AlarmSettings(this, connection, worker,
                    () -> showIntegrations(back)).openOrAdd());
        }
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
                    showInformation(getText(R.string.matter_log), text);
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
                if (ring != null && installed.stream().anyMatch(i -> "ring".equals(i.domain())))
                    ring.setVisibility(View.VISIBLE);
                var other = installed.stream().filter(i -> ring == null || !"ring".equals(i.domain()))
                        .collect(java.util.stream.Collectors.toList());
                panel.showMenuTiles(entries, other,
                        item -> item.title() + "\n" + getString("loaded".equals(item.state())
                                ? R.string.home_integration_loaded : R.string.home_integration_not_loaded),
                        item -> showInformation(item.title(), getString(R.string.home_integration_row,
                                item.title(), item.domain(), getString("loaded".equals(item.state())
                                        ? R.string.home_integration_loaded : R.string.home_integration_not_loaded))));
            });
        });
    }

    boolean usesConnection(HomeAssistant connection) {
        return connection != null && connection == assistant;
    }

    void registeredRow(NordicPanel panel, LinearLayout entries, HomeAssistant connection,
                       HomeAssistant.RegisteredDevice device, Runnable back) {
        String details = (device.manufacturer() + " " + device.model()).trim();
        String name = device.name().isBlank() ? getString(R.string.pairing_unnamed) : device.name();
        String label = details.isEmpty() || details.equalsIgnoreCase(name)
                ? name : getString(R.string.home_registry_row, name, details);
        panel.categoryRow(entries, label,
                view -> editRegisteredDevice(connection, device, () -> showDeviceRegistry(back)));
    }

    void showDeviceRegistry(Runnable back) {
        backAction = back;
        HomeAssistant connection = assistant;
        var panel = new NordicPanel(this, R.string.devices_section, true).settingsLayout();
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
                for (var device : devices) registeredRow(panel, entries, connection, device, back);
            });
        });
    }

    private void editRegisteredDevice(HomeAssistant connection, HomeAssistant.RegisteredDevice device, Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.device_edit, true).settingsLayout();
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
                var confirmation = new NordicPanel(this, R.string.device_remove, true).settingsLayout();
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

    private static final long[] HISTORY_WINDOWS = {
            java.util.concurrent.TimeUnit.HOURS.toMillis(24), java.util.concurrent.TimeUnit.DAYS.toMillis(7),
            java.util.concurrent.TimeUnit.DAYS.toMillis(30)};
    private static final int[] HISTORY_LABELS = {R.string.history_24h, R.string.history_7d, R.string.history_30d};

    /** A sensor's value over time: line chart with minimum, average and maximum. */
    private void showSensorHistory(HomeAssistant.Sensor sensor) {
        showSensorHistory(sensor, 0, backAction != null ? backAction : this::showHome);
    }

    private void showSensorHistory(HomeAssistant.Sensor sensor, int window, Runnable back) {
        backAction = back;
        var home = assistant;
        if (home == null) return;
        var panel = new NordicPanel(this, R.string.home_settings, true);
        panel.heading.setText(sensor.label());
        var value = new TextView(this);
        value.setText(formatSensor(sensor.value(), sensor.unit()));
        value.setTextSize(40);
        value.setTextColor(HomeVisual.NAVY);
        value.setGravity(android.view.Gravity.CENTER);
        panel.content.addView(value, new android.widget.LinearLayout.LayoutParams(-1, -2));

        var chips = new android.widget.LinearLayout(this);
        chips.setGravity(android.view.Gravity.CENTER);
        for (int i = 0; i < HISTORY_WINDOWS.length; i++) {
            int index = i;
            var chip = new Button(this);
            chip.setAllCaps(false);
            chip.setText(HISTORY_LABELS[i]);
            chip.setTextSize(14);
            chip.setMinHeight(0);
            chip.setMinimumHeight(Math.round(40 * getResources().getDisplayMetrics().density));
            chip.setTextColor(i == window ? android.graphics.Color.WHITE : HomeVisual.INK);
            chip.setBackground(HomeVisual.shape(i == window ? HomeVisual.NAVY : HomeVisual.LIGHT_CONTROL_SURFACE,
                    20 * getResources().getDisplayMetrics().density));
            chip.setOnClickListener(view -> {
                if (index != window) showSensorHistory(sensor, index, back);
            });
            var place = new android.widget.LinearLayout.LayoutParams(-2, -2);
            place.setMargins(6, 12, 6, 12);
            chips.addView(chip, place);
        }
        panel.content.addView(chips, new android.widget.LinearLayout.LayoutParams(-1, -2));

        var card = panel.settingsCard(0);
        var chart = new HistoryChart(this);
        chart.setContentDescription(getString(R.string.history_chart, sensor.label()));
        card.addView(chart, new android.widget.LinearLayout.LayoutParams(-1,
                Math.round(200 * getResources().getDisplayMetrics().density)));
        var status = panel.status();
        status.setText(R.string.checking);
        var stats = new android.widget.LinearLayout(this);
        panel.content.addView(stats, new android.widget.LinearLayout.LayoutParams(-1, -2));
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();

        long end = System.currentTimeMillis();
        long start = end - HISTORY_WINDOWS[window];
        worker.execute(() -> {
            java.util.List<HistoryChart.Point> points = new java.util.ArrayList<>();
            boolean failed = false;
            try {
                for (var point : home.history(sensor.id(), java.time.Instant.ofEpochMilli(start))) {
                    try {
                        double number = Double.parseDouble(point.state());
                        if (Double.isFinite(number)) points.add(new HistoryChart.Point(point.time(), number));
                    } catch (NumberFormatException skipped) {
                        // "unavailable" and "unknown" leave a gap.
                    }
                }
            } catch (Exception unavailable) {
                failed = true;
            }
            boolean error = failed;
            runOnUiThread(() -> {
                if (isDestroyed() || !chart.isAttachedToWindow()) return;
                var format = window == 0
                        ? java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                        : java.time.format.DateTimeFormatter.ofPattern("d MMM",
                                getResources().getConfiguration().getLocales().get(0));
                var labels = new String[5];
                for (int i = 0; i < 5; i++) {
                    long at = start + (end - start) * i / 4;
                    labels[i] = i == 4 ? getString(R.string.history_now)
                            : format.format(java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()));
                }
                chart.setData(points, start, end, labels);
                if (error) status.setText(R.string.history_failed);
                else if (points.size() < 2) status.setText(R.string.history_empty);
                else {
                    status.setText("");
                    double low = points.stream().mapToDouble(HistoryChart.Point::value).min().orElse(0);
                    double high = points.stream().mapToDouble(HistoryChart.Point::value).max().orElse(0);
                    double mean = HistoryChart.timeWeightedMean(points, end);
                    stats.removeAllViews();
                    int[] titles = {R.string.history_min, R.string.history_mean, R.string.history_max};
                    double[] values = {low, mean, high};
                    for (int i = 0; i < 3; i++) {
                        var box = new TextView(this);
                        box.setGravity(android.view.Gravity.CENTER);
                        box.setTextColor(HomeVisual.MUTED);
                        box.setTextSize(13);
                        var text = new android.text.SpannableStringBuilder(getString(titles[i])).append('\n');
                        int from = text.length();
                        text.append(formatSensor(values[i], sensor.unit()));
                        text.setSpan(new android.text.style.RelativeSizeSpan(1.5f), from, text.length(), 0);
                        text.setSpan(new android.text.style.ForegroundColorSpan(HomeVisual.INK), from, text.length(), 0);
                        box.setText(text);
                        int pad = Math.round(12 * getResources().getDisplayMetrics().density);
                        box.setPadding(pad, pad, pad, pad);
                        box.setBackground(HomeVisual.shape(HomeVisual.LIGHT_CONTROL_SURFACE,
                                HomeVisual.TILE_RADIUS * getResources().getDisplayMetrics().density));
                        var place = new android.widget.LinearLayout.LayoutParams(0, -2, 1);
                        place.setMargins(i == 0 ? 0 : pad / 2, pad, i == 2 ? 0 : pad / 2, 0);
                        stats.addView(box, place);
                    }
                }
            });
        });
    }

    private String formatSensor(double value, String unit) {
        var number = java.text.NumberFormat.getNumberInstance(getResources().getConfiguration().getLocales().get(0));
        number.setMaximumFractionDigits(Math.abs(value) >= 100 ? 0 : 1);
        return number.format(value) + (unit == null || unit.isEmpty() ? "" : (unit.equals("%") ? " %" : " " + unit));
    }

    private CameraLive liveCamera;

    private void openCamera(HomeAssistant.Camera camera) {
        if (!camera.available()) {
            status.setText(getString(R.string.home_camera_offline, camera.label()));
            return;
        }
        var home = assistant;
        if (home != null) {
            Runnable back = backAction != null ? backAction : this::showHome;
            backAction = back;
            var panel = new NordicPanel(this, R.string.home_cameras, true);
            var live = new CameraLive(this, home, camera);
            liveCamera = live;
            live.show(panel);
            panel.action(R.string.setup_guide_back, view -> {
                live.stop();
                back.run();
            });
            panel.show();
            return;
        }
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

    void openAutomationTrace(String configId) {
        if (configId.isBlank()) return;
        openBrowserPage("/config/automation/trace/" + android.net.Uri.encode(configId),
                R.string.automation_trace_browser_missing);
    }

    private void openBrowserPage(String path, int missingBrowser) {
        try {
            java.net.URI server = java.net.URI.create(settings.getString("url", ""));
            if (server.getHost() == null || server.getRawUserInfo() != null
                    || !HomeAssistant.serverTransportAllowed(server, settings.getBoolean("http", false))) {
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

    private void showInformation(CharSequence title, CharSequence message) {
        showInformation(title,message,null);
    }

    private void showInformation(CharSequence title, CharSequence message,String source) {
        var dialog = source == null ? new android.app.Dialog(this) : new CardReturn(this,source);
        var panel = new NordicPanel(this, R.string.home_settings, true);
        panel.heading.setText(title);
        if (source != null) {
            panel.compactStatus(R.drawable.ic_home_smoke).setText(message);
            if (!isPhoneClient()) panel.compactAction(panel.content,R.string.close,v -> dialog.dismiss());
            panel.showCompactDialog(dialog);
        } else {
            panel.status().setText(message);
            panel.action(R.string.close, view -> dialog.dismiss());
            panel.showDialog(dialog);
        }
    }

    private void networkSetup() {
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this, R.string.network_setup, true).settingsLayout();
        TextView results = panel.status();
        panel.action(R.string.close, view -> dialog.dismiss());
        panel.showDialog(dialog);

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
            configureDiscovered(address, back, address.isEmpty());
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

    private void configureDiscovered(String address, Runnable back, boolean notFound) {
        boolean onboarding = !settings.contains("url");
        configure(address, onboarding, notFound);
        if (!onboarding) backAction = back;
    }

    private void configure(String suggestedAddress, boolean onboarding) {
        configure(suggestedAddress, onboarding, false);
    }

    private void configure(String suggestedAddress, boolean onboarding, boolean noServerFound) {
        if (!onboarding) backAction = this::showHome;
        else if (settings.getBoolean("local_ready", false)) backAction = this::showLocalHome;
        else backAction = this::showWelcome;
        NordicPanel form = new NordicPanel(this, R.string.connection, true);
        if (!onboarding) form.settingsLayout();
        if (noServerFound) {
            form.status().setText(R.string.home_search_no_server);
            if (onboarding) form.action(R.string.setup_server_title,view -> offerServer());
        }
        if (suggestedAddress.startsWith("http://") && !suggestedAddress.startsWith("http://127.0.0.1:")) {
            form.status().setText(R.string.ha_invalid_url);
        }
        EditText url = field(form, R.string.server_url, suggestedAddress, InputType.TYPE_TEXT_VARIATION_URI);
        EditText token = field(form, R.string.access_token, "", InputType.TYPE_TEXT_VARIATION_PASSWORD);
        CheckBox allowHttp = new CheckBox(this);
        allowHttp.setText(R.string.allow_http);
        allowHttp.setChecked(settings.getBoolean("http", false) || (suggestedAddress.startsWith("http://127.0.0.1:")
                && settings.getBoolean("local_ready", false)));
        allowHttp.setButtonTintList(android.content.res.ColorStateList.valueOf(HomeVisual.NAVY));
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
        if (isTvClient()) {
            Runnable returnTo = backAction;
            form.action(R.string.pair_phone, view -> showPhonePairing(url, allowHttp.isChecked(),
                    () -> {
                        configure(url.getText().toString(), onboarding);
                        backAction = returnTo;
                    }, onboarding));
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

    static android.graphics.Bitmap pairingQr(String url) throws com.google.zxing.WriterException {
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
        String healthKey = local ? "local_" + port : dashboardScope();
        showSavedHealth(health, RuntimeHealth.saved(settings, "client", healthKey), HomeActivity::clientHealthText);
        worker.execute(() -> {
            boolean available = local ? RuntimeHealth.setupStatus(port) == 200 : connected(connection);
            RuntimeHealth.remember(settings, "client", healthKey, available ? 200 : 0);
            runOnUiThread(() -> {
                if (!isDestroyed() && health.isAttachedToWindow()) health.setText(clientHealthText(available ? 200 : 0));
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
        if (!homeResumed || connection == null || entityGrid == null || !entityGrid.isAttachedToWindow()) return;
        if (loadingDevices) {
            refreshPending = true;
            return;
        }
        refreshHandler.removeCallbacks(refreshVisibleHome);
        lastRefreshUptime = android.os.SystemClock.uptimeMillis();
        loadingDevices = true;
        LinearLayout grid = entityGrid;
        refresh.setEnabled(false);
        int networkGeneration = dashboardNetworkGeneration;
        boolean firstSnapshot = displayedSnapshot == null;
        long now = android.os.SystemClock.elapsedRealtime();
        boolean needsName = lastHomeNameReadMs == 0 || now - lastHomeNameReadMs >= 20_000;
        if (firstSnapshot) status.setText(R.string.checking);
        var known = dashboardScope().equals(cachedDashboardScope) ? cachedDashboard : null;
        worker.execute(() -> {
            String url = settings.getString("url", "");
            var runtime = isTvClient() ? TvRuntime.read(this,url) : TvRuntime.NONE;
            if (runtime.port() != 0 || !connection.matchesAddress(url)) {
                runOnUiThread(() -> {
                    loadingDevices = false;
                    if (!isDestroyed() && assistant == connection && grid.isAttachedToWindow()
                            && url.equals(settings.getString("url", ""))) {
                        if(runtime.port()!=0) rememberLocalServer(runtime.port());
                        showHome();
                    }
                });
                return;
            }
            HomeAssistant.HomeSnapshot discovered;
            try {
                discovered = runtime.starting() ? null : connection.snapshot();
            } catch (Exception exception) {
                discovered = null;
            }
            boolean reachable = discovered != null || (!runtime.starting() && connected(connection));
            // While Home Assistant restarts, keep the cards it has not loaded yet, as unavailable.
            if (discovered != null && HomeAssistant.missesCards(discovered, known) && !connection.coreRunning()) {
                discovered = HomeAssistant.keepMissing(discovered, known);
            }
            boolean complete = connection.registryComplete();
            var hiddenIds = new java.util.HashSet<>(connection.roomRegistry().hidden());
            hiddenIds.addAll(settings.getStringSet("hidden_dashboard_tiles", java.util.Set.of()));
            HomeAssistant.HomeSnapshot updated = HomeAssistant.visibleSnapshot(discovered, known, complete, hiddenIds);
            String name = needsName && updated != null ? readHomeName(connection) : "";
            runOnUiThread(() -> {
                loadingDevices = false;
                boolean followUp = refreshPending;
                refreshPending = false;
                if (isDestroyed()) return;
                if (assistant != connection || !grid.isAttachedToWindow()) {
                    if (entityGrid != null && entityGrid != grid && entityGrid.isAttachedToWindow()) refreshDevices();
                    return;
                }
                if (networkGeneration != dashboardNetworkGeneration) {
                    devicePanel.showDashboardRefresh(false);
                    refresh.setEnabled(true);
                    if (homeResumed) {
                        refreshHandler.removeCallbacks(refreshVisibleHome);
                        refreshHandler.postDelayed(refreshVisibleHome, 500);
                    }
                    return;
                }
                if (dashboardFailed != (updated == null)) {
                    dashboardFailed = updated == null;
                    Diagnostics.record(this, updated != null ? "dashboard_restored"
                            : reachable ? "dashboard_snapshot_failed" : "dashboard_api_unreachable");
                }
                boolean roomsChanged = false;
                if (updated != null) {
                    roomsChanged = rememberRooms(connection.roomRegistry());
                    if (selectedRoom != null && selectedRoom.startsWith("ha:")
                            && syncedRooms.areas().stream().noneMatch(area -> ("ha:" + area.id()).equals(selectedRoom))) {
                        selectedRoom = null;
                    }
                    String scope = dashboardScope();
                    if (!scope.equals(cachedDashboardScope) || !updated.equals(cachedDashboard)) {
                        // Whole-home snapshot on disk, rewritten (never appended) and capped in HomeStore.
                        HomeStore.of(this).saveLater(scope, DashboardCache.encode(updated),
                                scope.equals(cachedDashboardScope) ? cachedHomeName : "");
                    }
                    cachedDashboard = updated;
                    cachedDashboardScope = scope;
                }
                if (updated == null && displayedSnapshot != null && (runtime.starting() || !reachable)) {
                    // The server is down or starting: keep every card in place, shown as unavailable.
                    var offline = HomeAssistant.allUnavailable(displayedSnapshot);
                    if (!offline.equals(displayedSnapshot)) {
                        displayedSnapshot = offline;
                        renderHome(offline);
                    }
                }
                if (updated != null && (roomsChanged || !updated.equals(displayedSnapshot))) {
                    displayedSnapshot = updated;
                    renderHome(updated);
                    if (focusFirstDevice && homeResumed && isTvClient()) {
                        View first = dashboardGuideTile();
                        if (first != null && first.requestFocus()) focusFirstDevice = false;
                    }
                }
                if (!name.isEmpty()) {
                    if (!name.contentEquals(devicePanel.heading.getText())) devicePanel.heading.setText(name);
                    boolean renamed = !name.equals(cachedHomeName);
                    cachedHomeName = name;
                    if (renamed && cachedDashboard != null && dashboardScope().equals(cachedDashboardScope)) {
                        HomeStore.of(this).saveLater(cachedDashboardScope, DashboardCache.encode(cachedDashboard), name);
                    }
                    lastHomeNameReadMs = now;
                }
                if (homeConnectionLabel != null) {
                    homeConnectionLabel.setVisibility(subscriptionReady || reachable ? View.VISIBLE : View.INVISIBLE);
                }
                if (updated != null && isTvClient()) {
                    TvExtras.weather(this,updated.weather());
                    if (isQuickHome()) refreshQuickActions();
                }
                int statusText = runtime.starting() ? R.string.tv_starting : updated == null ? (reachable ? R.string.home_snapshot_failed : R.string.home_connection_failed)
                        : isQuickHome() ? favoriteDevices(visibleDashboardDevices(updated.devices())).isEmpty()
                                && TvQuick.favorites(connection.quick,
                                        settings.getStringSet(actionKey(), java.util.Set.of())).isEmpty()
                                ? R.string.home_favorites_empty : 0
                        : visibleDashboardDevices(updated.devices()).isEmpty() && updated.sensors().isEmpty()
                                && updated.cameras().isEmpty() ? R.string.home_devices_empty : 0;
                NordicPanel.updateText(status, statusText == 0 ? "" : getText(statusText));
                if (!followUp) devicePanel.showDashboardRefresh(false);
                refresh.setEnabled(true);
                refresh.setVisibility(updated == null && !runtime.starting() ? View.VISIBLE : View.GONE);
                if (findServer != null) findServer.setVisibility(reachable ? View.GONE : View.VISIBLE);
                // Only retry rapidly while the TV panel is visible and disconnected.
                long delay = updated == null && isTvClient() ? Math.min(5_000, connectionRetryMs)
                        : updated == null ? connectionRetryMs : connection.live() ? LIVE_REFRESH_MS : 20_000;
                connectionRetryMs = updated == null ? Math.min(20_000, connectionRetryMs * 2) : 2_000;
                if (homeResumed) {
                    if (updated != null && !isQuickHome() && !guideShowing
                            && (guideRequested || !settings.getBoolean("interface_guide_seen", false))) {
                        showInterfaceGuide();
                    }
                    if (updated!=null && !guideShowing && isPhoneClient() && !isQuickHome()
                            && backAction==null && settings.getBoolean("interface_guide_seen",false))
                        checkNotifications(true);
                    refreshHandler.postDelayed(refreshVisibleHome, followUp ? 250 : complete ? delay : Math.min(delay,HomeAssistant.REGISTRY_POLL_MS));
                }
            });
        });
    }

    private TextView sceneHeading;
    private LinearLayout sceneGrid;
    private TextView automationHeading;
    private LinearLayout automationGrid;
    private String actionKey() { return "tv_actions_" + dashboardScope(); }

    private LinearLayout quickSection(NordicPanel panel, TextView heading) {
        panel.foregroundText(heading);
        heading.setVisibility(View.GONE);
        var grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setVisibility(View.GONE);
        panel.content.addView(grid);
        return grid;
    }

    private void refreshQuickActions() {
        if (sceneGrid == null || assistant == null) return;
        var chosen = settings.getStringSet(actionKey(), java.util.Set.of());
        var items = TvQuick.favorites(assistant.quick, chosen);
        showQuickSection(sceneHeading, sceneGrid, items.scenes());
        showQuickSection(automationHeading, automationGrid, items.automations());
    }

    private void showQuickSection(TextView heading, LinearLayout grid, java.util.List<TvQuick.Entry> entries) {
        int visibility = entries.isEmpty() ? View.GONE : View.VISIBLE;
        heading.setVisibility(visibility);
        grid.setVisibility(visibility);
        var byId = new java.util.HashMap<String, TvQuick.Entry>();
        var tiles = new java.util.ArrayList<HomeAssistant.Device>();
        for (var entry : entries) {
            byId.put(entry.id(), entry);
            tiles.add(new HomeAssistant.Device(entry.id(), entry.label(), "on", null, false));
        }
        devicePanel.showEntityTiles(grid, tiles, tile -> confirmQuickAction(byId.get(tile.id())),
                (anchor, tile) -> confirmQuickAction(byId.get(tile.id())), null, false);
    }

    private void confirmQuickAction(TvQuick.Entry entry) {
        if (entry == null || assistant == null) return;
        var confirm = new android.app.Dialog(this);
        var panel = new NordicPanel(this,R.string.tv_execute,true,true);
        panel.status().setText(entry.label());
        panel.action(R.string.close, c -> confirm.dismiss()).requestFocus();
        var connection = assistant;
        panel.primaryAction(R.string.tv_execute, c -> {
            confirm.dismiss();
            if (assistant != connection || !settings.getStringSet(actionKey(),java.util.Set.of()).contains(entry.id())) return;
            worker.execute(() -> {
                try { connection.executeQuick(entry); }
                catch (Exception ex) {
                    runOnUiThread(() -> android.widget.Toast.makeText(this,R.string.tv_unsupported,android.widget.Toast.LENGTH_LONG).show());
                }
            });
        });
        panel.showCompactDialog(confirm);
    }

    private void chooseQuickActions() {
        if (assistant == null) return;
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this,R.string.tv_actions,true,isQuickHome()).settingsLayout();
        String key = actionKey();
        var selected = new java.util.HashSet<>(settings.getStringSet(key,java.util.Set.of()));
        panel.status().setText(R.string.tv_safe);
        for (var entry : assistant.quick) {
            var b=panel.compactAction(panel.content,0,v -> {
                if (!selected.add(entry.id())) selected.remove(entry.id());
                updateSensorChoice((Button)v,entry.label(),selected.contains(entry.id()));
            });
            updateSensorChoice(b,entry.label(),selected.contains(entry.id()));
        }
        panel.primaryAction(R.string.save,v -> {
            dialog.dismiss();
            if (!key.equals(actionKey())) return;
            settings.edit().putStringSet(key,selected).apply();
            if (isQuickHome()) refreshQuickActions();
        });
        panel.action(R.string.close,v -> dialog.dismiss());
        panel.showCompactDialog(dialog);
    }

    private String quickSensorsKey() {
        return "quick_sensors_" + dashboardScope();
    }

    private void chooseQuickSensors() {
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this, R.string.quick_sensors, true, isQuickHome()).settingsLayout();
        var sensors = displayedSnapshot == null ? java.util.List.<HomeAssistant.Sensor>of()
                : visibleSensors(displayedSnapshot.sensors());
        String key = quickSensorsKey();
        var selected = new java.util.HashSet<>(settings.getStringSet(key, java.util.Set.of()));
        panel.status().setText(sensors.isEmpty() ? R.string.quick_sensors_empty : R.string.quick_sensors_hint);
        for (var sensor : sensors) {
            var button = panel.compactAction(panel.content, 0, v -> {
                if (!selected.add(sensor.id())) selected.remove(sensor.id());
                updateSensorChoice((Button) v, sensor.label(), selected.contains(sensor.id()));
            });
            button.setTag(sensor.id());
            updateSensorChoice(button, sensor.label(), selected.contains(sensor.id()));
        }
        if (!sensors.isEmpty() || !selected.isEmpty()) {
            panel.action(R.string.quick_sensors_clear, v -> {
                selected.clear();
                for (int i = 0; i < sensors.size(); i++) {
                    var item = panel.content.findViewWithTag(sensors.get(i).id());
                    if (item instanceof Button b) updateSensorChoice(b, sensors.get(i).label(), false);
                }
            });
            panel.primaryAction(R.string.save, v -> {
                dialog.dismiss();
                if (!key.equals(quickSensorsKey())) return;
                settings.edit().putStringSet(key, selected).apply();
                if (isQuickHome() && displayedSnapshot != null) renderHome(displayedSnapshot);
            });
        }
        panel.action(R.string.close, v -> dialog.dismiss());
        panel.showCompactDialog(dialog);
    }

    private void updateSensorChoice(Button button, String label, boolean chosen) {
        button.setText(getString(chosen ? R.string.quick_sensor_yes : R.string.quick_sensor_no, label));
    }

    private void renderSensors(java.util.List<HomeAssistant.Sensor> sensors) {
        sensorHeading.setVisibility(sensors.isEmpty() ? View.GONE : View.VISIBLE);
        if (sensorStrip == null) {
            sensorGrid.setVisibility(sensorHeading.getVisibility());
            devicePanel.showQuickHomeSensors(sensorGrid, sensors);
        } else {
            sensorStrip.setVisibility(sensorHeading.getVisibility());
            devicePanel.sensorOpener = this::showSensorHistory;
            devicePanel.showSensorReadings(sensorGrid, sensors,
                    (anchor, sensor) -> showSensorMenu(anchor, sensor, sensors),
                    (source, target) -> moveSensor(source.id(), target.id()), dashboardDragMode);
        }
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
        showUpdatesDot();
        checkUpdates(false);
        if (isQuickHome()) {
            var selected = settings.getStringSet(quickSensorsKey(), java.util.Set.of());
            renderSensors(visibleSensors(home.sensors()).stream()
                    .filter(sensor -> selected.contains(sensor.id())).collect(java.util.stream.Collectors.toList()));
            var favorites = favoriteDevices(visibleDevices);
            var active = favorites.stream().filter(device -> !device.unavailable())
                    .collect(java.util.stream.Collectors.toList());
            var unavailable = favorites.stream().filter(HomeAssistant.Device::unavailable)
                    .collect(java.util.stream.Collectors.toList());
            devicePanel.showEntityTiles(entityGrid, active, this::selectDevice,
                    (anchor, device) -> {
                        if (PowerCard.supports(device.id())) showPowerDetails(device, null);
                        else selectDevice(device);
                    }, null, false);
            deviceHeading.setVisibility(active.isEmpty() ? View.GONE : View.VISIBLE);
            entityGrid.setVisibility(deviceHeading.getVisibility());
            showUnavailableDevices(unavailable);
            refreshQuickActions();
            View replacement = focusedEntity instanceof String ? entityGrid.findViewWithTag(focusedEntity) : null;
            if (replacement == null && focusedEntity instanceof String) {
                replacement = unavailableGrid.findViewWithTag(focusedEntity);
            }
            if (replacement == null && focusedEntity instanceof String) replacement = sceneGrid.findViewWithTag(focusedEntity);
            if (replacement == null && focusedEntity instanceof String) replacement = automationGrid.findViewWithTag(focusedEntity);
            if (replacement != null) replacement.requestFocus();
            else if (focusFirstDevice) {
                // Opening the panel starts on the first favourite, not on «Abrir Hogar».
                for (View grid : java.util.List.of(sensorGrid, entityGrid, unavailableGrid, sceneGrid, automationGrid)) {
                    View first = grid.getVisibility() == View.VISIBLE ? firstFocusable(grid) : null;
                    if (first != null && first.requestFocus()) {
                        focusFirstDevice = false;
                        break;
                    }
                }
            }
            return;
        }
        java.util.Set<String> roomMembers = selectedRoom == null ? null : selectedRoom.startsWith("ha:")
                ? syncedRooms.assignments().entrySet().stream()
                        .filter(entry -> ("ha:" + entry.getValue().area()).equals(selectedRoom))
                        .map(java.util.Map.Entry::getKey).collect(java.util.stream.Collectors.toSet())
                : settings.getStringSet("dashboard_room_members_" + selectedRoom, java.util.Set.of());
        if (roomMembers != null) visibleDevices.removeIf(device -> !roomMembers.contains(device.id()));
        var roomSensors = visibleSensors(home.sensors()).stream()
                .filter(HomeAssistant.Sensor::environmental)
                .filter(sensor -> roomMembers == null || roomMembers.contains(sensor.id()))
                .collect(java.util.stream.Collectors.toList());
        var hiddenCameras = settings.getStringSet("hidden_dashboard_tiles", java.util.Set.of());
        var roomCameras = home.cameras().stream()
                .filter(camera -> !hiddenCameras.contains(camera.id()) && !syncedRooms.hidden().contains(camera.id()))
                .filter(camera -> roomMembers == null || roomMembers.contains(camera.id()))
                .collect(java.util.stream.Collectors.toList());
        emptyRoom.setVisibility(roomMembers != null && visibleDevices.isEmpty()
                && roomSensors.isEmpty() && roomCameras.isEmpty() ? View.VISIBLE : View.GONE);
        var shown = java.util.EnumSet.of(Category.ALL);
        for (Category option : Category.values()) {
            if (option == Category.ALL || !categoryEnabled(option)) continue;
            var selection = categorySelection(option);
            if (visibleDevices.stream().anyMatch(device -> inCategory(option, selection, device.id(), defaultDeviceCategory(device)))
                    || roomSensors.stream().anyMatch(sensor -> inCategory(option, selection, sensor.id(), Category.CLIMATE))
                    || roomCameras.stream().anyMatch(camera -> inCategory(option, selection, camera.id(), Category.CAMERAS))) {
                shown.add(option);
            }
        }
        var shownCustom = new java.util.LinkedHashSet<String>();
        customCategoryButtons.forEach((id, button) -> {
            var members = customCategoryMembers(id);
            if (dashboardDragMode || visibleDevices.stream().anyMatch(device -> members.contains(device.id()))
                    || roomSensors.stream().anyMatch(sensor -> members.contains(sensor.id()))
                    || roomCameras.stream().anyMatch(camera -> members.contains(camera.id()))) shownCustom.add(id);
        });
        if (customCategory != null && !shownCustom.contains(customCategory)) customCategory = null;
        if (dashboardDragMode) for (Category option : Category.values()) if (categoryEnabled(option)) shown.add(option);
        if (!shown.contains(category)) category = Category.ALL;
        boolean anyChoice = dashboardDragMode || shown.size() + shownCustom.size() > 1;
        customCategoryButtons.forEach((id, button) -> {
            boolean selected = id.equals(customCategory);
            button.setVisibility(anyChoice && shownCustom.contains(id) ? View.VISIBLE : View.GONE);
            button.setSelected(selected);
            button.setTypeface(android.graphics.Typeface.DEFAULT,
                    selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        });
        for (Category option : Category.values()) {
            Button button = categoryButtons.get(option);
            button.setVisibility(anyChoice && shown.contains(option) ? View.VISIBLE : View.GONE);
            boolean selected = category == option && customCategory == null;
            button.setSelected(selected);
            button.setTypeface(android.graphics.Typeface.DEFAULT,
                    selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
        Category activeCategory = category;
        var selection = categorySelection(activeCategory);
        var custom = customCategory == null ? null : customCategoryMembers(customCategory);
        var devices = visibleDevices.stream()
                .filter(device -> custom != null ? custom.contains(device.id())
                        : inCategory(activeCategory, selection, device.id(), defaultDeviceCategory(device)))
                .collect(java.util.stream.Collectors.toList());
        var sensors = roomSensors.stream()
                .filter(sensor -> custom != null ? custom.contains(sensor.id())
                        : inCategory(activeCategory, selection, sensor.id(), Category.CLIMATE))
                .collect(java.util.stream.Collectors.toList());
        var cameras = roomCameras.stream()
                .filter(camera -> custom != null ? custom.contains(camera.id())
                        : inCategory(activeCategory, selection, camera.id(), Category.CAMERAS))
                .collect(java.util.stream.Collectors.toList());
        var unavailable = devices.stream().filter(HomeAssistant.Device::unavailable)
                .collect(java.util.stream.Collectors.toList());
        devices.removeIf(HomeAssistant.Device::unavailable);
        var favorites = explicitFavorites(devices);
        favoriteHeading.setVisibility(favorites.isEmpty() ? View.GONE : View.VISIBLE);
        favoriteGrid.setVisibility(favoriteHeading.getVisibility());
        devicePanel.showEntityTiles(favoriteGrid, favorites, this::tapDevice,
                (anchor, device) -> holdDashboardTile(anchor, device, favorites), this::reorderDashboardTile, dashboardDragMode);
        if (!favorites.isEmpty()) {
            devices = devices.stream().filter(device -> !favorites.contains(device))
                    .collect(java.util.stream.Collectors.toList());
        }
        renderSensors(sensors);
        categoryStrip.setVisibility(anyChoice ? View.VISIBLE : View.GONE);
        deviceHeading.setVisibility(devices.isEmpty() ? View.GONE : View.VISIBLE);
        entityGrid.setVisibility(deviceHeading.getVisibility());
        var remaining = devices;
        devicePanel.showEntityTiles(entityGrid, remaining, this::tapDevice,
                (anchor, device) -> holdDashboardTile(anchor, device, remaining), this::reorderDashboardTile, dashboardDragMode);
        showUnavailableDevices(unavailable);
        cameraHeading.setVisibility(cameras.isEmpty() ? View.GONE : View.VISIBLE);
        cameraGrid.setVisibility(cameraHeading.getVisibility());
        devicePanel.showCameraTiles(cameraGrid, cameras, this::openCamera,
                (anchor, camera) -> showRenameMenu(anchor, camera.id(), camera.label()));
        HomeAssistant.Weather observation = home.weather();
        if (!(weather.getTag() instanceof java.util.Optional<?> rendered)
                || !java.util.Objects.equals(rendered.orElse(null), observation)) {
            weather.setTag(java.util.Optional.ofNullable(observation));
            updateWeather(observation);
        }
        if (isTvClient() && focusedEntity instanceof String && focus != null && !focus.isAttachedToWindow()) {
            View replacement = favoriteGrid.findViewWithTag(focusedEntity);
            if (replacement == null) replacement = entityGrid.findViewWithTag(focusedEntity);
            if (replacement == null) replacement = unavailableGrid.findViewWithTag(focusedEntity);
            if (replacement == null) replacement = sensorGrid.findViewWithTag(focusedEntity);
            if (replacement == null) replacement = cameraGrid.findViewWithTag(focusedEntity);
            if (replacement != null) replacement.requestFocus();
        }
    }

    private void showUnavailableDevices(java.util.List<HomeAssistant.Device> devices) {
        int visibility = devices.isEmpty() ? View.GONE : View.VISIBLE;
        unavailableHeading.setVisibility(visibility);
        unavailableGrid.setVisibility(visibility);
        // The kettle is read only on demand: its card opens anyway and asks it for a fresh reading.
        devicePanel.showEntityTiles(unavailableGrid, devices, device -> {
                    if (device.kettle() != null && !dashboardDragMode) selectDevice(device);
                },
                isQuickHome() ? null : (anchor, device) -> showDashboardTileMenu(anchor, device, devices),
                this::reorderDashboardTile, dashboardDragMode);
    }

    private void updateWeather(HomeAssistant.Weather observation) {
        if (observation == null) {
            weather.setText(R.string.home_weather_unavailable);
            weather.setContentDescription(null);
            weather.setCompoundDrawablesRelative(null, null, null, null);
        } else {
            var condition = WeatherBadge.condition(observation.condition());
            String temperature = getString(R.string.home_temperature, observation.temperature(), observation.unit());
            weather.setText(temperature);
            weather.setContentDescription(getString(condition.label()) + " · " + temperature);
            var icon = androidx.appcompat.content.res.AppCompatResources.getDrawable(this, condition.icon()).mutate();
            int size = Math.round(16 * getResources().getDisplayMetrics().density);
            icon.setBounds(0, 0, size, size);
            icon.setTint(android.graphics.Color.WHITE);
            weather.setCompoundDrawablePadding(Math.round(5 * getResources().getDisplayMetrics().density));
            weather.setCompoundDrawablesRelative(icon, null, null, null);
        }
    }

    private java.util.List<HomeAssistant.Device> visibleDashboardDevices(java.util.List<HomeAssistant.Device> devices) {
        var hidden = settings.getStringSet("hidden_dashboard_tiles", java.util.Set.of());
        return orderedDashboardDevices(devices).stream().filter(device -> !hidden.contains(device.id()) && !syncedRooms.hidden().contains(device.id()))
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

    private boolean doorTile(HomeAssistant.Device device) {
        return isPhoneClient() && !isQuickHome() && (HomeAssistant.isLock(device.id()) ||
                device.ring()!=null && device.ring().camera().isEmpty());
    }

    private void tapDevice(HomeAssistant.Device device) {
        if (!doorTile(device) || dashboardDragMode || Build.VERSION.SDK_INT < 30) { selectDevice(device); return; }
        var connection = assistant;
        String scope = dashboardScope();
        var grid = entityGrid;
        if (connection == null || !sameOpening(connection,scope) || grid == null || !grid.isAttachedToWindow()
                || lockCommandRunning || doorAuthentication != null) return;
        var savedAction = CardQuickAction.read(settings,scope,device);
        boolean lock = HomeAssistant.isLock(device.id());
        var cached = connection.cachedDevice(device.id());
        if (lock && cached == null) { selectDevice(device); return; }
        if (lock && device.unavailable()) { quickFeedback(R.string.lock_offline); return; }
        boolean canOpen = lock && HomeAssistant.hasOpenFeature(cached.optJSONObject("attributes"));
        // Resolve the command before showing its label. Never change or retry it after authentication.
        var action = savedAction.supported(canOpen);
        if (action == CardQuickAction.MENU || !CardQuickAction.choices(device,canOpen).contains(action)) {
            selectDevice(device);
            return;
        }
        int title = action == CardQuickAction.RING_OPEN ? R.string.ring_door : action.label;
        doorCheck.slide(this,device.id(),title,device.label(),() -> {
            if (!sameOpening(connection,scope) || lockCommandRunning || grid != entityGrid || !grid.isAttachedToWindow()) return;
            verifyDoor(device,title,() -> {
                if (!sameOpening(connection,scope) || lockCommandRunning || grid != entityGrid || !grid.isAttachedToWindow()) return;
                switch (action) {
                    case RING_OPEN -> quickRing(connection,device);
                    case OPEN -> changeLock(device,LockAction.OPEN);
                    case UNLOCK_AND_OPEN -> changeLock(device,LockAction.UNLOCK_AND_OPEN);
                    case UNLOCK -> changeLock(device,LockAction.UNLOCK);
                    case LOCK -> changeLock(device,LockAction.LOCK);
                    default -> { }
                }
            });
        });
    }

    private void holdDashboardTile(View anchor, HomeAssistant.Device device, java.util.List<HomeAssistant.Device> group) {
        // Holding the intercom shows its tile options; it must not start a call ("Conectando").
        // Holding the intercom opens its own options card once; it never starts a call ("Conectando").
        if (device.ring() != null) { showIntercomOptions(device); return; }
        if (doorTile(device)) { selectDevice(device); return; }
        if (supportsCardQuickActions(device)) {
            var action = CardQuickAction.read(settings,dashboardScope(),device);
            if (action != CardQuickAction.MENU && CardQuickAction.choices(device, true).contains(action)) {
                if (action == CardQuickAction.CLEAN) quickClean(device);
                else quickDoor(device, action);
                return;
            }
        }
        if (PowerCard.supports(device.id())) {
            showPowerDetails(device, () -> showDashboardTileMenu(anchor, device, group));
        } else {
            showDashboardTileMenu(anchor, device, group);
        }
    }

    private void showPowerDetails(HomeAssistant.Device device, Runnable manage) {
        var connection = assistant;
        if (connection == null) return;
        Runnable automate = isQuickHome() ? null : () -> automationEditor().createForDevice(device);
        var grid = entityGrid;
        new PowerCard(this, connection, device, worker,
                () -> assistant == connection && grid != null && grid.isAttachedToWindow(), isQuickHome(),
                automate, manage).show();
    }

    private static boolean quickPower(HomeAssistant.Device device) {
        return device.id().startsWith("light.") || device.outlet();
    }

    private void toggleDashboardPower(HomeAssistant.Device device) {
        var connection = assistant;
        if (connection == null || !powerCommands.add(device.id())) return;
        worker.execute(() -> {
            String state = null;
            try {
                state = connection.toggle(device.id());
            } catch (Exception ignored) {
                Diagnostics.record(this, "device_command_unconfirmed");
            }
            String reported = state;
            runOnUiThread(() -> {
                powerCommands.remove(device.id());
                if (isDestroyed() || assistant != connection) return;
                if (reported == null) {
                    android.widget.Toast.makeText(this, R.string.power_error, android.widget.Toast.LENGTH_SHORT).show();
                } else if (displayedSnapshot != null && entityGrid.isAttachedToWindow()) {
                    var previous = displayedSnapshot;
                    var changed = previous.devices().stream().map(current -> current.id().equals(device.id())
                            ? new HomeAssistant.Device(current.id(), current.label(), reported,
                                    current.kettle(), current.outlet(), current.deviceClass(), current.ring())
                            : current).collect(java.util.stream.Collectors.toList());
                    // Preserve the grid and update only the confirmed entity.
                    displayedSnapshot = new HomeAssistant.HomeSnapshot(changed, previous.sensors(),
                            previous.cameras(), previous.weather());
                    renderHome(displayedSnapshot);
                }
                if (homeResumed && entityGrid.isAttachedToWindow()) {
                    refreshHandler.removeCallbacks(refreshVisibleHome);
                    refreshHandler.postDelayed(refreshVisibleHome, 750);
                }
            });
        });
    }

    private void showDashboardTileMenu(View anchor, HomeAssistant.Device device,
                                       java.util.List<HomeAssistant.Device> group) {
        var menu = new android.widget.PopupMenu(new android.view.ContextThemeWrapper(this, R.style.HomePopup), anchor);
        boolean favorite = settings.getStringSet("favorite_devices", java.util.Set.of()).contains(device.id());
        menu.getMenu().add(0, 6, 0, R.string.home_device_rename);
        if (supportsCardQuickActions(device) && device.ring() == null) menu.getMenu().add(0, 7, 0, R.string.card_quick_action);
        menu.getMenu().add(0, 1, 1, favorite ? R.string.home_tile_unfavorite : R.string.home_tile_favorite);
        menu.getMenu().add(0, 2, 1, R.string.home_tile_hide);
        int index = group.indexOf(device);
        if (isTvClient()) {
            if (index > 0) menu.getMenu().add(0, 3, 2, R.string.home_tile_earlier);
            if (index >= 0 && index < group.size() - 1) menu.getMenu().add(0, 4, 3, R.string.home_tile_later);
        } else if (!isPhoneClient() && !dashboardDragMode && group.size() > 1) {
            menu.getMenu().add(0, 5, 2, R.string.home_tile_drag);
        }
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1 -> toggleFavorite(device);
                case 6 -> showDashboardRename(device.id(), device.label());
                case 7 -> showCardQuickSettings(device, R.string.card_quick_action);
                case 2 -> updateDashboardVisibility(device.id(), true, this::refreshDashboardVisibility);
                case 3 -> reorderDashboardTile(device, group.get(index - 1));
                case 4 -> reorderDashboardTile(device, group.get(index + 1));
                case 5 -> startDashboardDrag();
                default -> { return false; }
            }
            return true;
        });
        menu.show();
    }

    private void showRenameMenu(View anchor, String id, String label) {
        var menu = new android.widget.PopupMenu(new android.view.ContextThemeWrapper(this, R.style.HomePopup), anchor);
        menu.getMenu().add(R.string.home_device_rename);
        menu.setOnMenuItemClickListener(item -> {
            showDashboardRename(id, label);
            return true;
        });
        menu.show();
    }

    private void startDashboardDrag() {
        dashboardDragMode = true;
        showHome();
    }

    private void finishDashboardDrag() {
        dashboardDragMode = false;
        showHome();
    }

    private java.util.List<HomeAssistant.Sensor> orderedSensors(java.util.List<HomeAssistant.Sensor> sensors) {
        var order = java.util.Arrays.asList(settings.getString("dashboard_sensor_order", "").split("\n"));
        var positions = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < order.size(); i++) positions.putIfAbsent(order.get(i), i);
        var sorted = new ArrayList<>(sensors);
        sorted.sort(java.util.Comparator.comparingInt(sensor -> positions.getOrDefault(sensor.id(), Integer.MAX_VALUE)));
        return sorted;
    }

    private java.util.List<HomeAssistant.Sensor> visibleSensors(java.util.List<HomeAssistant.Sensor> sensors) {
        var hidden = settings.getStringSet("hidden_dashboard_tiles", java.util.Set.of());
        return orderedSensors(sensors).stream().filter(sensor -> !hidden.contains(sensor.id()) && !syncedRooms.hidden().contains(sensor.id()))
                .collect(java.util.stream.Collectors.toList());
    }

    private void showSensorMenu(View anchor, HomeAssistant.Sensor sensor, java.util.List<HomeAssistant.Sensor> group) {
        var menu = new android.widget.PopupMenu(new android.view.ContextThemeWrapper(this, R.style.HomePopup), anchor);
        menu.getMenu().add(0, 1, 0, R.string.home_device_rename);
        menu.getMenu().add(0, 2, 1, R.string.home_tile_hide);
        int index = group.indexOf(sensor);
        if (isTvClient()) {
            if (index > 0) menu.getMenu().add(0, 3, 2, R.string.home_tile_earlier);
            if (index >= 0 && index < group.size() - 1) menu.getMenu().add(0, 4, 3, R.string.home_tile_later);
        } else if (!isPhoneClient() && !dashboardDragMode && group.size() > 1) {
            menu.getMenu().add(0, 5, 2, R.string.home_tile_drag);
        }
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1 -> showDashboardRename(sensor.id(), sensor.label());
                case 2 -> updateDashboardVisibility(sensor.id(), true, this::refreshDashboardVisibility);
                case 3 -> moveSensor(sensor.id(), group.get(index - 1).id());
                case 4 -> moveSensor(sensor.id(), group.get(index + 1).id());
                case 5 -> startDashboardDrag();
                default -> { return false; }
            }
            return true;
        });
        menu.show();
    }

    private void moveSensor(String id, String target) {
        if (displayedSnapshot == null || id.equals(target)) return;
        var order = orderedSensors(displayedSnapshot.sensors()).stream().map(HomeAssistant.Sensor::id)
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        int destination = order.indexOf(target);
        if (destination < 0 || !order.remove(id)) return;
        order.add(destination, id);
        settings.edit().putString("dashboard_sensor_order", String.join("\n", order)).apply();
        renderHome(displayedSnapshot);
    }

    private void showDashboardRename(String id, String label) {
        HomeAssistant connection = assistant;
        if (connection == null) return;
        backAction = this::showHome;
        var panel = new NordicPanel(this, R.string.home_device_rename, true);
        var name = field(panel, R.string.home_device_rename, label, InputType.TYPE_CLASS_TEXT);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(128)});
        var message = panel.status();
        message.setText(R.string.checking);
        var save = panel.action(R.string.save, null);
        var back = panel.action(R.string.setup_guide_back, view -> showHome());
        save.setEnabled(false);
        name.setEnabled(false);
        panel.show();
        back.requestFocus();
        worker.execute(() -> {
            HomeAssistant.RenameTarget target;
            try {
                target = connection.renameTarget(id, label);
            } catch (java.io.IOException | org.json.JSONException error) {
                runOnUiThread(() -> {
                    if (message.isAttachedToWindow()) message.setText(R.string.device_update_failed);
                });
                return;
            }
            runOnUiThread(() -> {
                if (isDestroyed() || !message.isAttachedToWindow() || assistant != connection) return;
                name.setText(target.name());
                message.setText(R.string.home_device_rename_hint);
                name.setEnabled(true);
                save.setEnabled(true);
                save.setOnClickListener(view -> {
                    String value = name.getText().toString().trim();
                    if (value.isEmpty()) {
                        name.setError(getString(R.string.home_name_required));
                        name.requestFocus();
                        return;
                    }
                    name.setEnabled(false);
                    save.setEnabled(false);
                    message.setText(R.string.checking);
                    worker.execute(() -> {
                        boolean saved;
                        try {
                            connection.rename(target, value);
                            saved = true;
                        } catch (java.io.IOException | org.json.JSONException error) {
                            saved = false;
                        }
                        boolean success = saved;
                        runOnUiThread(() -> {
                            if (isDestroyed() || !message.isAttachedToWindow() || assistant != connection) return;
                            if (success) showHome();
                            else {
                                message.setText(R.string.device_update_failed);
                                name.setEnabled(true);
                                save.setEnabled(true);
                            }
                        });
                    });
                });
                name.requestFocus();
            });
        });
    }

    private final java.util.Set<String> visibilityUpdates = new java.util.HashSet<>();

    private void updateDashboardVisibility(String id, boolean hidden, Runnable done) {
        var connection = assistant;
        if (connection == null || !visibilityUpdates.add(id)) return;
        worker.execute(() -> {
            boolean saved = false;
            try {
                connection.setEntityHidden(id, hidden);
                saved = true;
            } catch (java.io.IOException | org.json.JSONException ignored) { }
            boolean success = saved;
            runOnUiThread(() -> {
                visibilityUpdates.remove(id);
                if (isDestroyed() || assistant != connection) return;
                if (!success) {
                    quickFeedback(R.string.home_visibility_error);
                    return;
                }
                if (!hidden) restoreLegacyTile(id);
                rememberRooms(connection.roomRegistry());
                done.run();
            });
        });
    }

    private void refreshDashboardVisibility() {
        if (entityGrid == null || !entityGrid.isAttachedToWindow()) return;
        if (displayedSnapshot != null) renderHome(displayedSnapshot);
        refreshDevices();
    }

    private void restoreLegacyTile(String id) {
        var hidden = new java.util.HashSet<>(settings.getStringSet("hidden_dashboard_tiles", java.util.Set.of()));
        if (hidden.remove(id)) settings.edit().putStringSet("hidden_dashboard_tiles", hidden).apply();
    }

    private void showHiddenTiles(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.home_hidden_tiles, true).settingsLayout();
        var message = panel.status();
        var rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(rows);
        var hidden = settings.getStringSet("hidden_dashboard_tiles", java.util.Set.of());
        var local = new java.util.LinkedHashMap<String, String>();
        if (displayedSnapshot != null) {
            displayedSnapshot.devices().forEach(device -> local.put(device.id(), device.label()));
            displayedSnapshot.sensors().forEach(sensor -> local.put(sensor.id(), sensor.label()));
        }
        local.keySet().retainAll(hidden);
        var connection = assistant;
        panel.navigationAction(R.string.setup_guide_back, view -> back.run());
        message.setText(connection == null ? R.string.home_connection_failed : R.string.checking);
        panel.show();
        if (connection == null) {
            showHiddenTileRows(panel, rows, local, java.util.List.of(), back);
            return;
        }
        worker.execute(() -> {
            java.util.List<HomeAssistant.HiddenTile> remote = null;
            try {
                remote = connection.hiddenDashboardTiles();
            } catch (java.io.IOException | org.json.JSONException ignored) { }
            var result = remote;
            runOnUiThread(() -> {
                if (isDestroyed() || assistant != connection || !rows.isAttachedToWindow()) return;
                boolean populated = result != null && (!result.isEmpty() || !local.isEmpty());
                message.setVisibility(populated ? View.GONE : View.VISIBLE);
                if (!populated) message.setText(result == null ? R.string.home_visibility_error : R.string.home_hidden_tiles_empty);
                showHiddenTileRows(panel, rows, local, result == null ? java.util.List.of() : result, back);
            });
        });
    }

    private void showHiddenTileRows(NordicPanel panel, LinearLayout rows, java.util.Map<String, String> local,
                                    java.util.List<HomeAssistant.HiddenTile> remote, Runnable back) {
        for (var tile : remote) {
            local.remove(tile.id());
            panel.categoryRow(rows, getString(R.string.home_tile_restore_named, tile.label()), view ->
                    updateDashboardVisibility(tile.id(), false, () -> {
                        if (rows.isAttachedToWindow()) showHiddenTiles(back);
                        else refreshDashboardVisibility();
                    }));
        }
        local.forEach((id, label) -> panel.categoryRow(rows, getString(R.string.home_tile_restore_named, label), view -> {
            restoreLegacyTile(id);
            showHiddenTiles(back);
        }));
    }

    private void reorderDashboardTile(HomeAssistant.Device source, HomeAssistant.Device target) {
        if (displayedSnapshot == null || source.id().equals(target.id())) return;
        var favorites = settings.getStringSet("favorite_devices", java.util.Set.of());
        if (favorites.contains(source.id()) != favorites.contains(target.id())) return;
        var order = orderedDashboardDevices(displayedSnapshot.devices()).stream()
                .map(HomeAssistant.Device::id).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        int destination = order.indexOf(target.id());
        if (destination < 0 || !order.remove(source.id())) return;
        order.add(destination, source.id());
        settings.edit().putString("dashboard_tile_order", String.join("\n", order)).apply();
        QuickTargets.refresh(this);
        renderHome(displayedSnapshot);
    }

    private java.util.List<HomeAssistant.Device> favoriteDevices(java.util.List<HomeAssistant.Device> devices) {
        return explicitFavorites(devices).stream().limit(4).collect(java.util.stream.Collectors.toList());
    }

    private java.util.List<HomeAssistant.Device> explicitFavorites(java.util.List<HomeAssistant.Device> devices) {
        var saved = settings.getStringSet("favorite_devices", java.util.Set.of());
        return devices.stream().filter(device -> saved.contains(device.id()))
                .collect(java.util.stream.Collectors.toList());
    }

    private void toggleFavorite(HomeAssistant.Device device) {
        var favorites = new java.util.HashSet<String>();
        var saved = settings.getStringSet("favorite_devices", null);
        if (saved != null) favorites.addAll(saved);
        int message;
        if (favorites.remove(device.id())) {
            message = R.string.home_favorite_removed;
        } else {
            favorites.add(device.id());
            message = R.string.home_favorite_added;
        }
        settings.edit().putStringSet("favorite_devices", favorites).apply();
        QuickTargets.refresh(this);
        if (displayedSnapshot != null && entityGrid.isAttachedToWindow()) renderHome(displayedSnapshot);
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show();
    }

    private String lastOpenedDevice;
    private long lastOpenedAt;

    private void showIntercomOptions(HomeAssistant.Device device) {
        long now = android.os.SystemClock.uptimeMillis();
        if (device.id().equals(lastOpenedDevice) && now - lastOpenedAt < 1_200) return;
        lastOpenedDevice = device.id();
        lastOpenedAt = now;
        new RingPanel(this, device).show(this::openCamera,
                supportsCardQuickActions(device) ? () -> showCardQuickSettings(device, R.string.card_quick_action) : null);
    }

    /** Opens Hogar's own intercom call screen (listen, talk, open door). */
    void openIntercomCall(HomeAssistant.Device device) {
        CardReturn.launchIntercom(this,new Intent(this,RingCallActivity.class).putExtra("source",device.id())
                .putExtra("label",device.label()).putExtra("battery",device.ring().battery())
                .putExtra("scope",dashboardScope()));
    }

    private void selectDevice(HomeAssistant.Device device) {
        // A held press can reach here more than once (hold, key repeat, release): open one card only.
        long now = android.os.SystemClock.uptimeMillis();
        if (device.id().equals(lastOpenedDevice) && now - lastOpenedAt < 1_200) return;
        lastOpenedDevice = device.id();
        lastOpenedAt = now;
        if (device.ring() != null) {
            if (isPhoneClient() && device.ring().camera().isEmpty()) {
                openIntercomCall(device);
                return;
            }
            new RingPanel(this, device).show(this::openCamera,
                    supportsCardQuickActions(device) ? () -> showCardQuickSettings(device, R.string.card_quick_action) : null);
            return;
        }
        if (device.smoke()) {
            showInformation(device.label(), getText(smokeState(device.state())),device.id());
            return;
        }
        if (RobotVacuum.supports(device.id())) {
            var connection = assistant;
            if (connection != null) {
                new RobotPanel(this, connection, device, deviceControls, () -> assistant == connection,
                        this::refreshDevices).show(supportsCardQuickActions(device)
                                ? () -> showCardQuickSettings(device, R.string.card_quick_action) : null);
            }
            return;
        }
        if (device.kettle() != null) {
            var connection = assistant;
            if (connection != null) {
                new KettlePanel(this, connection, device, deviceControls, () -> assistant == connection, isQuickHome()).show();
            }
            return;
        }
        if (PowerCard.supports(device.id())) {
            if (quickPower(device)) toggleDashboardPower(device);
            else showPowerDetails(device, null);
            return;
        }
        if (HomeAssistant.isAlarm(device.id())) {
            var connection = assistant;
            if (connection != null) {
                new AlarmPanel(this, connection, device, deviceControls, () -> assistant == connection, isQuickHome(),
                        () -> {
                            if (assistant == connection && entityGrid != null && entityGrid.isAttachedToWindow()) refreshDevices();
                        },
                        isQuickHome() ? null : () -> new AlarmSettings(this, connection, worker, this::showHome).show()).show();
            }
            return;
        }
        if (!HomeAssistant.isLock(device.id())) {
            var current = assistant;
            if (current != null) ApplianceCard.show(this,current,device,deviceControls,isQuickHome(),() -> {
                if (assistant == current && entityGrid != null && entityGrid.isAttachedToWindow()) refreshDevices();
            });
            return;
        }
        HomeAssistant connection = assistant;
        View grid = entityGrid;
        if (connection == null || loadingLockDetails || lockCommandRunning
                || (pendingLock != null && pendingLock.connection() == connection)) return;
        loadingLockDetails = true;
        worker.execute(() -> {
            HomeAssistant.LockCard details;
            try {
                details = connection.lockCard(device.id());
            } catch (java.io.IOException | org.json.JSONException exception) {
                details = new HomeAssistant.LockCard(new HomeAssistant.LockDetails("", false), "");
            }
            HomeAssistant.LockCard latest = details;
            runOnUiThread(() -> {
                loadingLockDetails = false;
                if (isDestroyed() || assistant != connection || entityGrid != grid || !grid.isAttachedToWindow()) return;
                showLockAction(device, latest.details(), latest.battery());
            });
        });
    }

    private void showLockAction(HomeAssistant.Device device, HomeAssistant.LockDetails details, String battery) {
        String state = details.state();
        LockAction action = switch (state) {
            case "locked" -> LockAction.UNLOCK;
            case "unlocked", "open" -> LockAction.LOCK;
            default -> null;
        };
        if (action == null) {
            android.widget.Toast.makeText(this,
                    getString(R.string.device_readonly, device.label(), getString(deviceState(state))),
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        status.setText("");
        var dialog = new CardReturn(this,device.id());
        var panel = new NordicPanel(this, R.string.home_device_lock, true, isQuickHome());
        panel.heading.setText(device.label());
        panel.showLockStatus(state);
        panel.showDeviceBattery(battery);
        panel.compactAction(panel.content, action.label, view -> {
            dialog.dismiss();
            requestLockChange(device, action);
        });
        if (details.canOpen() && !"open".equals(state)) {
            panel.compactAction(panel.content, R.string.home_open_door, view -> {
                dialog.dismiss();
                requestLockChange(device, LockAction.OPEN);
            });
            if ("locked".equals(state)) panel.compactAction(panel.content, R.string.home_unlock_and_open, view -> {
                dialog.dismiss();
                requestLockChange(device, LockAction.UNLOCK_AND_OPEN);
            });
        }
        if (supportsCardQuickActions(device)) {
            panel.compactAction(panel.content, R.string.card_quick_action, view -> {
                dialog.dismiss();
                showCardQuickSettings(device, R.string.card_quick_action);
            });
        }
        var secondary = new LinearLayout(this);
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = Math.round(8 * getResources().getDisplayMetrics().density);
        panel.content.addView(secondary, placement);
        var history = panel.compactAction(secondary, R.string.device_history, view -> {
            dialog.dismiss();
            showLockHistory(device);
        });
        var safeFocus = isPhoneClient() ? history
                : panel.compactAction(secondary, R.string.setup_guide_back, view -> dialog.dismiss());
        if (!isPhoneClient()) safeFocus.setFocusableInTouchMode(true);
        panel.showCompactDialog(dialog);
        if (!isPhoneClient()) safeFocus.requestFocus();
    }

    private boolean supportsCardQuickActions(HomeAssistant.Device device) {
        return isPhoneClient() && !isQuickHome()
                && CardQuickAction.choices(device, true).size() > 1;
    }

    private String cardActionKey(HomeAssistant.Device device) {
        return CardQuickAction.key(dashboardScope(),device.id());
    }

    private void showCardQuickSettings(HomeAssistant.Device device, int title) {
        var connection = assistant;
        if (connection == null || !supportsCardQuickActions(device)) return;
        String scope = dashboardScope();
        String key = cardActionKey(device);
        Runnable back = this::showHome;
        backAction = back;
        var panel = new NordicPanel(this, title, true);
        panel.status().setText(doorTile(device) ? R.string.door_gestures : R.string.card_quick_description);
        var selected = CardQuickAction.read(settings,scope,device);
        var choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        panel.content.addView(choices);
        java.util.function.Consumer<Boolean> choicesFor = canOpen -> {
            for (var option : CardQuickAction.choices(device, canOpen)) {
                var button = panel.compactAction(choices, doorTile(device) && option == CardQuickAction.MENU ? R.string.ring_details : option.label, view -> {
                    if (assistant != connection || !scope.equals(dashboardScope())) return;
                    settings.edit().putString(key, option.name()).apply();
                    back.run();
                });
                button.setSelected(option == selected.supported(canOpen));
            }
            if (canOpen && DoorProximity.supported(this)) {
                panel.compactAction(choices, R.string.door_proximity_title, view ->
                        proximitySetup.show(device, scope, () -> showCardQuickSettings(device, title)));
            }
        };
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        if (!HomeAssistant.isLock(device.id())) {
            choicesFor.accept(false);
            return;
        }
        worker.execute(() -> {
            boolean canOpen = false;
            try {
                canOpen = connection.lockDetails(device.id()).canOpen();
            } catch (java.io.IOException | org.json.JSONException ignored) {
                // A failed lookup leaves ordinary lock and unlock available.
            }
            boolean supportsOpen = canOpen;
            runOnUiThread(() -> {
                if (!isDestroyed() && assistant == connection && choices.isAttachedToWindow()) {
                    choicesFor.accept(supportsOpen);
                }
            });
        });
    }

    boolean strongDoorBiometricAvailable() {
        if (android.os.Build.VERSION.SDK_INT < 30) return false;
        var manager = getSystemService(android.hardware.biometrics.BiometricManager.class);
        return manager != null && manager.canAuthenticate(
                android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG)
                == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS;
    }

    @androidx.annotation.RequiresApi(30)
    private void verifyDoor(HomeAssistant.Device device, int title, Runnable accepted) {
        if (doorAuthentication != null || !homeResumed) return;
        if (!strongDoorBiometricAvailable()) {
            android.widget.Toast.makeText(this, R.string.door_biometric_needed, android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        var cancel = new android.os.CancellationSignal();
        doorAuthentication = cancel;
        DoorPrompt.show(this,title,device.label(),cancel,ok -> {
            if (doorAuthentication != cancel) return;
            doorAuthentication = null;
            if (ok && !isDestroyed() && homeResumed) accepted.run();
        });
    }



    private void quickDoor(HomeAssistant.Device device, CardQuickAction action) {
        switch (action) {
            case LOCK -> requestLockChange(device, LockAction.LOCK);
            case UNLOCK -> requestLockChange(device, LockAction.UNLOCK);
            case OPEN -> requestLockChange(device, LockAction.OPEN);
            case UNLOCK_AND_OPEN -> requestLockChange(device, LockAction.UNLOCK_AND_OPEN);
            case RING_OPEN -> {
                var connection = assistant;
                if (connection != null && !lockCommandRunning && Build.VERSION.SDK_INT >= 30) {
                    var scope = dashboardScope();
                    authorizeSensitiveAction(connection,device,R.string.ring_door,R.string.door_confirm_open,() -> {
                        if (assistant == connection && scope.equals(dashboardScope())) quickRing(connection, device);
                    });
                }
            }
            default -> { }
        }
    }

    private void quickRing(HomeAssistant connection, HomeAssistant.Device device) {
        if (device.ring() == null || device.ring().openButton().isBlank() || lockCommandRunning) return;
        lockCommandRunning = true;
        worker.execute(() -> {
            boolean success = false;
            try {
                if (assistant == connection) {
                    connection.openRingDoor(device.id(), device.ring().openButton());
                    success = true;
                }
            } catch (java.io.IOException | org.json.JSONException ignored) {
                // Keep service and account details out of the visible feedback.
            }
            boolean sent = success;
            runOnUiThread(() -> {
                lockCommandRunning = false;
                if (!isDestroyed() && assistant == connection) {
                    quickFeedback(sent ? R.string.card_quick_sent : R.string.home_lock_command_failed);
                }
            });
        });
    }

    private void quickClean(HomeAssistant.Device device) {
        var connection = assistant;
        if (connection == null || quickRobotRunning) return;
        quickRobotRunning = true;
        deviceControls.execute(() -> {
            boolean success = false;
            try {
                if (assistant == connection) {
                    connection.cleanRobot(device.id(), new RobotVacuum.Cleaning(RobotVacuum.Scope.ALL, "", List.of(), 1));
                    success = true;
                }
            } catch (java.io.IOException | org.json.JSONException ignored) {
                // The normal card can display the robot's current status.
            }
            boolean sent = success;
            runOnUiThread(() -> {
                quickRobotRunning = false;
                if (!isDestroyed() && assistant == connection) {
                    quickFeedback(sent ? R.string.card_quick_sent : R.string.robot_command_error);
                    refreshDevices();
                }
            });
        });
    }

    private void quickFeedback(int message) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
    }

    void showDoorMotionPermission(Runnable complete) {
        proximitySetup.showMotionPermission(complete);
    }

    void configureAutomationProximity(String id, String label, View source, Runnable back) {
        var connection = assistant;
        if (connection == null || !isPhoneClient() || !DoorProximity.supported(this)
                || !HomeAssistant.isLock(id)) return;
        String scope = dashboardScope();
        worker.execute(() -> {
            boolean canOpen = false;
            try {
                canOpen = connection.lockDetails(id).canOpen();
            } catch (java.io.IOException | org.json.JSONException ignored) { }
            boolean supported = canOpen;
            runOnUiThread(() -> {
                if (isDestroyed() || assistant != connection || !source.isAttachedToWindow()) return;
                if (supported) proximitySetup.show(new HomeAssistant.Device(id, label, "", null, false), scope, back);
                else quickFeedback(R.string.door_proximity_unavailable);
            });
        });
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

    private java.util.function.Consumer<Boolean> notificationPermissionResult;
    private final androidx.activity.result.ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                    granted -> {
                        var result = notificationPermissionResult;
                        notificationPermissionResult = null;
                        if (result != null) result.accept(granted);
                    });

    private long nextPushCheck;
    private void checkNotifications(boolean automatic) {
        String scope=HomeConnection.scope(settings);
        if (automatic && (settings.getBoolean("push_asked_"+scope,false)
                || android.os.SystemClock.elapsedRealtime()<nextPushCheck)) return;
        nextPushCheck=android.os.SystemClock.elapsedRealtime()+900_000;
        var current=assistant;
        worker.execute(() -> {
            org.json.JSONObject result=null;
            try { if (current!=null) result=current.pushConfig(); }
            catch (Exception unavailable) { /* Ordinary Home Assistant installations do not expose this endpoint. */ }
            var info=result;
            runOnUiThread(() -> {
                if (!homeResumed || isFinishing() || isDestroyed() || !scope.equals(HomeConnection.scope(settings))) return;
                boolean secure=current!=null && settings.getString("url","").startsWith("https://");
                boolean available=info!=null && info.optBoolean("online");
                var firebase=info==null ? null : info.optJSONObject("firebase");
                boolean configured=firebase!=null && firebase.has("app");
                if (automatic && ((!secure && !available && !configured) || guideShowing || backAction!=null
                        || !hasWindowFocus())) return;
                settings.edit().putBoolean("push_asked_"+scope,true).apply();
                var dialog=new android.app.Dialog(this);
                var panel=new NordicPanel(this,R.string.push_title,true).settingsLayout();
                String mode=HomePush.mode(settings);
                int active=DeliveryPolicy.socketMode(mode) ? (HomePush.connected() ? R.string.push_live : R.string.push_connecting)
                        : "fcm".equals(mode) ? R.string.push_fcm_enabled : R.string.push_inactive;
                panel.status().setText(active);
                if ("fcm".equals(mode) && !RingWatch.selected(settings).isEmpty() && !RingDelivery.active(settings)) {
                    panel.status().setText(R.string.push_ring_unverified);
                }
                if (!RingWatch.selected(settings).isEmpty()) {
                    int warning=RingWatch.soundWarning(this);
                    if (warning!=0) panel.status().setText(warning);
                    panel.setting(R.string.push_ring_sound,v -> {
                        try { startActivity(RingWatch.soundSettings(this)); }
                        catch (ActivityNotFoundException unavailable) { openAppPermissions(); }
                    });
                }
                // Firebase keeps no connection open (no persistent notification), so it is the
                // recommended route whenever Casa Server offers it.
                String recommended=configured ? "fcm" : MobileChannel.MODE;
                panel.status().setText("fcm".equals(mode) ? R.string.push_help_fcm
                        : secure ? R.string.push_help : R.string.push_offline);
                pushOption(panel,MobileChannel.MODE,R.string.push_native,mode,recommended,v -> {
                    dialog.dismiss();
                    choosePush(scope,MobileChannel.MODE,"");
                }).setEnabled(secure);
                if (MobileChannel.MODE.equals(mode)) panel.status().setText(getString(
                        R.string.push_registered,MobileChannel.name(FirebaseAlerts.device(settings))));
                if (available || "ntfy".equals(mode)) pushOption(panel,"ntfy",R.string.push_ntfy,mode,recommended,v -> {
                    dialog.dismiss();
                    choosePush(scope,"ntfy","");
                }).setEnabled(available);
                pushOption(panel,"fcm",R.string.push_fcm,mode,recommended,v -> {
                    dialog.dismiss();
                    choosePush(scope,"fcm",String.valueOf(firebase));
                }).setEnabled(configured);
                if (!configured) panel.status().setText(R.string.push_fcm_help);
                if (!automatic && info!=null && !MobileChannel.MODE.equals(mode)) panel.status().setText(getString(R.string.push_user,info.optString("user_id")));
                if (DeliveryPolicy.socketMode(mode)) panel.setting(R.string.push_channel,v -> {
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName())
                            .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,HomePush.WATCH));
                    } catch (ActivityNotFoundException ignored) { }
                });
                if (!"off".equals(mode)) panel.setting(R.string.push_off,v -> { dialog.dismiss(); choosePush(scope,"off",""); });
                panel.setting(R.string.close,v -> dialog.dismiss());
                panel.showCompactDialog(dialog);
            });
        });
    }

    /** One delivery route: the active one is highlighted and ticked, otherwise the recommended one. */
    private Button pushOption(NordicPanel panel,String option,int name,String mode,String recommended,
                              View.OnClickListener listener) {
        boolean current=option.equals(mode);
        boolean highlighted=current || "off".equals(mode) && option.equals(recommended);
        var button=highlighted ? panel.primaryAction(name,listener) : panel.action(name,listener);
        String label=getString(name);
        if (current) label=getString(R.string.push_option_active,label);
        else if (option.equals(recommended)) label=getString(R.string.push_option_recommended,label);
        button.setText(label);
        return panel.compactSetting(button);
    }

    private void choosePush(String scope,String mode,String options) {
        java.util.function.Consumer<Boolean> apply=granted -> {
            if (!"off".equals(mode) && (!granted ||
                    !getSystemService(android.app.NotificationManager.class).areNotificationsEnabled())) {
                android.widget.Toast.makeText(this,R.string.ventilation_notifications_needed,android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            worker.execute(() -> {
                try {
                    FirebaseAlerts.select(this,scope,mode,options);
                    runOnUiThread(() -> {
                        if (!"fcm".equals(mode) || RingWatch.selected(settings).isEmpty()) RingDelivery.changed(this);
                        RingWatch.recover(this);
                        if (DeliveryPolicy.socketMode(mode)) HomePush.recover(this);
                        else stopService(new Intent(this,HomePush.class));
                        android.widget.Toast.makeText(this,R.string.push_saved,android.widget.Toast.LENGTH_SHORT).show();
                    });
                } catch (Exception error) {
                    runOnUiThread(() -> android.widget.Toast.makeText(this,"fcm".equals(mode) && !RingWatch.selected(settings).isEmpty()
                            ? R.string.push_ring_failed : R.string.push_failed,android.widget.Toast.LENGTH_LONG).show());
                }
            });
        };
        if (!"off".equals(mode) && Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                !=android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notificationPermissionResult=apply;
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS);
        } else apply.accept(true);
    }

    private void showBatteryAlerts(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.battery_alerts_title, true).settingsLayout();
        var message = panel.status();
        message.setText(R.string.battery_alerts_description);
        if (BatteryAlerts.enabled(this)) {
            panel.action(R.string.battery_alerts_disable, view -> {
                BatteryAlerts.disable(this);
                showBatteryAlerts(back);
            });
        } else {
            panel.action(R.string.battery_alerts_enable, view -> {
                java.util.function.Consumer<Boolean> enabled = granted -> {
                    if (isDestroyed() || !view.isAttachedToWindow()) return;
                    if (granted && BatteryAlerts.enable(this)) showBatteryAlerts(back);
                    else message.setText(R.string.battery_alerts_permission);
                };
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    notificationPermissionResult = enabled;
                    notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS);
                } else enabled.accept(true);
            });
        }
        if (!isPhoneClient()) panel.navigationAction(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    /** Widgets, quick settings tiles, Android controls and icon shortcuts, all fed by the favourites. */
    private void showHomes(Runnable back) {
        backAction = back;
        Runnable self = () -> showHomes(back);
        var panel = new NordicPanel(this, R.string.homes_title, true).settingsLayout();
        var homes = Homes.list(this);
        var card = panel.settingsCard(0);
        for (var home : homes) {
            String name = home.name().isEmpty() ? getString(R.string.homes_unnamed) : home.name();
            String address = home.address().isEmpty() ? "" : homeAddressLabel(home.address());
            if (home.active()) {
                panel.infoRow(card, name, address, 0, true, null);
            } else {
                var row = panel.infoRow(card, name, address, R.string.homes_switch, false, view -> {
                    Homes.switchTo(this, home.id());
                    rearmPresence();
                    recreate();
                });
                row.setOnLongClickListener(view -> {
                    confirmRemoveHome(home, name, self);
                    return true;
                });
            }
        }
        if (!settings.getString("url", "").isEmpty()) {
            panel.action(R.string.homes_add, view -> {
                Homes.addNew(this);
                recreate();
            });
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private String homeAddressLabel(String address) {
        if (TvRuntime.local(address)) return getString(R.string.homes_this_device);
        try {
            var uri = java.net.URI.create(address);
            return uri.getHost() + (uri.getPort() == -1 ? "" : ":" + uri.getPort());
        } catch (IllegalArgumentException invalid) {
            return "";
        }
    }

    private void confirmRemoveHome(Homes.Home home, String name, Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.homes_remove, true).settingsLayout();
        panel.status().setText(getString(R.string.homes_remove_confirm, name));
        panel.primaryAction(R.string.homes_remove, view -> {
            Homes.remove(this, home.id());
            back.run();
        });
        panel.action(R.string.homes_cancel, view -> back.run());
        panel.show();
    }

    /** Presence follows the active home: point the fence at its zone, off the main thread. */
    private void rearmPresence() {
        if (!HomePresence.enabled(this)) return;
        var context = getApplicationContext();
        new Thread(() -> {
            try {
                HomePresence.enable(context);
            } catch (Exception unavailable) {
                HomePresence.disable(context);
            }
        }, "presence-home").start();
    }

    private void configureFromSettings(Runnable back) {
        configureLocal();
        backAction = back;
    }

    private void showConnection(Runnable back) {
        backAction = back;
        Runnable self = () -> showConnection(back);
        var panel = new NordicPanel(this, R.string.connection_title, true).settingsLayout();
        var now = panel.status();
        now.setText(R.string.connection_now_checking);
        String internal = settings.getString("url", "");
        String external = RemoteAccess.validExternal(settings.getString(RemoteAccess.EXTERNAL, ""));
        var wifi = RemoteAccess.homeWifi(settings);

        var inside = panel.settingsCard(R.string.connection_inside);
        panel.infoRow(inside, internal, wifi.isEmpty() ? getString(R.string.connection_inside_any)
                : getString(R.string.connection_inside_wifi, String.join(", ", wifi)), 0, false, null);

        var outside = panel.settingsCard(R.string.connection_outside);
        panel.infoRow(outside, external == null ? getString(R.string.connection_outside_none) : external,
                external == null ? "" : getString(R.string.connection_outside_detail),
                external == null ? R.string.connection_add : R.string.connection_change, false,
                view -> editExternal(self));

        var homeWifi = panel.settingsCard(R.string.connection_wifi);
        for (String name : wifi) {
            panel.infoRow(homeWifi, name, getString(R.string.connection_wifi_saved), R.string.connection_remove, false, view -> {
                var next = RemoteAccess.homeWifi(settings);
                next.remove(name);
                RemoteAccess.setHomeWifi(settings, next);
                self.run();
            });
        }
        String current = RemoteAccess.currentWifi(this);
        if (!current.isEmpty() && !wifi.contains(current)) {
            panel.infoRow(homeWifi, current, getString(R.string.connection_wifi_detail), R.string.connection_add, false, view -> {
                var next = RemoteAccess.homeWifi(settings);
                next.add(current);
                RemoteAccess.setHomeWifi(settings, next);
                self.run();
            });
        } else if (current.isEmpty() && checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            panel.infoRow(homeWifi, getString(R.string.connection_wifi_hidden), "", R.string.connection_change, false,
                    view -> openAppPermissions());
        }
        panel.action(R.string.configure, view -> configureFromSettings(self));
        if (!usesLocalRuntime()) panel.action(R.string.home_search_server, view -> discoverExisting(self));
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();

        worker.execute(() -> {
            RemoteAccess.address(settings);
            var route = RemoteAccess.route();
            runOnUiThread(() -> {
                if (isDestroyed() || !now.isAttachedToWindow()) return;
                if (route == RemoteAccess.Route.OUTSIDE && external != null) {
                    now.setText(getString(R.string.connection_now_outside, java.net.URI.create(external).getHost()));
                } else now.setText(R.string.connection_now_home);
            });
        });
    }

    private void editExternal(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.connection_outside, true).settingsLayout();
        String saved = settings.getString(RemoteAccess.EXTERNAL, "");
        var address = field(panel, R.string.connection_external_hint, saved, InputType.TYPE_TEXT_VARIATION_URI);
        var id = field(panel, R.string.connection_access_id, settings.getString(RemoteAccess.ACCESS_ID, ""),
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        var secret = field(panel, R.string.connection_access_secret, "", InputType.TYPE_TEXT_VARIATION_PASSWORD);
        var message = panel.status();
        if (RemoteAccess.hasAccessSecret(settings)) message.setText(R.string.connection_access_keep);
        panel.primaryAction(R.string.save, view -> {
            String typed = address.getText().toString().trim();
            String valid = typed.isEmpty() ? "" : RemoteAccess.validExternal(typed);
            if (valid == null) {
                address.setError(getText(R.string.connection_external_invalid));
                return;
            }
            String accessId = id.getText().toString().trim();
            String accessSecret = secret.getText().toString().trim();
            if (!accessId.isEmpty() && accessSecret.isEmpty() && !RemoteAccess.hasAccessSecret(settings)) {
                secret.setError(getText(R.string.connection_access_secret));
                return;
            }
            try {
                RemoteAccess.save(settings, valid, accessId, accessSecret);
            } catch (Exception failed) {
                message.setText(R.string.connection_save_failed);
                return;
            }
            if (valid.isEmpty()) {
                back.run();
                return;
            }
            view.setEnabled(false);
            message.setText(R.string.checking);
            worker.execute(() -> {
                boolean answers = LocalHomeLogin.serverResponds(valid);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    if (answers) back.run();
                    else {
                        message.setText(R.string.connection_external_unreachable);
                        view.setEnabled(true);
                    }
                });
            });
        });
        if (!saved.isEmpty()) panel.action(R.string.connection_remove, view -> {
            try {
                RemoteAccess.save(settings, "", "", "");
            } catch (Exception ignored) {
                // Nothing saved means nothing to remove.
            }
            back.run();
        });
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private void showQuickAccess(Runnable back) {
        backAction = back;
        Runnable self = () -> showQuickAccess(back);
        var panel = new NordicPanel(this, R.string.quick_access_title, true).settingsLayout();
        panel.status().setText(R.string.quick_access_intro);
        var targets = QuickTargets.cached(this);
        if (targets.isEmpty()) panel.status().setText(R.string.quick_access_empty);

        var tiles = panel.settingsCard(0);
        var tileTitle = new TextView(this);
        tileTitle.setText(getString(R.string.quick_access_tiles_count, Math.min(4, targets.size())));
        tileTitle.setTextSize(16);
        tileTitle.setTextColor(HomeVisual.INK);
        tiles.addView(tileTitle);
        var tileHelp = new TextView(this);
        tileHelp.setText(R.string.quick_access_tiles_help);
        tileHelp.setTextSize(13);
        tileHelp.setTextColor(HomeVisual.MUTED);
        tiles.addView(tileHelp);
        if (Build.VERSION.SDK_INT >= 33) {
            var statusBar = getSystemService(android.app.StatusBarManager.class);
            for (int i = 0; i < Math.min(4, targets.size()); i++) {
                var target = targets.get(i);
                var component = new android.content.ComponentName(this, QuickTile.TILES[i]);
                var add = panel.action(R.string.quick_access_tiles, view -> statusBar.requestAddTileService(component,
                        target.label(), android.graphics.drawable.Icon.createWithResource(this, target.icon()),
                        getMainExecutor(), result -> { }));
                add.setText(getString(R.string.quick_access_tile_add, target.label()));
            }
        }

        if (Build.VERSION.SDK_INT >= 30) {
            var controls = panel.settingsCard(0);
            var title = new TextView(this);
            title.setText(R.string.quick_access_controls);
            title.setTextSize(16);
            title.setTextColor(HomeVisual.INK);
            controls.addView(title);
            var help = new TextView(this);
            help.setText(R.string.quick_access_controls_help);
            help.setTextSize(13);
            help.setTextColor(HomeVisual.MUTED);
            controls.addView(help);
        }

        long scenes = targets.stream().filter(target -> target.stateless() && target.actionable()).limit(4).count();
        var shortcuts = panel.settingsCard(0);
        var shortcutTitle = new TextView(this);
        shortcutTitle.setText(getResources().getQuantityString(R.plurals.quick_access_shortcuts_count, (int) scenes, (int) scenes));
        shortcutTitle.setTextSize(16);
        shortcutTitle.setTextColor(HomeVisual.INK);
        shortcuts.addView(shortcutTitle);
        var shortcutHelp = new TextView(this);
        shortcutHelp.setText(R.string.quick_access_shortcuts_help);
        shortcutHelp.setTextSize(13);
        shortcutHelp.setTextColor(HomeVisual.MUTED);
        shortcuts.addView(shortcutHelp);

        var widgets = android.appwidget.AppWidgetManager.getInstance(this);
        panel.primaryAction(R.string.quick_access_widget, view -> {
            if (widgets == null || !widgets.isRequestPinAppWidgetSupported() || !widgets.requestPinAppWidget(
                    new android.content.ComponentName(this, QuickWidget.class), null, null)) {
                android.widget.Toast.makeText(this, R.string.quick_access_widget_unsupported,
                        android.widget.Toast.LENGTH_LONG).show();
            }
        });
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        var app = getApplicationContext();
        worker.execute(() -> {
            try {
                var fresh = QuickTargets.load(app);
                QuickTargets.redraw(app);
                if (!fresh.equals(targets)) runOnUiThread(() -> {
                    if (!isDestroyed() && backAction == back) self.run();
                });
            } catch (Exception offline) {
                // The cached favourites stay on screen.
            }
        });
    }

    private Runnable activityPermissionResult;
    private final androidx.activity.result.ActivityResultLauncher<String> activityPermission =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                    granted -> {
                        var result = activityPermissionResult;
                        activityPermissionResult = null;
                        if (result != null) result.run();
                    });

    /** Companion-style phone data and presence, each behind its own switch. */
    private void showPhoneData(Runnable back) {
        backAction = back;
        Runnable self = () -> showPhoneData(back);
        var panel = new NordicPanel(this, R.string.phone_data_title, true).settingsLayout();
        panel.status().setText(R.string.phone_data_intro);

        var presence = panel.settingsCard(R.string.phone_presence_section);
        boolean presenceOn = HomePresence.enabled(this) && HomePresence.permitted(this);
        var presenceDetail = panel.switchRow(presence, R.string.phone_presence_home, presenceOn, (toggle, checked) -> {
            if (!checked) {
                HomePresence.disable(this);
                self.run();
                return;
            }
            if (!HomePresence.permitted(this)) {
                toggle.setChecked(false);
                showPresencePermission(self);
                return;
            }
            toggle.setEnabled(false);
            var context = getApplicationContext();
            worker.execute(() -> {
                boolean done;
                try {
                    HomePresence.enable(context);
                    var location = HomePresence.current(context);
                    if (location != null) {
                        var preferences = PhoneSensors.settings(context);
                        var distance = new float[1];
                        android.location.Location.distanceBetween(location.getLatitude(), location.getLongitude(),
                                Double.longBitsToDouble(preferences.getLong("zone_lat", 0)),
                                Double.longBitsToDouble(preferences.getLong("zone_lon", 0)), distance);
                        HomePresence.report(context, distance[0] <= preferences.getFloat("zone_radius", 0), location);
                    }
                    linkOwnPerson(context);
                    done = true;
                } catch (Exception unavailable) {
                    HomePresence.disable(context);
                    done = false;
                }
                boolean enabled = done;
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    if (enabled) self.run();
                    else {
                        toggle.setChecked(false);
                        toggle.setEnabled(true);
                        android.widget.Toast.makeText(this, R.string.phone_presence_failed, android.widget.Toast.LENGTH_LONG).show();
                    }
                });
            });
        });
        presenceDetail.setText(presenceText());
        if (HomePresence.enabled(this) && !HomePresence.permitted(this)) {
            panel.status().setText(R.string.phone_presence_permission);
            panel.primaryAction(R.string.phone_presence_allow, view -> openAppPermissions());
        }
        if (presenceOn) {
            var person = panel.action(R.string.phone_person_choose, view -> showPresencePerson(self));
            var saved = PhoneSensors.settings(this).getString("person_name", "");
            if (!saved.isEmpty()) person.setText(getString(R.string.phone_person, saved));
        }

        var data = panel.settingsCard(R.string.phone_sensors_section);
        var details = new java.util.HashMap<String, TextView>();
        int[] labels = {R.string.phone_battery, R.string.phone_wifi, R.string.phone_alarm, R.string.phone_dnd, R.string.phone_steps};
        for (int i = 0; i < PhoneSensors.GROUPS.size(); i++) {
            String group = PhoneSensors.GROUPS.get(i);
            boolean on = PhoneSensors.enabled(this, group) && PhoneSensors.permitted(this, group);
            var detail = panel.switchRow(data, labels[i], on, (toggle, checked) -> {
                if (checked && !PhoneSensors.permitted(this, group) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    toggle.setChecked(false);
                    activityPermissionResult = () -> {
                        if (isDestroyed()) return;
                        if (PhoneSensors.permitted(this, group)) PhoneSensors.setEnabled(this, group, true);
                        self.run();
                    };
                    activityPermission.launch(android.Manifest.permission.ACTIVITY_RECOGNITION);
                    return;
                }
                PhoneSensors.setEnabled(this, group, checked);
                if (checked) refreshPhoneDetails(details);
                else details.get(group).setText("");
            });
            if (PhoneSensors.enabled(this, group) && !PhoneSensors.permitted(this, group)) {
                detail.setText(R.string.phone_steps_permission);
            }
            details.put(group, detail);
        }
        refreshPhoneDetails(details);

        long sent = PhoneSensors.lastSent(this);
        panel.status().setText(sent == 0 ? getString(R.string.phone_never_sent) : getString(R.string.phone_last_sent,
                android.text.format.DateUtils.getRelativeTimeSpanString(sent, System.currentTimeMillis(),
                        android.text.format.DateUtils.MINUTE_IN_MILLIS)));
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private CharSequence presenceText() {
        String state = HomePresence.state(this);
        if (!HomePresence.enabled(this)) return getString(R.string.phone_presence_detail);
        if (!HomePresence.permitted(this)) return getString(R.string.phone_presence_needs_location);
        if (state.isEmpty()) return getString(R.string.phone_presence_detail);
        String time = android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(HomePresence.since(this)));
        return getString("home".equals(state) ? R.string.phone_presence_in : R.string.phone_presence_out, time);
    }

    private void refreshPhoneDetails(java.util.Map<String, TextView> details) {
        var context = getApplicationContext();
        worker.execute(() -> {
            var readings = PhoneSensors.read(context);
            var text = new java.util.HashMap<String, String>();
            for (String group : PhoneSensors.GROUPS) {
                if (PhoneSensors.enabled(context, group) && PhoneSensors.permitted(context, group)) {
                    text.put(group, PhoneSensors.summary(context, group, readings));
                }
            }
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                text.forEach((group, value) -> {
                    var view = details.get(group);
                    if (view != null && view.isAttachedToWindow()) view.setText(value);
                });
            });
        });
    }

    private void showPresencePermission(Runnable back) {
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this, R.string.phone_presence_home, true).settingsLayout();
        panel.status().setText(R.string.phone_presence_permission);
        panel.primaryAction(R.string.phone_presence_allow, view -> {
            dialog.dismiss();
            openAppPermissions();
        });
        panel.action(R.string.close, view -> dialog.dismiss());
        panel.showCompactDialog(dialog);
    }

    /** Links this phone to the signed-in user's person when that user is an administrator. Worker thread. */
    private static void linkOwnPerson(android.content.Context context) {
        try {
            var connection = RingWatch.settings(context);
            var home = HomeConnection.open(connection);
            var user = home.currentUser();
            if (!user.admin()) return;
            String tracker = home.phoneTracker(FirebaseAlerts.device(connection));
            if (tracker.isEmpty()) return;
            for (var person : home.people()) {
                if (person.trackers().contains(tracker)) {
                    PhoneSensors.settings(context).edit().putString("person_name", person.name()).apply();
                    return;
                }
            }
            for (var person : home.people()) {
                if (!person.userId().isEmpty() && person.userId().equals(user.id())) {
                    home.assignTracker(person.id(), tracker);
                    PhoneSensors.settings(context).edit().putString("person_name", person.name()).apply();
                    return;
                }
            }
        } catch (Exception optional) {
            // The person can still be chosen by hand from the presence settings.
            Diagnostics.record(context, "presence_link_error");
        }
    }

    private void showPresencePerson(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.phone_person_title, true).settingsLayout();
        var status = panel.status();
        status.setText(R.string.checking);
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        var context = getApplicationContext();
        worker.execute(() -> {
            String message = null;
            java.util.List<HomeAssistant.Person> people = java.util.List.of();
            String tracker = "";
            HomeAssistant home = null;
            try {
                home = HomeConnection.open(RingWatch.settings(context));
                if (!home.currentUser().admin()) message = getString(R.string.phone_person_admin);
                else {
                    tracker = home.phoneTracker(FirebaseAlerts.device(RingWatch.settings(context)));
                    if (tracker.isEmpty()) message = getString(R.string.phone_person_missing);
                    else people = home.people();
                }
            } catch (Exception unavailable) {
                message = getString(R.string.phone_presence_failed);
            }
            var found = people;
            var text = message;
            var target = tracker;
            var connection = home;
            runOnUiThread(() -> {
                if (isDestroyed() || backAction != back) return;
                if (text != null) {
                    status.setText(text);
                    return;
                }
                var choose = new NordicPanel(this, R.string.phone_person_title, true).settingsLayout();
                choose.status().setText(R.string.phone_person_help);
                for (var person : found) {
                    var button = choose.action(R.string.phone_person_choose, view -> {
                        view.setEnabled(false);
                        worker.execute(() -> {
                            boolean saved;
                            try {
                                connection.assignTracker(person.id(), target);
                                PhoneSensors.settings(context).edit().putString("person_name", person.name()).apply();
                                saved = true;
                            } catch (Exception failed) {
                                saved = false;
                            }
                            boolean ok = saved;
                            runOnUiThread(() -> {
                                if (isDestroyed()) return;
                                if (ok) back.run();
                                else {
                                    view.setEnabled(true);
                                    android.widget.Toast.makeText(this, R.string.phone_presence_failed,
                                            android.widget.Toast.LENGTH_LONG).show();
                                }
                            });
                        });
                    });
                    button.setText(person.trackers().contains(target)
                            ? getString(R.string.phone_person_current, person.name()) : person.name());
                }
                choose.action(R.string.setup_guide_back, view -> back.run());
                choose.show();
            });
        });
    }

    private void showVentilation(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.ventilation_reminders, true).settingsLayout();
        var status = panel.status();
        status.setText(R.string.ventilation_description);
        boolean enabled = VentilationReminders.enabled(this);
        var current = VentilationReminders.season(this);
        for (var season : VentilationReminders.Season.values()) {
            var row = panel.action(R.string.ventilation_reminders,
                    view -> showVentilationSeason(season, () -> showVentilation(back)));
            row.setText(getString(VentilationReminders.isSuggested(this, season)
                            ? R.string.ventilation_season_row_suggested : R.string.ventilation_season_row,
                    getString(season.label), formatVentilationTime(VentilationReminders.time(this, season)),
                    VentilationReminders.minutes(this, season)));
            if (season == current) row.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        }
        if (VentilationReminders.timerRunning(this)) {
            panel.action(R.string.ventilation_stop_now, view -> {
                VentilationReminders.stop(this);
                showVentilation(back);
            });
        } else {
            panel.action(R.string.ventilation_start_now, view -> {
                if (!getSystemService(android.app.NotificationManager.class).areNotificationsEnabled()) {
                    status.setText(R.string.ventilation_notifications_needed);
                    return;
                }
                VentilationReminders.start(this);
                showVentilation(back);
            }).setText(getString(R.string.ventilation_start_now, VentilationReminders.minutes(this, current)));
        }
        if (!VentilationReminders.exactAlarmsAllowed(this)) {
            panel.action(R.string.ventilation_exact_alarms, view -> {
                try {
                    startActivity(new android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            android.net.Uri.parse("package:" + getPackageName())));
                } catch (android.content.ActivityNotFoundException ignored) {
                    status.setText(R.string.ventilation_exact_alarms);
                }
            });
        }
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
                    notificationPermissionResult = start;
                    notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS);
                } else {
                    start.accept(true);
                }
            });
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private String formatVentilationTime(java.time.LocalTime time) {
        var locale = getResources().getConfiguration().getLocales().get(0);
        var format = java.time.format.DateTimeFormatter.ofPattern(
                android.text.format.DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a", locale);
        return time.format(format);
    }

    private void showVentilationSeason(VentilationReminders.Season season, Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, season.label, true).settingsLayout();
        panel.status().setText(getString(R.string.ventilation_suggested,
                formatVentilationTime(season.suggestedTime), season.suggestedMinutes));
        var initial = VentilationReminders.time(this, season);
        var themed = HomeVisual.cream(this).context;
        var picker = (android.widget.TimePicker) android.view.LayoutInflater.from(themed)
                .inflate(R.layout.ventilation_time, panel.content, false);
        picker.setIs24HourView(android.text.format.DateFormat.is24HourFormat(this));
        picker.setHour(initial.getHour());
        picker.setMinute(initial.getMinute());
        panel.content.addView(picker);
        panel.section(R.string.ventilation_minutes);
        var minutes = new android.widget.NumberPicker(themed);
        minutes.setMinValue(VentilationReminders.MIN_MINUTES);
        minutes.setMaxValue(VentilationReminders.MAX_MINUTES);
        minutes.setWrapSelectorWheel(false);
        minutes.setValue(VentilationReminders.minutes(this, season));
        var placement = new android.widget.LinearLayout.LayoutParams(-2, -2);
        placement.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        panel.content.addView(minutes, placement);
        panel.action(R.string.ventilation_save, view -> {
            picker.clearFocus();
            minutes.clearFocus();
            VentilationReminders.setSeason(this, season,
                    java.time.LocalTime.of(picker.getHour(), picker.getMinute()), minutes.getValue());
            back.run();
        });
        if (!VentilationReminders.isSuggested(this, season)) {
            panel.action(R.string.ventilation_use_suggested, view -> {
                VentilationReminders.useSuggested(this, season);
                back.run();
            });
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private static final String LOCATION = android.Manifest.permission.ACCESS_COARSE_LOCATION;
    private Runnable locationPermissionResult;
    private final androidx.activity.result.ActivityResultLauncher<String[]> locationPermission =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
                    granted -> {
                        if (Boolean.TRUE.equals(granted.get(LOCATION))) settings.edit().putBoolean("use_home_location", true).apply();
                        if (locationPermissionResult != null) locationPermissionResult.run();
                        locationPermissionResult = null;
                    });

    private void showHomeLocation(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.home_location, true).settingsLayout();
        panel.status().setText(R.string.home_location_explanation);
        boolean active = settings.getBoolean("use_home_location", false)
                && checkSelfPermission(LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        panel.action(active ? R.string.home_location_disable : R.string.home_location_enable, view -> {
            if (active) {
                settings.edit().putBoolean("use_home_location", false).apply();
                showHomeLocation(back);
            } else {
                enableHomeLocation(() -> {
                    if (view.isAttachedToWindow()) showHomeLocation(back);
                });
            }
        });
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    /**
     * Phone permissions that let Hogar tell Home Assistant about this phone and fire automations.
     * The only place to review them; automations request what they need when a trigger is chosen.
     */
    private void showPhonePermissions(Runnable back) {
        backAction = back;
        Runnable self = () -> showPhonePermissions(back);
        var panel = new NordicPanel(this, R.string.settings_permissions, true).settingsLayout();
        panel.status().setText(R.string.permissions_intro);
        Button focus = null;
        if (isPhoneClient()) {
            focus = panel.setting(R.string.phone_data_title, ignored -> showPhoneData(self));
            permissionRow(panel, R.string.zone_alert_settings, R.string.permission_zone_help,
                    HomeZoneAlerts.enabled(this) && HomeZoneAlerts.permitted(this), view -> showHomeZoneAlerts(self));
        }
        var location = permissionRow(panel, R.string.home_location, R.string.permission_location_help,
                settings.getBoolean("use_home_location", false)
                        && checkSelfPermission(LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED,
                view -> showHomeLocation(self));
        if (focus == null) focus = location;
        if (isPhoneClient() && DoorProximity.supported(this)) {
            permissionRow(panel, R.string.permission_motion, R.string.permission_motion_help,
                    DoorMotion.allowed(this), view -> showDoorMotionPermission(self));
            permissionRow(panel, R.string.permission_bluetooth, R.string.permission_bluetooth_help,
                    DoorProximity.scanPermission(this), view -> openAppPermissions());
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
        focus.requestFocus();
    }

    private Button permissionRow(NordicPanel panel, int title, int help, boolean active,
                                 View.OnClickListener open) {
        var button = panel.setting(title, open);
        button.setText(getString(R.string.permission_row, getString(title),
                getString(active ? R.string.permission_on : R.string.permission_off)));
        panel.status().setText(help);
        return button;
    }

    private void openAppPermissions() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", getPackageName(), null)));
        } catch (ActivityNotFoundException ignored) {
            // Every Android phone has the app details page.
        }
    }

    /**
     * Called when an automation picks «arrive / leave home»: turns location reporting on in place,
     * or explains which Android permission is missing, without leaving the automation form.
     */
    void ensureHomeZoneReporting() {
        if (!isPhoneClient() || HomeZoneAlerts.enabled(this) && HomeZoneAlerts.register(this)) return;
        if (!HomeZoneAlerts.permitted(this)) {
            var dialog = new android.app.Dialog(this);
            var panel = new NordicPanel(this, R.string.zone_alert_settings, true).settingsLayout();
            panel.status().setText(R.string.zone_alert_explanation);
            panel.status().setText(R.string.zone_alert_permissions);
            panel.primaryAction(R.string.door_proximity_settings, view -> {
                dialog.dismiss();
                openAppPermissions();
            });
            panel.action(R.string.close, view -> dialog.dismiss());
            panel.showCompactDialog(dialog);
            return;
        }
        var connection = assistant;
        if (connection == null) return;
        var scope = dashboardScope();
        worker.execute(() -> {
            HomeAssistant.HomeZone zone = null;
            try {
                zone = connection.homeZone();
            } catch (java.io.IOException | org.json.JSONException unavailable) {
                // Reported below; the trigger stays in the form.
            }
            var home = zone;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                boolean enabled = home != null && connection == assistant && scope.equals(dashboardScope())
                        && HomeZoneAlerts.enable(this, scope, home);
                android.widget.Toast.makeText(this, enabled ? R.string.zone_alert_active
                        : R.string.zone_alert_unavailable, android.widget.Toast.LENGTH_LONG).show();
            });
        });
    }

    void showHomeZoneAlerts(Runnable back) {
        backAction = back;
        var panel = new NordicPanel(this, R.string.zone_alert_settings, true).settingsLayout();
        boolean enabled = HomeZoneAlerts.register(this);
        panel.status().setText(enabled ? R.string.zone_alert_active : R.string.zone_alert_explanation);
        if (HomeZoneAlerts.enabled(this)) {
            panel.action(R.string.automation_disable, view -> {
                HomeZoneAlerts.disable(this);
                showHomeZoneAlerts(back);
            });
        }
        if (!HomeZoneAlerts.permitted(this)) {
            panel.status().setText(R.string.zone_alert_permissions);
            panel.action(R.string.door_proximity_settings, view -> startActivity(new Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", getPackageName(), null))));
        } else if (!enabled && assistant != null) {
            var connection = assistant;
            var scope = dashboardScope();
            panel.action(R.string.automation_enable, view -> {
                view.setEnabled(false);
                worker.execute(() -> {
                    HomeAssistant.HomeZone zone = null;
                    try {
                        zone = connection.homeZone();
                    } catch (java.io.IOException | org.json.JSONException unavailable) {
                        // The switch stays off without a valid Home Assistant zone.
                    }
                    var home = zone;
                    runOnUiThread(() -> {
                        if (isDestroyed() || !view.isAttachedToWindow()) return;
                        if (home != null && connection == assistant && scope.equals(dashboardScope())
                                && HomeZoneAlerts.enable(this, scope, home)) showHomeZoneAlerts(back);
                        else {
                            panel.status().setText(R.string.zone_alert_unavailable);
                            view.setEnabled(true);
                        }
                    });
                });
            });
        }
        panel.action(R.string.setup_guide_back, view -> back.run());
        panel.show();
    }

    private void enableHomeLocation(Runnable afterRequest) {
        if (isTvClient() || locationPermissionResult != null) return;
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            settings.edit().putBoolean("use_home_location", true).apply();
            afterRequest.run();
            return;
        }
        locationPermissionResult = afterRequest;
        locationPermission.launch(new String[]{LOCATION,android.Manifest.permission.ACCESS_FINE_LOCATION});
    }

    private final DoorCheck doorCheck = new DoorCheck();

    private void requestLockChange(HomeAssistant.Device device, LockAction action) {
        if (!HomeAssistant.isLock(device.id()) || lockCommandRunning || remoteOpening != null) return;
        if (action == LockAction.LOCK || (isTvClient() && usesLocalRuntime())) {
            changeLock(device, action);
            return;
        }
        HomeAssistant connection = assistant;
        if (connection == null) return;
        authorizeSensitiveAction(connection, device, action.label,
                action == LockAction.UNLOCK ? R.string.door_confirm_unlock : R.string.door_confirm_open,
                () -> changeLock(device, action));
    }

    private boolean sameOpening(HomeAssistant connection, String scope) {
        return !isDestroyed() && homeResumed && assistant == connection && scope.equals(dashboardScope());
    }

    void authorizeSensitiveAction(HomeAssistant connection, HomeAssistant.Device device, int title,
                                  int confirmLabel, Runnable accepted) {
        String scope = dashboardScope();
        if (connection == null || remoteOpening != null || !sameOpening(connection, scope)) return;
        if (isTvClient()) {
            showRemoteConfirmation(connection, scope, device.label(), title, confirmLabel, accepted);
            return;
        }
        if (Build.VERSION.SDK_INT < 30) {
            quickFeedback(R.string.door_biometric_needed);
            return;
        }
        if (doorAuthentication != null) return;
        doorCheck.begin(this,connection,worker,title,device.label(),() -> {
            if (!sameOpening(connection,scope)) return;
            verifyDoor(device,title,() -> { if (sameOpening(connection,scope)) accepted.run(); });
        });
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void showRemoteConfirmation(HomeAssistant connection, String scope, String label,
                                        int title, int confirmLabel, Runnable accepted) {
        if (remoteOpening != null || !sameOpening(connection, scope)) return;
        var dialog = new android.app.Dialog(this);
        remoteOpening = dialog;
        var panel = new NordicPanel(this, title, true);
        panel.status().setText(getString(R.string.home_lock_confirm_remote, label));
        panel.status().setText(R.string.door_remote_slide);
        var slider = new androidx.appcompat.widget.AppCompatSeekBar(HomeVisual.cream(this).context) {
            @Override public boolean onTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    int left = getPaddingLeft();
                    int right = getWidth() - getPaddingRight();
                    float fraction = (event.getX() - left) / Math.max(1, right - left);
                    if (getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) fraction = 1 - fraction;
                    if (Math.abs(fraction - getProgress() / 100f) > .15f) return false;
                }
                return super.onTouchEvent(event);
            }
        };
        slider.setMax(100);
        slider.setKeyProgressIncrement(10);
        slider.setContentDescription(getText(R.string.door_remote_slide));
        slider.setFilterTouchesWhenObscured(true);
        panel.content.addView(slider, new LinearLayout.LayoutParams(-1, HomeVisual.dp(this, HomeVisual.TOUCH_TARGET)));
        long expiresAt = android.os.SystemClock.elapsedRealtime() + 30_000;
        var cancel = panel.navigationAction(R.string.setup_guide_back, view -> dialog.dismiss());
        var confirm = panel.primaryAction(confirmLabel, view -> {
            if (slider.getProgress() != slider.getMax() || remoteOpening != dialog
                    || android.os.SystemClock.elapsedRealtime() >= expiresAt || !sameOpening(connection, scope)) return;
            view.setEnabled(false);
            dialog.dismiss();
            accepted.run();
        });
        confirm.setEnabled(false);
        confirm.setFilterTouchesWhenObscured(true);
        slider.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar bar, int progress, boolean fromUser) {
                confirm.setEnabled(progress == bar.getMax());
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar bar) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar bar) {
                if (bar.getProgress() < bar.getMax()) bar.setProgress(0);
            }
        });
        var expire = (Runnable) dialog::dismiss;
        dialog.setOnDismissListener(ignored -> {
            if (remoteOpening == dialog) remoteOpening = null;
            refreshHandler.removeCallbacks(expire);
        });
        panel.showCompactDialog(dialog);
        cancel.requestFocus();
        refreshHandler.postDelayed(expire, 30_000);
    }

    private void changeLock(HomeAssistant.Device device, LockAction action) {
        HomeAssistant connection = assistant;
        if (connection == null || lockCommandRunning
                || (pendingLock != null && pendingLock.connection() == connection)) return;
        lockCommandRunning = true;
        deviceControls.execute(() -> {
            int error = R.string.home_lock_command_failed;
            try {
                if (assistant == connection) {
                    switch (action) {
                        case LOCK -> connection.lock(device.id());
                        case UNLOCK -> connection.unlock(device.id());
                        case OPEN, UNLOCK_AND_OPEN -> connection.openLock(device.id());
                    }
                    error = 0;
                }
            } catch (java.io.IOException | org.json.JSONException failure) {
                error = HomeAssistant.lockFailure(failure);
                Diagnostics.record(this, "lock_" + action.name().toLowerCase(java.util.Locale.ROOT)
                        + "_" + getResources().getResourceEntryName(error));
            }
            int failureMessage = error;
            runOnUiThread(() -> {
                lockCommandRunning = false;
                if (isDestroyed() || assistant != connection) return;
                if (failureMessage == 0) {
                    pendingLock = new PendingLock(connection, device.id(), action.state,
                            android.os.SystemClock.elapsedRealtime() + 12_000);
                    pollLockResult(pendingLock);
                } else {
                    android.widget.Toast.makeText(this, failureMessage,
                            android.widget.Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void pollLockResult(PendingLock command) {
        if (isDestroyed() || pendingLock != command) return;
        if (assistant != command.connection()) {
            pendingLock = null;
            return;
        }
        deviceControls.execute(() -> {
            String state = "";
            try {
                state = command.connection().lockDetails(command.id()).state();
            } catch (java.io.IOException | org.json.JSONException ignored) { }
            boolean confirmed = command.expectedState().equals(state);
            runOnUiThread(() -> {
                if (isDestroyed() || pendingLock != command) return;
                if (assistant != command.connection()) {
                    pendingLock = null;
                    return;
                }
                if (!confirmed && android.os.SystemClock.elapsedRealtime() < command.deadline()) {
                    refreshHandler.postDelayed(() -> pollLockResult(command), 750);
                    return;
                }
                pendingLock = null;
                if (homeResumed) {
                    if (confirmed) quickFeedback(R.string.home_lock_confirmed);
                    else quickFeedback("open".equals(command.expectedState())
                            ? R.string.home_lock_latch_unconfirmed : R.string.home_lock_unconfirmed);
                    refreshDevices();
                }
            });
        });
    }

    static int smokeState(String state) {
        return switch (state) {
            case "on" -> R.string.home_smoke_detected;
            case "off" -> R.string.home_smoke_clear;
            default -> R.string.home_tile_unavailable;
        };
    }

    static int deviceState(String state) {
        return switch (state) {
            case "locked" -> R.string.home_locked;
            case "unlocked" -> R.string.home_unlocked;
            case "open" -> R.string.home_latch_open;
            case "home" -> R.string.home_presence;
            case "not_home" -> R.string.home_away;
            case "on" -> R.string.home_device_on;
            case "off" -> R.string.home_device_off;
            case "idle", "standby" -> R.string.home_device_idle;
            case "closed" -> R.string.home_device_closed;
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

    @Override protected void onDestroy() {
        if (reportDialog != null) reportDialog.dismiss();
        refreshHandler.removeCallbacks(lingerExpired);
        stopDashboardLights();
        refreshHandler.removeCallbacks(refreshVisibleHome);
        proximitySetup.stop();
        updatesWorker.shutdownNow();
        if (nfcActions != null) nfcActions.close();
        closePairing();
        if (stopDiscovery != null) stopDiscovery.run();
        subscriptionWorker.shutdownNow();
        pairingWorker.shutdownNow();
        worker.shutdownNow();
        deviceControls.shutdownNow();
        super.onDestroy();
    }
}
