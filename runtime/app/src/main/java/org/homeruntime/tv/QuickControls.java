package org.homeruntime.tv;

import android.app.PendingIntent;
import android.service.controls.Control;
import android.service.controls.ControlsProviderService;
import android.service.controls.DeviceTypes;
import android.service.controls.actions.BooleanAction;
import android.service.controls.actions.ControlAction;
import android.service.controls.actions.FloatAction;
import android.service.controls.templates.ControlButton;
import android.service.controls.templates.ControlTemplate;
import android.service.controls.templates.RangeTemplate;
import android.service.controls.templates.StatelessTemplate;
import android.service.controls.templates.ToggleRangeTemplate;
import android.service.controls.templates.ToggleTemplate;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Flow;
import java.util.function.Consumer;

/** Favourites in Android's device controls (Android 11+). Locks only open Hogar. */
@RequiresApi(30)
public final class QuickControls extends ControlsProviderService {
    private final List<Feed> feeds = new CopyOnWriteArrayList<>();

    @NonNull @Override public Flow.Publisher<Control> createPublisherForAllAvailable() {
        return subscriber -> {
            var feed = new Feed(subscriber, null, true);
            subscriber.onSubscribe(feed);
            new Thread(() -> {
                List<QuickTargets.Target> targets;
                try {
                    targets = QuickTargets.load(getApplicationContext());
                } catch (Exception offline) {
                    targets = QuickTargets.cached(getApplicationContext());
                }
                for (var target : targets) feed.send(stateless(target));
                feed.complete();
            }, "hogar-controls-all").start();
        };
    }

    @NonNull @Override public Flow.Publisher<Control> createPublisherFor(@NonNull List<String> controlIds) {
        return subscriber -> {
            var feed = new Feed(subscriber, Set.copyOf(controlIds), false);
            subscriber.onSubscribe(feed);
            feeds.add(feed);
            publish(QuickTargets.cached(getApplicationContext()));
            new Thread(() -> {
                try {
                    publish(QuickTargets.load(getApplicationContext()));
                } catch (Exception offline) {
                    // The cached state stays on screen.
                }
            }, "hogar-controls").start();
        };
    }

    private void publish(List<QuickTargets.Target> targets) {
        for (var feed : feeds) {
            if (feed.cancelled) {
                feeds.remove(feed);
                continue;
            }
            for (var target : targets) if (feed.ids.contains(target.id())) feed.send(stateful(target));
        }
    }

    @Override public void performControlAction(@NonNull String controlId, @NonNull ControlAction action,
                                               @NonNull Consumer<Integer> consumer) {
        var target = QuickTargets.cached(getApplicationContext(), controlId);
        if (target == null || !target.actionable()) {
            consumer.accept(ControlAction.RESPONSE_FAIL);
            return;
        }
        consumer.accept(ControlAction.RESPONSE_OK);
        var app = getApplicationContext();
        if (action instanceof FloatAction level && target.domain().equals("light")) {
            new Thread(() -> {
                try {
                    HomeConnection.open(QuickTargets.connection(app)).lightBrightness(controlId, Math.round(level.getNewValue()));
                    Thread.sleep(500);
                    publish(QuickTargets.load(app));
                } catch (Exception failed) {
                    Diagnostics.record(app, "quick_control_error");
                }
            }, "hogar-control-level").start();
            return;
        }
        if (action instanceof BooleanAction || target.stateless()) {
            QuickTargets.act(app, controlId, ok -> publish(QuickTargets.cached(app)));
        }
    }

    private PendingIntent open(QuickTargets.Target target) {
        return QuickWidget.open(this, target.id());
    }

    private static int deviceType(QuickTargets.Target target) {
        return switch (target.domain()) {
            case "light" -> DeviceTypes.TYPE_LIGHT;
            case "switch", "input_boolean" -> DeviceTypes.TYPE_SWITCH;
            case "fan" -> DeviceTypes.TYPE_FAN;
            case "cover" -> DeviceTypes.TYPE_BLINDS;
            case "lock" -> DeviceTypes.TYPE_LOCK;
            case "climate" -> DeviceTypes.TYPE_THERMOSTAT;
            case "vacuum" -> DeviceTypes.TYPE_VACUUM;
            case "humidifier" -> DeviceTypes.TYPE_HUMIDIFIER;
            case "media_player" -> DeviceTypes.TYPE_TV;
            case "scene", "script", "automation" -> DeviceTypes.TYPE_ROUTINE;
            case "alarm_control_panel" -> DeviceTypes.TYPE_SECURITY_SYSTEM;
            default -> DeviceTypes.TYPE_GENERIC_ON_OFF;
        };
    }

    private Control stateless(QuickTargets.Target target) {
        return new Control.StatelessBuilder(target.id(), open(target))
                .setTitle(target.label()).setDeviceType(deviceType(target)).build();
    }

    private Control stateful(QuickTargets.Target target) {
        var builder = new Control.StatefulBuilder(target.id(), open(target))
                .setTitle(target.label()).setDeviceType(deviceType(target))
                .setStatus(target.available() ? Control.STATUS_OK : Control.STATUS_DISABLED)
                .setStatusText(QuickWidget.stateText(this, target));
        builder.setControlTemplate(template(target));
        return builder.build();
    }

    private ControlTemplate template(QuickTargets.Target target) {
        if (!target.actionable()) return ControlTemplate.getNoTemplateObject();
        if (target.stateless()) return new StatelessTemplate(target.id());
        var button = new ControlButton(target.active(), getString(R.string.quick_toggle));
        if (target.domain().equals("light") && target.brightness() >= 0) {
            float value = target.active() ? Math.max(1, target.brightness()) : 0;
            var range = new RangeTemplate(target.id() + ":level", 0, 100, value, 1, "%.0f %%");
            return new ToggleRangeTemplate(target.id(), button, range);
        }
        return new ToggleTemplate(target.id(), button);
    }

    private static final class Feed implements Flow.Subscription {
        private final Flow.Subscriber<? super Control> subscriber;
        private final Set<String> ids;
        private final boolean once;
        private volatile boolean cancelled;

        Feed(Flow.Subscriber<? super Control> subscriber, Set<String> ids, boolean once) {
            this.subscriber = subscriber;
            this.ids = ids == null ? Set.of() : ids;
            this.once = once;
        }

        // Android asks for what it needs; Hogar sends at most a handful of favourites.
        @Override public void request(long count) {}

        @Override public void cancel() { cancelled = true; }

        synchronized void send(Control control) {
            if (!cancelled) subscriber.onNext(control);
        }

        synchronized void complete() {
            if (!cancelled && once) subscriber.onComplete();
        }
    }
}
