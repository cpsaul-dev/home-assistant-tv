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
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.CameraState;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.TorchState;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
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
    private Camera camera;
    private Button torch;
    private boolean wrongCodeShown;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        var root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        var layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        root.addView(layout, new FrameLayout.LayoutParams(-1, -1));
        var viewport = new FrameLayout(this);
        layout.addView(viewport, new LinearLayout.LayoutParams(-1, 0, 1));
        display = new PreviewView(this);
        display.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        display.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        display.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        viewport.addView(display, new FrameLayout.LayoutParams(-1, -1));

        var viewfinder = new View(this);
        viewfinder.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        var outer = HomeVisual.shape(Color.TRANSPARENT, dp(HomeVisual.SHEET_RADIUS));
        outer.setStroke(dp(4), HomeVisual.INK);
        var inner = HomeVisual.shape(Color.TRANSPARENT, dp(HomeVisual.SHEET_RADIUS - 1));
        inner.setStroke(dp(2), HomeVisual.PAPER);
        var frame = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{outer, inner});
        frame.setLayerInset(1, dp(1), dp(1), dp(1), dp(1));
        viewfinder.setBackground(frame);
        viewport.addView(viewfinder, new FrameLayout.LayoutParams(0, 0, Gravity.CENTER));
        viewport.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int side = Math.max(0, Math.min(dp(256), Math.min(right - left, bottom - top) - dp(32)));
            var square = viewfinder.getLayoutParams();
            if (square.width == side && square.height == side) return;
            square.width = side;
            square.height = side;
            viewfinder.setLayoutParams(square);
        });

        var panel = new NordicPanel(this, R.string.home_pair_scan_qr, true);
        panel.heading.setTextSize(24);
        panel.content.setPadding(dp(16), dp(14), dp(16), dp(14));
        panel.content.setBackground(HomeVisual.shape(HomeVisual.PAPER, dp(HomeVisual.SHEET_RADIUS)));
        hint = panel.status();
        hint.setTextSize(15);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        hint.setText(R.string.home_pair_scan_instructions);

        var actions = new LinearLayout(this);
        panel.content.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        panel.compactAction(actions, R.string.setup_guide_back, view -> finish());
        torch = panel.compactAction(actions, R.string.home_pair_scan_torch_on, view -> toggleTorch());
        torch.setVisibility(View.GONE);
        var controls = new LinearLayout.LayoutParams(-1, -2);
        controls.setMargins(dp(16), 0, dp(16), dp(12));
        layout.addView(panel.content, controls);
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
                    var resolution = new ResolutionSelector.Builder().setResolutionStrategy(
                            new ResolutionStrategy(new android.util.Size(1280, 720),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build();
                    analysis = new ImageAnalysis.Builder()
                            .setResolutionSelector(resolution)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build();
                    analysis.setAnalyzer(analysisThread, this::analyze);
                    camera = provider.bindToLifecycle(this, selector, preview, analysis);
                    if (camera.getCameraInfo().hasFlashUnit()) {
                        torch.setVisibility(View.VISIBLE);
                        camera.getCameraInfo().getTorchState().observe(this, state -> {
                            boolean enabled = state != null && state == TorchState.ON;
                            torch.setText(enabled ? R.string.home_pair_scan_torch_off : R.string.home_pair_scan_torch_on);
                            torch.setSelected(enabled);
                        });
                    }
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

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toggleTorch() {
        if (camera == null || !camera.getCameraInfo().hasFlashUnit()) return;
        var state = camera.getCameraInfo().getTorchState().getValue();
        var operation = camera.getCameraControl().enableTorch(state == null || state != TorchState.ON);
        torch.setEnabled(false);
        operation.addListener(() -> {
            if (isFinishing() || isDestroyed()) return;
            torch.setEnabled(true);
            try {
                operation.get();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException unavailable) {
                hint.setText(R.string.home_pair_scan_torch_unavailable);
            }
        }, ContextCompat.getMainExecutor(this));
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
        if (camera != null && camera.getCameraInfo().hasFlashUnit()) camera.getCameraControl().enableTorch(false);
        analysisThread.shutdown();
        super.onDestroy();
    }
}
