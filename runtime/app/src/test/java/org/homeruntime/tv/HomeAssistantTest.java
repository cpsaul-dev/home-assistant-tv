package org.homeruntime.tv;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class HomeAssistantTest {
    @Test public void httpRequiresExplicitOptInAndPrivateAddress() {
        var access = "sample-fixture";
        new HomeAssistant("http://192.168.10.8:8123/", access, true);
        assertThrows(IllegalArgumentException.class,
                () -> new HomeAssistant("http://192.168.10.8:8123", access, false));
        assertThrows(IllegalArgumentException.class,
                () -> new HomeAssistant("http://192.168.10.8.example.com:8123", access, true));
        assertThrows(IllegalArgumentException.class,
                () -> new HomeAssistant("http://192.169.10.8:8123", access, true));
    }

    @Test public void rejectsUrlsThatCouldHideTheDestinationOrCredentials() {
        var access = "sample-fixture";
        new HomeAssistant("https://example.com:8123", access, false);
        assertThrows(IllegalArgumentException.class,
                () -> new HomeAssistant("https://user@example.com", access, false));
        assertThrows(IllegalArgumentException.class,
                () -> new HomeAssistant("https://example.com/api?other=1", access, false));
        assertThrows(IllegalArgumentException.class,
                () -> new HomeAssistant("https://example.com", "\r\nheader: injected", false));
    }

    @Test public void entityMustBeWithinSupportedDomainsAndSafeForApiPaths() {
        assertTrue(HomeAssistant.readOnly("binary_sensor.smoke"));
        assertEquals("light.test_light", HomeAssistant.entity("light.test_light "));
        assertThrows(IllegalArgumentException.class, () -> HomeAssistant.entity("lock.front_door"));
        assertThrows(IllegalArgumentException.class, () -> HomeAssistant.entity("light.test/other"));
    }
}
