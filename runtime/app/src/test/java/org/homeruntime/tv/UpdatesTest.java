package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

public class UpdatesTest {
    private static JSONObject update(String id, String state, JSONObject attributes) throws Exception {
        return new JSONObject().put("entity_id", id).put("state", state).put("attributes", attributes);
    }

    @Test public void listsOnlyAvailableIntegrationUpdates() throws Exception {
        var states = new JSONArray()
                .put(update("update.dreame", "on", new JSONObject().put("title", "Dreame Vacuum")
                        .put("installed_version", "2.0.0b19").put("latest_version", "2.0.0b20")
                        .put("supported_features", 1 | 4)))
                // Matter lock: no newer version, but its OTA client is not idle.
                .put(update("update.smart_lock_firmware", "off", new JSONObject().put("friendly_name", "Smart lock Firmware")
                        .put("device_class", "firmware").put("in_progress", true).put("supported_features", 5)))
                // Firmware with a newer version is left to the maker's app as well.
                .put(update("update.bulb", "on", new JSONObject().put("friendly_name", "Bombilla salón Firmware")
                        .put("supported_features", 5)))
                .put(update("update.up_to_date", "off", new JSONObject()))
                .put(update("update.gone", "unavailable", new JSONObject()))
                .put(update("light.salon", "on", new JSONObject()))
                .put(update("update.home_assistant_core_update", "on", new JSONObject().put("title", "Home Assistant Core")
                        .put("supported_features", 0).put("release_url", "https://example.org/notes")));
        var items = Updates.items(states);
        assertEquals(2, items.size());
        assertTrue(items.get(0).core());
        assertFalse(items.get(0).installable());
        assertEquals("Dreame Vacuum", items.get(1).title());
        assertTrue(items.get(1).installable());
        assertFalse(items.get(1).installing());
        assertEquals("2.0.0b20", items.get(1).latest());
    }

    @Test public void installingNeedsAPercentageOrAnInstallStartedHere() throws Exception {
        var busy = new JSONArray().put(update("update.hacs_x", "on", new JSONObject().put("in_progress", true)
                .put("supported_features", 1)));
        assertFalse(Updates.items(busy).get(0).installing());
        assertTrue(Updates.items(busy, java.util.Set.of("update.hacs_x")).get(0).installing());
        var counted = new JSONArray().put(update("update.x", "on", new JSONObject().put("in_progress", 30)));
        assertTrue(Updates.items(counted).get(0).installing());
        assertEquals(30, Updates.items(counted).get(0).percent());
    }

    @Test public void pendingCountsOnlyForAdmins() {
        var item = new Updates.Item("update.a", "A", "1", "2", true, false, -1, true, "", false);
        assertEquals(1, new Updates.Summary(true, "2026.12.3", List.of(item), false, null).pending());
        assertEquals(0, new Updates.Summary(false, "", List.of(item), true, null).pending());
        assertFalse(new Updates.Summary(false, "", List.of(item), true, null).attention());
        assertTrue(new Updates.Summary(true, "", List.of(), true, null).attention());
        assertEquals(2, new Updates.Summary(true, "", List.of(item), false,
                new Updates.CasaRelease("0.2.24", "0.2.25", "")).pending());
    }

    @Test public void restartIssueIsDetected() throws Exception {
        var issues = new JSONArray().put(new JSONObject().put("issue_id", "restart_required").put("ignored", false)
                .put("dismissed_version", JSONObject.NULL));
        assertTrue(Updates.restartNeeded(issues));
        var ignored = new JSONArray().put(new JSONObject().put("issue_id", "restart_required").put("ignored", true));
        assertFalse(Updates.restartNeeded(ignored));
        var other = new JSONArray().put(new JSONObject().put("issue_id", "deprecated_yaml"));
        assertFalse(Updates.restartNeeded(other));
    }

    @Test public void findsNewerCasaServerRelease() throws Exception {
        var releases = new JSONArray()
                .put(new JSONObject().put("tag_name", "hogar-v0.4.9").put("html_url", "h"))
                .put(new JSONObject().put("tag_name", "casa-server-v0.2.24").put("html_url", "a"))
                .put(new JSONObject().put("tag_name", "casa-server-v0.2.30").put("html_url", "b").put("draft", true))
                .put(new JSONObject().put("tag_name", "casa-server-v0.2.25").put("html_url", "c"));
        var newer = Updates.newerCasa(releases, "0.2.24");
        assertEquals("0.2.25", newer.latest());
        assertEquals("c", newer.url());
        assertNull(Updates.newerCasa(releases, "0.2.25"));
        assertNull(Updates.newerCasa(releases, ""));
    }

    @Test public void comparesVersionsByNumber() {
        assertTrue(Updates.compareVersions("0.2.10", "0.2.9") > 0);
        assertEquals(0, Updates.compareVersions("1.0", "1.0.0"));
        assertTrue(Updates.compareVersions("0.2.24", "0.2.24b1") == 0);
    }
}
