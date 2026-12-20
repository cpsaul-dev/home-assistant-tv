package org.casa.runtimecore;

import android.content.Context;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class NtfyRuntime {

    static boolean enabled(Context context) {
        return context.getSharedPreferences("alerts",0).getBoolean("enabled",false);
    }

    static File directory(Context context) { return new File(context.getFilesDir(),"alerts"); }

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

    /** Nothing runs any more: Home Assistant delivers alerts itself (see casa_ntfy/broker.py). */
    void close() { }
}
