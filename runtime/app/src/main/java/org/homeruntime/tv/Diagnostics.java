package org.homeruntime.tv;
import org.casa.diagnostics.TechnicalReports;

import android.app.ActivityManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;

final class Diagnostics {
    static final String TAG = "HomeRuntime";
    private static final String EVENTS = "diagnostics.log";
    private static final long JOURNAL_LIMIT = 48 * 1024;

    private Diagnostics() {}

    private static android.content.SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("diagnostics", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return preferences(context).getBoolean("local_events", true);
    }

    static synchronized void setEnabled(Context context, boolean enabled) {
        preferences(context).edit().putBoolean("local_events", enabled).apply();
        if (!enabled) context.deleteFile(EVENTS);
    }

    static synchronized void record(Context context, String event) {
        // Fixed event codes only; TechnicalReports drops anything that is not a short identifier.
        TechnicalReports.breadcrumb("hogar", event);
        switch (event) {
            case "push_response_failed","push_channel_interrupted","call_channel_interrupted","call_session_failed","fcm_notice_unavailable","fcm_setup_error","fcm_refresh_error","push_background_restricted" ->
                    TechnicalReports.report(TechnicalReports.Failure.CLIENT_PUSH, "push", event);
            case "pairing_timeout","pairing_rejected","pairing_socket_closed","pairing_dns_failed",
                    "pairing_auth_failed","pairing_tls_failed","accessory_pairing_unconfirmed",
                    "matter_android_setup_unavailable" -> TechnicalReports.report(TechnicalReports.Failure.CLIENT_PAIRING, "pairing", event);
            case "automation_operation_failed","automation_event_unconfirmed","device_command_unconfirmed",
                    "dashboard_api_unreachable","dashboard_snapshot_failed","state_subscription_interrupted",
                    "connection_unverified","home_room_sync_failed" ->
                    TechnicalReports.report(TechnicalReports.Failure.CLIENT_CONNECTION, "connection", event);
            default -> { }
        }
        if (!enabled(context)) return;
        Log.i(TAG, event);
        File file = new File(context.getFilesDir(), EVENTS);
        try {
            try (var stream = context.openFileOutput(EVENTS,
                    file.length() >= JOURNAL_LIMIT ? Context.MODE_PRIVATE : Context.MODE_APPEND)) {
                stream.write((Instant.now() + " " + event + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException exception) {
            Log.w(TAG, "event_log_unavailable");
        }
    }

    static ActivityResultLauncher<String> registerExport(ComponentActivity activity,
            java.util.concurrent.Executor worker, java.util.function.IntConsumer feedback) {
        return activity.registerForActivityResult(new ActivityResultContracts.CreateDocument("text/plain"), uri -> {
            if (uri == null) return;
            worker.execute(() -> {
                int result = R.string.diagnostics_saved;
                try {
                    writeReport(activity, uri);
                } catch (IOException | SecurityException exception) {
                    result = R.string.diagnostics_export_error;
                }
                int status = result;
                activity.runOnUiThread(() -> {
                    if (!activity.isDestroyed()) feedback.accept(status);
                });
            });
        });
    }

    private static synchronized void writeReport(Context context, Uri document) throws IOException {
        try (var output = context.getContentResolver().openOutputStream(document, "wt")) {
            if (output == null) throw new IOException("Destination unavailable");
            output.write(report(context).getBytes(StandardCharsets.UTF_8));
        }
    }

    static void share(ComponentActivity activity, java.util.concurrent.Executor worker,
                      java.util.function.IntConsumer feedback) {
        worker.execute(() -> {
            try {
                String text = report(activity);
                activity.runOnUiThread(() -> {
                    if (activity.isDestroyed()) return;
                    Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain");
                    share.putExtra(Intent.EXTRA_TEXT, text);
                    try {
                        activity.startActivity(Intent.createChooser(share,
                                activity.getText(R.string.diagnostics_share)));
                    } catch (ActivityNotFoundException | SecurityException exception) {
                        feedback.accept(R.string.diagnostics_share_error);
                    }
                });
            } catch (IOException | SecurityException exception) {
                activity.runOnUiThread(() -> {
                    if (!activity.isDestroyed()) feedback.accept(R.string.diagnostics_share_error);
                });
            }
        });
    }

    private static synchronized String report(Context context) throws IOException {
        StringBuilder report = new StringBuilder("Home Runtime\nPackage: ")
                .append(context.getPackageName()).append('\n');
        try {
            var application = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            report.append("Version: ").append(application.versionName).append(" (")
                    .append(androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(application))
                    .append(")\n");
        } catch (PackageManager.NameNotFoundException exception) {
            report.append("version_unavailable\n");
        }
        report.append("Android API ").append(Build.VERSION.SDK_INT).append("\nABIs: ")
                .append(String.join(", ", Build.SUPPORTED_ABIS)).append('\n');
        if (!enabled(context)) return report.toString();
        if (Build.VERSION.SDK_INT >= 30) {
            ActivityManager manager = context.getSystemService(ActivityManager.class);
            if (manager != null) {
                try {
                    for (var exit : manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 5)) {
                        report.append("exit ").append(Instant.ofEpochMilli(exit.getTimestamp()))
                                .append(" reason=").append(exit.getReason())
                                .append(" status=").append(exit.getStatus()).append('\n');
                    }
                } catch (SecurityException exception) {
                    report.append("exit_history_unavailable\n");
                }
            }
        }
        File file = new File(context.getFilesDir(), EVENTS);
        if (file.isFile()) report.append(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        return report.toString();
    }
}
