package org.homeruntime.tv;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.util.Set;

public final class PairingResultsTest {
    @Test public void showsNewRegistryDevicesWithoutEntitiesOrDashboardSupport() throws Exception {
        JSONArray registry = new JSONArray()
                .put(new JSONObject().put("id","old").put("name","Changed name"))
                .put(new JSONObject().put("id","button").put("name","Remote")
                        .put("name_by_user","Door switch").put("model","Z1"))
                .put(new JSONObject().put("id","unnamed"))
                .put(new JSONObject().put("id","other").put("name","Remote"));
        var devices = HomeSocket.devices(registry);
        var added = PairingResults.additions(Set.of("old"), devices);
        assertEquals(3, added.size());
        assertTrue(added.stream().anyMatch(device -> "Door switch".equals(device.name()) && "Z1".equals(device.model())));
        assertTrue(added.stream().anyMatch(device -> "unnamed".equals(device.id())));
        assertTrue(PairingResults.additions(null, devices).isEmpty());
        assertTrue(PairingResults.additions(Set.of("old","button","unnamed","other"), devices).isEmpty());
    }

    @Test public void automationSearchIgnoresCaseAndAccents() {
        assertEquals("lampara salon", AutomationEditor.normalized(" Lámpara SALÓN "));
    }
}
