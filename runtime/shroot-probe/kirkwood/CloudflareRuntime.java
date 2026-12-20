package org.casa.runtimecore;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Runs the optional connector on outgoing connections only. */
final class CloudflareRuntime {
    static final String ASSET = "cloudflared";
    private Process child;
    private boolean closed;

    synchronized void close() {
        closed = true;
        if (child != null) child.destroy();
    }

    synchronized boolean isClosed() {
        return closed;
    }

    /** Runs the connector once. Returns false when it is not configured, so there is nothing to retry. */
    boolean start(Context context, File files, List<String> core) throws IOException, InterruptedException {
        File cache = context.getCacheDir();
        File[] startupFiles = cache.listFiles((directory, name) -> name.startsWith("cloudflare-startup-token-"));
        if (startupFiles != null) {
            for (File startupFile : startupFiles) {
                if (System.currentTimeMillis() - startupFile.lastModified() > 5 * 60_000L) {
                    Files.deleteIfExists(startupFile.toPath());
                }
            }
        }
        if (!CloudflareTokenStore.exists(files)) return false;
        if (!Arrays.asList(context.getAssets().list("")).contains(ASSET)) {
            // A token without the connector means this build lost the tunnel: say so instead of failing silently.
            ServerDiagnostics.record(files, "cloudflare", "connector_missing_error");
            return false;
        }
        var tools = new File(files, "cloudflare");
        Files.createDirectories(tools.toPath());
        var binary = new File(tools, "cloudflared");
        try (var source = context.getAssets().open(ASSET)) {
            Files.copy(source, binary.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        if (!binary.setExecutable(true, true)) throw new IOException("Cloudflare connector cannot be executed");
        var resolvers = CoreLab.androidDns(context);
        if (resolvers.isEmpty()) {
            ServerDiagnostics.record(files, "cloudflare", "connector_dns_unavailable");
            return true;
        }
        var command = new java.util.ArrayList<>(core);
        command.addAll(List.of("exec", "corelab", "--network", "host"));
        for (var address : resolvers) {
            command.addAll(List.of("--dns", address.getHostAddress()));
        }
        var token = File.createTempFile("cloudflare-startup-token-", "", cache);
        try {
            byte[] value = CloudflareTokenStore.load(files);
            try {
                if (value.length == 0) return false;
                Files.write(token.toPath(), value);
            } finally {
                Arrays.fill(value, (byte) 0);
            }
            runConnector(files, tools, token, command);
            return true;
        } finally {
            Files.deleteIfExists(token.toPath());
        }
    }

    private void runConnector(File files, File tools, File token, List<String> command)
            throws IOException, InterruptedException {
        command.addAll(List.of(
                "--bind-ro-create", tools.getAbsolutePath(), "/casa-cloudflare",
                "--bind-ro-create", token.getAbsolutePath(), "/casa-cloudflare-token",
                "--", "/casa-cloudflare/cloudflared", "tunnel", "--no-autoupdate", "run",
                "--token-file", "/casa-cloudflare-token"));
        Files.deleteIfExists(new File(files, "cloudflare.log").toPath());
        Process process;
        synchronized (this) {
            if (closed) return;
            process = ChildProcesses.track(new ProcessBuilder(command).directory(files)
                    .redirectErrorStream(true).start());
            child = process;
        }
        String cause = "unclassified";
        boolean connected = false;
        try (var output = new java.io.BufferedReader(new java.io.InputStreamReader(
                     process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = output.readLine()) != null) {
                if (line.contains("Starting tunnel") || line.contains("Registered tunnel connection")) {
                    Files.deleteIfExists(token.toPath());
                }
                if (!connected && line.contains("Registered tunnel connection")) {
                    connected = true;
                    Log.i("CasaCloudflare", "connector_registered");
                    ServerDiagnostics.record(files, "cloudflare", "connector_registered");
                }
                String category = failureCategory(line);
                if (!category.isEmpty()) cause = category;
            }
        } finally {
            if (process.isAlive()) process.destroy();
        }
        int exitCode = process.waitFor();
        Log.i("CasaCloudflare", "connector_exit=" + exitCode);
        ServerDiagnostics.record(files, "cloudflare", "connector_exit=" + exitCode);
        synchronized (this) {
            if (!closed && exitCode != 0) {
                Log.w("CasaCloudflare", "connector_failure=" + cause);
                ServerDiagnostics.record(files, "cloudflare", "connector_failure=" + cause);
            }
        }
    }

    private static String failureCategory(String line) {
        String message = line.toLowerCase(Locale.ROOT);
        if (message.contains("invalid token") || message.contains("token is not valid")) {
            return "token_format";
        }
        if (message.contains("invalid tunnel secret") || message.contains("unauthorized")) {
            return "authentication_rejected";
        }
        if (message.contains("token file") || message.contains("/casa-cloudflare-token")) {
            if (message.contains("permission denied") || message.contains("no such file")
                    || message.contains("failed to read") || message.contains("unable to read")) {
                return "token_file_unreadable";
            }
        }
        if (message.contains("exec format error") || message.contains("bad system call")
                || message.contains("permission denied") || message.contains("operation not permitted")) {
            return "runtime_permission_or_binary";
        }
        if (message.contains("dns query failed") || message.contains("edge discovery")
                || message.contains("no such host")) {
            return "dns";
        }
        if (message.contains("failed to dial") || message.contains("unable to establish connection")) {
            return "edge_connection";
        }
        return "";
    }
}
