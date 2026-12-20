package org.casa.runtimecore;
import org.casa.diagnostics.TechnicalReports;

import android.content.ContentValues;
import android.content.Context;
import android.provider.MediaStore;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

final class ServerDiagnostics {
    private static final long MAX_BYTES = 128 * 1024;
    private static final String LOG = "casa-diagnostics.log";

    private ServerDiagnostics() {}

    // Supply only fixed stage labels, exit codes, and exception class names.
    static synchronized void record(File root, String service, String event) {
        if (!service.matches("core|matter|cloudflare|android|bluetooth|ntfy|fcm")
                || !event.matches("[A-Za-z0-9_-]{1,60}(=[A-Za-z0-9_-]{1,60})?")) return;
        TechnicalReports.breadcrumb(service, event);
        if (event.contains("retries_exhausted") || event.equals("startup_check_failed")) {
            TechnicalReports.report(TechnicalReports.Failure.SERVER_BOOT, service, event);
        } else if (event.startsWith("disk_low")) {
            TechnicalReports.report(TechnicalReports.Failure.SERVER_DISK_LOW, service, event);
        } else if (event.startsWith("backup_") && event.contains("failed")) {
            TechnicalReports.report(TechnicalReports.Failure.SERVER_BACKUP, service, event);
        } else if (event.contains("error") || event.contains("failed") || event.contains("timeout")
                || event.matches("(.*_)?exit=[1-9][0-9]*")) {
            switch (service) {
                case "ntfy": case "fcm": TechnicalReports.report(TechnicalReports.Failure.SERVER_PUSH, service, event); break;
                case "core": TechnicalReports.report(TechnicalReports.Failure.SERVER_CORE, service, event); break;
                case "matter": TechnicalReports.report(TechnicalReports.Failure.SERVER_MATTER, service, event); break;
                case "bluetooth": TechnicalReports.report(TechnicalReports.Failure.SERVER_BLUETOOTH, service, event); break;
                case "cloudflare": TechnicalReports.report(TechnicalReports.Failure.SERVER_TUNNEL, service, event); break;
                default: break;
            }
        }
        var active = new File(root, LOG).toPath();
        try {
            if (Files.exists(active) && Files.size(active) >= MAX_BYTES) {
                Files.move(active, new File(root, LOG + ".previous").toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            byte[] line = (Instant.now() + " " + service + " " + event + "\n").getBytes(StandardCharsets.UTF_8);
            Files.write(active, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            android.util.Log.w("CasaRuntime", "diagnostic_journal_unavailable");
        }
    }

    static synchronized String export(Context context) throws IOException {
        var name = "casa-diagnostics-" + Instant.now().toString().replace(':', '-') + ".log";
        var values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, name);
        values.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        var resolver = context.getContentResolver();
        var uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("Downloads unavailable");
        try {
            try (var out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IOException("Downloads stream unavailable");
                out.write("Casa Server diagnostic events (UTC)\n".getBytes(StandardCharsets.UTF_8));
                for (String file : new String[]{LOG + ".previous", LOG}) {
                    var path = new File(context.getFilesDir(), file).toPath();
                    if (Files.exists(path)) Files.copy(path, out);
                }
            }
            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            if (resolver.update(uri, values, null, null) != 1) throw new IOException("Could not publish diagnostic file");
            return name;
        } catch (IOException | RuntimeException error) {
            resolver.delete(uri, null, null);
            throw error;
        }
    }
}
