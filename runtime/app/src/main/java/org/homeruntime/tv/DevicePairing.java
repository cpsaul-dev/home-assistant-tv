package org.homeruntime.tv;

import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import java.io.IOException;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import org.json.JSONException;

final class DevicePairing {
    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final Executor worker;
    private final Executor matterWorker;
    private final BooleanSupplier connected;
    private final Runnable back;
    private PairingResults results;

    DevicePairing(HomeActivity activity, HomeAssistant connection, Executor worker, Executor matterWorker,
                  BooleanSupplier connected, Runnable back) {
        this.activity = activity;
        this.connection = connection;
        this.worker = worker;
        this.matterWorker = matterWorker;
        this.connected = connected;
        this.back = back;
    }

    void show() {
        var panel = screen(R.string.home_add_device, back);
        var zigbee = panel.action(R.string.home_protocol_zigbee, view -> showZigbee());
        panel.roomIcon(zigbee, R.drawable.ic_protocol_zigbee);
        var matter = panel.action(R.string.home_protocol_matter, view -> checkMatter());
        panel.roomIcon(matter, R.drawable.ic_protocol_matter);
        var bluetooth = panel.action(R.string.home_protocol_bluetooth, view -> showBluetooth());
        panel.roomIcon(bluetooth, R.drawable.ic_protocol_bluetooth);
        registry(panel);
        panel.navigationAction(R.string.setup_guide_back, view -> back.run());
        panel.showFullPage();
        zigbee.requestFocus();
    }

    void showZigbee() {
        checkSupport(R.string.home_protocol_zigbee, (panel, message, support) -> {
            if (support.zha() && !support.mqtt()) showZha();
            else if (!support.zha() && support.mqtt()) showMqtt();
            else if (support.zha()) {
                message.setVisibility(android.view.View.GONE);
                panel.action(R.string.home_pair_zha, view -> showZha());
                panel.action(R.string.home_pair_zigbee_mqtt, view -> showMqtt());
                panel.navigationAction(R.string.setup_guide_back, view -> back.run());
            } else message.setText(R.string.home_pair_zigbee_unavailable);
        });
    }

    void checkMatter() {
        checkSupport(R.string.home_protocol_matter, (panel, message, support) -> {
            if (support.matter()) showMatter();
            else {
                Diagnostics.record(activity, "matter_integration_unavailable");
                message.setText(R.string.home_pair_matter_unavailable);
            }
        });
    }

    private interface PairingResult {
        void show(NordicPanel panel, TextView message, HomeAssistant.PairingSupport support);
    }

    private void checkSupport(int title, PairingResult result) {
        var panel = screen(title, back);
        var message = status(panel);
        message.setText(connection == null ? R.string.setup_required : R.string.checking);
        var backButton = panel.navigationAction(R.string.setup_guide_back, view -> back.run());
        panel.showFullPage();
        if (connection == null) return;
        worker.execute(() -> {
            try {
                var support = connection.pairingSupport();
                activity.runOnUiThread(() -> {
                    if (visible(message)) {
                        result.show(panel, message, support);
                        if (message.getVisibility() == android.view.View.GONE) backButton.setVisibility(android.view.View.GONE);
                    }
                });
            } catch (IOException | JSONException failure) {
                Diagnostics.record(activity, HomeSocket.pairingFailure(failure));
                activity.runOnUiThread(() -> {
                    if (visible(message)) message.setText(R.string.home_pair_capabilities_failed);
                });
            }
        });
    }

    void showBluetooth() {
        var panel = screen(R.string.home_protocol_bluetooth, back);
        var message = status(panel);
        message.setText(connection == null ? R.string.setup_required : R.string.checking);
        var list = new android.widget.LinearLayout(activity);
        list.setOrientation(android.widget.LinearLayout.VERTICAL);
        panel.content.addView(list);
        if (connection != null) panel.primaryAction(R.string.home_pair_bluetooth_refresh, view -> showBluetooth());
        registry(panel);
        panel.navigationAction(R.string.setup_guide_back, view -> back.run());
        panel.showFullPage();
        if (connection == null) return;
        worker.execute(() -> {
            try {
                var discovered = connection.bluetoothDiscoveries();
                activity.runOnUiThread(() -> {
                    if (!visible(message)) return;
                    if (discovered.isEmpty()) message.setText(R.string.home_pair_bluetooth_empty);
                    else message.setVisibility(android.view.View.GONE);
                    panel.showMenuTiles(list, discovered, HomeAssistant.BluetoothDiscovery::label,
                            device -> new IntegrationSetup(activity, connection, worker, this::showBluetooth)
                                    .openDiscovery(device.id()));
                });
            } catch (IOException | JSONException failure) {
                Diagnostics.record(activity, HomeSocket.pairingFailure(failure));
                activity.runOnUiThread(() -> {
                    if (visible(message)) message.setText(R.string.home_pair_bluetooth_failed);
                });
            }
        });
    }

    private void showZha() {
        var panel = screen(R.string.home_pair_zha, back);
        var status = status(panel);
        status.setText(R.string.home_pair_zigbee_ready);
        panel.primaryAction(R.string.home_pair_zigbee, view -> run((Button) view, status, connection::startZigbeePairing,
                R.string.home_pair_zigbee_open, R.string.home_pair_zigbee_failed));
        end(panel);
    }

