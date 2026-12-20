package org.homeruntime.tv;

import android.app.Activity;
import android.app.Dialog;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.os.Build;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.net.HttpURLConnection;

/** A camera shown live inside Hogar (MJPEG from Home Assistant), with full screen and a saved photo. */
final class CameraLive {
    private final Activity activity;
    private final HomeAssistant home;
    private final HomeAssistant.Camera camera;
    private volatile boolean running;
    private volatile Bitmap latest;
    private volatile HttpURLConnection stream;
    private ImageView target;
    private TextView clock;
    private TextView badge;

    CameraLive(Activity activity, HomeAssistant home, HomeAssistant.Camera camera) {
        this.activity = activity;
        this.home = home;
        this.camera = camera;
    }

    /** Draws the camera page in {@code panel}; the stream stops when the page goes away. */
    void show(NordicPanel panel) {
        panel.heading.setText(camera.label());
        badge = new TextView(activity);
        badge.setText(R.string.camera_live);
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(12);
        badge.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        badge.setLetterSpacing(.08f);
        badge.setBackground(HomeVisual.shape(0xffb3261e, dp(10)));
        badge.setPadding(dp(10), dp(3), dp(10), dp(3));
        badge.setVisibility(View.INVISIBLE);
        var badgeRow = new LinearLayout(activity);
        badgeRow.setGravity(Gravity.CENTER);
        badgeRow.addView(badge);
        panel.content.addView(badgeRow, new LinearLayout.LayoutParams(-1, -2));

        var frame = new FrameLayout(activity);
        frame.setBackground(HomeVisual.shape(0xff2d3442, dp(HomeVisual.TILE_RADIUS)));
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(HomeVisual.TILE_RADIUS));
            }
        });
        frame.setClipToOutline(true);
        target = new ImageView(activity);
        target.setScaleType(ImageView.ScaleType.CENTER_CROP);
        target.setContentDescription(camera.label());
        frame.addView(target, new FrameLayout.LayoutParams(-1, -1));
        clock = new TextView(activity);
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(12);
        clock.setShadowLayer(4, 0, 1, 0x99000000);
        var clockPlace = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        clockPlace.setMargins(0, 0, dp(12), dp(10));
        frame.addView(clock, clockPlace);
        var placement = new LinearLayout.LayoutParams(-1, 0);
        placement.topMargin = dp(16);
        panel.content.addView(frame, placement);
        frame.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            int height = Math.round((r - l) * 9f / 16f);
            if (view.getLayoutParams().height != height) {
                view.getLayoutParams().height = height;
                view.post(view::requestLayout);
            }
        });
        frameView = frame;
        frame.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { start(); }
            @Override public void onViewDetachedFromWindow(View view) { stop(); }
        });

        panel.primaryAction(R.string.camera_full_screen, view -> fullScreen());
        panel.action(R.string.camera_save_photo, view -> save());
    }

    private void start() {
        if (running) return;
        running = true;
        new Thread(this::loop, "hogar-camera-live").start();
    }

    private View frameView;

    /** The app went to the background: stop downloading until it is visible again. */
    void pause() {
        stop();
    }

    void resume() {
        if (frameView != null && frameView.isAttachedToWindow()) start();
    }

    void stop() {
        running = false;
        var open = stream;
        if (open != null) open.disconnect();
    }

    private void loop() {
        int failures = 0;
        while (running) {
            try {
                var connection = home.cameraStream(camera.id());
                stream = connection;
                var reader = new MjpegReader(connection.getInputStream());
                long shown = 0;
                byte[] jpeg;
                while (running && (jpeg = reader.next()) != null) {
                    long now = android.os.SystemClock.elapsedRealtime();
                    if (now - shown < 90) continue;
                    shown = now;
                    show(jpeg, true);
                    failures = 0;
                }
            } catch (Exception interrupted) {
                if (!running) return;
                failures++;
            } finally {
                var open = stream;
                stream = null;
                if (open != null) open.disconnect();
            }
            if (!running) return;
            // Cameras without a stream still show a fresh picture every two seconds.
            try {
                show(home.cameraSnapshot(camera.id()), false);
            } catch (Exception unavailable) {
                activity.runOnUiThread(() -> badge.setVisibility(View.INVISIBLE));
            }
            try {
                Thread.sleep(failures > 3 ? 5000 : 2000);
            } catch (InterruptedException stopped) {
                return;
            }
        }
    }

    private void show(byte[] jpeg, boolean live) {
        var options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
        int wanted = Math.max(320, activity.getResources().getDisplayMetrics().widthPixels);
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (options.outWidth / (options.inSampleSize * 2) >= wanted) options.inSampleSize *= 2;
        var bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
        if (bitmap == null) return;
        latest = bitmap;
        String time = java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.MEDIUM)
                .withLocale(activity.getResources().getConfiguration().getLocales().get(0))
                .format(java.time.LocalTime.now());
        activity.runOnUiThread(() -> {
            if (!running) return;
            target.setImageBitmap(bitmap);
            if (fullTarget != null) fullTarget.setImageBitmap(bitmap);
            clock.setText(time);
            badge.setVisibility(live ? View.VISIBLE : View.INVISIBLE);
        });
    }

    private ImageView fullTarget;

    private void fullScreen() {
        var dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        fullTarget = new ImageView(activity);
        fullTarget.setBackgroundColor(Color.BLACK);
        fullTarget.setScaleType(ImageView.ScaleType.FIT_CENTER);
        fullTarget.setContentDescription(camera.label());
        fullTarget.setImageBitmap(latest);
        fullTarget.setFocusable(true);
        fullTarget.setOnClickListener(view -> dialog.dismiss());
        dialog.setContentView(fullTarget);
        dialog.setOnDismissListener(ignored -> fullTarget = null);
        dialog.show();
        if (activity.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
                && activity.getResources().getConfiguration().smallestScreenWidthDp < 600) {
            fullTarget.setRotation(90);
            fullTarget.post(() -> {
                var parent = (View) fullTarget.getParent();
                int width = parent.getWidth();
                int height = parent.getHeight();
                fullTarget.getLayoutParams().width = height;
                fullTarget.getLayoutParams().height = width;
                fullTarget.setTranslationX((width - height) / 2f);
                fullTarget.setTranslationY((height - width) / 2f);
                fullTarget.requestLayout();
            });
        }
    }

    private void save() {
        var picture = latest;
        if (picture == null) return;
        new Thread(() -> {
            boolean saved = false;
            try {
                var values = new ContentValues();
                String name = camera.label().replaceAll("[^\\p{L}\\p{N} _-]", "") + " "
                        + java.time.LocalDateTime.now().withNano(0).toString().replace(':', '-') + ".jpg";
                values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                if (Build.VERSION.SDK_INT >= 29) values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Hogar");
                var resolver = activity.getContentResolver();
                var uri = Build.VERSION.SDK_INT >= 29
                        ? resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) : null;
                if (uri != null) {
                    try (var output = resolver.openOutputStream(uri)) {
                        saved = output != null && picture.compress(Bitmap.CompressFormat.JPEG, 92, output);
                    }
                }
            } catch (Exception failed) {
                saved = false;
            }
            boolean ok = saved;
            activity.runOnUiThread(() -> Toast.makeText(activity,
                    ok ? R.string.camera_saved : R.string.camera_save_failed, Toast.LENGTH_SHORT).show());
        }, "hogar-camera-save").start();
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
