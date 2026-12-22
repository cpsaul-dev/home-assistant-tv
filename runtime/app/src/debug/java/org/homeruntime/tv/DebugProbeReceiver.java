package org.homeruntime.tv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

public final class DebugProbeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if ("org.homeruntime.tv.TEST_PUSH".equals(intent.getAction())) {
            var p=RingWatch.settings(context);
            if (p.contains("url")) return;
            String scope=HomeConnection.scope(p);
            p.edit().putString(HomePush.MODE,"fcm").putString(HomePush.SCOPE,scope)
                    .putString(RingWatch.SCOPE,scope).putString(RingWatch.EVENT,"event.test_ring").apply();
            try {
                var msg=new org.json.JSONObject();
                if (intent.getBooleanExtra("bell",false))
                    RingDelivery.receive(context,msg.put("bell","event.test_ring").put("at",System.currentTimeMillis()),"fcm");
                else HomePush.show(context,msg.put("message","Hogar test").put("data",new org.json.JSONObject().put("priority",4)),"fcm");
                setResultData("locked="+context.getSystemService(android.app.KeyguardManager.class).isDeviceLocked()
                        +" warning="+RingWatch.soundWarning(context));
            } catch (Exception failed) {setResultData("failure");}
            return;
        }
        if ("org.homeruntime.tv.ARM64_PREFLIGHT".equals(intent.getAction())) {
            PendingResult result = goAsync();
            new Thread(() -> runArm64Preflight(context, result), "arm64-preflight").start();
            return;
        }
        if ("org.homeruntime.tv.API_SMOKE".equals(intent.getAction())) {
            PendingResult result = goAsync();
            Thread worker = new Thread(() -> runApiSmoke(result), "home-runtime-smoke");
            worker.start();
            return;
        }
        setResultData("Android API " + Build.VERSION.SDK_INT + "\nABI: " +
                String.join(", ", Build.SUPPORTED_ABIS));
    }

    private void runArm64Preflight(Context context, PendingResult result) {
        File fixture = new File(context.getFilesDir(), "arm64-preflight");
        Process process = null;
        try {
            process = new ProcessBuilder(fixture.getAbsolutePath()).start();
            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                result.setResultData("ARM64_PREFLIGHT_TIMEOUT");
                return;
            }
            result.setResultData("ARM64_PREFLIGHT_EXIT=" + process.exitValue());
        } catch (IOException exception) {
            result.setResultData("ARM64_PREFLIGHT_EXEC_FAILED: " + exception.getMessage());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            result.setResultData("ARM64_PREFLIGHT_INTERRUPTED");
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
            result.finish();
        }
    }

    private void runApiSmoke(PendingResult result) {
        try {
            HomeAssistant server = new HomeAssistant("http://127.0.0.1:18123", "fixture", true);
            boolean outletChanged = "off".equals(server.state("switch.outlet"))
                    && "on".equals(server.toggle("switch.outlet"));
            boolean smokeReadable = "off".equals(server.state("binary_sensor.smoke"));
            boolean smokeProtected;
            try {
                server.toggle("binary_sensor.smoke");
                smokeProtected = false;
            } catch (IllegalArgumentException expected) {
                smokeProtected = true;
            }
            result.setResultData(outletChanged && smokeReadable && smokeProtected
                    ? "API_SMOKE_PASS" : "API_SMOKE_FAIL");
        } catch (Exception exception) {
            result.setResultData("API_SMOKE_FAIL " + exception.getClass().getSimpleName());
        } finally {
            result.finish();
        }
    }
}
