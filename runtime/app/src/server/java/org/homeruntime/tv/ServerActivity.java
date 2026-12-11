package org.homeruntime.tv;

import androidx.activity.ComponentActivity;
import android.content.Intent;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.widget.TextView;
import android.widget.Button;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import android.view.View;
import android.os.SystemClock;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

public final class ServerActivity extends ComponentActivity {
    private static final int REQUEST_SHIZUKU = 1;
    private static final int START = 1;
    private static final int STOP = 2;
    private static final int RESTART = 4;
    private static final int REMOVE = 5;
    private static final int ENABLE_LAN = 6;
    private static final int DISABLE_LAN = 7;
    private static final int OBSERVE = 8;
    private static final int CHANGE_PORT = 9;
    private static final int CHECKPOINT = 10;
    private static final int STAGE_UPDATE = 11;
    private static final int APPLY_UPDATE = 12;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ScheduledExecutorService progressWorker =
            Executors.newSingleThreadScheduledExecutor();
    private java.util.concurrent.ScheduledFuture<?> progressTask;
    private LinearProgressIndicator progress;
    private TextView message;
    private TextView heading;
    private final androidx.activity.result.ActivityResultLauncher<String> diagnosticDocument =
            Diagnostics.registerExport(this, worker, result -> {
                if (message != null) message.setText(result);
            });
    private Button start;
    private Button open;
    private Button maintenance;
    private Button startupDiagnostics;
    private IRuntimeService runtime;
    private Shizuku.UserServiceArgs serviceArgs;
    private int pending;
    private boolean bound;
    private boolean configured;
    private boolean onboardingComplete;
    private int serverPort;
    private int requestedPort;
    private boolean requestedOpen;
    private boolean requestedDevices;
    private String requestedCamera;
    private boolean returningFromInstallSettings;
    private boolean returningFromCompanionInstall;
    private int activationAction;
    private int companionInstallAction;
    private int loggedStage;
    private long stageStarted;
    private final Shizuku.OnBinderReceivedListener activationListener = () -> {
        if (getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            resumeActivation();
        }
    };
    private final Shizuku.OnRequestPermissionResultListener permissionListener = (request, result) -> {
        if (request != REQUEST_SHIZUKU) return;
        if (result == PackageManager.PERMISSION_GRANTED) bind();
        else {
            pending = 0;
            message.setText(R.string.server_denied);
            Diagnostics.record(this, "permission_denied");
        }
    };
    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            runtime = IRuntimeService.Stub.asInterface(binder);
            int action = pending;
            pending = 0;
            if (action != 0) execute(action);
            else observeExisting(runtime);
        }

        @Override public void onServiceDisconnected(ComponentName name) {
            runtime = null;
            message.setText(R.string.server_disconnected);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            returningFromInstallSettings = state.getBoolean("install_settings");
            returningFromCompanionInstall = state.getBoolean("companion_install");
            activationAction = state.getInt("activation_action");
            companionInstallAction = state.getInt("companion_install_action");
            requestedPort = state.getInt("requested_port");
        }
        serviceArgs = new Shizuku.UserServiceArgs(new ComponentName(this, RuntimeService.class))
                .processNameSuffix("runtime").version(21).daemon(true);
        configured = getPreferences(MODE_PRIVATE).getBoolean("setup_complete", false);
        serverPort = getPreferences(MODE_PRIVATE).getInt("server_port", RuntimeInstaller.PORT);
        onboardingComplete = getPreferences(MODE_PRIVATE).getBoolean("ha_onboarding_complete", false);
        NordicPanel panel = new NordicPanel(this, configured ? R.string.app_name : R.string.server_settings_title, true);
        heading = panel.heading;
        message = panel.status();
        Diagnostics.record(this, "server_settings_open");
        message.setText(R.string.server_intro);
        progress = panel.progress();
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        start = panel.action(configured ? R.string.server_resume : R.string.server_install, view -> {
            if (configured) request(START);
            else SetupGuide.confirm(this, true, () -> {
                panel.show();
                start.requestFocus();
            }, () -> {
                panel.show();
                request(START);
            });
        });
        start.setVisibility(configured ? View.GONE : View.VISIBLE);
        open = panel.action(onboardingComplete ? R.string.setup_open_home : R.string.server_open, view -> openHome());
        open.setVisibility(View.GONE);
        maintenance = panel.action(R.string.server_maintenance, view -> maintenance());
        maintenance.setVisibility(onboardingComplete ? View.VISIBLE : View.GONE);
        startupDiagnostics = panel.action(R.string.diagnostic, view -> diagnostics());
        startupDiagnostics.setVisibility(View.GONE);
        panel.show();
        start.requestFocus();
        Shizuku.addRequestPermissionResultListener(permissionListener);
        Shizuku.addBinderReceivedListener(activationListener, new android.os.Handler(getMainLooper()));
        // The client has already shown an explicit choice to install locally.
        String caller = getCallingPackage();
        if ("org.homeruntime.tv".equals(caller)
                && getPackageManager().checkSignatures(getPackageName(), caller) == PackageManager.SIGNATURE_MATCH) {
            requestedOpen = configured && getIntent().getBooleanExtra("open_configured", false);
            requestedDevices = configured && getIntent().getBooleanExtra("open_devices", false);
            String camera = getIntent().getStringExtra("open_camera");
            if (configured && HomeAssistant.isCamera(camera)) requestedCamera = camera;
            start.post(() -> request(START));
        } else if (Shizuku.pingBinder()) {
            try {
                if (Shizuku.getUid() == 2000
                        && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) bind();
            } catch (RuntimeException exception) {
                Diagnostics.record(this, "runtime_observe_unavailable");
            }
        }
    }

    private void observeExisting(IRuntimeService service) {
        worker.execute(() -> {
            try {
                if (!service.isInstalling() && !service.isRunning()) return;
                runOnUiThread(() -> {
                    if (!isDestroyed() && start.isEnabled() && runtime == service) execute(OBSERVE);
                });
            } catch (RemoteException | RuntimeException exception) {
                Diagnostics.record(this, "runtime_observe_unavailable");
            }
        });
    }

    private void openHome() {
        if (!onboardingComplete) {
            startActivity(webIntent().putExtra(ServerWebActivity.RETURN_AFTER_SETUP, true));
            return;
        }
        try {
            startActivity(new Intent("org.homeruntime.tv.OPEN_LOCAL_HOME").setPackage("org.homeruntime.tv")
                    .putExtra("local_server_port", serverPort));
        } catch (android.content.ActivityNotFoundException exception) {
            startActivity(webIntent().putExtra(ServerWebActivity.DASHBOARD, true));
        }
    }

    private Intent webIntent() {
        return new Intent(this, ServerWebActivity.class).putExtra(ServerWebActivity.PORT, serverPort);
    }

    private void maintenance() {
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this, R.string.server_maintenance, true);
        if (open.getVisibility() == View.VISIBLE) {
            menuAction(panel, dialog, R.string.server_restart, () -> request(RESTART));
            menuAction(panel, dialog, R.string.server_stop, () -> request(STOP));
            menuAction(panel, dialog, R.string.server_backup,
                    () -> startActivity(webIntent().putExtra(ServerWebActivity.BACKUPS, true)));
            menuAction(panel, dialog, R.string.server_dashboard,
                    () -> startActivity(webIntent().putExtra(ServerWebActivity.DASHBOARD, true)));
        }
        menuAction(panel, dialog, R.string.diagnostic, this::diagnostics);
        menuAction(panel, dialog, R.string.server_lan, this::changeLanAccess);
        menuAction(panel, dialog, R.string.server_advanced, this::selectPort);
        menuAction(panel, dialog, R.string.server_checkpoint,
                () -> confirm(R.string.server_checkpoint, R.string.server_checkpoint_confirm,
                        R.string.save, () -> request(CHECKPOINT)));
        menuAction(panel, dialog, R.string.server_update_prepare, () -> request(STAGE_UPDATE));
        menuAction(panel, dialog, R.string.server_update_apply,
                () -> confirm(R.string.server_update_apply, R.string.server_update_confirm,
                        R.string.server_update_apply, () -> request(APPLY_UPDATE)));
        menuAction(panel, dialog, R.string.server_remove,
                () -> confirm(R.string.server_remove, R.string.server_remove_confirm,
                        R.string.server_remove, () -> request(REMOVE)));
        panel.action(R.string.close, view -> dialog.dismiss());
        panel.showDialog(dialog);
    }

    private void menuAction(NordicPanel panel, android.app.Dialog dialog, int label, Runnable action) {
        panel.action(label, view -> {
            dialog.dismiss();
            action.run();
        });
    }

    private void confirm(int title, int description, int label, Runnable action) {
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this, title, true);
        panel.status().setText(description);
        menuAction(panel, dialog, label, action);
        panel.action(R.string.cancel, view -> dialog.dismiss());
        panel.showDialog(dialog);
    }

    private void selectPort() {
        var field = new android.widget.EditText(this);
        field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        field.setText(String.format(java.util.Locale.ROOT, "%d", serverPort));
        field.setContentDescription(getString(R.string.server_port));
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this, R.string.server_advanced, true);
        panel.status().setText(R.string.server_port_description);
        field.setTextColor(0xff262832);
        panel.content.addView(field);
        panel.action(R.string.save, view -> {
            try {
                int port = Integer.parseInt(field.getText().toString());
                if (port < 1024 || port > 65535) throw new NumberFormatException();
                requestedPort = port;
                dialog.dismiss();
                request(CHANGE_PORT);
            } catch (NumberFormatException exception) {
                field.setError(getString(R.string.server_port_invalid));
            }
        });
        panel.action(R.string.cancel, view -> dialog.dismiss());
        panel.showDialog(dialog);
    }

    private void changeLanAccess() {
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this, R.string.server_lan, true);
        panel.status().setText(R.string.server_lan_confirm);
        menuAction(panel, dialog, R.string.server_lan_enable, () -> request(ENABLE_LAN));
        menuAction(panel, dialog, R.string.server_lan_disable, () -> request(DISABLE_LAN));
        panel.action(R.string.cancel, view -> dialog.dismiss());
        panel.showDialog(dialog);
    }

    private void exportDiagnostics() {
        try {
            diagnosticDocument.launch("home-runtime-servidor.txt");
        } catch (android.content.ActivityNotFoundException exception) {
            message.setText(R.string.diagnostics_export_error);
        }
    }

    private void diagnostics() {
        var dialog = new android.app.Dialog(this);
        var panel = new NordicPanel(this, R.string.diagnostic, true);
        panel.status().setText(R.string.diagnostics_summary);
        menuAction(panel, dialog, R.string.diagnostics_share,
                () -> Diagnostics.share(this, worker, result -> message.setText(result)));
        menuAction(panel, dialog, R.string.diagnostics_export, this::exportDiagnostics);
        panel.action(R.string.close, view -> dialog.dismiss());
        panel.showDialog(dialog);
    }

    private void request(int action) {
        if (pending != 0) return;
        activationAction = 0;
        if (!Shizuku.pingBinder()) {
            message.setText(R.string.server_shizuku_required);
            Intent shizuku = getPackageManager().getLaunchIntentForPackage(ShizukuSetup.PACKAGE);
            if (shizuku != null) {
                confirm(R.string.server_shizuku_title, R.string.server_shizuku_steps,
                        R.string.server_shizuku_open, () -> {
                            activationAction = action;
                            startActivity(shizuku);
                        });
            } else {
                companionInstallAction = action;
                installBundledShizuku();
            }
            return;
        }
        try {
            if (Shizuku.getUid() != 2000) {
                message.setText(R.string.server_shell_required);
                return;
            }
            if (runtime != null) {
                execute(action);
                return;
            }
            pending = action;
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) bind();
            else Shizuku.requestPermission(REQUEST_SHIZUKU);
        } catch (RuntimeException exception) {
            showUnavailable();
        }
    }

    private void installBundledShizuku() {
        try {
            if (!getPackageManager().canRequestPackageInstalls()) {
                returningFromInstallSettings = true;
                startActivity(ShizukuSetup.allowPackageInstall(this));
                return;
            }
        } catch (android.content.ActivityNotFoundException exception) {
            returningFromInstallSettings = false;
            companionInstallAction = 0;
            message.setText(R.string.server_install_permission_error);
            return;
        }
        setBusy(true);
        startupDiagnostics.setVisibility(View.GONE);
        message.setText(R.string.server_preparing);
        worker.execute(() -> {
            try {
                Intent install = ShizukuSetup.prepareInstaller(this);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    setBusy(false);
                    try {
                        returningFromCompanionInstall = true;
                        startActivity(install);
                    } catch (android.content.ActivityNotFoundException exception) {
                        returningFromCompanionInstall = false;
                        companionInstallAction = 0;
                        message.setText(R.string.server_install_permission_error);
                    }
                });
            } catch (java.io.IOException exception) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    setBusy(false);
                    companionInstallAction = 0;
                    message.setText(R.string.server_bundled_permission_error);
                });
            }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (configured) {
            worker.execute(() -> {
                int status = RuntimeHealth.setupStatus(serverPort);
                runOnUiThread(() -> {
                    if (!isDestroyed() && configured) {
                        updateMaintenance(status);
                        if (start.isEnabled()) {
                            open.setVisibility(status == 0 ? View.GONE : View.VISIBLE);
                            start.setVisibility(status == 0 ? View.VISIBLE : View.GONE);
                            if (status != 0) message.setText(R.string.server_ready);
                            else if (pending == 0 && message.getText().equals(getText(R.string.server_intro))) {
                                message.setText(Shizuku.pingBinder()
                                        ? R.string.server_stopped : R.string.server_shizuku_required);
                                start.requestFocus();
                            }
                        }
                    }
                });
            });
        }
        if (returningFromInstallSettings) {
            returningFromInstallSettings = false;
            if (getPackageManager().canRequestPackageInstalls()) installBundledShizuku();
            else companionInstallAction = 0;
        } else if (returningFromCompanionInstall) {
            returningFromCompanionInstall = false;
            int action = companionInstallAction;
            companionInstallAction = 0;
            if (action != 0 && getPackageManager().getLaunchIntentForPackage(ShizukuSetup.PACKAGE) != null) {
                request(action);
            }
        } else {
            resumeActivation();
        }
    }

    private void resumeActivation() {
        if (activationAction != 0 && Shizuku.pingBinder()) {
            int action = activationAction;
            activationAction = 0;
            request(action);
        }
    }

    private void updateMaintenance(int status) {
        if (status != 0) {
            onboardingComplete = status == 200;
            getPreferences(MODE_PRIVATE).edit().putBoolean("ha_onboarding_complete", onboardingComplete).apply();
        }
        heading.setText(configured ? R.string.app_name : R.string.server_settings_title);
        open.setText(onboardingComplete ? R.string.setup_open_home : R.string.server_open);
        maintenance.setVisibility(onboardingComplete && start.isEnabled() ? View.VISIBLE : View.GONE);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("install_settings", returningFromInstallSettings);
        state.putBoolean("companion_install", returningFromCompanionInstall);
        state.putInt("activation_action", activationAction);
        state.putInt("companion_install_action", companionInstallAction);
        state.putInt("requested_port", requestedPort);
        super.onSaveInstanceState(state);
    }

    private void bind() {
        if (pending != 0) message.setText(R.string.server_preparing);
        try {
            Shizuku.bindUserService(serviceArgs, connection);
            bound = true;
        } catch (RuntimeException exception) {
            showUnavailable();
        }
    }

    private void setBusy(boolean busy) {
        start.setEnabled(!busy);
        start.setVisibility(busy ? View.GONE : View.VISIBLE);
        maintenance.setEnabled(!busy);
        updateMaintenance(0);
        open.setEnabled(!busy);
    }

    private String lanAddress() {
        var connectivity = getSystemService(android.net.ConnectivityManager.class);
        if (connectivity == null) return "";
        var network = connectivity.getActiveNetwork();
        if (network == null) return "";
        var capabilities = connectivity.getNetworkCapabilities(network);
        var properties = connectivity.getLinkProperties(network);
        if (capabilities == null || properties == null
                || capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)
                || (!capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                && !capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET))) return "";
        for (var link : properties.getLinkAddresses()) {
            var address = link.getAddress();
            if (address instanceof java.net.Inet4Address && address.isSiteLocalAddress()) {
                return address.getHostAddress();
            }
        }
        return "";
    }

    private void execute(int action) {
        IRuntimeService service = runtime;
        if (service == null) return;
        setBusy(true);
        boolean launching = action == START || action == RESTART
                || action == ENABLE_LAN || action == DISABLE_LAN || action == OBSERVE
                || action == CHANGE_PORT || action == CHECKPOINT || action == STAGE_UPDATE || action == APPLY_UPDATE;
        message.setText(launching ? R.string.server_preparing : R.string.server_working);
        Diagnostics.record(this, "operation_start type=" + action);
        if (launching) watchStages(service);
        int selectedPort = requestedPort;
        int previousPort = serverPort;
        worker.execute(() -> {
            String result;
            boolean ready = false;
            int currentPort = previousPort;
            try {
                String address = lanAddress();
                result = switch (action) {
                    case START -> service.start(address);
                    case OBSERVE -> service.awaitStartup();
                    case RESTART -> service.restart(address);
                    case STOP -> service.stop();
                    case REMOVE -> service.remove();
                    case ENABLE_LAN -> service.setLanAccess(true, address);
                    case DISABLE_LAN -> service.setLanAccess(false, address);
                    case CHANGE_PORT -> service.setPort(selectedPort, address);
                    case CHECKPOINT -> service.createCheckpoint(address);
                    case STAGE_UPDATE -> service.hasCoreUpdate() ? service.stageCoreUpdate()
                            : getString(R.string.server_update_unavailable);
                    case APPLY_UPDATE -> service.applyCoreUpdate(address);
                    default -> throw new IllegalArgumentException("Acción desconocida.");
                };
                if ((action == CHANGE_PORT || action == CHECKPOINT || action == STAGE_UPDATE || action == APPLY_UPDATE)
                        && !result.isEmpty() && service.isReady()) {
                    ready = true;
                    currentPort = service.port();
                } else if (launching && result.isEmpty()) {
                    long deadline = SystemClock.elapsedRealtime() + 180_000;
                    boolean running;
                    do {
                        running = service.isRunning();
                        ready = running && service.isReady();
                        if (!ready && running) Thread.sleep(1500);
                    } while (!ready && running && SystemClock.elapsedRealtime() < deadline);
                    if (ready) currentPort = service.port();
                    if (ready && action == ENABLE_LAN) {
                        result = getString(R.string.server_lan_success, "http://" + address + ":" + currentPort);
                    } else if (ready && action == CHANGE_PORT) {
                        result = getString(R.string.server_port_changed, currentPort);
                    } else if (ready && action == CHECKPOINT) {
                        result = getString(R.string.server_checkpoint_saved);
                    } else if (ready) result = getString(R.string.server_ready);
                    else result = getString(running ? R.string.server_not_ready : R.string.server_exited);

                }
            } catch (RemoteException | RuntimeException exception) {
                android.util.Log.e(Diagnostics.TAG, "service_operation_failed type=" + action, exception);
                result = getString(R.string.server_disconnected);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return;
            }
            String text = result;
            boolean openWhenReady = ready;
            int activePort = currentPort;
            int setupStatus = ready ? RuntimeHealth.setupStatus(activePort) : 0;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                stopWatchingStages();
                Diagnostics.record(this, "operation_finished type=" + action + " ready=" + openWhenReady);
                setBusy(false);
                message.setText(text);
                open.setVisibility(openWhenReady ? View.VISIBLE : View.GONE);
                if (openWhenReady) {
                    boolean showInitialSetup = !configured || (action == START && setupStatus == 302);
                    configured = true;
                    serverPort = activePort;
                    getPreferences(MODE_PRIVATE).edit().putBoolean("setup_complete", true)
                            .putInt("server_port", serverPort).apply();
                    start.setText(R.string.server_resume);
                    start.setVisibility(View.GONE);
                    updateMaintenance(setupStatus);
                    open.requestFocus();
                    setResult(RESULT_OK, new Intent().putExtra("server_port", serverPort));
                    if (hasWindowFocus()) {
                        if (requestedDevices) startActivity(webIntent().putExtra(ServerWebActivity.DEVICES, true));
                        else if (requestedCamera != null) {
                            startActivity(webIntent().putExtra(ServerWebActivity.CAMERA, requestedCamera));
                        }
                        else if (requestedOpen) startActivity(webIntent().putExtra(ServerWebActivity.DASHBOARD, true));
                        else if (showInitialSetup) openHome();
                        requestedDevices = false;
                        requestedCamera = null;
                        requestedOpen = false;
                    }
                } else {
                    if (launching && !onboardingComplete) startupDiagnostics.setVisibility(View.VISIBLE);
                    if (action == REMOVE && text.equals(getString(R.string.server_removed))) {
                        configured = false;
                        onboardingComplete = false;
                        serverPort = RuntimeInstaller.PORT;
                        getPreferences(MODE_PRIVATE).edit().remove("setup_complete")
                                .remove("ha_onboarding_complete").remove("server_port").apply();
                        start.setText(R.string.server_install);
                        updateMaintenance(0);
                    }
                    start.requestFocus();
                }
            });
        });
    }

    private void watchStages(IRuntimeService service) {
        progress.setVisibility(View.VISIBLE);
        loggedStage = -1;
        progressTask = progressWorker.scheduleWithFixedDelay(() -> {
            try {
                int phase = service.stage();
                int percentage = phase == 2 || phase == RuntimeInstaller.DOWNLOADING_CORE
                        ? service.progressPercent() : -1;
                runOnUiThread(() -> {
                    if (isDestroyed() || progressTask == null) return;
                    if (loggedStage != phase) {
                        loggedStage = phase;
                        stageStarted = SystemClock.elapsedRealtime();
                        Diagnostics.record(this, "installation_phase=" + phase);
                    }
                    String label = switch (phase) {
                        case 1 -> getString(R.string.server_compatibility);
                        case 2 -> getString(R.string.server_preparing_percent, percentage);
                        case RuntimeInstaller.DOWNLOADING_CORE -> getString(R.string.server_downloading_percent, percentage);
                        case 3 -> getString(R.string.server_installing_image_elapsed,
                                android.text.format.DateUtils.formatElapsedTime(
                                        (SystemClock.elapsedRealtime() - stageStarted) / 1000));
                        case 4 -> getString(R.string.server_waiting);
                        case 5 -> getString(R.string.server_creating_instance);
                        default -> getString(R.string.server_preparing);
                    };
                    boolean indeterminate = percentage < 0;
                    if (progress.isIndeterminate() != indeterminate) {
                        progress.setVisibility(View.INVISIBLE);
                        progress.setIndeterminate(indeterminate);
                        progress.setVisibility(View.VISIBLE);
                    }
                    if (!indeterminate) progress.setProgressCompat(percentage, true);
                    if (!label.contentEquals(message.getText())) message.setText(label);
                });
            } catch (RemoteException | RuntimeException ignored) {
                // The operation reports its own failure.
            }
        }, 0, 1000, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    private void stopWatchingStages() {
        if (progressTask != null) {
            progressTask.cancel(true);
            progressTask = null;
        }
        progress.setVisibility(View.GONE);
    }

    private void showUnavailable() {
        pending = 0;
        message.setText(R.string.server_disconnected);
    }

    @Override protected void onDestroy() {
        Shizuku.removeBinderReceivedListener(activationListener);
        Shizuku.removeRequestPermissionResultListener(permissionListener);
        if (bound && Shizuku.pingBinder()) {
            try {
                Shizuku.unbindUserService(serviceArgs, connection, false);
            } catch (RuntimeException ignored) {
                // Shizuku can stop between ping and unbind.
            }
        }
        stopWatchingStages();
        progressWorker.shutdownNow();
        worker.shutdownNow();
        super.onDestroy();
    }
}
