package org.homeruntime.shrootprobe;

import android.app.Activity;
import android.os.Bundle;
import android.os.Process;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

public final class ProbeActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        var scroll = new ScrollView(this);
        var content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int inset = (int) (24 * getResources().getDisplayMetrics().density);
        content.setPadding(inset, inset, inset, inset);
        scroll.addView(content);
        var run = new Button(this);
        run.setText(R.string.run_probe);
        var result = new TextView(this);
        content.addView(run);
        content.addView(result);
        setContentView(scroll);
        run.requestFocus();
        run.setOnClickListener(view -> {
            run.setEnabled(false);
            result.setText(R.string.running);
            new Thread(() -> {
                String output = "App UID: " + Process.myUid() + "\n";
                try {
                    output += check("--version") + "\n" + check("--probe");
                } catch (IOException exception) {
                    output += exception.getMessage();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    output += "Probe interrupted";
                }
                String report = output;
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    result.setText(report);
                    run.setEnabled(true);
                    run.requestFocus();
                });
            }, "shroot-probe").start();
        });
    }

    private String check(String operation) throws IOException, InterruptedException {
        File runtime = new File(getApplicationInfo().nativeLibraryDir);
        File cli = new File(runtime, "libshroot_cli.so");
        File library = new File(getFilesDir(), "shroot");
        Files.createDirectories(library.toPath());
        File output = File.createTempFile("shroot-", ".log", getCacheDir());
        java.lang.Process child = null;
        try {
            child = new ProcessBuilder(cli.getAbsolutePath(),
                    "--runtime", runtime.getAbsolutePath(),
                    "--library", library.getAbsolutePath(), operation)
                    .directory(getFilesDir()).redirectErrorStream(true).redirectOutput(output).start();
            if (!child.waitFor(15, TimeUnit.SECONDS)) return operation + ": timeout";
            try (var input = Files.newInputStream(output.toPath())) {
                return operation + ": exit " + child.exitValue() + "\n"
                        + new String(input.readNBytes(4096), StandardCharsets.UTF_8);
            }
        } finally {
            if (child != null && child.isAlive()) child.destroyForcibly();
            Files.deleteIfExists(output.toPath());
        }
    }
}
