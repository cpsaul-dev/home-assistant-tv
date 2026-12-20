package org.casa.runtimecore;

import android.content.Context;
import org.casa.diagnostics.TechnicalReports;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.wifi.WifiManager;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.IOException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Runs Matter in the same Android app, with its own image and fabric. */
final class MatterRuntime {
    private static final String HOST = "127.0.0.1";
    private static final int PORT = 39581;
    private static final String ARCHIVE = "matter-backup.tar.zst";
    private final Context context;
    private Process child;
    private WifiManager.MulticastLock multicast;
    private boolean closed;

    MatterRuntime(Context context) {
        this.context = context;
    }

    /** Whether a Matter image is installed or bundled; without one there is nothing to retry. */
    static boolean available(Context context, File files) {
        if (new File(files, "matter-library/names/matter-gnu.json").isFile()) return true;
        try {
            return Arrays.asList(context.getAssets().list("")).contains(ARCHIVE);
        } catch (IOException error) {
            return false;
        }
    }

    void start(File files, String nativeDir, File log)
            throws IOException, JSONException, InterruptedException {
        var library = new File(files, "matter-library");
        var catalog = new File(library, "names/matter-gnu.json");
        stage(log, "matter_preparing");
        if (!catalog.isFile() && !Arrays.asList(context.getAssets().list("")).contains(ARCHIVE)) {
            stage(log, "matter_image_missing");
            return;
        }
        var command = List.of(nativeDir + "/libshroot_cli.so", "--runtime", nativeDir,
                "--library", library.getAbsolutePath());

        if (!catalog.isFile()) {
            var archive = new File(files, ARCHIVE).toPath();
            try {
                try (var source = context.getAssets().open(ARCHIVE)) {
                    Files.copy(source, archive, StandardCopyOption.REPLACE_EXISTING);
                }
                var installer = run(command, List.of("restore", archive.toString(), "--name", "matter-gnu"),
                        files, log);
                if (installer == null) return;
                if (!installer.waitFor(15, TimeUnit.MINUTES)) {
                    installer.destroyForcibly();
                    throw new IOException("Matter restore timed out");
                }
                if (installer.exitValue() != 0) throw new IOException("Matter restore failed");
            } finally {
                Files.deleteIfExists(archive);
            }
        }

        var connectivity = context.getSystemService(ConnectivityManager.class);
        var network = connectivity.getActiveNetwork();
        var links = network == null ? null : connectivity.getLinkProperties(network);
        if (links == null || links.getInterfaceName() == null) {
            stage(log, "matter_network_unavailable");
            return;
        }
        String primary = links.getInterfaceName();
        var addresses = new JSONArray();
        for (LinkAddress address : links.getLinkAddresses()) {
            addresses.put(interfaceAddress(address.getAddress(), address.getPrefixLength()));
        }
        if (addresses.length() == 0) {
            stage(log, "matter_network_has_no_addresses");
            return;
        }
        var interfaces = new JSONObject().put(primary, addresses).put("lo", new JSONArray()
                .put(interfaceAddress(InetAddress.getByName("127.0.0.1"), 8))
                .put(interfaceAddress(InetAddress.getByName("::1"), 128)));
        var networkFiles = new File(files, "matter-config");
        Files.createDirectories(networkFiles.toPath());
        Files.write(new File(networkFiles, "interfaces.json").toPath(),
                interfaces.toString().getBytes(StandardCharsets.UTF_8));
        try (var source = context.getAssets().open("matter-android-network.cjs")) {
            Files.copy(source, new File(networkFiles, "network.cjs").toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        try (var source = context.getAssets().open("matter-reports.cjs")) {
            Files.copy(source, new File(networkFiles, "reports.cjs").toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        var bundledLibraries = context.getAssets().list("matter-compat");
        if (bundledLibraries != null && bundledLibraries.length > 0) {
            var compatibility = new File(networkFiles, "compat").toPath();
            Files.createDirectories(compatibility);
            for (String libraryName : bundledLibraries) {
                try (var source = context.getAssets().open("matter-compat/" + libraryName)) {
                    Files.copy(source, compatibility.resolve(libraryName), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            if (!compatibility.resolve("ld-linux-aarch64.so.1").toFile().setExecutable(true, true)) {
                throw new IOException("Matter loader cannot be marked executable");
            }
        }
        var state = new File(files, "matter-lab-data");
        Files.createDirectories(state.toPath());

        stage(log, "matter_starting");
        var server = startServer(command, primary, state, networkFiles, files, log);
        if (server != null) {
            try {
                stage(log, "matter_process_exit=" + server.waitFor());
                reportCrash(state);
            } finally {
                releaseMulticast();
            }
        }
    }

    private synchronized Process startServer(List<String> command, String primary, File state,
                                          File networkFiles, File files, File log) throws IOException {
        if (closed) return null;
        var wifi = context.getApplicationContext().getSystemService(WifiManager.class);
        releaseMulticast();
        if (wifi != null && primary.startsWith("wlan")) {
            multicast = wifi.createMulticastLock("casa-matter");
            multicast.acquire();
        }
        var arguments = new ArrayList<>(List.of("exec", "matter-gnu", "--network", "host", "--cwd", "/app",
                "--env", "UV_USE_IO_URING=0", "--env", "GLIBC_TUNABLES=glibc.pthread.rseq=0",
                "--bind-create", state.getAbsolutePath(), "/data",
                "--bind-ro-create", networkFiles.getAbsolutePath(), "/casa-matter"));
        arguments.add("--");
        if (new File(networkFiles, "compat/ld-linux-aarch64.so.1").isFile()) {
            arguments.addAll(List.of("/casa-matter/compat/ld-linux-aarch64.so.1",
                    "--library-path", "/casa-matter/compat"));
        }
        arguments.addAll(List.of("/usr/local/bin/node", "--require", "/casa-matter/network.cjs",
                "--require", "/casa-matter/reports.cjs",
                "/app/node_modules/matter-server/dist/esm/MatterServer.js",
                "--listen-address", HOST, "--port", Integer.toString(PORT),
                "--primary-interface", primary, "--storage-path", "/data"));
        return run(command, arguments, files, log);
    }

    private synchronized Process run(List<String> command, List<String> options, File directory, File log)
            throws IOException {
        if (closed) return null;
        var all = new ArrayList<>(command);
        all.addAll(options);
        child = ChildProcesses.track(new ProcessBuilder(all).directory(directory).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log)).start());
        return child;
    }

    static boolean websocketReady() {
        try (var socket = new Socket()) {
            socket.connect(new InetSocketAddress(HOST, PORT), 450);
            socket.setSoTimeout(750);
            var request = "GET /ws HTTP/1.1\r\nHost: " + HOST + ":" + PORT
                    + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Version: 13\r\n"
                    + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                    StandardCharsets.US_ASCII));
            String status = reader.readLine();
            return status != null && status.startsWith("HTTP/1.1 101 ");
        } catch (IOException error) {
            return false;
        }
    }

    synchronized boolean isClosed() {
        return closed;
    }

    synchronized void close() {
        closed = true;
        if (child != null) child.destroy();
        releaseMulticast();
    }

    private synchronized void releaseMulticast() {
        if (multicast != null && multicast.isHeld()) multicast.release();
        multicast = null;
    }

    /** Hands an uncaught Node error saved by reports.cjs (types and frames only) to Sentry, if allowed. */
    private static void reportCrash(File state) {
        var saved = new File(state, ".casa-crash.json");
        if (!saved.isFile()) return;
        try {
            if (saved.length() < 256 * 1024) {
                var report = new JSONObject(new String(Files.readAllBytes(saved.toPath()), StandardCharsets.UTF_8));
                TechnicalReports.reportForeign("node", "matter", report.optJSONArray("values"));
            }
        } catch (IOException | org.json.JSONException | RuntimeException ignored) {
            // A damaged report is simply dropped.
        } finally {
            saved.delete();
        }
    }

    private static void stage(File log, String name) throws IOException {
        android.util.Log.i("CasaMatter", name);
        ServerDiagnostics.record(log.getParentFile(), "matter", name);
        Files.write(log.toPath(), (name + "\n").getBytes(StandardCharsets.UTF_8),
                java.nio.file.StandardOpenOption.CREATE,
                java.nio.file.StandardOpenOption.APPEND);
    }

    private static JSONObject interfaceAddress(InetAddress address, int prefix) throws IOException, JSONException {
        byte[] mask = new byte[address.getAddress().length];
        for (int bit = 0; bit < prefix; bit++) mask[bit / 8] |= (byte) (0x80 >>> (bit % 8));
        String ip = address.getHostAddress().split("%", 2)[0];
        var result = new JSONObject().put("address", ip)
                .put("netmask", InetAddress.getByAddress(mask).getHostAddress())
                .put("family", address instanceof Inet6Address ? "IPv6" : "IPv4")
                .put("mac", "00:00:00:00:00:00")
                .put("internal", address.isLoopbackAddress())
                .put("cidr", ip + "/" + prefix);
        if (address instanceof Inet6Address) result.put("scopeid", ((Inet6Address) address).getScopeId());
        return result;
    }
}