    private void showMqtt() {
        var panel = screen(R.string.home_pair_zigbee_mqtt, back);
        var status = status(panel);
        status.setText(R.string.home_pair_zigbee_mqtt_hint);
        var topic = field(panel, R.string.home_pair_zigbee_topic);
        topic.setText(R.string.home_pair_zigbee_default_topic);
        panel.primaryAction(R.string.home_pair_zigbee, view -> {
            String base = topic.getText().toString().trim();
            if (!HomeAssistant.validZigbeeTopic(base)) {
                topic.setError(activity.getString(R.string.home_pair_zigbee_topic_invalid));
                topic.requestFocus();
                return;
            }
            run((Button) view, status, () -> connection.startZigbeeMqttPairing(base),
                    R.string.home_pair_zigbee_open, R.string.home_pair_zigbee_mqtt_failed);
        });
        end(panel);
    }

    private void showMatter() {
        if (activity.isTvClient()) {
            showMatter("");
            return;
        }
        var panel = screen(R.string.home_pair_matter_thread, back);
        var status = status(panel);
        status.setText(R.string.matter_new_info);
        panel.primaryAction(R.string.matter_new_device, view -> activity.commissionNewMatter(connection, status, view, results));
        panel.action(R.string.matter_shared_device, view -> showMatter(""));
        end(panel);
    }

    void showMatter(String scannedCode) {
        var panel = screen(R.string.home_pair_matter_thread, activity.isTvClient() ? back : this::showMatter);
        var status = status(panel);
        status.setText(R.string.home_pair_matter_on_network);
        var code = field(panel, R.string.home_pair_matter_code);
        code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(256)});
        code.setSaveEnabled(false);
        code.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        code.setText(HomeAssistant.matterCode(scannedCode));
        if (!activity.isTvClient() && activity.getPackageManager()
                .hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY)) {
            panel.action(R.string.home_pair_scan_qr, view -> {
                view.setEnabled(false);
                activity.scanMatterQr((value, error) -> {
                    if (!visible(status)) return;
                    view.setEnabled(true);
                    if (error != 0) {
                        status.setText(error);
                        return;
                    }
                    if (value.isEmpty()) return;
                    code.setError(null);
                    code.setText(value);
                    status.setText(R.string.home_pair_matter_on_network);
                });
            });
        }
        panel.primaryAction(R.string.home_pair_matter_join, view -> {
            String value = HomeAssistant.matterCode(code.getText().toString());
            if (value.isEmpty()) {
                code.setError(activity.getString(R.string.home_pair_matter_invalid));
                code.requestFocus();
                return;
            }
            code.setText("");
            run((Button) view, status, () -> connection.pairMatterOnNetwork(value),
                    R.string.home_pair_matter_joined, R.string.home_pair_matter_failed);
        });
        registry(panel);
        panel.navigationAction(R.string.setup_guide_back,
                view -> { if (activity.isTvClient()) back.run(); else showMatter(); });
        panel.showFullPage();
    }

    private NordicPanel screen(int title, Runnable previous) {
        activity.setPanelBack(previous);
        return new NordicPanel(activity, title);
    }

    private EditText field(NordicPanel panel, int label) {
        var value = new EditText(activity);
        value.setSingleLine(true);
        value.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        value.setHint(label);
        panel.fullPageInput(value);
        return value;
    }

    private void registry(NordicPanel panel) {
        results = new PairingResults(activity, connection, worker, panel, back);
    }

    private void end(NordicPanel panel) {
        registry(panel);
        panel.navigationAction(R.string.setup_guide_back, view -> back.run());
        panel.showFullPage();
    }

    @FunctionalInterface
    private interface PairingCall {
        void run() throws IOException, JSONException;
    }

    private void run(Button button, TextView status, PairingCall call, int success, int failure) {
        button.setEnabled(false);
        status.setText(R.string.home_pair_pending);
        boolean matter = success == R.string.home_pair_matter_joined;
        var target = results;
        Runnable attempt = () -> {
            var before = PairingResults.capture(activity, connection);
            int outcome = failure;
            try {
                if (connected.getAsBoolean()) {
                    Diagnostics.record(activity, matter ? "matter_shared_started" : "zigbee_pairing_started");
                    call.run();
                    Diagnostics.record(activity, matter ? "matter_shared_confirmed" : "zigbee_pairing_open");
                    outcome = success;
                } else Diagnostics.record(activity, "pairing_connection_changed");
            } catch (IOException | JSONException error) {
                Diagnostics.record(activity, HomeSocket.pairingFailure(error));
            }
            int message = outcome;
            activity.runOnUiThread(() -> {
                if (!visible(status)) return;
                status.setText(message);
                button.setEnabled(true);
                if (target != null) target.watch(before, !matter);
            });
        };
        try {
            (matter ? matterWorker : worker).execute(attempt);
        } catch (java.util.concurrent.RejectedExecutionException busy) {
            Diagnostics.record(activity, "pairing_already_running");
            status.setText(R.string.matter_in_progress);
            button.setEnabled(true);
        }
    }

    private TextView status(NordicPanel panel) {
        var label = panel.status();
        if (activity.savedBackdrop() != 0) panel.foregroundText(label);
        return label;
    }

    private boolean visible(TextView status) {
        return !activity.isDestroyed() && connected.getAsBoolean() && status.isAttachedToWindow();
    }
}
