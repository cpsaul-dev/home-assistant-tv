package org.homeruntime.tv;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class ForegroundDeliveryTest {
    @Test public void firebaseNeverStartsPersistentListenersEvenWithExpiredProbe() {
        assertFalse(DeliveryPolicy.socketMode("fcm"));
        assertFalse(DeliveryPolicy.needsWatcher("fcm",true,false));
        assertFalse(DeliveryPolicy.needsWatcher("fcm",true,true));
    }

    @Test public void alternativeDeliveriesRemainOptIn() {
        assertTrue(DeliveryPolicy.socketMode("ntfy"));
        assertTrue(DeliveryPolicy.socketMode(MobileChannel.MODE));
        assertFalse(DeliveryPolicy.socketMode("off"));
        assertTrue(DeliveryPolicy.needsWatcher("ntfy",true,false));
        assertFalse(DeliveryPolicy.needsWatcher("ntfy",true,true));
        assertFalse(DeliveryPolicy.needsWatcher("off",false,false));
        assertTrue(DeliveryPolicy.needsWatcher(MobileChannel.MODE,true,false));
    }

    @Test public void pauseDuringTokenRefreshDoesNotOpenSocket() throws Exception {
        var visible=new AtomicBoolean(true);
        var client=new HomeAssistant("https://example.invalid",()->{
            visible.set(false);
            return "fixture";
        },false);
        assertNull(client.watchLights(visible::get,()->fail(),()->fail(),()->fail()));
        assertFalse(visible.get());
    }

    @Test public void retriesOnlyTemporaryFailuresAndStopsAtExpiry() {
        assertTrue(HomeAssistant.retryNotice(new java.net.SocketTimeoutException()));
        assertTrue(HomeAssistant.retryNotice(new HomeAssistant.HttpStatus(503)));
        assertFalse(HomeAssistant.retryNotice(new HomeAssistant.HttpStatus(404)));
        assertFalse(HomeAssistant.retryNotice(new HomeAssistant.HttpStatus(403)));
        assertTrue(PushRetry.allowed(2,4500));
        assertFalse(PushRetry.allowed(3,5000));
        assertFalse(PushRetry.allowed(1,90000));
    }

    @Test public void verificationRequiresCurrentChallengeDeviceAndBell() throws Exception {
        var check=new FirebaseAlerts.Check("scope","sender","phone","event.bell","run",new java.util.concurrent.CountDownLatch(1));
        var probe=new org.json.JSONObject().put("device","phone").put("bell","event.bell");
        assertFalse(check.matches(probe));
        assertTrue(check.matches(probe.put("probe","run")));
        for (String field:new String[]{"device","probe","bell"}) {
            assertFalse(check.matches(new org.json.JSONObject(probe.toString()).put(field,"other")));
        }
    }
}
