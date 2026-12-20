package org.homeruntime.tv;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.ImageView;
import androidx.activity.ComponentActivity;
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult;
import androidx.core.content.FileProvider;
import java.io.*;
import okhttp3.*;

public final class ServerSetupActivity extends ComponentActivity {
    private static final String SERVER = "org.casa.runtimecore";
    private static final String GUIDE = "https://github.com/cpsaul-dev/home-assistant-tv/blob/main/docs/instalar-casa-server.md";
    private Call download;
    private File verified;
    private final androidx.activity.result.ActivityResultLauncher<Intent> link =
            registerForActivityResult(new StartActivityForResult(), result -> {
                Intent data = result.getData();
                int port = data == null ? 0 : data.getIntExtra("server_port",0);
                if (result.getResultCode() == RESULT_OK && port >= 1024 && port <= 65535) {
                    setResult(RESULT_OK,new Intent().putExtra("server_port",port));
                    finish();
                } else render(0);
            });
    private final androidx.activity.result.ActivityResultLauncher<Intent> permission =
            registerForActivityResult(new StartActivityForResult(), result -> {
                if (getPackageManager().canRequestPackageInstalls() && verified != null) install();
                else render(R.string.setup_server_denied);
            });
    private final androidx.activity.result.ActivityResultLauncher<Intent> installer =
            registerForActivityResult(new StartActivityForResult(), result -> render(0));

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        render(0);
    }

    private boolean tv() {
        return getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
    }

    private void render(int error) {
        var panel = new NordicPanel(this,R.string.setup_server_title,true);
        if (error != 0) panel.status().setText(error);
        try {
            var info = getPackageManager().getPackageInfo(SERVER,0);
            discard();
            if (HomeActivity.trustedServerProvider(this,SERVER)) {
                boolean recent = Build.VERSION.SDK_INT >= 28 && info.getLongVersionCode() >= 23;
                panel.description(R.string.setup_server_already,recent ? R.string.setup_server_steps : R.string.setup_server_old);
                panel.primaryAction(R.string.home_open_casa_server,v -> {
                    try {
                        link.launch(new Intent("org.homeruntime.tv.OPEN_SERVER_SETTINGS").setPackage(SERVER)
                                .putExtra("pair_home",true));
                    } catch (RuntimeException ex) { render(R.string.server_app_missing); }
                });
            } else panel.status().setText(R.string.setup_server_conflict);
        } catch (PackageManager.NameNotFoundException absent) {
            panel.description(R.string.setup_server_where,R.string.setup_server_info);
            panel.status().setText(R.string.setup_server_requires);
            panel.status().setText(R.string.setup_server_source);
            panel.action(R.string.server_project,v -> document(this,GUIDE,R.string.server_project));
            String arch = android.system.Os.uname().machine;
            if (BuildConfig.PLAY_STORE) {
                panel.description(R.string.setup_server_play_title,R.string.setup_server_play);
            } else if (verified != null && verified.isFile()) {
                panel.status().setText(R.string.setup_server_verified);
                panel.primaryAction(R.string.setup_server_install,v -> install());
            } else if (tv() && Build.VERSION.SDK_INT >= 34 && (arch.equals("aarch64") || arch.equals("armv8l"))
                    && java.util.Arrays.asList(Build.SUPPORTED_ABIS).contains("armeabi-v7a")) {
                panel.primaryAction(R.string.setup_server_download,v -> startDownload());
            } else panel.description(R.string.setup_server_unavailable,R.string.setup_server_elsewhere);
            panel.description(R.string.setup_server_after,R.string.setup_server_steps);
        }
        panel.status().setText(R.string.setup_server_privacy);
        panel.action(R.string.setup_guide_back,v -> finish());
        panel.show();
    }

    static void document(android.app.Activity host, String url, int title) {
        if (!host.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)) {
            try {
                host.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));
                return;
            } catch (android.content.ActivityNotFoundException | SecurityException ignored) { }
        }
        var panel = new NordicPanel(host,title,true);
        var dialog = new android.app.Dialog(host);
        panel.status().setText(R.string.server_project_qr);
        try {
            var qr = new ImageView(host);
            qr.setImageBitmap(HomeActivity.pairingQr(url));
            qr.setContentDescription(url);
            qr.setScaleType(ImageView.ScaleType.FIT_CENTER);
            panel.content.addView(qr,-1,Math.round(210 * host.getResources().getDisplayMetrics().density));
        } catch (com.google.zxing.WriterException error) { panel.status().setText(url); }
        panel.action(R.string.close,v -> dialog.dismiss());
        panel.showCompactDialog(dialog);
    }

    private void startDownload() {
        if (BuildConfig.PLAY_STORE) return;
        if (download != null) return;

        var panel = new NordicPanel(this,R.string.setup_server_title,true);
        var label = panel.status();
        var bar = panel.progress();
        bar.setIndeterminate(false);
        bar.setMax(100);
        panel.status().setText(R.string.setup_server_keep);
        panel.action(R.string.setup_guide_back,v -> finish());
        panel.show();
        var client = new OkHttpClient.Builder().followSslRedirects(false).build();
        var call = client.newCall(new Request.Builder().url(ServerPackage.RELEASE).build());
        download = call;
        new Thread(() -> {
            File file = null;
            boolean ok = false;
            try {
                var storage = getSystemService(android.os.storage.StorageManager.class);
                if (storage.getAllocatableBytes(storage.getUuidForPath(getCacheDir())) < (10L << 30)) {
                    runOnUiThread(() -> {
                        if (download != call || isFinishing()) return;
                        download = null;
                        render(R.string.setup_server_space);
                    });
                    return;
                }
            } catch (IOException ignored) { /* Stream writes still check actual available space. */ }
            try (var response = call.execute()) {
                if (!response.isSuccessful() || response.body() == null) throw new IOException();
                var dir = new File(getCacheDir(),"installer");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
                file = File.createTempFile("casa-", ".apk", dir);
                try (var out = new FileOutputStream(file)) {
                    ServerPackage.copy(response.body().byteStream(),out,ServerPackage.LENGTH,ServerPackage.SHA,
                            value -> runOnUiThread(() -> {
                                if (download != call) return;
                                label.setText(getString(R.string.setup_server_progress,value));
                                bar.setProgress(value);
                            }));
                }
                ok = true;
            } catch (Exception ignored) { /* Report a localized retry option below. */ }
            File result = file;
            boolean passed = ok;
            runOnUiThread(() -> {
                boolean active = download == call && !isFinishing() && !isDestroyed();
                if ((!passed || !active) && result != null) result.delete();
                if (!active) return;
                download = null;
                if (passed) verified = result;
                render(passed ? 0 : R.string.setup_server_failed);
            });
        },"server-download").start();
    }

    private void install() {
        if (BuildConfig.PLAY_STORE) return;
        try {
            if (!getPackageManager().canRequestPackageInstalls()) {
                permission.launch(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));
                return;
            }
            var uri = FileProvider.getUriForFile(this,getPackageName()+".serverfile",verified);
            installer.launch(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (RuntimeException ex) { render(R.string.setup_server_denied); }
    }

    private void discard() {
        if (verified != null) verified.delete();
        verified = null;
    }

    @Override protected void onDestroy() {
        if (download != null) download.cancel();
        download = null;
        discard();
        super.onDestroy();
    }
}
