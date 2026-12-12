package org.casa.runtimecore;

import android.content.Context;
import android.net.ConnectivityManager;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;

/** Runs the optional connector on outgoing connections only. */
final class CloudflareRuntime {
    static final String TOKEN = "cloudflare-token";
    static final String ASSET = "cloudflared";
    private Process child;
    private boolean closed;

    synchronized void close() {
        closed = true;
        if (child != null) child.destroy();
    }

    void start(Context context, File files, List<String> core) throws IOException, InterruptedException {
        var token = new File(files, TOKEN);
        if (!token.isFile() || !Arrays.asList(context.getAssets().list("")).contains(ASSET)) return;
        var tools = new File(files, "cloudflare");
        Files.createDirectories(tools.toPath());
        var binary = new File(tools, "cloudflared");
        try (var source = context.getAssets().open(ASSET)) {
            Files.copy(source, binary.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        if (!binary.setExecutable(true, true)) throw new IOException("Cloudflare connector cannot be executed");
        var network = context.getSystemService(ConnectivityManager.class);
        var active = network.getActiveNetwork();
        var links = active == null ? null : network.getLinkProperties(active);
        if (links == null || links.getDnsServers().isEmpty()) return;
        var resolver = new StringBuilder();
        for (var address : links.getDnsServers()) resolver.append("nameserver ").append(address.getHostAddress()).append('\n');
        var resolv = new File(tools, "resolv.conf");
        Files.write(resolv.toPath(), resolver.toString().getBytes(StandardCharsets.UTF_8));
        var command = new java.util.ArrayList<>(core);
        command.addAll(List.of("exec", "corelab", "--network", "host",
                "--bind-ro-create", tools.getAbsolutePath(), "/casa-cloudflare",
                "--bind-ro-create", token.getAbsolutePath(), "/casa-cloudflare-token",
                "--bind-ro-create", resolv.getAbsolutePath(), "/etc/resolv.conf",
                "--", "/casa-cloudflare/cloudflared", "tunnel", "--no-autoupdate", "run",
                "--token-file", "/casa-cloudflare-token"));
        Process process;
        synchronized (this) {
            if (closed) return;
            process = new ProcessBuilder(command).directory(files)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(new File(files, "cloudflare.log"))).start();
            child = process;
        }
        Log.i("CasaCloudflare", "connector_exit=" + process.waitFor());
    }
}
