package org.homeruntime.tv;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.CameraState;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MatterQrActivity extends ComponentActivity {
    static final String CODE_EXTRA = "matter_setup_code";
    static final String ERROR_EXTRA = "matter_scan_error";

    private final java.util.concurrent.ExecutorService analysisThread = Executors.newSingleThreadExecutor();
    private final MatterQrDecoder decoder = new MatterQrDecoder();
    private final AtomicBoolean complete = new AtomicBoolean();
    private final androidx.activity.result.ActivityResultLauncher<String> cameraPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), allowed -> {
                if (allowed) startCamera();
                else fallback(R.string.home_pair_scan_permission);
            });
    private PreviewView display;
    private TextView hint;
    private ImageAnalysis analysis;
    private boolean wrongCodeShown;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        var root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        display = new PreviewView(this);
        display.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        display.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        display.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(display, new FrameLayout.LayoutParams(-1, -1));
        var controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setBackgroundColor(0xc0101722);
        int padding = Math.round(16 * getResources().getDisplayMetrics().density);
        controls.setPadding(padding, padding, padding, padding);
        hint = new TextView(this);
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(17);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        hint.setText(R.string.home_pair_scan_instructions);
        controls.addView(hint);
        var back = new Button(this);
        back.setAllCaps(false);
        back.setText(R.string.setup_guide_back);
        back.setOnClickListener(view -> finish());
        controls.addView(back, new LinearLayout.LayoutParams(-2, -2));
        root.addView(controls, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            root.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setContentView(root);
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else if (state == null) {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    private void startCamera() {
        if (complete.get() || isFinishing() || analysis != null) return;
        try {
            var future = ProcessCameraProvider.getInstance(this);
            future.addListener(() -> {
                if (complete.get() || isFinishing() || isDestroyed()) return;
                try {
                    var provider = future.get();
                    CameraSelector selector = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                            ? CameraSelector.DEFAULT_BACK_CAMERA : CameraSelector.DEFAULT_FRONT_CAMERA;
                    var preview = new Preview.Builder().build();
                    preview.setSurfaceProvider(display.getSurfaceProvider());
                    analysis = new ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build();
                    analysis.setAnalyzer(analysisThread, this::analyze);
                    var camera = provider.bindToLifecycle(this, selector, preview, analysis);
                    camera.getCameraInfo().getCameraState().observe(this, current -> {
                        var error = current == null ? null : current.getError();
                        if (error != null && error.getCode() != CameraState.ERROR_CAMERA_IN_USE
                                && error.getCode() != CameraState.ERROR_MAX_CAMERAS_IN_USE
                                && error.getCode() != CameraState.ERROR_OTHER_RECOVERABLE_ERROR) {
                            fallback(R.string.home_pair_scan_failed);
                        }
                    });
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    fallback(R.string.home_pair_scan_failed);
                } catch (ExecutionException | RuntimeException | androidx.camera.core.CameraInfoUnavailableException unavailable) {
                    fallback(R.string.home_pair_scan_failed);
                }
            }, ContextCompat.getMainExecutor(this));
        } catch (RuntimeException unavailable) {
            fallback(R.string.home_pair_scan_failed);
        }
    }

    private void analyze(ImageProxy image) {
        try {
            if (complete.get() || image.getPlanes().length == 0) return;
            var plane = image.getPlanes()[0];
            String raw = decoder.decode(plane.getBuffer(), image.getWidth(), image.getHeight(),
                    plane.getRowStride(), plane.getPixelStride());
            if (raw.isEmpty()) return;
            String value = HomeAssistant.matterCode(raw);
            if (!value.isEmpty() && complete.compareAndSet(false, true)) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setResult(RESULT_OK, new Intent().putExtra(CODE_EXTRA, value));
                    finish();
                });
            } else if (value.isEmpty() && !wrongCodeShown) {
                wrongCodeShown = true;
                runOnUiThread(() -> hint.setText(R.string.home_pair_scan_wrong_qr));
            }
        } catch (RuntimeException incompatibleFrame) {
            runOnUiThread(() -> fallback(R.string.home_pair_scan_failed));
        } finally {
            image.close();
        }
    }

    private void fallback(int message) {
        if (!complete.compareAndSet(false, true) || isFinishing() || isDestroyed()) return;
        Diagnostics.record(this, message == R.string.home_pair_scan_permission
                ? "matter_qr_permission_denied" : "matter_qr_camera_failed");
        setResult(RESULT_FIRST_USER, new Intent().putExtra(ERROR_EXTRA, message));
        finish();
    }

    @Override protected void onDestroy() {
        complete.set(true);
        if (analysis != null) analysis.clearAnalyzer();
        analysisThread.shutdown();
        super.onDestroy();
    }
}
