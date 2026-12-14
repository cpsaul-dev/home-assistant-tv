package org.casa.runtimecore;

import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.AtomicFile;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;

/** A passive advertisement receiver for Home Assistant. */
final class BleAdvertisements extends ScanCallback {
    static final String ENABLED = "ble_advertisements";
    static final String SNAPSHOT = ".casa-ble-advertisements.json";
    private static final String TAG = "CasaBluetooth";
    private static final ParcelUuid XIAOMI_SERVICE =
            ParcelUuid.fromString("0000fe95-0000-1000-8000-00805f9b34fb");
    private static final int MAX_DEVICES = 64;
    private static final long FLUSH_MS = 10_000;
    private final Context context;
    private final AtomicFile output;
    private final java.nio.file.Path gattEndpoint;
    private final Handler callbacks = new Handler(Looper.getMainLooper());
    private final LinkedHashMap<String, JSONObject> pending = new LinkedHashMap<>();
    private BluetoothLeScanner scanner;
    private AndroidGattBridge gatt;
    private boolean closed;
    private boolean published;
    private boolean kettleSeen;
    private final ScanCallback xiaomiScan = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult result) {
            BleAdvertisements.this.onScanResult(type, result);
        }

        @Override public void onScanFailed(int code) {
            Log.w(TAG, "xiaomi_background_scan_failed=" + code);
        }
    };

    BleAdvertisements(Context context, File config) {
        this.context = context;
        output = new AtomicFile(new File(config, SNAPSHOT));
        gattEndpoint = new File(config, AndroidGattBridge.ENDPOINT).toPath();
    }

    void start() {
        callbacks.post(() -> {
            if (closed) return;
            try {
                var manager = context.getSystemService(BluetoothManager.class);
                var adapter = manager == null ? null : manager.getAdapter();
                if (adapter == null || (scanner = adapter.getBluetoothLeScanner()) == null) {
                    Log.i(TAG, "Bluetooth unavailable");
                    return;
                }
                try {
                    gatt = new AndroidGattBridge(context, adapter, gattEndpoint);
                    Log.i(TAG, "gatt_bridge_ready");
                } catch (IOException | JSONException error) {
                    Log.w(TAG, "gatt_bridge_start_failed=" + error.getClass().getSimpleName());
                }
                var settings = new ScanSettings.Builder()
                        .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build();
                scanner.startScan(List.of(), settings, this);
                callbacks.postDelayed(flush, FLUSH_MS);
                // Android suspends unfiltered scans when the display is off.
                // Match MiBeacon service data while keeping broad discovery when it is on.
                var xiaomi = new ScanFilter.Builder()
                        .setServiceData(XIAOMI_SERVICE, new byte[2], new byte[2]).build();
                scanner.startScan(List.of(xiaomi), settings, xiaomiScan);
                Log.i(TAG, "advertisements_scanners_started");
            } catch (IllegalStateException | SecurityException error) {
                Log.w(TAG, "Bluetooth scanning could not start", error);
            }
        });
    }

    @Override public void onScanResult(int callbackType, ScanResult result) {
        if (closed) return;
        ScanRecord record = result.getScanRecord();
        if (record == null) return;
        byte[] beacon = record.getServiceData(XIAOMI_SERVICE);
        if (!kettleSeen && beacon != null && beacon.length >= 4
                && ((beacon[2] & 255) | ((beacon[3] & 255) << 8)) == 275) {
            kettleSeen = true;
            Log.i(TAG, "xiaomi_kettle_product_275_seen");
        }
        String address = result.getDevice().getAddress();
        boolean connectable = result.isConnectable() && gatt != null;
        if (connectable) gatt.saw(address);
        if (!pending.containsKey(address) && pending.size() >= MAX_DEVICES) return;
        try {
            var services = new JSONObject();
            var serviceData = record.getServiceData();
            if (serviceData != null) {
                for (var entry : serviceData.entrySet()) {
                    services.put(entry.getKey().toString(), hex(entry.getValue()));
                }
            }
            var makers = new JSONObject();
            var manufacturer = record.getManufacturerSpecificData();
            for (int i = 0; manufacturer != null && i < manufacturer.size(); i++) {
                makers.put(Integer.toString(manufacturer.keyAt(i)), hex(manufacturer.valueAt(i)));
            }
            var uuids = new JSONArray();
            if (record.getServiceUuids() != null) {
                for (var uuid : record.getServiceUuids()) uuids.put(uuid.toString());
            }
            pending.put(address, new JSONObject()
                    .put("address", address)
                    .put("rssi", result.getRssi())
                    .put("connectable", connectable)
                    .put("name", record.getDeviceName())
                    .put("uuids", uuids)
                    .put("services", services)
                    .put("manufacturers", makers));
        } catch (JSONException error) {
            Log.w(TAG, "Invalid Bluetooth advertisement");
        }
    }

    @Override public void onScanFailed(int code) {
        Log.w(TAG, "Bluetooth scan failed with code " + code);
    }

    private final Runnable flush = new Runnable() {
        @Override public void run() {
            if (closed) return;
            if (!pending.isEmpty()) {
                var batch = new JSONArray(pending.values()).toString().getBytes(StandardCharsets.UTF_8);
                pending.clear();
                FileOutputStream stream = null;
                try {
                    stream = output.startWrite();
                    stream.write(batch);
                    output.finishWrite(stream);
                    if (!published) {
                        published = true;
                        Log.i(TAG, "advertisements_forwarding");
                    }
                } catch (IOException error) {
                    if (stream != null) output.failWrite(stream);
                    Log.w(TAG, "Could not publish Bluetooth advertisements", error);
                }
            }
            callbacks.postDelayed(this, FLUSH_MS);
        }
    };

    void stop() {
        callbacks.post(() -> {
            closed = true;
            callbacks.removeCallbacks(flush);
            if (scanner != null) {
                stopScan(this);
                stopScan(xiaomiScan);
            }
            if (gatt != null) {
                gatt.close();
                gatt = null;
            }
            pending.clear();
            output.delete();
        });
    }

    private void stopScan(ScanCallback callback) {
        try {
            scanner.stopScan(callback);
        } catch (IllegalStateException | SecurityException error) {
            Log.w(TAG, "Could not stop Bluetooth scan", error);
        }
    }

    private static String hex(byte[] value) {
        char[] text = new char[value.length * 2];
        for (int i = 0; i < value.length; i++) {
            text[2 * i] = Character.forDigit((value[i] & 0xff) >>> 4, 16);
            text[2 * i + 1] = Character.forDigit(value[i] & 0xf, 16);
        }
        return new String(text);
    }
}
