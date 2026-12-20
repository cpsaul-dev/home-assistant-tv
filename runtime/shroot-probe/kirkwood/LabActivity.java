package org.casa.runtimecore;
import org.casa.diagnostics.TechnicalReports;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.View;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;
import android.text.SpannableString;
import android.text.style.StyleSpan;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.Executors;
import org.json.JSONException;

/** Small management UI for the independently installed Casa Server package. */
public final class LabActivity extends Activity {
    private static final int PAPER = 0xffece6df;
    private static final int INK = 0xff262832;
    private static final int ACCENT = 0xff2e405b;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private WebView browser;
    private View webPointer;
    private Button serverTile;
    private Button matterTile;
    private boolean visible;
    private boolean restartPending;
    private int serviceTransition;
    private final HealthIndicator coreIndicator = new HealthIndicator();
    private final HealthIndicator matterIndicator = new HealthIndicator();
    private static final int BLE_PERMISSION_REQUEST = 10;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!visible || browser != null) return;
            int transition = serviceTransition;
            worker.execute(() -> {
                boolean core = health();
                boolean matter = MatterRuntime.websocketReady();
                ui.post(() -> {
                    if (visible && browser == null && serverTile != null) {
                        if (transition == serviceTransition && !restartPending) {
                            CoreLab.reportReadiness(core, matter);
                            updateObservedStatus(serverTile, R.string.server, coreIndicator, core, CoreLab.coreStarting());
                            updateObservedStatus(matterTile, R.string.matter_server, matterIndicator, matter, CoreLab.matterStarting());
                        }
                        ui.postDelayed(this, 2500);
                    }
                });
            });
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        TechnicalReports.init(this);
        TechnicalReports.setAttachments((failure, files) -> ServerDiagnostics.attach(this, failure, files));
        showControls();
        // Only Hogar, signed with the same key, may open the Home Assistant panel directly.
        String camera = trustedHome() ? getIntent().getStringExtra("open_camera") : null;
        if (camera != null && camera.matches("camera\\.[a-z0-9_]+")) {
            openHome("/?more-info-entity-id=" + camera);
        } else if (trustedHome() && getIntent().getBooleanExtra("open_configured", false)) {
            openHome("/");
        } else if (TechnicalReports.needsConsent()
                && (Intent.ACTION_MAIN.equals(getIntent().getAction()) || getIntent().getBooleanExtra("pair_home", false))) {
            reportPrivacy(true);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        refresh.run();
    }

    @Override protected void onPause() {
        visible = false;
        ui.removeCallbacks(refresh);
        super.onPause();
    }

    private void showControls() {
        var scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(PAPER);
        FrameLayout screen = new FrameLayout(this);
        scroll.addView(screen);
        var panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(24), dp(16), dp(24));
        int available = getResources().getConfiguration().screenWidthDp;
        var placement = new FrameLayout.LayoutParams(dp(Math.min(remainingWidth(available), 864)),
                -2, Gravity.CENTER);
        screen.addView(panel, placement);
        var title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextColor(INK);
        title.setTextSize(34);
        title.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        panel.addView(title);

        boolean horizontal = available >= 640;
        var primary = tileRow(panel, horizontal, 22);
        serverTile = tile(primary, horizontal, R.string.server, R.string.checking, this::serverControls);
        matterTile = tile(primary, horizontal, R.string.matter_server, R.string.checking, this::showMatterStatus);
        tile(primary, horizontal, R.string.update, R.string.view_updates, () -> openHome("/config/updates"));
        var secondary = horizontal ? tileRow(panel, true, 12) : primary;
        tile(secondary, horizontal, R.string.cloudflare, tunnelConfigured() ? R.string.configured : R.string.not_configured,
                this::configureTunnel);
        tile(secondary, horizontal, R.string.ble_settings,
                getSharedPreferences(CoreLab.SETTINGS, MODE_PRIVATE).getBoolean(BleAdvertisements.ENABLED, false)
                        ? R.string.ble_active : R.string.ble_inactive,
                this::configureBluetooth);
        tile(secondary, horizontal, R.string.diagnostics, R.string.diagnostics_save_hint, this::saveDiagnostics);
        var alerts = horizontal ? tileRow(panel, true, 12) : primary;
        tile(alerts,horizontal,R.string.ntfy,NtfyRuntime.enabled(this) ? R.string.configured : R.string.not_configured,this::notifications);
        tile(alerts, horizontal, R.string.backup, R.string.backup_hint, this::backupMenu);
        if (trustedHome() && getIntent().getBooleanExtra("pair_home", false)) {
            var link = tileRow(panel, horizontal, 12);
            tile(link, horizontal, R.string.link_home, R.string.link_home_hint, this::returnToHome);
        }
        // Privacy sits next to About: it is rarely changed, so it stays out of the tile grid.
        var footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.addView(footerButton(getString(R.string.sentry_privacy), () -> reportPrivacy(false)));
        var about = footerButton(getString(R.string.about_version, versionName()), this::showAbout);
        var aboutPosition = new LinearLayout.LayoutParams(-2, -2);
        aboutPosition.leftMargin = dp(8);
        footer.addView(about, aboutPosition);
        var footerPosition = new LinearLayout.LayoutParams(-2, -2);
        footerPosition.gravity = Gravity.CENTER_HORIZONTAL;
        footerPosition.topMargin = dp(8);
        panel.addView(footer, footerPosition);
        var credit = new TextView(this);
        credit.setText(R.string.designed_by);
        credit.setTextSize(11);
        credit.setTextColor((INK & 0x00ffffff) | 0x99000000);
        var creditPosition = new LinearLayout.LayoutParams(-2, -2);
        creditPosition.gravity = Gravity.CENTER_HORIZONTAL;
        creditPosition.topMargin = dp(4);
        panel.addView(credit, creditPosition);
        setTileLabel(serverTile, R.string.server, R.string.checking, 0xffc28a24);
        setTileLabel(matterTile, R.string.matter_server, R.string.checking, 0xffc28a24);
        setContentView(scroll);
        serverTile.requestFocus();
    }

    /** True when this screen was opened for a result by Hogar signed with the same key. */
    private boolean trustedHome() {
        String caller = getCallingPackage();
        return "org.homeruntime.tv".equals(caller)
                && getPackageManager().checkSignatures(getPackageName(), caller)
                == android.content.pm.PackageManager.SIGNATURE_MATCH;
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException error) {
            return "";
        }
    }

    private LinearLayout tileRow(LinearLayout panel, boolean horizontal, int gap) {
        var row = new LinearLayout(this);
        row.setBaselineAligned(false);
        row.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        var position = new LinearLayout.LayoutParams(-1, -2);
        position.topMargin = dp(gap);
        panel.addView(row, position);
        return row;
    }

    private static int remainingWidth(int width) {
        return Math.max(160, width - 32);
    }

    private TextView footerButton(CharSequence text, Runnable action) {
        var button = new TextView(this);
        button.setText(text);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(13);
        button.setMinHeight(dp(48));
        button.setFocusable(true);
        button.setOnClickListener(view -> action.run());
        int[] focus = {android.R.attr.state_focused};
        button.setTextColor(new ColorStateList(new int[][]{focus, {}}, new int[]{Color.WHITE, INK}));
        var background = new StateListDrawable();
        background.addState(focus, rounded(ACCENT));
        button.setBackground(background);
        button.setPadding(dp(16), 0, dp(16), 0);
        return button;
    }

    private Button tile(LinearLayout row, boolean horizontal, int title, int detail, Runnable action) {
        var tile = new Button(this);
        setTileLabel(tile, title, detail);
        tile.setStateListAnimator(null);
        tile.setAllCaps(false);
        tile.setGravity(Gravity.CENTER);
        tile.setTextSize(16);
        tile.setPadding(dp(16), dp(12), dp(16), dp(12));
        tile.setMinHeight(dp(horizontal ? 86 : 70));
        tile.setOnClickListener(view -> action.run());
        var background = new StateListDrawable();
        int[] focus = {android.R.attr.state_focused};
        background.addState(focus, rounded(ACCENT));
        background.addState(new int[0], rounded(0xfffffbf4));
        tile.setBackground(background);
        tile.setTextColor(new ColorStateList(new int[][]{focus, {}}, new int[]{Color.WHITE, INK}));
        var place = new LinearLayout.LayoutParams(horizontal ? 0 : -1,
                -2, horizontal ? 1f : 0f);
        if (row.getChildCount() != 0) {
            if (horizontal) place.setMarginStart(dp(12));
            else place.topMargin = dp(8);
        }
        row.addView(tile, place);
        return tile;
    }

    private static final class HealthIndicator {
        private int failedChecks;

        boolean update(boolean healthy, boolean starting) {
            if (healthy || starting) {
                failedChecks = 0;
                return true;
            }
            if (failedChecks < 3) failedChecks++;
            return failedChecks == 3;
        }
    }

    private void updateObservedStatus(Button tile, int title, HealthIndicator indicator, boolean ready, boolean starting) {
        if (indicator.update(ready, starting)) updateStatus(tile, title, ready, starting);
    }

    private void updateStatus(Button tile, int title, boolean ready, boolean starting) {
        int detail = ready ? R.string.service_ready : starting ? R.string.service_starting : R.string.service_down;
        int color = ready ? 0xff469568 : starting ? 0xffc28a24 : 0xffcd665d;
        setTileLabel(tile, title, detail, color);
    }

    private void setTileLabel(Button tile, int title, int detail) {
        setTileLabel(tile, title, detail, 0);
    }

    private void setTileLabel(Button tile, int title, int detail, int statusColor) {
        String heading = getString(title);
        var label = new SpannableString(heading + "\n" + (statusColor == 0 ? "" : "● ") + getString(detail));
        label.setSpan(new StyleSpan(Typeface.BOLD), 0, heading.length(), 0);
        if (statusColor != 0) {
            label.setSpan(new android.text.style.ForegroundColorSpan(statusColor), heading.length() + 1,
                    heading.length() + 2, 0);
        }
        if (!android.text.TextUtils.equals(tile.getText(), label)) tile.setText(label);
    }

    private static final class MenuAction {
        final int label;
        final Runnable run;

        MenuAction(int label, Runnable run) {
            this.label = label;
            this.run = run;
        }
    }

    private AlertDialog showMenu(int title, CharSequence message, android.view.View field, MenuAction... actions) {
        var content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(16), dp(20), dp(16));
        var heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(INK);
        heading.setTextSize(24);
        heading.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        content.addView(heading);
        if (message != null) {
            var detail = new TextView(this);
            detail.setText(message);
            detail.setTextColor(INK);
            detail.setTextSize(16);
            addMenuRow(content, detail);
        }
        boolean privacy = title == R.string.sentry_title || title == R.string.sentry_privacy;
        if (field != null && !privacy) addMenuRow(content, field);
        var scroll = new ScrollView(this);
        scroll.addView(content);
        var dialog = new AlertDialog.Builder(this, R.style.CasaDialog).setView(scroll).create();
        Button first = null;
        for (MenuAction action : actions) {
            var button = new Button(this);
            button.setText(action.label);
            styleMenuButton(button);
            if (action.label == R.string.sentry_share || action.label == R.string.sentry_off) {
                var fill = new StateListDrawable();
                var focused = rounded(ACCENT);
                focused.setStroke(dp(3), Color.WHITE);
                fill.addState(new int[]{android.R.attr.state_focused}, focused);
                fill.addState(new int[0], rounded(ACCENT));
                button.setBackground(fill);
                button.setTextColor(Color.WHITE);
                button.setTypeface(Typeface.DEFAULT_BOLD);
            }
            button.setOnClickListener(view -> {
                dialog.dismiss();
                if (action.run != null) action.run.run();
            });
            addMenuRow(content, button);
            if (first == null) first = button;
        }
        if (field != null && privacy) addMenuRow(content, field);
        dialog.show();
        if (first != null) first.requestFocus();
        return dialog;
    }

    private void addMenuRow(LinearLayout content, android.view.View view) {
        var row = new LinearLayout.LayoutParams(-1, -2);
        row.topMargin = dp(8);
        content.addView(view, row);
    }

    private void styleMenuButton(Button button) {
        int[] focus = {android.R.attr.state_focused};
        var colors = new StateListDrawable();
        colors.addState(focus, rounded(ACCENT));
        colors.addState(new int[0], rounded(0xfffffbf4));
        button.setBackground(colors);
        button.setStateListAnimator(null);
        button.setTextColor(new ColorStateList(new int[][]{focus, {}}, new int[]{Color.WHITE, INK}));
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setPadding(dp(16), dp(8), dp(16), dp(8));
    }

    private org.json.JSONObject firebaseOptions;

    private void chooseFirebase() {
        showMenu(R.string.fcm_setup,getString(R.string.fcm_help),null,
                new MenuAction(R.string.fcm_client,() -> pickConfig(971)),
                new MenuAction(android.R.string.cancel,null));
    }

    private void pickConfig(int code) {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),code);
        } catch (android.content.ActivityNotFoundException missing) {
            Toast.makeText(this,R.string.fcm_error,Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int code,int result,Intent intent) {
        super.onActivityResult(code,result,intent);
        if (code==EXPORT_REQUEST || code==RESTORE_REQUEST) {
            if (result!=RESULT_OK || intent==null || intent.getData()==null) return;
            if (code==EXPORT_REQUEST) exportBackup(intent.getData(), null);
            else restoreBackup(intent.getData());
            return;
        }
        if ((code!=971 && code!=972) || result!=RESULT_OK || intent==null || intent.getData()==null) return;
        worker.execute(() -> {
            try (var stream=getContentResolver().openInputStream(intent.getData())) {
                var buffer=new java.io.ByteArrayOutputStream();
                byte[] chunk=new byte[8192];
                for (int read; buffer.size()<=131072 && (read=stream.read(chunk))!=-1; ) buffer.write(chunk,0,read);
                byte[] raw=buffer.toByteArray();
                if (raw.length>131072) throw new IOException();
                var json=new org.json.JSONObject(new String(raw,StandardCharsets.UTF_8));
                if (code==971) {
                    firebaseOptions=json;
                    ui.post(() -> showMenu(R.string.fcm_setup,getString(R.string.fcm_help),null,
                            new MenuAction(R.string.fcm_account,() -> pickConfig(972)),
                            new MenuAction(android.R.string.cancel,null)));
                } else {
                    FcmBridge.provision(this,firebaseOptions,json);
                    firebaseOptions=null;
                    ui.post(() -> Toast.makeText(this,R.string.configured,Toast.LENGTH_LONG).show());
                }
            } catch (Exception error) {
                ui.post(() -> Toast.makeText(this,R.string.fcm_error,Toast.LENGTH_LONG).show());
            }
        });
    }

    private void notifications() {
        worker.execute(() -> {
            boolean on = NtfyRuntime.enabled(this);
            boolean live = on && NtfyRuntime.request(this,false);
            int clients = 0;
            try { clients = Integer.parseInt(new String(java.nio.file.Files.readAllBytes(
                    new File(NtfyRuntime.directory(this),"clients").toPath()), StandardCharsets.UTF_8).trim()); }
            catch (Exception unavailable) { /* Fresh server. */ }
            String text = live ? getString(R.string.ntfy_live,clients)
                    : getString(on ? R.string.ntfy_down : R.string.ntfy_info);
            ui.post(() -> {
                if (isDestroyed() || isFinishing()) return;
                var actions = new java.util.ArrayList<MenuAction>();
                if (live) actions.add(new MenuAction(R.string.ntfy_test, () -> worker.execute(() -> {
                    boolean sent = NtfyRuntime.request(this,true);
                    ui.post(() -> Toast.makeText(this,sent ? R.string.ntfy_sent : R.string.ntfy_down,Toast.LENGTH_SHORT).show());
                })));
                if (on) {
                    actions.add(new MenuAction(R.string.fcm_setup,this::chooseFirebase));
                    if (FcmBridge.configured(this)) actions.add(new MenuAction(R.string.fcm_remove, () -> {
                        try { FcmBridge.remove(this); notifications(); }
                        catch (Exception failure) { Toast.makeText(this,R.string.fcm_error,Toast.LENGTH_LONG).show(); }
                    }));
                }
                actions.add(new MenuAction(on ? R.string.ntfy_off : R.string.ntfy_on, () -> {
                    getSharedPreferences("alerts",0).edit().putBoolean("enabled",!on).apply();
                    showControls();
                    restartServer();
                }));
                actions.add(new MenuAction(android.R.string.cancel,null));
                showMenu(R.string.ntfy,text,null,actions.toArray(new MenuAction[0]));
            });
        });
    }

    private AlertDialog reportDialog;

    private int reportStatus() {
        if (!TechnicalReports.available()) return R.string.sentry_unavailable;
        return TechnicalReports.enabled() ? R.string.sentry_enabled : R.string.sentry_disabled;
    }

    private void reportPrivacy(boolean onboarding) {
        boolean enabled = TechnicalReports.enabled();
        var actions = new java.util.ArrayList<MenuAction>();
        if (TechnicalReports.available()) {
            actions.add(new MenuAction(enabled ? R.string.sentry_off : R.string.sentry_share,
                    () -> saveConsent(!enabled)));
            actions.add(new MenuAction(enabled ? R.string.sentry_keep : R.string.sentry_later,
                    enabled ? null : () -> saveConsent(false)));
        } else {
            actions.add(new MenuAction(android.R.string.ok, null));
        }
        var policy = new Button(this);
        styleMenuButton(policy);
        policy.setText(R.string.sentry_policy);
        policy.setOnClickListener(v -> {
            String url = getString(R.string.sentry_url);
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
            } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
                showMenu(R.string.sentry_policy, url, null, new MenuAction(android.R.string.ok, null));
            }
        });
        String message = onboarding ? getString(R.string.sentry_help) : getString(reportStatus())
                + (TechnicalReports.available() ? "\n\n" + getString(R.string.sentry_help) : "");
        reportDialog = showMenu(onboarding ? R.string.sentry_title : R.string.sentry_privacy,
                message, policy, actions.toArray(new MenuAction[0]));
        if (onboarding) reportDialog.setOnCancelListener(d -> {
            if (TechnicalReports.needsConsent()) saveConsent(false);
        });
    }

    private void saveConsent(boolean enabled) {
        TechnicalReports.mirrorTo(new java.io.File(CoreLab.reportsDirectory(this), "state.json"));
        TechnicalReports.setEnabled(enabled);
    }

    private static final int RESTORE_REQUEST = 973;
    private static final int EXPORT_REQUEST = 974;

    private void backupMenu() {
        showMenu(R.string.backup, getText(R.string.backup_help), null,
                new MenuAction(R.string.backup_export, this::chooseExport),
                new MenuAction(R.string.backup_restore, this::chooseRestore),
                new MenuAction(android.R.string.cancel, null));
    }

    private void chooseExport() {
        String name = "casa-server-copia-" + java.time.LocalDateTime.now().withNano(0).toString().replace(':', '-') + ".tar.gz";
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/gzip").putExtra(Intent.EXTRA_TITLE, name), EXPORT_REQUEST);
        } catch (android.content.ActivityNotFoundException missing) {
            exportBackup(null, name);
        }
    }

    private void chooseRestore() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*"), RESTORE_REQUEST);
        } catch (android.content.ActivityNotFoundException missing) {
            Toast.makeText(this, R.string.backup_no_picker, Toast.LENGTH_LONG).show();
        }
    }

    /** Stops the service for a copy without changing whether it should run after a reboot. */
    private boolean pauseServer() {
        boolean wanted = getSharedPreferences(CoreLab.SETTINGS, MODE_PRIVATE).getBoolean(CoreLab.KEEP_RUNNING, false);
        serviceTransition++;
        restartPending = false;
        stopService(new Intent(this, CoreLab.class));
        return wanted;
    }

    /** Waits until no Home Assistant, Matter or tunnel process is left, so the files are not changing. */
    private static void awaitServerStopped() throws IOException, InterruptedException {
        ChildProcesses.stopAll(240_000);
        Thread.sleep(1000);
        if (!ChildProcesses.stopAll(10_000)) throw new IOException("Server still running");
    }

    private void exportBackup(Uri chosen, String name) {
        var progress = showMenu(R.string.backup, getText(R.string.backup_working), null);
        progress.setCancelable(false);
        boolean wanted = pauseServer();
        worker.execute(() -> {
            Uri target = chosen;
            int files = -1;
            try {
                awaitServerStopped();
                var resolver = getContentResolver();
                if (target == null) {
                    var values = new android.content.ContentValues();
                    values.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name);
                    values.put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/gzip");
                    values.put(android.provider.MediaStore.Downloads.IS_PENDING, 1);
                    target = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (target == null) throw new IOException("Downloads unavailable");
                }
                try (var out = resolver.openOutputStream(target, "wt")) {
                    if (out == null) throw new IOException("Destination unavailable");
                    files = ServerBackup.export(getFilesDir(), CoreLab.configDirectoryName(getFilesDir()), versionName(), out);
                }
                if (chosen == null) {
                    var values = new android.content.ContentValues();
                    values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0);
                    resolver.update(target, values, null, null);
                }
            } catch (IOException | InterruptedException | RuntimeException error) {
                files = -1;
                ServerDiagnostics.record(getFilesDir(), "android", "backup_export_failed=" + error.getClass().getSimpleName());
                if (chosen == null && target != null) {
                    try { getContentResolver().delete(target, null, null); } catch (RuntimeException ignored) { }
                }
            }
            int written = files;
            ui.post(() -> {
                progress.dismiss();
                if (isDestroyed()) return;
                Toast.makeText(this, written >= 0 ? getString(R.string.backup_saved, written)
                        : getString(R.string.backup_failed), Toast.LENGTH_LONG).show();
                if (wanted) startServer();
            });
        });
    }

    private void restoreBackup(Uri source) {
        var progress = showMenu(R.string.backup, getText(R.string.backup_restoring), null);
        progress.setCancelable(false);
        boolean wanted = pauseServer();
        worker.execute(() -> {
            boolean restored = false;
            try {
                awaitServerStopped();
                var root = getFilesDir();
                String staged;
                try (var input = getContentResolver().openInputStream(source)) {
                    if (input == null) throw new IOException("Copy unavailable");
                    staged = ServerBackup.unpack(root, input);
                }
                ServerBackup.activate(root, staged, CoreLab.configDirectoryName(root));
                restored = true;
            } catch (IOException | InterruptedException | RuntimeException error) {
                ServerDiagnostics.record(getFilesDir(), "android", "backup_restore_failed=" + error.getClass().getSimpleName());
                ServerBackup.discardStaging(getFilesDir());
            }
            boolean done = restored;
            ui.post(() -> {
                progress.dismiss();
                if (isDestroyed()) return;
                Toast.makeText(this, done ? R.string.backup_restored : R.string.backup_restore_failed,
                        Toast.LENGTH_LONG).show();
                if (done || wanted) startServer();
            });
        });
    }

    private void saveDiagnostics() {
        if (!TechnicalReports.available()) {
            exportDiagnostics();
            return;
        }
        showMenu(R.string.diagnostics, getText(R.string.diagnostics_help), null,
                new MenuAction(R.string.diagnostics_save_hint, this::exportDiagnostics),
                new MenuAction(R.string.diagnostics_send, this::sendDiagnostics),
                new MenuAction(android.R.string.cancel, null));
    }

    /** Sends the report and filtered log lines to Sentry now, because the user asked for it. */
    private void sendDiagnostics() {
        worker.execute(() -> {
            String code = TechnicalReports.sendDiagnostic();
            ui.post(() -> {
                if (isDestroyed()) return;
                if (code != null) Toast.makeText(this, getString(R.string.diagnostics_sent, code), Toast.LENGTH_LONG).show();
                else Toast.makeText(this, R.string.diagnostics_send_failed, Toast.LENGTH_LONG).show();
            });
        });
    }

    private void exportDiagnostics() {
        worker.execute(() -> {
            try {
                String name = ServerDiagnostics.export(this);
                ui.post(() -> {
                    if (!isDestroyed()) Toast.makeText(this, getString(R.string.diagnostics_saved, name),
                            Toast.LENGTH_LONG).show();
                });
            } catch (IOException | RuntimeException error) {
                ui.post(() -> {
                    if (!isDestroyed()) Toast.makeText(this, R.string.diagnostics_save_failed, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void showMatterStatus() {
        showMenu(R.string.matter_server, matterTile.getText().toString().split("\n", 2)[1],
                null, new MenuAction(android.R.string.ok, null));
    }

    private GradientDrawable rounded(int fill) {
        var background = new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(22));
        return background;
    }

    private void showAbout() {
        showMenu(R.string.about, getString(R.string.casa_credits) + "\n\n" + getString(R.string.third_party_summary),
                null, new MenuAction(android.R.string.ok, null));
    }

    private void serverControls() {
        showMenu(R.string.server, null, null,
                new MenuAction(R.string.start, this::startServer),
                new MenuAction(R.string.restart_server, this::restartServer),
                new MenuAction(R.string.stop, this::stopServer),
                new MenuAction(R.string.open, () -> openHome("/")),
                new MenuAction(R.string.boot, this::bootSetting),
                new MenuAction(android.R.string.cancel, null));
    }

    private void configureBluetooth() {
        var settings = getSharedPreferences(CoreLab.SETTINGS, MODE_PRIVATE);
        boolean enabled = settings.getBoolean(BleAdvertisements.ENABLED, false);
        showMenu(R.string.ble_settings, getText(R.string.ble_explanation), null,
                new MenuAction(enabled ? R.string.ble_disable : R.string.ble_enable, () -> {
                    if (enabled || bluetoothPermissionsGranted()) {
                        saveBluetooth(!enabled);
                    } else {
                        requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_SCAN,
                                android.Manifest.permission.BLUETOOTH_CONNECT}, BLE_PERMISSION_REQUEST);
                    }
                }),
                new MenuAction(android.R.string.cancel, null));
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == BLE_PERMISSION_REQUEST && bluetoothPermissionsGranted()) saveBluetooth(true);
    }

    private boolean bluetoothPermissionsGranted() {
        return checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN)
                == android.content.pm.PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void saveBluetooth(boolean enabled) {
        getSharedPreferences(CoreLab.SETTINGS, MODE_PRIVATE).edit()
                .putBoolean(BleAdvertisements.ENABLED, enabled).apply();
        showControls();
        Toast.makeText(this, R.string.ble_restart, Toast.LENGTH_LONG).show();
    }

    private void bootSetting() {
        var settings = getSharedPreferences(CoreLab.SETTINGS, MODE_PRIVATE);
        var options = new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);
        var boot = menuCheck(R.string.boot, CoreLab.startOnBoot(settings));
        var lan = menuCheck(R.string.lan, settings.getBoolean(CoreLab.LAN_ENABLED, false));
        addMenuRow(options, boot);
        addMenuRow(options, lan);
        showMenu(R.string.server, null, options,
                new MenuAction(R.string.save, () -> settings.edit()
                        .putBoolean(CoreLab.START_ON_BOOT, boot.isChecked())
                        .putBoolean(CoreLab.LAN_ENABLED, lan.isChecked()).apply()),
                new MenuAction(android.R.string.cancel, null));
    }

    private android.widget.CheckBox menuCheck(int label, boolean checked) {
        var check = new android.widget.CheckBox(this);
        check.setText(label);
        check.setChecked(checked);
        styleMenuButton(check);
        check.setButtonTintList(ColorStateList.valueOf(0xff7893b8));
        return check;
    }

    private boolean tunnelConfigured() {
        return CloudflareTokenStore.exists(getFilesDir());
    }

    private void configureTunnel() {
        try {
            if (!Arrays.asList(getAssets().list("")).contains(CloudflareRuntime.ASSET)) {
                showMenu(R.string.cloudflare, getText(R.string.connector_missing), null,
                        new MenuAction(android.R.string.ok, null));
                return;
            }
        } catch (IOException error) {
            return;
        }
        var input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setSingleLine(true);
        input.setHint(R.string.token);
        input.setTextColor(INK);
        input.setBackgroundTintList(ColorStateList.valueOf(ACCENT));
        showMenu(R.string.cloudflare, getText(R.string.tunnel_help), input,
                new MenuAction(R.string.save, () -> saveToken(input.getText().toString().trim())),
                new MenuAction(R.string.remove_token, () -> saveToken("")),
                new MenuAction(android.R.string.cancel, null));
    }

    private void saveToken(String token) {
        try {
            if (!token.isEmpty() && !token.matches("[A-Za-z0-9_+=/.-]{32,8192}")) {
                Toast.makeText(this, R.string.invalid_token, Toast.LENGTH_SHORT).show();
                return;
            }
            byte[] value = token.getBytes(StandardCharsets.UTF_8);
            try {
                CloudflareTokenStore.save(getFilesDir(), value);
            } finally {
                Arrays.fill(value, (byte) 0);
            }
            showControls();
            Toast.makeText(this, R.string.tunnel_restart, Toast.LENGTH_LONG).show();
        } catch (IOException error) {
            Toast.makeText(this, R.string.tunnel_save_error, Toast.LENGTH_LONG).show();
        }
    }

    private void stopServer() {
        serviceTransition++;
        restartPending = false;
        getSharedPreferences(CoreLab.SETTINGS, MODE_PRIVATE).edit()
                .putBoolean(CoreLab.KEEP_RUNNING, false).apply();
        stopService(new Intent(this, CoreLab.class));
    }

    private void restartServer() {
        if (restartPending) return;
        restartPending = true;
        int transition = ++serviceTransition;
        updateStatus(serverTile, R.string.server, false, true);
        updateStatus(matterTile, R.string.matter_server, false, true);
        stopService(new Intent(this, CoreLab.class));
        worker.execute(() -> {
            long deadline = android.os.SystemClock.elapsedRealtime() + 15_000;
            while (android.os.SystemClock.elapsedRealtime() < deadline
                    && (health() || MatterRuntime.websocketReady())) {
                try { Thread.sleep(250); }
                catch (InterruptedException stopped) { return; }
            }
            ui.post(() -> {
                if (!isDestroyed() && restartPending && transition == serviceTransition) {
                    restartPending = false;
                    startServer();
                }
            });
        });
    }

    private void startServer() {
        if (restartPending) return;
        serviceTransition++;
        CoreLab.markStarting();
        updateStatus(serverTile, R.string.server, false, true);
        updateStatus(matterTile, R.string.matter_server, false, true);
        startForegroundService(new Intent(this, CoreLab.class).setAction(CoreLab.RUN_CONTINUOUSLY));
    }

    private void returnToHome() {
        worker.execute(() -> {
            int port = 0;
            try {
                if (health()) port = CoreLab.configuredPort(getFilesDir());
            } catch (IOException | JSONException ignored) { }
            int readyPort = port;
            ui.post(() -> {
                if (!visible || isFinishing() || browser != null) return;
                if (readyPort == 0) {
                    Toast.makeText(this, R.string.service_down, Toast.LENGTH_SHORT).show();
                    return;
                }
                setResult(RESULT_OK, new Intent().putExtra("server_port", readyPort));
                finish();
            });
        });
    }

    private boolean health() {
        HttpURLConnection connection = null;
        try {
            int port = CoreLab.configuredPort(getFilesDir());
            connection = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/").openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(700);
            connection.setReadTimeout(1500);
            int status = connection.getResponseCode();
            return status == 200 || status == 302;
        } catch (IOException | JSONException error) {
            return false;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void openHome(String path) {
        int port;
        try {
            port = CoreLab.configuredPort(getFilesDir());
        } catch (IOException | JSONException error) {
            Toast.makeText(this, R.string.service_down, Toast.LENGTH_SHORT).show();
            return;
        }
        ui.removeCallbacks(refresh);
        browser = new WebView(this);
        browser.getSettings().setJavaScriptEnabled(true);
        browser.getSettings().setDomStorageEnabled(true);
        browser.getSettings().setAllowFileAccess(false);
        browser.getSettings().setAllowContentAccess(false);
        browser.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri target = request.getUrl();
                return !"http".equals(target.getScheme()) || !"127.0.0.1".equals(target.getHost())
                        || target.getPort() != port;
            }
        });
        var webFrame = new FrameLayout(this);
        webFrame.addView(browser, new FrameLayout.LayoutParams(-1, -1));
        webPointer = new View(this);
        var pointerShape = new GradientDrawable();
        pointerShape.setShape(GradientDrawable.OVAL);
        pointerShape.setColor(Color.WHITE);
        pointerShape.setStroke(dp(2), INK);
        webPointer.setBackground(pointerShape);
        webPointer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        webPointer.setVisibility(View.INVISIBLE);
        webFrame.addView(webPointer, new FrameLayout.LayoutParams(dp(18), dp(18)));
        setContentView(webFrame);
        browser.requestFocus();
        browser.loadUrl("http://127.0.0.1:" + port + path);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (browser == null || webPointer == null || browser.getWidth() == 0
                || (browser.getRootWindowInsets() != null
                    && browser.getRootWindowInsets().isVisible(WindowInsets.Type.ime()))) {
            return super.dispatchKeyEvent(event);
        }
        int key = event.getKeyCode();
        boolean confirm = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
        boolean direction = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
        if (!confirm && !direction) return super.dispatchKeyEvent(event);
        if (direction && event.getAction() == KeyEvent.ACTION_DOWN) {
            moveWebPointer(key, event.getRepeatCount());
        } else if (confirm && event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
            if (webPointer.getVisibility() == View.VISIBLE) clickWebPointer();
            else moveWebPointer(key, 0);
        }
        return true;
    }

    private void moveWebPointer(int key, int repeats) {
        int radius = webPointer.getWidth() / 2;
        boolean visible = webPointer.getVisibility() == View.VISIBLE;
        float x = visible ? webPointer.getX() + radius : browser.getWidth() / 2f;
        float y = visible ? webPointer.getY() + radius : browser.getHeight() / 2f;
        int step = dp(repeats > 4 ? 72 : 32);
        if (key == KeyEvent.KEYCODE_DPAD_LEFT) x -= step;
        if (key == KeyEvent.KEYCODE_DPAD_RIGHT) x += step;
        if (key == KeyEvent.KEYCODE_DPAD_UP) y -= step;
        if (key == KeyEvent.KEYCODE_DPAD_DOWN) y += step;
        if (y < radius || y > browser.getHeight() - radius) {
            browser.scrollBy(0, y < radius ? -step : step);
        }
        webPointer.setX(Math.max(radius, Math.min(browser.getWidth() - radius, x)) - radius);
        webPointer.setY(Math.max(radius, Math.min(browser.getHeight() - radius, y)) - radius);
        webPointer.setVisibility(View.VISIBLE);
    }

    private void clickWebPointer() {
        long now = android.os.SystemClock.uptimeMillis();
        float x = webPointer.getX() + webPointer.getWidth() / 2f;
        float y = webPointer.getY() + webPointer.getHeight() / 2f;
        var down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
        var up = MotionEvent.obtain(now, now, MotionEvent.ACTION_UP, x, y, 0);
        try {
            down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            up.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            browser.dispatchTouchEvent(down);
            browser.dispatchTouchEvent(up);
        } finally {
            down.recycle();
            up.recycle();
        }
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (browser == null) {
            super.onBackPressed();
            return;
        }
        var previous = browser;
        browser = null;
        webPointer = null;
        showControls();
        previous.destroy();
        refresh.run();
    }

    @Override protected void onDestroy() {
        if (reportDialog != null) reportDialog.dismiss();
        ui.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        if (browser != null) browser.destroy();
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
