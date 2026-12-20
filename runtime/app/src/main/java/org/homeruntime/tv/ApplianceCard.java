package org.homeruntime.tv;

import java.util.concurrent.Executor;
import org.json.JSONObject;
import android.widget.*;
import android.view.Gravity;
import android.content.res.ColorStateList;

final class ApplianceCard {
    static void show(HomeActivity activity, HomeAssistant connection, HomeAssistant.Device device,
                     Executor worker, boolean quick, Runnable refresh) {
        var dialog = new CardReturn(activity, device.id());
        var panel = new NordicPanel(activity,R.string.home_device_generic,true,quick);
        panel.heading.setText(device.label());
        var visual = HomeVisual.cream(activity);
        int color = quick ? HomeVisual.SENSOR_INK : visual.primary;
        int size = HomeVisual.dp(activity,HomeVisual.TOUCH_TARGET);
        var label = panel.compactStatus(Appliance.icon(device));
        label.setTextColor(color);
        var controls = new android.widget.LinearLayout(activity);
        controls.setOrientation(android.widget.LinearLayout.VERTICAL);
        panel.content.addView(controls);
        class Session {
            boolean busy;
            boolean adjusting;
            int movingChecks;
            final Runnable movement = () -> {
                if (!adjusting && !busy && dialog.isShowing()) update(null);
            };
            void update(Appliance.Action command) {
                if (busy || !dialog.isShowing()) return;
                label.removeCallbacks(movement);
                busy = true;
                if (command != null) movingChecks=0;
                for (int i=0;i<controls.getChildCount();i++) controls.getChildAt(i).setEnabled(false);
                worker.execute(() -> {
                    try {
                        var entity = connection.appliance(device.id(),command);
                        activity.runOnUiThread(() -> {
                            if (!dialog.isShowing() || activity.isDestroyed()) return;
                            busy = false;
                            render(entity);
                            panel.resizeCompactDialog(dialog);
                            if (command != null || movingChecks>0) refresh.run();
                        });
                    } catch (Exception ex) {
                        activity.runOnUiThread(() -> {
                            if (!dialog.isShowing() || activity.isDestroyed()) return;
                            busy=false;
                            controls.removeAllViews();
                            label.setText(R.string.power_error);
                            panel.compactAction(controls,R.string.retry_connection,v -> update(null));
                            panel.resizeCompactDialog(dialog);
                        });
                    }
                });
            }
            void render(JSONObject entity) {
                controls.removeAllViews();
                var current = new HomeAssistant.Device(device.id(),device.label(),entity.optString("state"),
                        null,false,device.deviceClass(),null);
                int text = Appliance.state(current);
                String status = text == R.string.home_status_unavailable ? current.state() : activity.getString(text);
                var attrs = entity.optJSONObject("attributes");
                var range = ApplianceRange.from(entity);
                if (!current.unavailable() && attrs != null) {
                    String metric = switch (Appliance.domain(device.id())) {
                        case "cover","valve" -> "current_position";
                        case "humidifier" -> "current_humidity";
                        case "fan" -> "percentage";
                        case "media_player" -> "volume_level";
                        default -> "";
                    };
                    double value = attrs.optDouble(metric);
                    if (Double.isFinite(value) && (range == null || metric.equals("current_humidity")) && !current.state().equals("off")) status += " · " + Math.round(metric.equals("volume_level") ? value*100 : value) + " %";
                    if (!attrs.isNull("current_temperature") && attrs.has("temperature_unit"))
                        status += " · " + attrs.optString("current_temperature") + " " + attrs.optString("temperature_unit");
                }
                label.setText(status);
                if (device.id().startsWith("cover.") && (current.state().equals("opening") || current.state().equals("closing"))
                        && movingChecks++ < 15) label.postDelayed(movement,1200);
                label.setTextColor(current.unavailable() && !quick ? visual.muted : color);
                boolean media = device.id().startsWith("media_player.") && attrs != null && !current.unavailable();
                if (media) nowPlaying(attrs,current.state());
                if (range != null) slider(range);
                var actions = Appliance.actions(device.id(),entity);
                var group = controls;
                if (actions.size()>1 && activity.getResources().getConfiguration().screenWidthDp>=360
                        && activity.getResources().getConfiguration().fontScale<=1.1f) {
                    group = new LinearLayout(activity);
                    group.setGravity(Gravity.CENTER_VERTICAL);
                    controls.addView(group,-1,-2);
                }
                for (var action : actions) {
                    var button = panel.compactAction(group,action.label(),v -> update(action));
                    int icon = switch (action.service()) {
                        case "open_cover" -> R.drawable.ic_home_up;
                        case "close_cover" -> R.drawable.ic_home_down;
                        case "stop_cover" -> R.drawable.ic_unit_stop;
                        case "media_pause" -> R.drawable.ic_unit_pause;
                        case "media_play" -> R.drawable.ic_robot_play;
                        case "media_previous_track" -> R.drawable.ic_media_previous;
                        case "media_next_track" -> R.drawable.ic_media_next;
                        default -> R.drawable.ic_home_device;
                    };
                    if (group==controls) {
                        var params = (LinearLayout.LayoutParams)button.getLayoutParams();
                        params.width = LinearLayout.LayoutParams.WRAP_CONTENT;
                        params.gravity = Gravity.CENTER_HORIZONTAL;
                        button.setMinWidth(HomeVisual.dp(activity,144));
                        button.setLayoutParams(params);
                    }
                    panel.roomIcon(button,icon);
                    button.setGravity(Gravity.CENTER);
                    if (group!=controls) {
                        var drawable = button.getCompoundDrawablesRelative()[0];
                        button.setCompoundDrawablesRelative(null,drawable,null,null);
                        button.setCompoundDrawablePadding(HomeVisual.dp(activity,3));
                    }
                }
            }

            String artwork = "";

            /** Cover, title and artist, a progress line, and the source when the player has several. */
            void nowPlaying(JSONObject attrs,String state) {
                String title = attrs.optString("media_title","");
                String artist = attrs.optString("media_artist",attrs.optString("media_album_name",""));
                String app = attrs.optString("app_name",attrs.optString("source",""));
                String picture = attrs.optString("entity_picture","");
                if (!picture.isEmpty()) {
                    var cover = new ImageView(activity);
                    cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    cover.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    cover.setBackground(HomeVisual.shape(visual.tonal,HomeVisual.dp(activity,HomeVisual.TILE_RADIUS)));
                    cover.setClipToOutline(true);
                    int side = HomeVisual.dp(activity,quick ? 120 : 180);
                    var place = new LinearLayout.LayoutParams(side,side);
                    place.gravity = Gravity.CENTER_HORIZONTAL;
                    place.topMargin = HomeVisual.dp(activity,HomeVisual.CONTROL_GAP);
                    controls.addView(cover,place);
                    if (!picture.equals(artwork) || artworkBitmap == null) {
                        artwork = picture;
                        worker.execute(() -> {
                            try {
                                byte[] bytes = connection.mediaArtwork(picture);
                                var bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length);
                                activity.runOnUiThread(() -> {
                                    artworkBitmap = bitmap;
                                    if (cover.isAttachedToWindow() || dialog.isShowing()) cover.setImageBitmap(bitmap);
                                });
                            } catch (Exception missing) {
                                activity.runOnUiThread(() -> cover.setVisibility(android.view.View.GONE));
                            }
                        });
                    } else cover.setImageBitmap(artworkBitmap);
                }
                if (!title.isEmpty()) {
                    var song = new TextView(activity);
                    song.setText(title);
                    song.setTextSize(18);
                    song.setTextColor(quick ? HomeVisual.SENSOR_INK : visual.ink);
                    song.setGravity(Gravity.CENTER);
                    song.setMaxLines(2);
                    song.setPadding(0,HomeVisual.dp(activity,HomeVisual.CONTROL_GAP),0,0);
                    controls.addView(song,-1,-2);
                    String detail = artist.isEmpty() ? app : app.isEmpty() || app.equals(artist) ? artist : artist+" · "+app;
                    if (!detail.isEmpty()) {
                        var by = new TextView(activity);
                        by.setText(detail);
                        by.setTextSize(14);
                        by.setTextColor(quick ? HomeVisual.SENSOR_INK : visual.muted);
                        by.setGravity(Gravity.CENTER);
                        by.setMaxLines(1);
                        by.setEllipsize(android.text.TextUtils.TruncateAt.END);
                        controls.addView(by,-1,-2);
                    }
                }
                double duration = attrs.optDouble("media_duration");
                double position = attrs.optDouble("media_position");
                if (Double.isFinite(duration) && duration > 0 && Double.isFinite(position)) {
                    var bar = new android.widget.ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);
                    bar.setMax((int) duration);
                    long since = 0;
                    try {
                        since = java.time.OffsetDateTime.parse(attrs.optString("media_position_updated_at")).toInstant().toEpochMilli();
                    } catch (RuntimeException unknown) {
                        // Show the reported position.
                    }
                    double now = position + ("playing".equals(state) && since > 0
                            ? (System.currentTimeMillis() - since) / 1000.0 : 0);
                    bar.setProgress((int) Math.min(duration, Math.max(0, now)));
                    bar.setProgressTintList(ColorStateList.valueOf(color));
                    bar.setProgressBackgroundTintList(ColorStateList.valueOf(visual.tonal));
                    var place = new LinearLayout.LayoutParams(-1,HomeVisual.dp(activity,12));
                    place.topMargin = HomeVisual.dp(activity,HomeVisual.CONTROL_GAP);
                    controls.addView(bar,place);
                    var times = new TextView(activity);
                    times.setText(activity.getString(R.string.media_time,clock(now),clock(duration)));
                    times.setTextSize(12);
                    times.setTextColor(quick ? HomeVisual.SENSOR_INK : visual.muted);
                    times.setGravity(Gravity.CENTER);
                    controls.addView(times,-1,-2);
                }
                var sources = attrs.optJSONArray("source_list");
                int flags = attrs.optInt("supported_features");
                if (sources != null && sources.length() > 1 && (flags & 2048) != 0) {
                    String chosen = attrs.optString("source","");
                    var pick = panel.compactAction(controls,R.string.media_source_title,v -> {
                        var menu = new android.widget.PopupMenu(new android.view.ContextThemeWrapper(activity,R.style.HomePopup),v);
                        for (int i = 0; i < sources.length() && i < 40; i++) menu.getMenu().add(0,i,i,sources.optString(i));
                        menu.setOnMenuItemClickListener(item -> {
                            String source = sources.optString(item.getItemId());
                            busy = true;
                            worker.execute(() -> {
                                try {
                                    var entity = connection.mediaSource(device.id(),source);
                                    activity.runOnUiThread(() -> {
                                        busy = false;
                                        if (dialog.isShowing()) { render(entity); panel.resizeCompactDialog(dialog); }
                                    });
                                } catch (Exception failed) {
                                    activity.runOnUiThread(() -> { busy = false; update(null); });
                                }
                            });
                            return true;
                        });
                        menu.show();
                    });
                    if (!chosen.isEmpty()) pick.setText(activity.getString(R.string.media_source,chosen));
                }
            }

