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
}
