package org.homeruntime.tv;

import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;
import java.io.IOException;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.json.JSONException;

final class DevicePairing {
    private final HomeActivity activity;
    private final HomeAssistant connection;
    private final Executor worker;
    private final BooleanSupplier connected;
    private final Runnable back;
    private final Consumer<Runnable> integrations;
    private final Consumer<Runnable> devices;

    DevicePairing(HomeActivity activity, HomeAssistant connection, Executor worker,
                  BooleanSupplier connected, Runnable back, Consumer<Runnable> integrations,
                  Consumer<Runnable> devices) {
        this.activity = activity;
        this.connection = connection;
        this.worker = worker;
        this.connected = connected;
        this.back = back;
        this.integrations = integrations;
        this.devices = devices;
    }

    void show() {
        var panel = screen(R.string.home_add_device, back);
        var status = status(panel);
        status.setText(connection == null ? R.string.setup_required : R.string.checking);
        var grid = new android.widget.LinearLayout(activity);
        grid.setOrientation(android.widget.LinearLayout.VERTICAL);
        panel.content.addView(grid);
        showChoices(panel, grid, null);
        panel.showFullPage();
        if (connection == null) return;
        worker.execute(() -> {
            HomeAssistant.PairingSupport support;
            try {
                support = connection.pairingSupport();
            } catch (IOException | JSONException error) {
                activity.runOnUiThread(() -> {
                    if (visible(status)) status.setText(R.string.home_pair_capabilities_failed);
                });
                return;
            }
            activity.runOnUiThread(() -> {
                if (!visible(status)) return;
                boolean canPair = support.zha() || support.mqtt() || support.matter();
                status.setVisibility(canPair ? android.view.View.GONE : android.view.View.VISIBLE);
                if (!canPair) status.setText(R.string.home_pair_no_radios);
                showChoices(panel, grid, support);
            });
        });
    }

    private void showChoices(NordicPanel panel, android.widget.LinearLayout grid,
                             HomeAssistant.PairingSupport support) {
        var choices = new java.util.ArrayList<PairingChoice>();
        if (support != null) {
            if (support.zha()) choices.add(new PairingChoice(R.string.home_pair_zha, this::showZha));
            if (support.mqtt()) choices.add(new PairingChoice(R.string.home_pair_zigbee_mqtt, this::showMqtt));
            if (support.matter()) choices.add(new PairingChoice(R.string.home_pair_matter_thread, this::showMatter));
        }
        if (connection != null) choices.add(new PairingChoice(R.string.home_integrations, () -> integrations.accept(this::show)));
        choices.add(new PairingChoice(R.string.setup_guide_back, back));
        panel.showMenuTiles(grid, choices, choice -> activity.getString(choice.label()), choice -> choice.open().run());
        var firstRow = (android.widget.LinearLayout) grid.getChildAt(0);
        firstRow.getChildAt(0).requestFocus();
    }

    private record PairingChoice(int label, Runnable open) {}

    private void showZha() {
        var panel = screen(R.string.home_pair_zha, this::show);
        var status = status(panel);
        status.setText(R.string.home_pair_zigbee_ready);
        panel.action(R.string.home_pair_zigbee, view -> run((Button) view, status, connection::startZigbeePairing,
                R.string.home_pair_zigbee_open, R.string.home_pair_zigbee_failed));
        end(panel);
    }

    private void showMqtt() {
        var panel = screen(R.string.home_pair_zigbee_mqtt, this::show);
        var status = status(panel);
        status.setText(R.string.home_pair_zigbee_mqtt_hint);
        var topic = field(panel, R.string.home_pair_zigbee_topic);
        topic.setText("zigbee2mqtt");
        panel.action(R.string.home_pair_zigbee, view -> {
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
        var panel = screen(R.string.home_pair_matter_thread, this::show);
        var status = status(panel);
        status.setText(R.string.home_pair_matter_on_network);
        var code = field(panel, R.string.home_pair_matter_code);
        code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(256)});
        code.setSaveEnabled(false);
        code.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        if (!activity.isTvClient() && activity.getPackageManager()
                .hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY)) {
            panel.action(R.string.home_pair_scan_qr, view -> {
                var options = new GmsBarcodeScannerOptions.Builder()
                        .setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build();
                view.setEnabled(false);
                GmsBarcodeScanning.getClient(activity, options).startScan().addOnCompleteListener(result -> {
                    if (!visible(status)) return;
                    view.setEnabled(true);
                    if (result.isCanceled()) return;
                    if (!result.isSuccessful()) {
                        status.setText(R.string.home_pair_scan_failed);
                        return;
                    }
                    String value = HomeAssistant.matterCode(result.getResult().getRawValue());
                    if (value.isEmpty()) {
                        status.setText(R.string.home_pair_matter_invalid);
                        return;
                    }
                    code.setError(null);
                    code.setText(value);
                    status.setText(R.string.home_pair_matter_on_network);
                });
            });
        }
        panel.action(R.string.home_pair_matter_join, view -> {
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
        end(panel);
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

    private void end(NordicPanel panel) {
        var links = new android.widget.LinearLayout(activity);
        var position = new android.widget.LinearLayout.LayoutParams(-1, -2);
        position.topMargin = Math.round(8 * activity.getResources().getDisplayMetrics().density);
        panel.content.addView(links, position);
        panel.compactAction(links, R.string.devices_section, view -> devices.accept(this::show));
        panel.compactAction(links, R.string.setup_guide_back, view -> show());
        panel.showFullPage();
    }

    @FunctionalInterface
    private interface PairingCall {
        void run() throws IOException, JSONException;
    }

    private void run(Button button, TextView status, PairingCall call, int success, int failure) {
        button.setEnabled(false);
        status.setText(R.string.home_pair_pending);
        worker.execute(() -> {
            int outcome = failure;
            try {
                if (connected.getAsBoolean()) {
                    call.run();
                    outcome = success;
                }
            } catch (IOException | JSONException error) {
                Diagnostics.record(activity, "accessory_pairing_unconfirmed");
            }
            int message = outcome;
            activity.runOnUiThread(() -> {
                if (!visible(status)) return;
                status.setText(message);
                button.setEnabled(true);
            });
        });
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