            android.graphics.Bitmap artworkBitmap;

            String clock(double seconds) {
                long total = Math.max(0,Math.round(seconds));
                return total >= 3600 ? String.format(java.util.Locale.ROOT,"%d:%02d:%02d",total/3600,total%3600/60,total%60)
                        : String.format(java.util.Locale.ROOT,"%d:%02d",total/60,total%60);
            }

            void slider(ApplianceRange range) {
                var value = new TextView(activity);
                value.setTextColor(color);
                value.setTextSize(HomeVisual.LABEL_SP);
                value.setGravity(Gravity.CENTER);
                value.setPadding(0,HomeVisual.dp(activity,HomeVisual.CONTROL_GAP),0,0);
                controls.addView(value);
                var slider = new androidx.appcompat.widget.AppCompatSeekBar(activity) {
                    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                        if (event.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL)
                            setProgress(range.index());
                        return super.dispatchTouchEvent(event);
                    }
                };
                slider.setMax(range.count());
                slider.setKeyProgressIncrement(range.count()>=100 ? 5 : 1);
                slider.setProgress(range.index());
                visual.styleSlider(slider,color,color,HomeVisual.dp(activity,HomeVisual.SECTION_GAP));
                controls.addView(slider,-1,size);
                var listener = new SeekBar.OnSeekBarChangeListener() {

                    final Runnable commit = () -> {
                        if (slider.isAttachedToWindow() && slider.getProgress()!=range.index())
                            update(range.select(slider.getProgress()));
                    };
                    public void onProgressChanged(SeekBar bar,int progress,boolean user) {
                        var text = activity.getString(range.label())+" · "+
                                java.text.NumberFormat.getNumberInstance().format(range.value(progress))+" "+range.unit();
                        value.setText(text);
                        bar.setContentDescription(text);
                        if (user && !adjusting) {
                            bar.removeCallbacks(commit);
                            bar.postDelayed(commit,350);
                        }
                    }
                    public void onStartTrackingTouch(SeekBar bar) { adjusting=true; bar.removeCallbacks(commit); }
                    public void onStopTrackingTouch(SeekBar bar) { adjusting=false; commit.run(); }
                };
                slider.setOnSeekBarChangeListener(listener);
                listener.onProgressChanged(slider,range.index(),false);
            }
        }
        var session = new Session();
        dialog.setOnDismissListener(ignored -> label.removeCallbacks(session.movement));
        var initial = connection.cachedDevice(device.id());
        if (initial != null) session.render(initial);
        else label.setText(R.string.checking);
        panel.showCompactDialog(dialog);
        if (initial == null) session.update(null);
    }
}
