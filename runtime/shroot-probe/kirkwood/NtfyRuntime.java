package org.casa.runtimecore;

import android.content.Context;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class NtfyRuntime {
    private volatile Process process;
    private volatile boolean closed;

    static boolean enabled(Context context) {
        return context.getSharedPreferences("alerts",0).getBoolean("enabled",false);
    }

    static File directory(Context context) { return new File(context.getFilesDir(),"alerts"); }

    static boolean request(Context context, boolean test) {
        try (LocalSocket socket = new LocalSocket()) {
            socket.connect(new LocalSocketAddress(new File(directory(context),"bus.sock").getPath(),
                    LocalSocketAddress.Namespace.FILESYSTEM));
            socket.setSoTimeout(2000);
            String body = test ? "{\"test\":true}" : "";
            String line = test ? "POST /hogar" : "GET /v1/health";
            socket.getOutputStream().write((line+" HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n"
                    +"Cache: no\r\nFirebase: no\r\nContent-Length: "+body.length()+"\r\n\r\n"+body)
                    .getBytes(StandardCharsets.US_ASCII));
            String status = new BufferedReader(new InputStreamReader(socket.getInputStream())).readLine();
            return status != null && status.startsWith("HTTP/1.1 200 ");
        } catch (IOException error) { return false; }
    }

    static void install(Context context, Path config) throws IOException {
        var assets = context.getAssets();
        Path custom = config.resolve("custom_components"), component = custom.resolve("casa_ntfy");
        Path yaml = config.resolve("configuration.yaml");
        if (Files.isSymbolicLink(custom) || Files.isSymbolicLink(component) || Files.isSymbolicLink(yaml))
            throw new IOException("Unexpected link");
        Files.createDirectories(custom);
        Path marker = component.resolve(".managed-by-casa");
        if (Files.exists(component) && !Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Unmanaged component");
        String current = new String(Files.readAllBytes(yaml), StandardCharsets.UTF_8);
        boolean declared = java.util.regex.Pattern.compile("(?m)^[\"']?casa_ntfy[\"']?\\s*:").matcher(current).find();
        if (!declared && java.util.regex.Pattern.compile("(?m)^\\.\\.\\.").matcher(current).find())
            throw new IOException("Manual configuration required");
        Files.createDirectories(component);
        if (!Files.exists(marker)) Files.createFile(marker);
        for (String file : new String[]{"manifest.json","__init__.py","broker.py","doorbell.py","push.py","services.yaml"}) {
            try (var source = assets.open("casa_ntfy/"+file)) {
                DurableFiles.replace(component.resolve(file),source.readAllBytes());
            }
        }
        if (!declared) {
            Path backup = config.resolve(".casa-before-ntfy.yaml");
            if (!Files.exists(backup)) Files.copy(yaml, backup);
            if (!current.equals(new String(Files.readAllBytes(yaml), StandardCharsets.UTF_8))) throw new IOException("Configuration changed");
            DurableFiles.replace(yaml,(current+"\n# Casa Server notifications\ncasa_ntfy:\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void replace(Path dest,InputStream input) throws IOException {
        DurableFiles.replace(dest,input);
    }

    void start(Context context, List<String> core) {
        File dir = directory(context);
        try {
            Files.createDirectories(dir.toPath());
            var binary = new File(dir,"ntfy");
            try (var input = context.getAssets().open("ntfy")) { replace(binary.toPath(),input); }
            if (!binary.setExecutable(true,true)) throw new IOException();
            try (var input = context.getAssets().open("ntfy.yml")) {
                replace(new File(dir,"ntfy.yml").toPath(),input);
            }
            var args = new ArrayList<>(core);
            args.addAll(List.of("exec","corelab","--network","host","--bind-create",dir.getAbsolutePath(),
                    "/casa-alerts","--","/casa-alerts/ntfy","serve","--config","/casa-alerts/ntfy.yml"));
            int failures = 0;
            while (!closed) {
                Files.deleteIfExists(new File(dir,"bus.sock").toPath());
                long began = android.os.SystemClock.elapsedRealtime();
                synchronized (this) {
                    if (closed) return;
                    process = ChildProcesses.track(new ProcessBuilder(args).directory(context.getFilesDir())
                            .redirectErrorStream(true).redirectOutput(new File("/dev/null")).start());
                }
                int exit = process.waitFor();
                if (closed) return;
                ServerDiagnostics.record(context.getFilesDir(),"ntfy","exit="+exit);
                failures = RetryPolicy.afterRun(failures, android.os.SystemClock.elapsedRealtime() - began);
                if (!RetryPolicy.mayRetry(failures, RetryPolicy.MAX_FAILURES)) {
                    ServerDiagnostics.record(context.getFilesDir(),"ntfy","retries_exhausted");
                    return;
                }
                Thread.sleep(RetryPolicy.delayMs(failures, 2_000, 60_000));
            }
        } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
        catch (Exception error) { ServerDiagnostics.record(context.getFilesDir(),"ntfy","startup_error"); }
        finally { close(); }
    }

    synchronized void close() {
        closed = true;
        if (process != null) process.destroy();
    }
}
